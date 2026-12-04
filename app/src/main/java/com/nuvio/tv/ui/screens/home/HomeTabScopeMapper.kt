package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.ui.util.StableList

data class ScopedHomePrefs(
    val heroEnabled: Boolean = true,
    val orderKeys: List<String> = emptyList(),
    val disabledKeys: Set<String> = emptySet(),
    val extraCatalogRows: List<CatalogRow> = emptyList()
)

internal fun HomeTabScope.matchesApiType(apiType: String?): Boolean {
    val normalized = apiType?.trim()?.lowercase().orEmpty()
    return when (this) {
        HomeTabScope.HOME -> true
        HomeTabScope.MOVIES -> normalized == "movie" || normalized == "film"
        HomeTabScope.SERIES -> normalized == "series" || normalized == "tv" || normalized == "show"
    }
}

internal fun CatalogRow.scopeCatalogKey(): String = "${addonId}_${apiType}_${catalogId}"

internal fun HomeUiState.forTabScope(
    scope: HomeTabScope,
    prefs: ScopedHomePrefs
): HomeUiState {
    if (scope == HomeTabScope.HOME) return this

    val orderIndex = prefs.orderKeys.withIndex().associate { it.value to it.index }
    val matchingRows = catalogRows.filter { row ->
        val key = row.scopeCatalogKey()
        key !in prefs.disabledKeys && (key in orderIndex || scope.matchesApiType(row.apiType))
    }
    val orderedCatalogRows = (if (prefs.orderKeys.isEmpty()) {
        matchingRows
    } else {
        matchingRows.sortedBy { orderIndex[it.scopeCatalogKey()] ?: Int.MAX_VALUE }
    }) + prefs.extraCatalogRows

    val filteredHomeRows = buildList {
        orderedCatalogRows.forEach { row ->
            add(HomeRow.Catalog(row))
        }
        homeRows.filterIsInstance<HomeRow.CollectionRow>().forEach { collectionRow ->
            val collectionKey = "collection_${collectionRow.collection.id}"
            if (collectionKey !in prefs.disabledKeys && collectionKey in orderIndex) {
                add(collectionRow)
            }
        }
    }.let { rows ->
        if (prefs.orderKeys.isEmpty()) {
            rows
        } else {
            rows.sortedBy { row ->
                val key = when (row) {
                    is HomeRow.Catalog -> row.row.scopeCatalogKey()
                    is HomeRow.CollectionRow -> "collection_${row.collection.id}"
                    is HomeRow.PlaceholderCatalog -> row.catalogKey
                }
                orderIndex[key] ?: Int.MAX_VALUE
            }
        }
    }

    val filteredHeroItems = heroItems.filter { scope.matchesApiType(it.apiType) }
        .ifEmpty {
            orderedCatalogRows.flatMap { it.items }
                .distinctBy { "${it.apiType}:${it.id}" }
                .take(7)
        }

    val filteredCw = continueWatchingItems.filter { item ->
        val type = when (item) {
            is ContinueWatchingItem.InProgress -> item.progress.contentType
            is ContinueWatchingItem.NextUp -> item.info.contentType
        }
        scope.matchesApiType(type)
    }

    val filteredGridItems = buildList {
        if (prefs.heroEnabled && filteredHeroItems.isNotEmpty()) {
            add(GridItem.Hero(filteredHeroItems))
        }
        orderedCatalogRows.forEach { row ->
            add(
                GridItem.SectionDivider(
                    catalogName = row.catalogName,
                    catalogId = row.catalogId,
                    addonBaseUrl = row.addonBaseUrl,
                    addonId = row.addonId,
                    type = row.apiType
                )
            )
            row.items.forEach { item ->
                add(
                    GridItem.Content(
                        item = item,
                        addonBaseUrl = row.addonBaseUrl,
                        catalogId = row.catalogId,
                        catalogName = row.catalogName,
                        addonId = row.addonId
                    )
                )
            }
        }
    }

    return copy(
        catalogRows = orderedCatalogRows,
        homeRows = filteredHomeRows,
        heroItems = filteredHeroItems,
        heroSectionEnabled = prefs.heroEnabled,
        continueWatchingItems = filteredCw,
        gridItems = filteredGridItems
    )
}

internal fun ModernHomePresentationState.forTabScope(
    scopedState: HomeUiState
): ModernHomePresentationState {
    val allowedRowKeys = scopedState.homeRows.mapTo(linkedSetOf()) { row ->
        when (row) {
            is HomeRow.Catalog -> "${row.row.addonId}:${row.row.apiType}:${row.row.catalogId}"
            is HomeRow.CollectionRow -> "collection_${row.collection.id}"
            is HomeRow.PlaceholderCatalog -> row.catalogKey
        }
    }
    val filteredRows = rows.list.filter { carouselRow ->
        carouselRow.key in allowedRowKeys ||
            (carouselRow.key == "continue_watching" && scopedState.continueWatchingItems.isNotEmpty()) ||
            scopedState.catalogRows.any { it.catalogName == carouselRow.title }
    }
    return copy(rows = StableList(filteredRows))
}
