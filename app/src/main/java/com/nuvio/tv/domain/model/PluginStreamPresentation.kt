package com.nuvio.tv.domain.model

import androidx.compose.runtime.Immutable

enum class PluginStreamSortMode {
    DEFAULT,
    PRESERVE_PLUGIN_ORDER,
    QUALITY_DESC,
    SIZE_DESC;

    companion object {
        fun fromRaw(value: String?): PluginStreamSortMode =
            when (value?.trim()?.lowercase()) {
                "preserve_plugin_order", "preserve", "plugin_order" -> PRESERVE_PLUGIN_ORDER
                "quality_desc", "quality" -> QUALITY_DESC
                "size_desc", "size" -> SIZE_DESC
                else -> DEFAULT
            }
    }
}

enum class PluginStreamCardStyle {
    COMPACT,
    STANDARD,
    DETAILED;

    companion object {
        fun fromRaw(value: String?): PluginStreamCardStyle =
            when (value?.trim()?.lowercase()) {
                "compact" -> COMPACT
                "detailed" -> DETAILED
                else -> STANDARD
            }
    }
}

enum class PluginStreamBadgeIcon {
    NONE,
    HD,
    FOUR_K,
    HDR,
    AUDIO,
    SUBTITLES,
    FAST,
    VERIFIED,
    TORRENT,
    DIRECT;

    companion object {
        fun fromRaw(value: String?): PluginStreamBadgeIcon =
            when (value?.trim()?.lowercase()) {
                "hd" -> HD
                "4k", "four_k", "uhd" -> FOUR_K
                "hdr", "dv", "dolby_vision" -> HDR
                "audio", "dolby", "atmos" -> AUDIO
                "subtitles", "subs", "cc" -> SUBTITLES
                "fast", "bolt", "speed" -> FAST
                "verified", "check", "shield" -> VERIFIED
                "torrent", "p2p" -> TORRENT
                "direct", "cloud", "stream" -> DIRECT
                else -> NONE
            }
    }
}

@Immutable
data class PluginStreamSection(
    val id: String,
    val title: String,
    val accentColor: String? = null
)

@Immutable
data class PluginStreamBadge(
    val label: String,
    val color: String? = null,
    val icon: PluginStreamBadgeIcon = PluginStreamBadgeIcon.NONE
)

@Immutable
data class PluginStreamPresentation(
    val sortMode: PluginStreamSortMode = PluginStreamSortMode.DEFAULT,
    val cardStyle: PluginStreamCardStyle = PluginStreamCardStyle.STANDARD,
    val accentColor: String? = null,
    val sections: List<PluginStreamSection> = emptyList()
)

object PluginStreamPresentationSanitizer {
    const val MAX_SECTIONS = 8
    const val MAX_BADGES_PER_STREAM = 3
    private const val MAX_ID_LENGTH = 32
    private const val MAX_SECTION_TITLE_LENGTH = 32
    private const val MAX_BADGE_LABEL_LENGTH = 24

    private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$")
    private val ID_REGEX = Regex("^[A-Za-z0-9_-]{1,$MAX_ID_LENGTH}$")

    fun sanitizeHexColor(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        return trimmed.takeIf { HEX_COLOR_REGEX.matches(it) }
    }

    fun sanitizeId(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        return trimmed.takeIf { ID_REGEX.matches(it) }
    }

    fun sanitizePlainText(raw: String?, maxLength: Int): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                when {
                    ch < ' ' || ch == '\u007F' -> append(' ')
                    ch == '<' || ch == '>' -> Unit
                    else -> append(ch)
                }
            }
        }.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return null
        return cleaned.take(maxLength)
    }

    fun sanitizePresentation(rawMap: Map<*, *>?): PluginStreamPresentation? {
        if (rawMap == null) return null
        val sortMode = PluginStreamSortMode.fromRaw(rawMap["sortMode"] as? String)
        val cardStyle = PluginStreamCardStyle.fromRaw(rawMap["cardStyle"] as? String)
        val accentColor = sanitizeHexColor(rawMap["accentColor"] as? String)
        val rawSections = (rawMap["sections"] as? List<*>) ?: (rawMap["tabs"] as? List<*>)
        val seenIds = HashSet<String>()
        val sections = rawSections.orEmpty()
            .asSequence()
            .filterIsInstance<Map<*, *>>()
            .mapNotNull { entry ->
                val id = sanitizeId(entry["id"] as? String) ?: return@mapNotNull null
                if (!seenIds.add(id)) return@mapNotNull null
                val title = sanitizePlainText(entry["title"] as? String, MAX_SECTION_TITLE_LENGTH)
                    ?: return@mapNotNull null
                PluginStreamSection(
                    id = id,
                    title = title,
                    accentColor = sanitizeHexColor(entry["accentColor"] as? String)
                )
            }
            .take(MAX_SECTIONS)
            .toList()

        return PluginStreamPresentation(
            sortMode = sortMode,
            cardStyle = cardStyle,
            accentColor = accentColor,
            sections = sections
        )
    }

    fun sanitizeBadges(rawList: List<*>?): List<PluginStreamBadge> {
        if (rawList.isNullOrEmpty()) return emptyList()
        return rawList.asSequence()
            .filterIsInstance<Map<*, *>>()
            .mapNotNull { entry ->
                val label = sanitizePlainText(entry["label"] as? String, MAX_BADGE_LABEL_LENGTH)
                    ?: return@mapNotNull null
                PluginStreamBadge(
                    label = label,
                    color = sanitizeHexColor(entry["color"] as? String),
                    icon = PluginStreamBadgeIcon.fromRaw(entry["icon"] as? String)
                )
            }
            .take(MAX_BADGES_PER_STREAM)
            .toList()
    }

    fun merge(
        manifestDefault: PluginStreamPresentation?,
        dynamicOverride: PluginStreamPresentation?
    ): PluginStreamPresentation? {
        if (manifestDefault == null) return dynamicOverride
        if (dynamicOverride == null) return manifestDefault
        return PluginStreamPresentation(
            sortMode = if (dynamicOverride.sortMode != PluginStreamSortMode.DEFAULT) {
                dynamicOverride.sortMode
            } else {
                manifestDefault.sortMode
            },
            cardStyle = if (dynamicOverride.cardStyle != PluginStreamCardStyle.STANDARD) {
                dynamicOverride.cardStyle
            } else {
                manifestDefault.cardStyle
            },
            accentColor = dynamicOverride.accentColor ?: manifestDefault.accentColor,
            sections = dynamicOverride.sections.ifEmpty { manifestDefault.sections }
        )
    }
}
