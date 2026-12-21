package com.nuvio.tv.core.player

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.usenet.BuiltInUsenetService
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.indexOfPluginBingeMatch
import com.nuvio.tv.domain.model.scraperIdFromPluginBingeGroup
import kotlin.math.ln
import kotlin.math.min

object StreamAutoPlaySelector {
    fun orderAddonStreams(
        streams: List<AddonStreams>,
        installedOrder: List<String>,
        preferredNames: Set<String> = emptySet()
    ): List<AddonStreams> {
        if (streams.isEmpty()) return streams
        if (preferredNames.isNotEmpty()) {
            val (preferred, rest) = streams.partition { it.addonName in preferredNames }
            return preferred + orderAddonStreams(rest, installedOrder)
        }

        val addonRankByName = HashMap<String, Int>(installedOrder.size)
        installedOrder.forEachIndexed { index, addonName ->
            if (addonName !in addonRankByName) {
                addonRankByName[addonName] = index
            }
        }

        val (directDebridEntries, remainingEntries) = streams.partition {
            it.streams.any { stream -> stream.isDirectDebrid() }
        }
        if (installedOrder.isEmpty()) {
            return directDebridEntries + remainingEntries.sortedBy { it.addonName.lowercase() }
        }
        val (addonEntries, pluginEntries) = remainingEntries.partition { it.addonName in addonRankByName }
        val orderedAddons = addonEntries.sortedBy { addonRankByName.getValue(it.addonName) }
        val orderedPlugins = pluginEntries.sortedBy { it.addonName.lowercase() }
        return directDebridEntries + orderedAddons + orderedPlugins
    }

    private fun isPlayable(stream: Stream): Boolean {
        // External URL streams (e.g. error pages, web links) are not playable.
        if (stream.isExternal()) return false
        if (stream.serverTarget != null) return true
        // Streams with a direct URL are always playable regardless of debrid cache status.
        if (stream.getStreamUrl() != null) return true
        when (stream.debridCacheStatus?.state) {
            StreamDebridCacheState.CHECKING,
            StreamDebridCacheState.NOT_CACHED,
            StreamDebridCacheState.UNKNOWN -> return false
            StreamDebridCacheState.CACHED,
            null -> Unit
        }
        return stream.isTorrent() ||
            stream.isDirectDebrid() ||
            stream.isUsenet() ||
            // A YouTube id is resolved to a playable URL on the device when the stream is played.
            // Builds without in-app YouTube playback open the watch page instead, an external link.
            (AppFeaturePolicy.inAppTrailerPlaybackEnabled && stream.youTubeIdToResolve() != null)
    }

    /**
     * Exact binge group for addons. For a local plugin, the stream whose identity tokens
     * still match after the next episode's own shared words are removed.
     * Only playable streams are considered, matching the autoplay selector.
     */
    fun selectBingeGroupMatch(streams: List<Stream>, targetBingeGroup: String): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val playableStreams = streams.filter { !it.isExternal() && isPlayable(it) }
        if (playableStreams.isEmpty()) return null

        val exact = playableStreams.firstOrNull { it.behaviorHints?.bingeGroup == targetBingeGroup }
        if (exact != null) return exact
        if (scraperIdFromPluginBingeGroup(targetBingeGroup) == null) return null

