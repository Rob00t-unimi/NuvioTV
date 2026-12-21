package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.ui.util.StableList

data class ScopedHomePrefs(
    val heroEnabled: Boolean = true,
    val continueWatchingEnabled: Boolean = true,
    val heroSourceKeys: Set<String> = emptySet(),
    val orderKeys: List<String> = emptyList(),
    val disabledKeys: Set<String> = emptySet(),
    val customTitles: Map<String, String> = emptyMap(),
    val sortOrders: Map<String, String> = emptyMap(),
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

internal fun applyCatalogRowSortOrder(row: CatalogRow, sortOrder: String?): CatalogRow {
    val normalized = sortOrder?.trim()?.uppercase().orEmpty()
    if (normalized.isEmpty() || normalized == "DEFAULT" || row.items.size <= 1) return row
    val sorted = when (normalized) {
        "IMDB_RATING_DESC" -> row.items.sortedByDescending { it.imdbRating ?: -1f }
        "RELEASED_DESC" -> row.items.sortedByDescending { it.releaseInfo?.take(4)?.toIntOrNull() ?: 0 }
        "RELEASED_ASC" -> row.items.sortedBy { it.releaseInfo?.take(4)?.toIntOrNull() ?: Int.MAX_VALUE }
        "TITLE_ASC" -> row.items.sortedBy { it.name.lowercase() }
        "TITLE_DESC" -> row.items.sortedByDescending { it.name.lowercase() }
        else -> return row
    }
    return row.copy(items = sorted)
}

internal fun HomeUiState.forTabScope(
    scope: HomeTabScope,
    prefs: ScopedHomePrefs
): HomeUiState {
    val isHome = scope == HomeTabScope.HOME
    val orderIndex = prefs.orderKeys.withIndex().associate { it.value to it.index }
    val matchingRows = catalogRows.filter { row ->
        val key = row.scopeCatalogKey()
        if (isHome) {
            key !in prefs.disabledKeys
        } else {
            key !in prefs.disabledKeys && (key in orderIndex || scope.matchesApiType(row.apiType))
        }
    }
    val combinedRows = (matchingRows + prefs.extraCatalogRows).map { row ->
        val key = if (row.addonId == "trakt") row.catalogId else row.scopeCatalogKey()
        val alias = prefs.customTitles[key]?.takeIf { it.isNotBlank() }
        val renamed = if (alias != null) row.copy(catalogName = alias) else row
        applyCatalogRowSortOrder(renamed, prefs.sortOrders["${scope.name}:$key"])
    }
    val orderedCatalogRows = if (prefs.orderKeys.isEmpty()) {
        combinedRows
    } else {
        combinedRows.sortedBy { row ->
            val key = if (row.addonId == "trakt") row.catalogId else row.scopeCatalogKey()
            orderIndex[key] ?: orderIndex[row.scopeCatalogKey()] ?: Int.MAX_VALUE
        }
    }

    val filteredHomeRows = buildList {
        orderedCatalogRows.forEach { row ->
            add(HomeRow.Catalog(row))
        }
        homeRows.filterIsInstance<HomeRow.CollectionRow>().forEach { collectionRow ->
            val collectionKey = "collection_${collectionRow.collection.id}"
            if (isHome || (collectionKey !in prefs.disabledKeys && collectionKey in orderIndex)) {
                add(collectionRow)
            }
        }
    }.let { rows ->
        if (prefs.orderKeys.isEmpty()) {
            rows
        } else {
            rows.sortedBy { row ->
                val key = when (row) {
                    is HomeRow.Catalog -> if (row.row.addonId == "trakt") row.row.catalogId else row.row.scopeCatalogKey()
                    is HomeRow.CollectionRow -> "collection_${row.collection.id}"
                    is HomeRow.PlaceholderCatalog -> row.catalogKey
                }
                orderIndex[key] ?: Int.MAX_VALUE
            }
        }
    }

    val filteredHeroItems = when {
        !isHome && prefs.heroSourceKeys.isNotEmpty() -> {
            orderedCatalogRows
                .filter { row ->
                    val k = if (row.addonId == "trakt") row.catalogId else row.scopeCatalogKey()
                    k in prefs.heroSourceKeys || row.scopeCatalogKey() in prefs.heroSourceKeys
                }
                .flatMap { it.items }
                .filter { scope.matchesApiType(it.apiType) }
                .distinctBy { "${it.apiType}:${it.id}" }
                .take(7)
                .ifEmpty {
                    orderedCatalogRows.flatMap { it.items }
                        .filter { scope.matchesApiType(it.apiType) }
                        .distinctBy { "${it.apiType}:${it.id}" }
                        .take(7)
                }
        }
        isHome -> heroItems
        else -> orderedCatalogRows.flatMap { it.items }
            .filter { scope.matchesApiType(it.apiType) }
            .distinctBy { "${it.apiType}:${it.id}" }
            .take(7)
            .ifEmpty { heroItems.filter { scope.matchesApiType(it.apiType) }.take(7) }
    }

    val filteredCw = if (!prefs.continueWatchingEnabled) {
        emptyList()
    } else if (isHome) {
        continueWatchingItems
    } else {
        continueWatchingItems.filter { item ->
            val type = when (item) {
                is ContinueWatchingItem.InProgress -> item.progress.contentType
                is ContinueWatchingItem.NextUp -> item.info.contentType
            }
            scope.matchesApiType(type)
        }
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
    if (rows.list.isEmpty()) return this
    val allowedRowKeys = buildSet {
        scopedState.homeRows.forEach { row ->
            when (row) {
                is HomeRow.Catalog -> {
                    add("${row.row.addonId}_${row.row.apiType}_${row.row.catalogId}")
                    add("${row.row.addonId}:${row.row.apiType}:${row.row.catalogId}")
                    add(row.row.catalogId)
                }
                is HomeRow.CollectionRow -> add("collection_${row.collection.id}")
                is HomeRow.PlaceholderCatalog -> add(row.catalogKey)
            }
        }
    }
    val allowedCwIds = scopedState.continueWatchingItems.mapTo(HashSet()) { item ->
        when (item) {
            is ContinueWatchingItem.InProgress -> item.progress.contentId
            is ContinueWatchingItem.NextUp -> item.info.contentId
        }
    }
    val filteredRows = rows.list.mapNotNull { carouselRow ->
        when {
            carouselRow.key == MODERN_CONTINUE_WATCHING_ROW_KEY -> {
                if (allowedCwIds.isEmpty()) {
                    null
                } else {
                    val scopedItems = carouselRow.items.list.filter { carouselItem ->
                        val cwPayload = carouselItem.payload as? ModernPayload.ContinueWatching
                        val contentId = when (val cw = cwPayload?.item) {
                            is ContinueWatchingItem.InProgress -> cw.progress.contentId
                            is ContinueWatchingItem.NextUp -> cw.info.contentId
                            null -> null
                        }
                        contentId != null && contentId in allowedCwIds
                    }
                    if (scopedItems.isEmpty()) null else carouselRow.copy(items = StableList(scopedItems))
                }
            }
            carouselRow.key in allowedRowKeys ||
                scopedState.catalogRows.any {
                    carouselRow.key.contains(it.catalogId) && carouselRow.key.contains(it.addonId)
                } ||
                scopedState.catalogRows.any { it.catalogName == carouselRow.title } -> carouselRow
            else -> null
        }
    }
    val effectiveRows = if (filteredRows.isEmpty() && scopedState.catalogRows.isNotEmpty()) {
        rows.list
    } else {
        filteredRows
    }
    return copy(rows = StableList(effectiveRows))
}
