package com.nuvio.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TraktPublicListUrlParserTest {

    @Test
    fun `parses full trakt user list url`() {
        val parsed = TraktPublicListUrlParser.parse(
            "https://trakt.tv/users/garycrawfordgc/lists/latest-releases?sort=rank,asc"
        )
        assertEquals(
            ParsedTraktPublicList.UserSlug("garycrawfordgc", "latest-releases"),
            parsed
        )
        assertEquals("user:garycrawfordgc/latest-releases", parsed?.toStorageSpec())
    }

    @Test
    fun `parses username slash slug shorthand`() {
        val parsed = TraktPublicListUrlParser.parse("alice/top-scifi")
        assertEquals(ParsedTraktPublicList.UserSlug("alice", "top-scifi"), parsed)
    }

    @Test
    fun `parses numeric public list url and raw id`() {
        assertEquals(
            ParsedTraktPublicList.ListId("123456"),
            TraktPublicListUrlParser.parse("https://app.trakt.tv/lists/123456")
        )
        assertEquals(
            ParsedTraktPublicList.ListId("98765"),
            TraktPublicListUrlParser.parse("98765")
        )
    }

    @Test
    fun `rejects blank or invalid input`() {
        assertNull(TraktPublicListUrlParser.parse("   "))
        assertNull(TraktPublicListUrlParser.parse("not a list url"))
    }
}
