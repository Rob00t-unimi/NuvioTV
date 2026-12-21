package com.nuvio.tv.core.sync

import android.util.Log
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.remote.supabase.SupabaseHomeCatalogSettingsBlob
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "HomeCatalogSettingsSyncService"
private const val HOME_CATALOG_SHARED_SYNC_PLATFORM = "home_catalog_shared"
private const val PAYLOAD_SAMPLE_LIMIT = 5
private const val HIDE_UNRELEASED_CONTENT_KEY = "hide_unreleased_content"
private const val HIDE_UNRELEASED_COUNTRY_KEY = "hide_unreleased_country"
private const val HIDE_UNRELEASED_RELEASE_TYPE_KEY = "hide_unreleased_release_type"

@Serializable
data class SyncCatalogItem(
    @SerialName("addon_id") val addonId: String,
    val type: String,
    @SerialName("catalog_id") val catalogId: String,
    val enabled: Boolean = true,
    val order: Int = 0,
    @SerialName("custom_title") val customTitle: String = "",
    @SerialName("is_collection") val isCollection: Boolean = false,
    @SerialName("collection_id") val collectionId: String = "",
)

@Serializable
data class SyncLibraryDisplayCustomPayload(
    @SerialName("sort_option") val sortOption: String? = null,
    @SerialName("hidden_trakt_list_keys") val hiddenTraktListKeys: Set<String> = emptySet(),
    @SerialName("imported_trakt_list_specs") val importedTraktListSpecs: Set<String> = emptySet(),
    @SerialName("trakt_list_order") val traktListOrder: List<String> = emptyList(),
    @SerialName("trakt_list_custom_names") val traktListCustomNames: Map<String, String> = emptyMap(),
    @SerialName("group_movies_by_collection") val groupMoviesByCollection: Boolean = false,
    @SerialName("list_sort_orders") val listSortOrders: Map<String, String> = emptyMap(),
)

@Serializable
data class SyncPluginRepositoryPayload(
    val url: String,
    @SerialName("enabled_scrapers") val enabledScrapers: Set<String> = emptySet(),
    @SerialName("disabled_scrapers") val disabledScrapers: Set<String> = emptySet(),
)

@Serializable
data class SyncHomeCatalogPayload(
    @SerialName("hide_unreleased_content") val hideUnreleasedContent: Boolean = false,
    @SerialName("hide_unreleased_country") val hideUnreleasedCountry: String = "",
    @SerialName("hide_unreleased_release_type") val hideUnreleasedReleaseType: String = "ALL",
    @SerialName("home_tab_enabled") val homeTabEnabled: Boolean = true,
    @SerialName("movies_tab_enabled") val moviesTabEnabled: Boolean = false,
    @SerialName("series_tab_enabled") val seriesTabEnabled: Boolean = false,
    @SerialName("movies_hero_enabled") val moviesHeroEnabled: Boolean = true,
    @SerialName("series_hero_enabled") val seriesHeroEnabled: Boolean = true,
    @SerialName("home_continue_watching_enabled") val homeContinueWatchingEnabled: Boolean = true,
    @SerialName("movies_continue_watching_enabled") val moviesContinueWatchingEnabled: Boolean = true,
    @SerialName("series_continue_watching_enabled") val seriesContinueWatchingEnabled: Boolean = true,
    @SerialName("movies_hero_source_keys") val moviesHeroSourceKeys: Set<String> = emptySet(),
    @SerialName("series_hero_source_keys") val seriesHeroSourceKeys: Set<String> = emptySet(),
    @SerialName("scoped_catalog_sort_orders") val scopedCatalogSortOrders: Map<String, String> = emptyMap(),
    @SerialName("nav_tab_order") val navTabOrder: List<String> = emptyList(),
    @SerialName("home_catalog_order") val homeCatalogOrder: List<String> = emptyList(),
    @SerialName("movies_catalog_order") val moviesCatalogOrder: List<String> = emptyList(),
    @SerialName("series_catalog_order") val seriesCatalogOrder: List<String> = emptyList(),
    @SerialName("movies_disabled_catalog_keys") val moviesDisabledCatalogKeys: Set<String> = emptySet(),
    @SerialName("series_disabled_catalog_keys") val seriesDisabledCatalogKeys: Set<String> = emptySet(),
    @SerialName("scoped_custom_titles") val scopedCustomTitles: Map<String, String> = emptyMap(),
    @SerialName("home_trakt_section_keys") val homeTraktSectionKeys: Set<String> = emptySet(),
    @SerialName("movies_trakt_section_keys") val moviesTraktSectionKeys: Set<String> = emptySet(),
    @SerialName("series_trakt_section_keys") val seriesTraktSectionKeys: Set<String> = emptySet(),
    @SerialName("library_display_custom") val libraryDisplayCustom: SyncLibraryDisplayCustomPayload? = null,
    @SerialName("tmdb_api_key") val tmdbApiKey: String? = null,
    @SerialName("plugin_repositories") val pluginRepositories: List<SyncPluginRepositoryPayload> = emptyList(),
    val items: List<SyncCatalogItem> = emptyList(),
)

