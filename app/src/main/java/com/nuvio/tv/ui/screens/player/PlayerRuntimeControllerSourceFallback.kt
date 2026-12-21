package com.nuvio.tv.ui.screens.player

import android.util.Log
import android.widget.Toast
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.core.player.StreamHealthTracker
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SOURCE_FALLBACK_POLL_COUNT = 30
private const val SOURCE_FALLBACK_POLL_INTERVAL_MS = 500L
private const val HTTP_SOURCE_STARTUP_TIMEOUT_CAP_SECONDS = 6

/**
 * Treats a source that shows no first frame within the configured start-up time as failed, so it
 * falls back to the next matching source. Uses a shorter cap for HTTP/HLS sources (max 6s) and
 * the full configured timeout for P2P torrent sources.
 */
internal fun PlayerRuntimeController.scheduleSourceStartupTimeout() {
    sourceStartupTimeoutJob?.cancel()
    val url = currentStreamUrl
    val isTorrentPlayback = url.startsWith("torrent://", ignoreCase = true) ||
        url.contains("127.0.0.1") ||
        url.contains("localhost") ||
        !_uiState.value.currentStreamInfoHash.isNullOrBlank() ||
        !autoSelectedInfoHash.isNullOrBlank()
    sourceStartupTimeoutJob = scope.launch {
        val configuredTimeout = streamAutoPlayFallbackStartupTimeoutSeconds
        val timeoutSeconds = if (isTorrentPlayback) {
            configuredTimeout
        } else {
            minOf(configuredTimeout, HTTP_SOURCE_STARTUP_TIMEOUT_CAP_SECONDS)
        }
        delay(timeoutSeconds * 1_000L)
        if (hasRenderedFirstFrame || currentStreamUrl != url) return@launch
        if (_uiState.value.error != null || isInBackground) return@launch
        // The last source allowed keeps loading, as it would without the fallback.
        if (sourceFallbackAttempts >= streamAutoPlayFallbackMaxSources) return@launch
        val message = context.getString(R.string.player_error_source_startup_timeout, timeoutSeconds)
        if (tryFallbackToNextSourceAfterError(message)) {
            Log.w(PlayerRuntimeController.TAG, "Source showed no first frame in ${timeoutSeconds}s, falling back")
        }
    }
}

/**
 * Starts the fallback over for a stream that replaced the playing one in place, such as the next
 * episode. Only a stream auto source selection picked falls back, [autoSelection] then holds the
 * sources tried before it, and the count belongs to the episode the sources were tried for.
 */
internal fun PlayerRuntimeController.restartSourceFallback(
    playbackUrl: String,
    autoSelection: SourceFallbackHandoff.TriedSources?
) {
    sourceFallbackJob?.cancel()
    autoSelectedSourceUrl = playbackUrl.takeIf { url ->
        autoSelection != null && url.isNotBlank()
    }
    autoSelectedInfoHash = _uiState.value.currentStreamInfoHash?.takeIf {
        autoSelection != null && it.isNotBlank()
    }
    firstFrameRenderedAtElapsedMs = 0L
    earlyRebufferStallCount = 0
    sourceFallbackAttempts = autoSelection?.attempts ?: 0
    sourceFallbackTriedKeys.clear()
    autoSelection?.let { tried -> sourceFallbackTriedKeys += tried.keys }
}

/** Shows [errorMessage] as the playback error unless the next matching source is tried instead. */
internal fun PlayerRuntimeController.showErrorUnlessSourceFallback(errorMessage: String) {
    if (tryFallbackToNextSourceAfterError(errorMessage)) return
    _uiState.update {
        it.copy(
            error = errorMessage,
            isBuffering = false,
            showLoadingOverlay = false,
            showPauseOverlay = false
        )
    }
}

/**
 * When the auto-selected source fails before playback starts (or stalls excessively right after
 * starting when [allowAfterInitialLoad] is true), quietly plays the next source that auto source
 * selection would pick, up to the configured number of further sources.
 *
 * Returns `true` when a fallback was started and the error must not be shown yet.
 */