        val index = indexOfPluginBingeMatch(
            targetBingeGroup,
            playableStreams.map { it.behaviorHints?.bingeGroup }
        )
        return index?.let { playableStreams[it] }
    }

    /**
     * Filename and info-hash binge matches run as soon as a stream arrives, before a
     * torrent's debrid check finishes. Addon groups stay an exact string and are not
     * required to be playable yet. Plugin groups fall back to identity tokens, and
     * that fallback only considers streams that are already playable.
     */
    fun selectEarlyBingeGroupMatch(streams: List<Stream>, targetBingeGroup: String): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val visible = streams.filter { !it.isExternal() }
        val exact = visible.firstOrNull { it.behaviorHints?.bingeGroup == targetBingeGroup }
        if (exact != null) return exact
        if (scraperIdFromPluginBingeGroup(targetBingeGroup) == null) return null
        return selectBingeGroupMatch(visible, targetBingeGroup)
    }

    fun selectAutoPlayStream(
        streams: List<Stream>,
        mode: StreamAutoPlayMode,
        regexPattern: String,
        source: StreamAutoPlaySource,
        installedAddonNames: Set<String>,
        selectedAddons: Set<String>,
        selectedPlugins: Set<String>,
        preferredBingeGroup: String? = null,
        preferBingeGroupInSelection: Boolean = false,
        bingeGroupOnly: Boolean = false
    ): Stream? {
        if (streams.isEmpty()) return null

        val effectiveSource = if (!AppFeaturePolicy.pluginsEnabled && source == StreamAutoPlaySource.ENABLED_PLUGINS_ONLY) {
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY
        } else {
            source
        }

        // Built-in Usenet is a source the user set up like an addon, not a plugin.
        fun isAddonStream(stream: Stream) =
            stream.addonName in installedAddonNames || stream.addonName == BuiltInUsenetService.GROUP_NAME
        val sourceScopedStreams = when (effectiveSource) {
            StreamAutoPlaySource.ALL_SOURCES -> streams
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY -> streams.filter { it.serverTarget != null || isAddonStream(it) }
            StreamAutoPlaySource.ENABLED_PLUGINS_ONLY -> streams.filter { !isAddonStream(it) }
        }
        val candidateStreams = sourceScopedStreams.filter { stream ->
            if (stream.serverTarget != null) {
                true
            } else if (isAddonStream(stream)) {
                selectedAddons.isEmpty() || stream.addonName in selectedAddons
            } else {
                selectedPlugins.isEmpty() || stream.addonName in selectedPlugins
            }
        }
        // Binge group matching takes priority over mode and source filters — even in MANUAL mode,
        // a persisted binge group should auto-play without showing the picker.
        // Search ALL streams, not just candidateStreams, since binge group reuse should
        // not be limited by autoplay source/addon selection filters. An installed-addons-only
        // filter would otherwise drop a plugin result set and open the sidebar.
        val targetBingeGroup = preferredBingeGroup?.trim().orEmpty()
        if (preferBingeGroupInSelection && targetBingeGroup.isNotEmpty()) {
            val bingeGroupMatch = selectBingeGroupMatch(streams, targetBingeGroup)
            if (bingeGroupMatch != null) return bingeGroupMatch
            // When bingeGroupOnly is set (MANUAL mode with only binge-group
            // preference enabled), don't fall back to a non-matching stream —
            // return null so the caller shows the stream picker instead.
            if (bingeGroupOnly) return null
        }

        if (bingeGroupOnly) return null

        if (candidateStreams.isEmpty()) return null

        if (mode == StreamAutoPlayMode.MANUAL) return null

        return when (mode) {
            StreamAutoPlayMode.MANUAL -> null
            StreamAutoPlayMode.FIRST_STREAM -> candidateStreams.firstOrNull { isPlayable(it) }
            StreamAutoPlayMode.SMART_BALANCED,
            StreamAutoPlayMode.SMART_FAST_HTTP,
            StreamAutoPlayMode.SMART_MAX_QUALITY -> {
                val playable = candidateStreams.filter { isPlayable(it) }
                rankSmartAutoPlayStreams(playable, mode).firstOrNull()
            }
            StreamAutoPlayMode.REGEX_MATCH -> {
                val pattern = regexPattern.trim()

                // Try to compile the user regex
                val userRegex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
                if (userRegex == null) return null

                // Auto-extract exclusion patterns from negative lookaheads
                val exclusionMatches = Regex("\\(\\?![^)]*?\\(([^)]+)\\)").findAll(pattern)

                val exclusionWords = exclusionMatches
                    .flatMap { match -> match.groupValues[1].split("|") }
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toList()

                val excludeRegex = if (exclusionWords.isNotEmpty()) {
                    Regex("\\b(${exclusionWords.joinToString("|")})\\b", RegexOption.IGNORE_CASE)
                } else null

                // 1. Build list of ALL regex‑matching streams
                val matchingStreams = candidateStreams.filter { stream ->
                    if (!isPlayable(stream)) return@filter false

                    val searchableText = buildString {
                        append(stream.addonName).append(' ')
                        append(stream.name.orEmpty()).append(' ')
                        append(stream.title.orEmpty()).append(' ')
                        append(stream.description.orEmpty()).append(' ')
                        append(stream.getStreamUrl().orEmpty())
                        if (stream.isTorrent()) append(' ').append(stream.infoHash.orEmpty())
                    }

                    // Must match include pattern
                    if (!userRegex.containsMatchIn(searchableText)) return@filter false

                    // Must NOT match exclusion pattern
                    if (excludeRegex != null && excludeRegex.containsMatchIn(searchableText)) {
                        return@filter false
                    }

                    true
                }

                if (matchingStreams.isEmpty()) return null
                matchingStreams.firstOrNull { isPlayable(it) }
            }

        }
    }

    internal fun rankSmartAutoPlayStreams(
        streams: List<Stream>,
        mode: StreamAutoPlayMode
    ): List<Stream> {
        if (streams.size <= 1) return streams
        return streams.mapIndexed { index, stream ->
            Triple(stream, scoreSmartStream(stream, mode), index)
        }.sortedWith(
            compareByDescending<Triple<Stream, Double, Int>> { it.second }
                .thenBy { it.third }
        ).map { it.first }
    }

    private fun scoreSmartStream(stream: Stream, mode: StreamAutoPlayMode): Double {
        val meta = stream.pluginCardMeta
        val combinedText = buildString {
            append(stream.name.orEmpty()).append(' ')
            append(stream.title.orEmpty()).append(' ')
            append(stream.description.orEmpty()).append(' ')
            append(meta?.resolution.orEmpty()).append(' ')
            append(meta?.languageTag.orEmpty())
        }
        val isCachedDebrid = stream.debridCacheStatus?.state == StreamDebridCacheState.CACHED
        val isTorrent = meta?.transport.equals("torrent", ignoreCase = true) ||
            (stream.isTorrent() && !isCachedDebrid && stream.getStreamUrl().isNullOrBlank())

        val seeds = meta?.seeders ?: Regex("""(?:\uD83D\uDC64|seeds?\s*[:=]?)\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(combinedText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val peers = meta?.peers

        var score = 0.0

        // 1. Transport preference
        score += when (mode) {
            StreamAutoPlayMode.SMART_FAST_HTTP -> if (!isTorrent) 45.0 else 0.0
            StreamAutoPlayMode.SMART_MAX_QUALITY -> if (isTorrent && (seeds == null || seeds >= 3)) 30.0 else if (!isTorrent) 0.0 else -20.0
            else -> if (!isTorrent) 15.0 else if (seeds == null || seeds >= 3) 10.0 else -15.0
        }

        // 2. Torrent swarm health (seeds + seed/peer ratio)
        if (isTorrent) {
            score += when {
                seeds == null -> 4.0
                seeds <= 0 -> -200.0
                seeds <= 2 -> -60.0
                else -> {
                    val base = min(35.0, (ln(seeds + 1.0) / ln(2.0)) * 6.5)
                    val swarmFactor = if (peers != null && peers >= 0) {
                        0.30 + 0.70 * (seeds.toDouble() / (seeds + peers).coerceAtLeast(1))
                    } else {
                        0.75
                    }
                    base * swarmFactor
                }
            }
        }

        // 3. Resolution quality
        val upper = combinedText.uppercase()
        score += when {
            upper.contains("4K") || upper.contains("2160P") -> if (mode == StreamAutoPlayMode.SMART_MAX_QUALITY) 34.0 else 24.0
            upper.contains("1440P") -> 20.0
            upper.contains("1080P") -> 18.0
            upper.contains("720P") -> 12.0
            upper.contains("480P") -> 2.0
            else -> 0.0
        }

        // 4. Language preference (ITA / MULTI)
        if (Regex("""\bITA\b""", RegexOption.IGNORE_CASE).containsMatchIn(combinedText)) score += 30.0
        else if (Regex("""\bMULTI\b""", RegexOption.IGNORE_CASE).containsMatchIn(combinedText)) score += 15.0

        // 5. Plugin curated "Top" section boost
        if (stream.pluginSectionId.equals("top", ignoreCase = true)) score += 12.0

        // 6. Adaptive health: temporary provider reliability & passive bandwidth check
        val healthSourceId = meta?.sourceId ?: stream.addonName.lowercase()
        score += StreamHealthTracker.providerScoreDelta(healthSourceId)
        score += StreamHealthTracker.bitratePenalty(StreamHealthTracker.parseBitrateMbps(meta?.bitrateText))

        // 7. Mild continuity bonus for season-pack torrents
        if (isTorrent && meta?.seasonPack == true) score += 5.0

        return score
    }
}
