package com.nuvio.tv.core.tmdb

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.util.RegionalReleaseType
import com.nuvio.tv.core.util.isUnreleased
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbMovieReleaseDateCountry
import com.nuvio.tv.data.remote.api.TmdbTranslation
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TmdbRegionalReleaseChecker @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val tmdbService: TmdbService
) {
    private val cache = ConcurrentHashMap<String, Boolean>()

    fun clearCache() {
        cache.clear()
    }
    private val requestSemaphore = Semaphore(6)

    suspend fun filterReleasedRows(
        rows: List<CatalogRow>,
        countryCode: String,
        releaseType: RegionalReleaseType,
        today: LocalDate = LocalDate.now()
    ): List<CatalogRow> {
        val normalizedCountry = normalizeCountryCode(countryCode)
        if (normalizedCountry.isEmpty()) {
            return rows.map { row ->
                val filtered = row.items.filterNot { it.isUnreleased(today) }
                if (filtered.size == row.items.size) row else row.copy(items = filtered)
            }
        }
        return coroutineScope {
            rows.map { row ->
                async {
                    val filtered = filterReleasedItems(row.items, normalizedCountry, releaseType, today)
                    if (filtered.size == row.items.size) row else row.copy(items = filtered)
                }
            }.awaitAll()
        }
    }

    suspend fun filterReleasedItems(
        items: List<MetaPreview>,
        countryCode: String,
        releaseType: RegionalReleaseType,
        today: LocalDate = LocalDate.now()
    ): List<MetaPreview> {
        val normalizedCountry = normalizeCountryCode(countryCode)
        if (normalizedCountry.isEmpty()) {
            return items.filterNot { it.isUnreleased(today) }
        }
        return coroutineScope {
            val checks = items.map { item ->
                async {
                    item to isUnreleasedInCountry(item, normalizedCountry, releaseType, today)
                }
            }.awaitAll()
            checks.mapNotNull { (item, unreleased) -> if (unreleased) null else item }
        }
    }

    suspend fun isUnreleasedInCountry(
        item: MetaPreview,
        countryCode: String,
        releaseType: RegionalReleaseType,
        today: LocalDate = LocalDate.now()
    ): Boolean {
        if (item.isUnreleased(today)) return true

        val normalizedCountry = normalizeCountryCode(countryCode)
        if (normalizedCountry.isEmpty()) return false

        val apiKey = TmdbRuntimeApiKey.resolve()
        if (apiKey.isBlank()) return false

        if (isOlderThanWindow(item, today)) return false

        val isTv = item.apiType.equals("series", ignoreCase = true) ||
            item.apiType.equals("tv", ignoreCase = true)
        val mediaTypeKey = if (isTv) "tv" else "movie"

        val tmdbNumericId = resolveNumericTmdbId(item, mediaTypeKey) ?: return false
        val cacheKey = "$tmdbNumericId|$mediaTypeKey|$normalizedCountry|${releaseType.name}|$today"
        cache[cacheKey]?.let { return it }

        val result = requestSemaphore.withPermit {
            cache[cacheKey]?.let { return@withPermit it }
            runCatching {
                if (isTv) {
                    checkTvRegionalRelease(tmdbNumericId, normalizedCountry, apiKey)
                } else {
                    checkMovieRegionalRelease(tmdbNumericId, normalizedCountry, releaseType, today, apiKey)
                }
            }.getOrDefault(false)
        }
        cache[cacheKey] = result
        return result
    }

    private suspend fun resolveNumericTmdbId(item: MetaPreview, mediaTypeKey: String): Int? {
        extractNumericTmdbId(item.id)?.let { return it }
        val resolved = runCatching {
            tmdbService.ensureTmdbId(item.id, mediaTypeKey)
        }.getOrNull() ?: return null
        return resolved.toIntOrNull()
    }

    private suspend fun checkMovieRegionalRelease(
        movieId: Int,
        countryCode: String,
        releaseType: RegionalReleaseType,
        today: LocalDate,
        apiKey: String
    ): Boolean {
        val response = tmdbApi.getMovieReleaseDates(movieId, apiKey)
        if (!response.isSuccessful) return false
        val results = response.body()?.results.orEmpty()
        return evaluateMovieRegionalRelease(results, countryCode, releaseType, today)
    }

    private suspend fun checkTvRegionalRelease(
        tvId: Int,
        countryCode: String,
        apiKey: String
    ): Boolean = coroutineScope {
        val providersDeferred = async { runCatching { tmdbApi.getTvWatchProviders(tvId, apiKey) }.getOrNull() }
        val translationsDeferred = async { runCatching { tmdbApi.getTvTranslations(tvId, apiKey) }.getOrNull() }

        val providersResp = providersDeferred.await()
        val translationsResp = translationsDeferred.await()

        val providerKeys = if (providersResp?.isSuccessful == true) {
            providersResp.body()?.results?.keys.orEmpty()
        } else {
            emptySet()
        }
        val translations = if (translationsResp?.isSuccessful == true) {
            translationsResp.body()?.translations.orEmpty()
        } else {
            emptyList()
        }

        evaluateTvRegionalLocalization(
            providerCountries = providerKeys,
            translations = translations,
            countryCode = countryCode,
            hadSuccessfulResponse = (providersResp?.isSuccessful == true) || (translationsResp?.isSuccessful == true)
        )
    }

    companion object {
        private val YEAR_REGEX = Regex("""\b(19|20)\d{2}\b""")
        private val DIGITAL_OR_PHYSICAL_TYPES = setOf(4, 5, 6)

        fun normalizeCountryCode(raw: String?): String {
            val cleaned = raw?.trim()?.uppercase().orEmpty()
            return if (cleaned.length == 2 && cleaned.all { it in 'A'..'Z' }) cleaned else ""
        }

        internal fun extractNumericTmdbId(rawId: String): Int? {
            val trimmed = rawId.trim()
            if (trimmed.startsWith("tmdb:", ignoreCase = true)) {
                return trimmed.substringAfter(':').substringBefore(':').toIntOrNull()
            }
            return trimmed.toIntOrNull()
        }

        internal fun isOlderThanWindow(item: MetaPreview, today: LocalDate): Boolean {
            val dateText = item.released?.takeIf { it.isNotBlank() } ?: item.releaseInfo.orEmpty()
            val year = YEAR_REGEX.find(dateText)?.value?.toIntOrNull() ?: return false
            return year < today.year - 2
        }

        internal fun evaluateMovieRegionalRelease(
            results: List<TmdbMovieReleaseDateCountry>,
            countryCode: String,
            releaseType: RegionalReleaseType,
            today: LocalDate
        ): Boolean {
            if (results.isEmpty()) return false
            val countryEntry = results.firstOrNull {
                it.iso31661.equals(countryCode, ignoreCase = true)
            } ?: return true

            val items = countryEntry.releaseDates.orEmpty()
            if (items.isEmpty()) return true

            val matchingItems = when (releaseType) {
                RegionalReleaseType.ALL -> items
                RegionalReleaseType.DIGITAL_OR_PHYSICAL -> items.filter { it.type in DIGITAL_OR_PHYSICAL_TYPES }
            }
            if (matchingItems.isEmpty()) return true

            val hasReleasedDate = matchingItems.any { entry ->
                val rawDate = entry.releaseDate?.trim()?.take(10) ?: return@any false
                val parsed = runCatching { LocalDate.parse(rawDate) }.getOrNull() ?: return@any false
                !parsed.isAfter(today)
            }
            return !hasReleasedDate
        }

        internal fun evaluateTvRegionalLocalization(
            providerCountries: Set<String>,
            translations: List<TmdbTranslation>,
            countryCode: String,
            hadSuccessfulResponse: Boolean
        ): Boolean {
            if (!hadSuccessfulResponse) return false
            if (providerCountries.isEmpty() && translations.isEmpty()) return false

            val hasProvider = providerCountries.any { it.equals(countryCode, ignoreCase = true) }
            if (hasProvider) return false

            val hasTranslation = translations.any { translation ->
                translation.iso31661.equals(countryCode, ignoreCase = true) && (
                    !translation.data?.title.isNullOrBlank() ||
                        !translation.data?.name.isNullOrBlank() ||
                        !translation.data?.overview.isNullOrBlank()
                    )
            }
            return !hasTranslation
        }
    }
}
