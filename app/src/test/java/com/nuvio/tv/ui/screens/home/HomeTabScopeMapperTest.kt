package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTabScopeMapperTest {

    private fun sampleItem(id: String, type: ContentType, apiType: String) = MetaPreview(
        id = id,
        type = type,
        rawType = apiType,
        name = id,
        poster = null,
        posterShape = com.nuvio.tv.domain.model.PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = "2025",
        imdbRating = null,
        genres = emptyList()
    )

    private fun sampleRow(catalogId: String, apiType: String, itemId: String) = CatalogRow(
        addonId = "addon1",
        addonName = "Addon 1",
        addonBaseUrl = "https://example.com",
        catalogId = catalogId,
        catalogName = catalogId,
        type = if (apiType == "movie") ContentType.MOVIE else ContentType.SERIES,
        rawType = apiType,
        items = listOf(sampleItem(itemId, if (apiType == "movie") ContentType.MOVIE else ContentType.SERIES, apiType))
    )

    @Test
    fun `forTabScope filters movies and series independently and applies hero setting`() {
        val movieRow = sampleRow("top_movies", "movie", "tt1")
        val seriesRow = sampleRow("top_series", "series", "tt2")
        val state = HomeUiState(
            catalogRows = listOf(movieRow, seriesRow),
            homeRows = listOf(HomeRow.Catalog(movieRow), HomeRow.Catalog(seriesRow)),
            heroItems = listOf(
                sampleItem("tt1", ContentType.MOVIE, "movie"),
                sampleItem("tt2", ContentType.SERIES, "series")
            ),
            heroSectionEnabled = true
        )

        val moviesState = state.forTabScope(
            scope = HomeTabScope.MOVIES,
            prefs = ScopedHomePrefs(heroEnabled = false)
        )
        assertEquals(listOf(movieRow), moviesState.catalogRows)
        assertEquals(listOf("tt1"), moviesState.heroItems.map { it.id })
        assertFalse(moviesState.heroSectionEnabled)

        val seriesState = state.forTabScope(
            scope = HomeTabScope.SERIES,
            prefs = ScopedHomePrefs(heroEnabled = true, disabledKeys = emptySet())
        )
        assertEquals(listOf(seriesRow), seriesState.catalogRows)
        assertEquals(listOf("tt2"), seriesState.heroItems.map { it.id })
        assertTrue(seriesState.heroSectionEnabled)
    }
}
