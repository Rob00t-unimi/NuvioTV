package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.gson.Gson
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.library.LibrarySyncLocalStore
import com.nuvio.tv.domain.model.LibraryDeltaApplyResult
import com.nuvio.tv.domain.model.LibraryDeltaEvent
import com.nuvio.tv.domain.model.LibrarySnapshotApplyResult
import com.nuvio.tv.domain.model.LibrarySyncKey
import com.nuvio.tv.domain.model.LibrarySyncReducer
import com.nuvio.tv.domain.model.LibrarySyncState
import com.nuvio.tv.domain.model.SavedLibraryItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryPreferences @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) : LibrarySyncLocalStore {
    private val gson = Gson()
    private val libraryItemsKey = stringSetPreferencesKey("library_items")
    private val sortOptionKey = stringPreferencesKey("library_sort_option")
    private val lastSelectedListKey = stringPreferencesKey("library_last_selected_list")
    private val lastSelectedTypeKey = stringPreferencesKey("library_last_selected_type")
    private val deltaCursorKey = longPreferencesKey("library_delta_cursor")
    private val deltaInitializedKey = booleanPreferencesKey("library_delta_initialized")
    private val pendingUpsertKeysKey = stringSetPreferencesKey("library_pending_upserts")
    private val pendingDeleteKeysKey = stringSetPreferencesKey("library_pending_deletes")
    private val mutationRevisionKey = longPreferencesKey("library_mutation_revision")
    private val hiddenTraktListKeysKey = stringSetPreferencesKey("trakt_hidden_list_keys")
    private val importedTraktListsKey = stringSetPreferencesKey("trakt_imported_public_lists")
    private val traktListOrderKey = stringPreferencesKey("trakt_list_order")
    private val traktListCustomNamesKey = stringPreferencesKey("trakt_list_custom_names")
    private val listSortOrdersKey = stringPreferencesKey("library_list_sort_orders")
    private val groupMoviesByCollectionKey = booleanPreferencesKey("library_group_movies_by_collection")
    private val scopedMoviesTraktKeysKey = stringSetPreferencesKey("trakt_scoped_movies_keys")
    private val scopedSeriesTraktKeysKey = stringSetPreferencesKey("trakt_scoped_series_keys")

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    val sortOption: Flow<String?> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { preferences ->
            preferences[sortOptionKey]
        }
    }

    val libraryItems: Flow<List<SavedLibraryItem>> =
        profileManager.activeProfileId.flatMapLatest { profileId ->
            factory.get(profileId, FEATURE).data.map { preferences ->
                preferences.toLibrarySyncState().items
            }
        }

    suspend fun setSortOption(key: String) {
        store().edit { preferences ->
            preferences[sortOptionKey] = key
        }
    }

    val lastSelectedList: Flow<String?> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { preferences ->
            preferences[lastSelectedListKey]
        }
    }

    suspend fun setLastSelectedList(key: String) {
        store().edit { preferences ->
            preferences[lastSelectedListKey] = key
        }
    }

    val lastSelectedType: Flow<String?> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { preferences ->
            preferences[lastSelectedTypeKey]
        }
    }

    suspend fun setLastSelectedType(key: String) {
        store().edit { preferences ->
            preferences[lastSelectedTypeKey] = key
        }
    }

    val hiddenTraktListKeys: Flow<Set<String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { preferences ->
            preferences[hiddenTraktListKeysKey].orEmpty()
        }
    }

    suspend fun setTraktListVisible(key: String, visible: Boolean) {
        store().edit { preferences ->
            val current = preferences[hiddenTraktListKeysKey].orEmpty()
            preferences[hiddenTraktListKeysKey] = if (visible) current - key else current + key
        }
    }

    val importedTraktListSpecs: Flow<Set<String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { preferences ->
            preferences[importedTraktListsKey].orEmpty()
        }
    }

    suspend fun addImportedTraktList(spec: String) {
        store().edit { preferences ->
            preferences[importedTraktListsKey] = preferences[importedTraktListsKey].orEmpty() + spec
        }
    }

    suspend fun removeImportedTraktList(spec: String) {
        store().edit { preferences ->
            preferences[importedTraktListsKey] = preferences[importedTraktListsKey].orEmpty() - spec
        }
    }

    val traktListOrder: Flow<List<String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { parseStringList(it[traktListOrderKey]) }
    }

    val traktListCustomNames: Flow<Map<String, String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { parseStringMap(it[traktListCustomNamesKey]) }
    }

    val listSortOrders: Flow<Map<String, String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { parseStringMap(it[listSortOrdersKey]) }
    }

    val groupMoviesByCollection: Flow<Boolean> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { it[groupMoviesByCollectionKey] ?: false }
    }

    suspend fun setTraktListOrder(order: List<String>) {
        store().edit { prefs ->
            val cleaned = order.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleaned.isEmpty()) prefs.remove(traktListOrderKey)
            else prefs[traktListOrderKey] = gson.toJson(cleaned)
        }
    }

    suspend fun moveTraktList(key: String, availableKeys: List<String>, delta: Int) {
        if (delta == 0) return
        store().edit { prefs ->
            val current = parseStringList(prefs[traktListOrderKey])
            val effective = (current.filter { it in availableKeys } + availableKeys.filterNot { it in current })
                .toMutableList()
            val idx = effective.indexOf(key)
            if (idx < 0) return@edit
            val target = (idx + delta).coerceIn(0, effective.lastIndex)
            if (target == idx) return@edit
            effective.add(target, effective.removeAt(idx))
            prefs[traktListOrderKey] = gson.toJson(effective)
        }
    }

    suspend fun setTraktListCustomName(key: String, alias: String) {
        store().edit { prefs ->
            val current = parseStringMap(prefs[traktListCustomNamesKey]).toMutableMap()
            val trimmed = alias.trim()
            if (trimmed.isEmpty()) current.remove(key) else current[key] = trimmed
            if (current.isEmpty()) prefs.remove(traktListCustomNamesKey)
            else prefs[traktListCustomNamesKey] = gson.toJson(current)
        }
    }

    suspend fun setListSortOrder(listKey: String, sortOrder: String) {
        store().edit { prefs ->
            val current = parseStringMap(prefs[listSortOrdersKey]).toMutableMap()
            val normalized = sortOrder.trim().uppercase()
            if (normalized.isEmpty() || normalized == "DEFAULT") current.remove(listKey)
            else current[listKey] = normalized
            if (current.isEmpty()) prefs.remove(listSortOrdersKey)
            else prefs[listSortOrdersKey] = gson.toJson(current)
        }
    }

    suspend fun setGroupMoviesByCollection(enabled: Boolean) {
        store().edit { prefs ->
            prefs[groupMoviesByCollectionKey] = enabled
        }
    }

    suspend fun exportCustomDisplayPayload(): com.nuvio.tv.core.sync.SyncLibraryDisplayCustomPayload {
        val prefs = store().data.first()
        return com.nuvio.tv.core.sync.SyncLibraryDisplayCustomPayload(
            sortOption = prefs[sortOptionKey],
            hiddenTraktListKeys = prefs[hiddenTraktListKeysKey].orEmpty(),
            importedTraktListSpecs = prefs[importedTraktListsKey].orEmpty(),
            traktListOrder = parseStringList(prefs[traktListOrderKey]),
            traktListCustomNames = parseStringMap(prefs[traktListCustomNamesKey]),
            groupMoviesByCollection = prefs[groupMoviesByCollectionKey] ?: false,
            listSortOrders = parseStringMap(prefs[listSortOrdersKey]),
        )
    }

    suspend fun applyCustomDisplayPayload(payload: com.nuvio.tv.core.sync.SyncLibraryDisplayCustomPayload) {
        store().edit { prefs ->
            payload.sortOption?.takeIf { it.isNotBlank() }?.let { prefs[sortOptionKey] = it }
            if (payload.hiddenTraktListKeys.isEmpty()) prefs.remove(hiddenTraktListKeysKey)
            else prefs[hiddenTraktListKeysKey] = payload.hiddenTraktListKeys
            if (payload.importedTraktListSpecs.isEmpty()) prefs.remove(importedTraktListsKey)
            else prefs[importedTraktListsKey] = payload.importedTraktListSpecs
            if (payload.traktListOrder.isEmpty()) prefs.remove(traktListOrderKey)
            else prefs[traktListOrderKey] = gson.toJson(payload.traktListOrder)
            if (payload.traktListCustomNames.isEmpty()) prefs.remove(traktListCustomNamesKey)
            else prefs[traktListCustomNamesKey] = gson.toJson(payload.traktListCustomNames)
            prefs[groupMoviesByCollectionKey] = payload.groupMoviesByCollection
            if (payload.listSortOrders.isEmpty()) prefs.remove(listSortOrdersKey)
            else prefs[listSortOrdersKey] = gson.toJson(payload.listSortOrders)
        }
    }

    private fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val type = object : com.google.gson.reflect.TypeToken<List<String>>() {}.type
            gson.fromJson<List<String>>(raw, type).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun parseStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val type = object : com.google.gson.reflect.TypeToken<Map<String, String>>() {}.type
            gson.fromJson<Map<String, String>>(raw, type).orEmpty()
        }.getOrDefault(emptyMap())
    }

    val scopedMoviesTraktKeys: Flow<Set<String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { preferences ->
            preferences[scopedMoviesTraktKeysKey].orEmpty()
        }
    }

    val scopedSeriesTraktKeys: Flow<Set<String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { preferences ->
            preferences[scopedSeriesTraktKeysKey].orEmpty()
        }
    }

    suspend fun toggleScopedTraktKey(isMovies: Boolean, key: String) {
        val prefKey = if (isMovies) scopedMoviesTraktKeysKey else scopedSeriesTraktKeysKey
        store().edit { preferences ->
            val current = preferences[prefKey].orEmpty()
            preferences[prefKey] = if (key in current) current - key else current + key
        }
    }

    fun isInLibrary(itemId: String, itemType: String): Flow<Boolean> {
        return libraryItems.map { items ->
            items.any { item ->
                item.id == itemId && item.type.equals(itemType, ignoreCase = true)
            }
        }
    }

    suspend fun containsItem(
        itemId: String,
        itemType: String,
        profileId: Int = profileManager.activeProfileId.value
    ): Boolean {
        return getSyncState(profileId).items.any { item ->
            item.id == itemId && item.type.equals(itemType, ignoreCase = true)
        }
    }

    suspend fun addItem(
        item: SavedLibraryItem,
        profileId: Int = profileManager.activeProfileId.value
    ) {
        store(profileId).edit { preferences ->
            val updated = LibrarySyncReducer.upsertLocal(
                state = preferences.toLibrarySyncState(),
                item = item,
                nowEpochMs = System.currentTimeMillis()
            )
            preferences.writeLibrarySyncState(updated)
        }
    }

    suspend fun removeItem(
        itemId: String,
        itemType: String,
        profileId: Int = profileManager.activeProfileId.value
    ) {
        store(profileId).edit { preferences ->
            val updated = LibrarySyncReducer.deleteLocal(
                state = preferences.toLibrarySyncState(),
                contentId = itemId,
                contentType = itemType
            )
            preferences.writeLibrarySyncState(updated)
        }
    }

    suspend fun getAllItems(
        profileId: Int = profileManager.activeProfileId.value
    ): List<SavedLibraryItem> {
        return getSyncState(profileId).items
    }

    suspend fun updateLogo(
        id: String,
        type: String,
        logo: String,
        profileId: Int = profileManager.activeProfileId.value
    ) {
        store(profileId).edit { preferences ->
            val state = preferences.toLibrarySyncState()
            val updatedItems = state.items.map { item ->
                if (item.id == id && item.type.equals(type, ignoreCase = true)) {
                    item.copy(logo = logo)
                } else {
                    item
                }
            }
            preferences.writeLibrarySyncState(state.copy(items = updatedItems))
        }
    }

    override suspend fun getSyncState(profileId: Int): LibrarySyncState {
        return store(profileId).data.first().toLibrarySyncState()
    }

    override suspend fun applyRemoteSnapshot(
        profileId: Int,
        remoteItems: Collection<SavedLibraryItem>,
        cursorEventId: Long
    ): LibrarySnapshotApplyResult {
        lateinit var result: LibrarySnapshotApplyResult
        store(profileId).edit { preferences ->
            result = LibrarySyncReducer.applySnapshot(
                state = preferences.toLibrarySyncState(),
                remoteItems = remoteItems,
                cursorEventId = cursorEventId
            )
            preferences.writeLibrarySyncState(result.state)
        }
        return result
    }

    override suspend fun applyRemoteDelta(
        profileId: Int,
        events: Collection<LibraryDeltaEvent>
    ): LibraryDeltaApplyResult {
        lateinit var result: LibraryDeltaApplyResult
        store(profileId).edit { preferences ->
            result = LibrarySyncReducer.applyDelta(
                state = preferences.toLibrarySyncState(),
                events = events
            )
            preferences.writeLibrarySyncState(result.state)
        }
        return result
    }

    override suspend fun queueAllItemsForPush(profileId: Int): LibrarySyncState {
        lateinit var result: LibrarySyncState
        store(profileId).edit { preferences ->
            result = LibrarySyncReducer.queueAllItemsForPush(
                preferences.toLibrarySyncState()
            )
            preferences.writeLibrarySyncState(result)
        }
        return result
    }

    override suspend fun acknowledgePush(
        profileId: Int,
        expectedMutationRevision: Long
    ): Boolean {
        var acknowledged = false
        store(profileId).edit { preferences ->
            val updated = LibrarySyncReducer.acknowledgePush(
                state = preferences.toLibrarySyncState(),
                expectedMutationRevision = expectedMutationRevision
            )
            if (updated != null) {
                preferences.writeLibrarySyncState(updated)
                acknowledged = true
            }
        }
        return acknowledged
    }

    private fun Preferences.toLibrarySyncState(): LibrarySyncState {
        return LibrarySyncReducer.sanitize(
            LibrarySyncState(
                items = decodeSet(libraryItemsKey, SavedLibraryItem::class.java),
                deltaCursorEventId = this[deltaCursorKey] ?: 0L,
                deltaInitialized = this[deltaInitializedKey] ?: false,
                pendingUpsertKeys = decodeSet(pendingUpsertKeysKey, LibrarySyncKey::class.java),
                pendingDeleteKeys = decodeSet(pendingDeleteKeysKey, LibrarySyncKey::class.java),
                mutationRevision = this[mutationRevisionKey] ?: 0L
            )
        )
    }

    private fun MutablePreferences.writeLibrarySyncState(state: LibrarySyncState) {
        val sanitized = LibrarySyncReducer.sanitize(state)
        this[libraryItemsKey] = sanitized.items.map(gson::toJson).toSet()
        this[deltaCursorKey] = sanitized.deltaCursorEventId
        this[deltaInitializedKey] = sanitized.deltaInitialized
        this[pendingUpsertKeysKey] = sanitized.pendingUpsertKeys.map(gson::toJson).toSet()
        this[pendingDeleteKeysKey] = sanitized.pendingDeleteKeys.map(gson::toJson).toSet()
        this[mutationRevisionKey] = sanitized.mutationRevision
    }

    private fun <T> Preferences.decodeSet(
        key: Preferences.Key<Set<String>>,
        type: Class<T>
    ): List<T> {
        return this[key].orEmpty().mapNotNull { value ->
            runCatching { gson.fromJson(value, type) }.getOrNull()
        }
    }

    private companion object {
        const val FEATURE = "library_preferences"
    }
}
