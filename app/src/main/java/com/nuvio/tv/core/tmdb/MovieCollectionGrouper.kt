package com.nuvio.tv.core.tmdb

import com.nuvio.tv.domain.model.ContentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class MovieCollectionSummary(
    val id: Int,
    val name: String,
    val posterUrl: String?,
    val backdropUrl: String?,
)

data class MovieLookupCandidate(
    val contentId: String,
    val imdbId: String? = null,
    val tmdbId: Int? = null,
)

sealed interface GroupedMediaItem<out T> {
    data class Single<T>(val item: T) : GroupedMediaItem<T>
    data class Collection<T>(
        val summary: MovieCollectionSummary,
        val items: List<T>,
    ) : GroupedMediaItem<T>
}

/**
 * Firestick-friendly progressive background TMDB movie collection grouper.
 *
 * Looks up `belongs_to_collection` in small batches (10 items, max 3 concurrent requests)
 * for up to [MAX_ITEMS_PER_SECTION] movies per section, emitting [revision] bumps so
 * Compose TV UIs update smoothly without blocking focus or scrolling.
 */
@Singleton
class MovieCollectionGrouper @Inject constructor(
    private val tmdbService: TmdbService,
    private val tmdbMetadataService: TmdbMetadataService,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(3)

    // Keyed by normalized movie contentId -> Optional summary (null = resolved, no collection)
    private val resolvedCache = ConcurrentHashMap<String, MovieCollectionSummary?>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun prefetchCandidates(candidates: List<MovieLookupCandidate>, language: String = "it") {
        val pending = candidates
            .asSequence()
            .filter { it.contentId.isNotBlank() }
            .distinctBy { it.contentId }
            .take(MAX_ITEMS_PER_SECTION)
            .filter { !resolvedCache.containsKey(it.contentId) && inFlight.add(it.contentId) }
            .toList()
        if (pending.isEmpty()) return

        scope.launch {
            try {
                pending.chunked(BATCH_SIZE).forEach { batch ->
                    var anyFound = false
                    coroutineScope {
                        batch.map { candidate ->
                            async {
                                semaphore.withPermit {
                                    val summary = resolveSummary(candidate, language)
                                    resolvedCache[candidate.contentId] = summary
                                    inFlight.remove(candidate.contentId)
                                    if (summary != null) anyFound = true
                                }
                            }
                        }.awaitAll()
                    }
                    if (anyFound) {
                        _revision.value = _revision.value + 1
                    }
                }
            } finally {
                pending.forEach { inFlight.remove(it.contentId) }
            }
        }
    }

    fun <T> groupItems(
        items: List<T>,
        enabled: Boolean,
        isMovie: (T) -> Boolean,
        contentIdOf: (T) -> String,
        yearOf: (T) -> Int?,
        posterOf: (T) -> String?,
        backdropOf: (T) -> String?,
    ): List<GroupedMediaItem<T>> {
        if (!enabled || items.size < 2) return items.map { GroupedMediaItem.Single(it) }

        val buckets = LinkedHashMap<Int, MutableList<T>>()
        val summaries = HashMap<Int, MovieCollectionSummary>()
        items.forEach { item ->
            if (!isMovie(item)) return@forEach
            val summary = resolvedCache[contentIdOf(item)] ?: return@forEach
            buckets.getOrPut(summary.id) { mutableListOf() }.add(item)
            summaries.putIfAbsent(summary.id, summary)
        }

        val emittedCollections = HashSet<Int>()
        return buildList(items.size) {
            items.forEach { item ->
                if (!isMovie(item)) {
                    add(GroupedMediaItem.Single(item))
                    return@forEach
                }
                val summary = resolvedCache[contentIdOf(item)]
                val group = summary?.let { buckets[it.id] }
                if (summary != null && group != null && group.size >= 2) {
                    if (emittedCollections.add(summary.id)) {
                        val chronological = group.sortedBy { yearOf(it) ?: Int.MAX_VALUE }
                        val enrichedSummary = summary.copy(
                            posterUrl = summary.posterUrl ?: chronological.firstNotNullOfOrNull(posterOf),
                            backdropUrl = summary.backdropUrl ?: chronological.firstNotNullOfOrNull(backdropOf),
                        )
                        add(GroupedMediaItem.Collection(enrichedSummary, chronological))
                    }
                } else {
                    add(GroupedMediaItem.Single(item))
                }
            }
        }
    }

    fun clearCache() {
        resolvedCache.clear()
        inFlight.clear()
        _revision.value = _revision.value + 1
    }

    private suspend fun resolveSummary(
        candidate: MovieLookupCandidate,
        language: String,
    ): MovieCollectionSummary? = runCatching {
        val tmdbId = candidate.tmdbId?.toString()
            ?: tmdbService.ensureTmdbId(candidate.contentId, "movie", candidate.imdbId)
            ?: return@runCatching null
        val enrichment = tmdbMetadataService.fetchEnrichment(
            tmdbId = tmdbId,
            contentType = ContentType.MOVIE,
            language = language,
        ) ?: return@runCatching null
        val colId = enrichment.collectionId ?: return@runCatching null
        val colName = enrichment.collectionName?.takeIf { it.isNotBlank() } ?: return@runCatching null
        MovieCollectionSummary(
            id = colId,
            name = colName,
            posterUrl = enrichment.poster,
            backdropUrl = enrichment.backdrop,
        )
    }.getOrNull()

    companion object {
        private const val BATCH_SIZE = 10
        private const val MAX_ITEMS_PER_SECTION = 20
    }
}
