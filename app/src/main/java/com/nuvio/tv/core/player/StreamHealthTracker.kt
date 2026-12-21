package com.nuvio.tv.core.player

import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Lightweight, session-scoped adaptive health tracker for Smart Auto-Play.
 *
 * - Estimates usable downstream bandwidth passively via EMA (alpha = 0.25) from recent
 *   playback successes and buffering stalls.
 * - Maintains a temporary per-source reliability score (45-minute TTL) keyed by normalized
 *   `sourceId` (or addon name), so flaking providers are temporarily demoted and fast-starting
 *   providers get a mild boost.
 *
 * Thread-safe for lock-free synchronous reads during ranking via copy-on-write snapshots.
 */
object StreamHealthTracker {
    private val PROVIDER_TTL: Duration = 45.minutes
    private const val EMA_ALPHA = 0.25
    private const val MIN_BANDWIDTH_MBPS = 2.0
    private const val MAX_BANDWIDTH_MBPS = 500.0
    private const val MAX_PROVIDER_BOOST = 12.0
    private const val MIN_PROVIDER_PENALTY = -80.0
    private const val MAX_TRACKED_PROVIDERS = 64

    private data class ProviderEntry(
        val scoreDelta: Double,
        val updatedAt: TimeMark
    )

    @Volatile
    private var estimatedBandwidthMbps: Double? = null

    @Volatile
    private var providerEntries: Map<String, ProviderEntry> = emptyMap()

    fun currentEstimatedBandwidthMbps(): Double? = estimatedBandwidthMbps

    fun parseBitrateMbps(bitrateText: String?): Double? {
        if (bitrateText.isNullOrBlank()) return null
        val match = Regex("""(\d+(?:[.,]\d+)?)\s*(gbps|mbps|kbps)""", RegexOption.IGNORE_CASE)
            .find(bitrateText) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (value <= 0.0) return null
        return when (match.groupValues[2].lowercase()) {
            "gbps" -> value * 1000.0
            "mbps" -> value
            "kbps" -> value / 1000.0
            else -> null
        }
    }

    fun recordPlaybackSuccess(
        sourceId: String?,
        bitrateMbps: Double? = null,
        startupMs: Long? = null
    ) {
        val key = normalizeKey(sourceId)
        if (key != null) {
            val boost = if (startupMs != null && startupMs in 0..4_000L) 4.0 else 2.0
            updateProviderScore(key, boost)
        }
        if (bitrateMbps != null && bitrateMbps >= 0.5) {
            val sample = (bitrateMbps * 1.5).coerceIn(MIN_BANDWIDTH_MBPS, MAX_BANDWIDTH_MBPS)
            val prev = estimatedBandwidthMbps
            estimatedBandwidthMbps = if (prev == null) {
                sample
            } else {
                val target = maxOf(prev, sample)
                (prev * (1.0 - EMA_ALPHA) + target * EMA_ALPHA)
                    .coerceIn(MIN_BANDWIDTH_MBPS, MAX_BANDWIDTH_MBPS)
            }
        }
    }

    fun recordPlaybackFailure(sourceId: String?) {
        val key = normalizeKey(sourceId) ?: return
        updateProviderScore(key, -28.0)
    }

    fun recordBufferingStall(
        sourceId: String?,
        bitrateMbps: Double? = null
    ) {
        val key = normalizeKey(sourceId)
        if (key != null) {
            updateProviderScore(key, -10.0)
        }
        if (bitrateMbps != null && bitrateMbps >= 0.5) {
            val sample = (bitrateMbps * 0.75).coerceIn(MIN_BANDWIDTH_MBPS, MAX_BANDWIDTH_MBPS)
            val prev = estimatedBandwidthMbps
            estimatedBandwidthMbps = if (prev == null) {
                sample
            } else {
                (prev * (1.0 - EMA_ALPHA) + sample * EMA_ALPHA)
                    .coerceIn(MIN_BANDWIDTH_MBPS, MAX_BANDWIDTH_MBPS)
            }
        }
    }

    fun providerScoreDelta(sourceId: String?): Double {
        val key = normalizeKey(sourceId) ?: return 0.0
        val entry = providerEntries[key] ?: return 0.0
        if (entry.updatedAt.elapsedNow() > PROVIDER_TTL) return 0.0
        return entry.scoreDelta
    }

    fun bitratePenalty(bitrateMbps: Double?): Double {
        val bw = estimatedBandwidthMbps ?: return 0.0
        if (bitrateMbps == null || bitrateMbps <= 0.0) return 0.0
        return when {
            bitrateMbps > bw -> -60.0
            bitrateMbps * 1.4 > bw -> -35.0
            else -> 0.0
        }
    }

    internal fun resetForTests() {
        estimatedBandwidthMbps = null
        providerEntries = emptyMap()
    }

    private fun normalizeKey(raw: String?): String? =
        raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun updateProviderScore(key: String, delta: Double) {
        val now = TimeSource.Monotonic.markNow()
        val current = providerEntries
        val next = LinkedHashMap<String, ProviderEntry>(current.size + 1)
        for ((k, v) in current) {
            if (v.updatedAt.elapsedNow() <= PROVIDER_TTL) {
                next[k] = v
            }
        }
        val previousScore = next[key]?.scoreDelta ?: 0.0
        val updatedScore = (previousScore + delta).coerceIn(MIN_PROVIDER_PENALTY, MAX_PROVIDER_BOOST)
        next[key] = ProviderEntry(scoreDelta = updatedScore, updatedAt = now)
        while (next.size > MAX_TRACKED_PROVIDERS) {
            val oldestKey = next.keys.firstOrNull() ?: break
            next.remove(oldestKey)
        }
        providerEntries = next
    }
}
