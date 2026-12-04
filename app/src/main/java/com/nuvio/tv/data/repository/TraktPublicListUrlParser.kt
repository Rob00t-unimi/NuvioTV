package com.nuvio.tv.data.repository

sealed interface ParsedTraktPublicList {
    data class UserSlug(val username: String, val listSlug: String) : ParsedTraktPublicList
    data class ListId(val id: String) : ParsedTraktPublicList

    fun toStorageSpec(): String = when (this) {
        is UserSlug -> "user:$username/$listSlug"
        is ListId -> "id:$id"
    }
}

object TraktPublicListUrlParser {
    private val USER_LIST_REGEX = Regex(
        pattern = """(?:https?://)?(?:app\.)?trakt\.tv/users/([^/?#]+)/lists/([^/?#]+)""",
        option = RegexOption.IGNORE_CASE
    )
    private val PUBLIC_LIST_REGEX = Regex(
        pattern = """(?:https?://)?(?:app\.)?trakt\.tv/lists/(\d+)""",
        option = RegexOption.IGNORE_CASE
    )
    private val SLUG_PAIR_REGEX = Regex("""^([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+)$""")

    fun parse(rawInput: String): ParsedTraktPublicList? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("user:", ignoreCase = true)) {
            val rest = trimmed.substringAfter(':')
            val parts = rest.split('/', limit = 2)
            val user = parts.getOrNull(0)?.trim().orEmpty()
            val slug = parts.getOrNull(1)?.trim().orEmpty()
            return if (user.isNotEmpty() && slug.isNotEmpty()) {
                ParsedTraktPublicList.UserSlug(user, slug)
            } else {
                null
            }
        }
        if (trimmed.startsWith("id:", ignoreCase = true)) {
            val id = trimmed.substringAfter(':').trim()
            return id.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                ?.let(ParsedTraktPublicList::ListId)
        }

        USER_LIST_REGEX.find(trimmed)?.let { match ->
            val user = match.groupValues[1].trim()
            val slug = match.groupValues[2].trim()
            if (user.isNotEmpty() && slug.isNotEmpty()) {
                return ParsedTraktPublicList.UserSlug(user, slug)
            }
        }

        PUBLIC_LIST_REGEX.find(trimmed)?.let { match ->
            val id = match.groupValues[1].trim()
            if (id.isNotEmpty()) {
                return ParsedTraktPublicList.ListId(id)
            }
        }

        if (trimmed.all(Char::isDigit)) {
            return ParsedTraktPublicList.ListId(trimmed)
        }

        SLUG_PAIR_REGEX.matchEntire(trimmed)?.let { match ->
            return ParsedTraktPublicList.UserSlug(
                username = match.groupValues[1],
                listSlug = match.groupValues[2]
            )
        }

        return null
    }
}