internal fun PlayerRuntimeController.tryFallbackToNextSourceAfterError(
    errorMessage: String,
    allowAfterInitialLoad: Boolean = false
): Boolean {
    if (sourceFallbackJob?.isActive == true) return true
    if (!streamAutoPlayFallbackActive) return false
    if (!allowAfterInitialLoad && hasRenderedFirstFrame && !tunneledFirstFrameAssumed) return false
    val failedUrl = currentStreamUrl
    val state = _uiState.value
    val failedInfoHash = state.currentStreamInfoHash ?: navigationArgs.infoHash ?: autoSelectedInfoHash
    val matchesAutoSelected = failedUrl.isNotBlank() && (
        failedUrl == autoSelectedSourceUrl ||
            (autoSelectedInfoHash != null && (
                failedInfoHash.equals(autoSelectedInfoHash, ignoreCase = true) ||
                    failedUrl.startsWith("torrent://", ignoreCase = true) ||
                    failedUrl.contains("127.0.0.1") ||
                    failedUrl.contains("localhost")
                ))
        )
    if (!matchesAutoSelected) return false
    if (sourceFallbackAttempts >= streamAutoPlayFallbackMaxSources) {
        // The last source tried was saved for reuse when it started playing, but it failed.
        streamCacheKey?.let { key -> scope.launch { streamLinkCacheDataStore.remove(key) } }
        return false
    }
    val videoId = currentVideoId ?: contentId ?: return false

    val failedAddonName = currentAddonName
    StreamHealthTracker.recordPlaybackFailure(failedAddonName)
    sourceFallbackTriedKeys += "url:$failedUrl"
    if (!failedInfoHash.isNullOrBlank()) {
        sourceFallbackTriedKeys += "hash:${failedInfoHash.lowercase()}"
    }
    val season = currentSeason
    val episode = currentEpisode

    sourceFallbackJob = scope.launch {
        showRecoveryOverlay()
        // Joins the shared source search, so results the stream screen already found are reused.
        loadSourceStreams(forceRefresh = false)
        val settings = playerSettingsDataStore.playerSettings.first()
        val installedAddonNames = streamAddonsFor(videoId).map { it.displayName }.toSet()

        var polls = 0
        while (sourceFallbackAttempts < streamAutoPlayFallbackMaxSources) {
            val sources = _uiState.value
            val next = nextSourceFallbackCandidate(
                streams = sources.sourceAllStreams,
                settings = settings,
                installedAddonNames = installedAddonNames,
                triedKeys = sourceFallbackTriedKeys,
                failedAddonName = failedAddonName,
                failedInfoHash = failedInfoHash
            )
            if (next == null) {
                val searchDone = !sources.isLoadingSourceStreams &&
                    (sources.sourceAllStreams.isNotEmpty() || sources.sourceStreamsError != null)
                if (searchDone || polls >= SOURCE_FALLBACK_POLL_COUNT) break
                delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
                polls++
                continue
            }
            sourceFallbackTriedKeys += next.sourceFallbackKey()
            next.getEffectiveInfoHash()?.lowercase()?.let { sourceFallbackTriedKeys += "hash:$it" }
            sourceFallbackAttempts++

            val targetStream = if (next.isTorrent()) {
                val resolved = (directDebridResolver.resolveToPlayableStream(next, season, episode)
                    as? DirectDebridPlayableResult.Success)?.stream
                resolved ?: next
            } else {
                val resolved = (directDebridResolver.resolveToPlayableStream(next, season, episode)
                    as? DirectDebridPlayableResult.Success)?.stream
                val url = resolved?.getStreamUrl()
                if (resolved == null || url.isNullOrBlank() || url == failedUrl) {
                    Log.d(PlayerRuntimeController.TAG, "Fallback source from ${next.addonName} has no playable link, trying the next one")
                    continue
                }
                resolved
            }

            val label = targetStream.name ?: targetStream.addonName
            Log.i(
                PlayerRuntimeController.TAG,
                "Source failed/stalled, falling back to $label from ${targetStream.addonName}"
            )
            Toast.makeText(context, "Cambio fonte: $label", Toast.LENGTH_SHORT).show()
            firstFrameRenderedAtElapsedMs = 0L
            earlyRebufferStallCount = 0
            switchToSourceStream(targetStream)
            autoSelectedSourceUrl = currentStreamUrl.ifBlank { targetStream.getStreamUrl() ?: "torrent://${targetStream.getEffectiveInfoHash().orEmpty()}" }
            autoSelectedInfoHash = targetStream.getEffectiveInfoHash()
            sourceFallbackTriedKeys += "url:$currentStreamUrl"
            return@launch
        }

        // The last source that failed may have been saved for reuse.
        streamCacheKey?.let { streamLinkCacheDataStore.remove(it) }
        _uiState.update {
            it.copy(
                error = errorMessage,
                isBuffering = false,
                showLoadingOverlay = false,
                showPauseOverlay = false
            )
        }
    }
    return true
}

/**
 * The best stream auto source selection would pick from [streams], leaving out the sources
 * already tried and other copies of the torrent that failed. When a torrent failed, prefers
 * untried direct HTTP/HLS candidates first for fast recovery.
 */
internal fun nextSourceFallbackCandidate(
    streams: List<Stream>,
    settings: PlayerSettings,
    installedAddonNames: Set<String>,
    triedKeys: Set<String>,
    failedAddonName: String?,
    failedInfoHash: String?
): Stream? {
    val untried = streams.filterNot { stream ->
        val hash = stream.getEffectiveInfoHash()?.lowercase()
        stream.sourceFallbackKey() in triedKeys ||
            (hash != null && "hash:$hash" in triedKeys) ||
            (failedInfoHash != null && stream.addonName == failedAddonName &&
                hash.equals(failedInfoHash, ignoreCase = true))
    }
    if (failedInfoHash != null) {
        val nonTorrentUntried = untried.filter { !it.isTorrent() }
        if (nonTorrentUntried.isNotEmpty()) {
            val httpCandidate = StreamAutoPlaySelector.selectAutoPlayStream(
                streams = nonTorrentUntried,
                mode = settings.streamAutoPlayMode,
                regexPattern = settings.streamAutoPlayRegex,
                source = settings.streamAutoPlaySource,
                installedAddonNames = installedAddonNames,
                selectedAddons = settings.streamAutoPlaySelectedAddons,
                selectedPlugins = settings.streamAutoPlaySelectedPlugins
            )
            if (httpCandidate != null) return httpCandidate
        }
    }
    return StreamAutoPlaySelector.selectAutoPlayStream(
        streams = untried,
        mode = settings.streamAutoPlayMode,
        regexPattern = settings.streamAutoPlayRegex,
        source = settings.streamAutoPlaySource,
        installedAddonNames = installedAddonNames,
        selectedAddons = settings.streamAutoPlaySelectedAddons,
        selectedPlugins = settings.streamAutoPlaySelectedPlugins
    )
}

/** Identifies a source across fresh, prepared and resolved copies of the same stream. */
internal fun Stream.sourceFallbackKey(): String =
    getEffectiveInfoHash()?.lowercase()?.let { hash -> "torrent:$addonName:$hash:${getEffectiveFileIdx() ?: -1}" }
        ?: getStreamUrl()?.let { url -> "url:$url" }
        ?: "meta:$addonName:${name.orEmpty()}:${description.orEmpty()}"
