package com.nuvio.tv.core.tmdb

import com.nuvio.tv.BuildConfig
import kotlin.concurrent.Volatile

/**
 * Runtime holder for the user-configured TMDB v3 API key (persisted in TmdbSettingsDataStore
 * and synced via the user's Supabase account). Falls back to BuildConfig.TMDB_API_KEY when empty
 * so no secrets need to be bundled inside distributable APKs.
 */
object TmdbRuntimeApiKey {
    @Volatile
    private var userApiKey: String = ""

    fun update(rawKey: String?) {
        userApiKey = rawKey?.trim().orEmpty()
    }

    fun resolve(): String = userApiKey.ifBlank { BuildConfig.TMDB_API_KEY }

    fun isConfigured(): Boolean = resolve().isNotBlank()
}