private data class HomeCatalogSyncScope(
    val userId: String,
    val profileId: Int
)

private data class CachedSharedSettings(
    val scope: HomeCatalogSyncScope,
    val settingsJson: JsonObject
)

internal fun mergeHomeCatalogSettingsJson(
    remoteJson: JsonObject?,
    localJson: JsonObject
): JsonObject = buildJsonObject {
    remoteJson?.forEach { (key, value) -> put(key, value) }
    localJson.forEach { (key, value) -> put(key, value) }
}

@Singleton
class HomeCatalogSettingsSyncService @Inject constructor(
    private val postgrest: Postgrest,
    private val authManager: AuthManager,
    private val layoutPreferenceDataStore: LayoutPreferenceDataStore,
    private val profileManager: ProfileManager,
    private val addonRepository: AddonRepository,
    private val collectionsDataStore: CollectionsDataStore,
    private val syncClientIdentity: SyncClientIdentity,
    private val libraryPreferences: com.nuvio.tv.data.local.LibraryPreferences,
    private val tmdbSettingsDataStore: com.nuvio.tv.data.local.TmdbSettingsDataStore,
    private val pluginManager: com.nuvio.tv.core.plugin.PluginManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    var isSyncingFromRemote: Boolean = false

    private var pushJob: Job? = null
    @Volatile
    private var cachedSharedSettings: CachedSharedSettings? = null

    private suspend fun <T> withJwtRefreshRetry(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: Exception) {
            if (!authManager.refreshSessionIfJwtExpired(e)) throw e
            block()
        }
    }

    suspend fun pushToRemote(reason: String = "unspecified"): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val profileId = profileManager.activeProfileId.value
            val syncScope = currentScope(profileId)
                ?: return@withContext Result.success(Unit)
            val payload = loadLocalPayload()
            Log.d(TAG, "Push start profile=$profileId reason=$reason ${payload.summary()}")
            pushPayload(syncScope, payload)

            Log.d(TAG, "Push success profile=$profileId reason=$reason")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Push failed reason=$reason", e)
            Result.failure(e)
        }
    }

    suspend fun pullFromRemote(): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val profileId = profileManager.activeProfileId.value
            val syncScope = currentScope(profileId)
                ?: return@withContext Result.success(false)
            val localState = layoutPreferenceDataStore.getHomeCatalogSettingsState()
            Log.d(TAG, "Pull start profile=$profileId ${localState.summary()}")

            if (localState.disabledKeys.any(::hasLegacyHomeCatalogDisabledKeyFormat)) {
                val localPayload = loadLocalPayload()
                if (localPayload.items.isNotEmpty()) {
                    isSyncingFromRemote = true
                    try {
                        layoutPreferenceDataStore.applyCatalogSettingsFromRemote(localPayload)
                    } finally {
                        isSyncingFromRemote = false
                    }
                    Log.i(TAG, "Migrated legacy local keys profile=$profileId ${localPayload.summary()} (no startup push)")
                    return@withContext Result.success(true)
                }
            }

            val localPayload = loadLocalPayload()
            val remoteBlob = fetchRemoteBlob(profileId)
            if (currentScope(profileId) != syncScope) {
                return@withContext Result.success(false)
            }
            cachedSharedSettings = CachedSharedSettings(
                scope = syncScope,
                settingsJson = remoteBlob?.settingsJson ?: buildJsonObject { }
            )
            if (remoteBlob == null) {
                Log.d(TAG, "No remote row profile=$profileId; preserving local (startup is pull-only)")
                return@withContext Result.success(false)
            }

            val remotePayload = decodePayloadPreservingLocalDefaults(remoteBlob.settingsJson, localPayload)
            if (remotePayload == null) {
                Log.w(TAG, "Pull parse failure profile=$profileId")
                return@withContext Result.success(false)
            }
            Log.d(TAG, "Pull remote payload profile=$profileId ${remotePayload.summary()}")

            if (remotePayload.items.isEmpty()) {
                Log.d(TAG, "Remote payload empty profile=$profileId; preserving local (startup is pull-only)")
                return@withContext Result.success(false)
            }

            isSyncingFromRemote = true
            try {
                layoutPreferenceDataStore.applyCatalogSettingsFromRemote(remotePayload)
                remotePayload.libraryDisplayCustom?.let { libraryPreferences.applyCustomDisplayPayload(it) }
                remotePayload.tmdbApiKey?.takeIf { it.isNotBlank() }?.let { tmdbSettingsDataStore.setApiKey(it) }
                if (remotePayload.pluginRepositories.isNotEmpty()) {
                    applyPluginRepositoriesFromRemote(remotePayload.pluginRepositories)
                }
            } finally {
                isSyncingFromRemote = false
            }

            Log.d(TAG, "Pull apply success profile=$profileId ${remotePayload.summary()}")
            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pull home catalog settings", e)
            Result.failure(e)
        }
    }

    fun triggerPush() {
        if (isSyncingFromRemote) return
        if (!authManager.isAuthenticated) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(500)
            pushToRemote(reason = "triggerPush")
        }
    }

    private suspend fun loadLocalPayload(): SyncHomeCatalogPayload {
        val addons = addonRepository.getInstalledAddons().first().enabledAddons()
        val collections = collectionsDataStore.getCurrentCollections()
        val base = layoutPreferenceDataStore.exportCatalogSettingsToSyncPayload(addons, collections)
        val savedTmdbKey = tmdbSettingsDataStore.settings.value.apiKey.takeIf { it.isNotBlank() }
        val pluginRepos = exportPluginRepositoriesPayload()
        return base.copy(
            libraryDisplayCustom = libraryPreferences.exportCustomDisplayPayload(),
            tmdbApiKey = savedTmdbKey,
            pluginRepositories = pluginRepos
        )
    }

    private suspend fun exportPluginRepositoriesPayload(): List<SyncPluginRepositoryPayload> {
        return runCatching {
            val repos = pluginManager.repositories.first()
            val scrapers = pluginManager.scrapers.first()
            repos.filter { it.url.isNotBlank() }.map { repo ->
                val repoScrapers = scrapers.filter { it.repositoryId == repo.id }
                SyncPluginRepositoryPayload(
                    url = repo.url.trim(),
                    enabledScrapers = repoScrapers.filter { it.enabled }.map { it.name }.toSet(),
                    disabledScrapers = repoScrapers.filter { !it.enabled }.map { it.name }.toSet()
                )
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun applyPluginRepositoriesFromRemote(remoteRepos: List<SyncPluginRepositoryPayload>) {
        runCatching {
            val localRepos = pluginManager.repositories.first()
            val localByUrl = localRepos.associateBy { it.url.trim().lowercase() }
            for (remote in remoteRepos) {
                val cleanUrl = remote.url.trim()
                if (cleanUrl.isBlank()) continue
                val existing = localByUrl[cleanUrl.lowercase()]
                val repoId = existing?.id ?: pluginManager.addRepository(cleanUrl).getOrNull()?.id ?: continue
                val scrapers = pluginManager.scrapers.first().filter { it.repositoryId == repoId }
                for (scraper in scrapers) {
                    val shouldEnable = when {
                        scraper.name in remote.enabledScrapers -> true
                        scraper.name in remote.disabledScrapers -> false
                        else -> null
                    }
                    if (shouldEnable != null && scraper.enabled != shouldEnable) {
                        pluginManager.toggleScraper(scraper.id, shouldEnable)
                    }
                }
            }
        }.onFailure { e ->
            Log.w(TAG, "applyPluginRepositoriesFromRemote failed: ${e.message}")
        }
    }

    private suspend fun pushPayload(syncScope: HomeCatalogSyncScope, payload: SyncHomeCatalogPayload) {
        val jsonElement = mergedSharedPayloadJson(syncScope, payload)

        val params = buildJsonObject {
            put("p_profile_id", syncScope.profileId)
            put("p_settings_json", jsonElement)
            put("p_platform", HOME_CATALOG_SHARED_SYNC_PLATFORM)
            putSyncOriginClientId(syncClientIdentity)
        }

        withJwtRefreshRetry {
            postgrest.rpc("sync_push_home_catalog_settings", params)
        }
        cachedSharedSettings = CachedSharedSettings(scope = syncScope, settingsJson = jsonElement)
    }

    private suspend fun fetchRemoteBlob(profileId: Int): SupabaseHomeCatalogSettingsBlob? {
        val params = buildJsonObject {
            put("p_profile_id", profileId)
            put("p_platform", HOME_CATALOG_SHARED_SYNC_PLATFORM)
        }
        val response = withJwtRefreshRetry {
            postgrest.rpc("sync_pull_home_catalog_settings", params)
        }
        return response.decodeList<SupabaseHomeCatalogSettingsBlob>().firstOrNull()
    }

    private fun decodePayloadPreservingLocalDefaults(
        settingsJson: JsonObject,
        localPayload: SyncHomeCatalogPayload
    ): SyncHomeCatalogPayload? = runCatching {
        val decoded = json.decodeFromJsonElement(SyncHomeCatalogPayload.serializer(), settingsJson)
        decoded.copy(
            hideUnreleasedContent = if (settingsJson.containsKey(HIDE_UNRELEASED_CONTENT_KEY)) {
                decoded.hideUnreleasedContent
            } else {
                localPayload.hideUnreleasedContent
            },
            hideUnreleasedCountry = if (settingsJson.containsKey(HIDE_UNRELEASED_COUNTRY_KEY)) {
                decoded.hideUnreleasedCountry
            } else {
                localPayload.hideUnreleasedCountry
            },
            hideUnreleasedReleaseType = if (settingsJson.containsKey(HIDE_UNRELEASED_RELEASE_TYPE_KEY)) {
                decoded.hideUnreleasedReleaseType
            } else {
                localPayload.hideUnreleasedReleaseType
            }
        )
    }.getOrNull()

    private fun mergedSharedPayloadJson(
        syncScope: HomeCatalogSyncScope,
        payload: SyncHomeCatalogPayload
    ): JsonObject {
        val localJson = json.encodeToJsonElement(SyncHomeCatalogPayload.serializer(), payload).jsonObject
        val remoteJson = cachedSharedSettings
            ?.takeIf { cached -> cached.scope == syncScope }
            ?.settingsJson
        return mergeHomeCatalogSettingsJson(remoteJson, localJson)
    }

    private fun currentScope(profileId: Int): HomeCatalogSyncScope? {
        val state = authManager.authState.value as? AuthState.FullAccount ?: return null
        if (profileManager.activeProfileId.value != profileId) return null
        return HomeCatalogSyncScope(userId = state.userId, profileId = profileId)
    }

}

private fun LocalHomeCatalogSettingsState.summary(): String {
    val orderSample = orderKeys.take(PAYLOAD_SAMPLE_LIMIT)
    val disabledSample = disabledKeys.take(PAYLOAD_SAMPLE_LIMIT)
    val titleSample = customTitles.keys.take(PAYLOAD_SAMPLE_LIMIT)
    return "localState(order=${orderKeys.size}, disabled=${disabledKeys.size}, titles=${customTitles.size}, orderSample=$orderSample, disabledSample=$disabledSample, titleSample=$titleSample)"
}

private fun SyncHomeCatalogPayload.summary(): String {
    val disabledCount = items.count { !it.enabled }
    val collectionCount = items.count { it.isCollection }
    val sample = items.take(PAYLOAD_SAMPLE_LIMIT).joinToString(separator = " | ") { item ->
        if (item.isCollection) {
            "collection:${item.collectionId},enabled=${item.enabled},order=${item.order}"
        } else {
            "catalog:${item.addonId}/${item.type}/${item.catalogId},enabled=${item.enabled},order=${item.order}"
        }
    }
    return "payload(items=${items.size}, disabled=$disabledCount, collections=$collectionCount, hideUnreleased=$hideUnreleasedContent, sample=[$sample])"
}
