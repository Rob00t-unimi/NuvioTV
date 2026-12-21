@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme

internal data class ManagedCatalogEntry(
    val key: String,
    val defaultName: String,
    val alias: String?,
    val subtitle: String,
    val isTrakt: Boolean,
    val isEnabled: Boolean,
    val sortOrder: String = "DEFAULT"
) {
    val displayName: String get() = alias?.takeIf { it.isNotBlank() } ?: defaultName
}

private enum class CatalogFilterTab(val label: String) {
    ALL("Tutti"),
    ENABLED("Attivi"),
    DISABLED("Disattivi"),
    TRAKT("Trakt")
}

private val CATALOG_SORT_OPTIONS = listOf(
    "DEFAULT" to "Predefinito",
    "TITLE_ASC" to "Titolo (A–Z)",
    "YEAR_DESC" to "Anno (più recenti)",
    "IMDB_DESC" to "Voto IMDb (decrescente)",
    "POPULARITY" to "Popolarità"
)

@Composable
internal fun FastCatalogManagerDialog(
    title: String,
    entries: List<ManagedCatalogEntry>,
    showSortOption: Boolean,
    onToggleEnabled: (ManagedCatalogEntry) -> Unit,
    onMoveToPosition: (key: String, targetIndex: Int) -> Unit,
    onRenameAlias: (key: String, alias: String) -> Unit,
    onSetSortOrder: ((key: String, sortOrder: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var activeFilter by remember { mutableStateOf(CatalogFilterTab.ALL) }
    var selectedEntryKey by remember { mutableStateOf<String?>(null) }

    val filtered = remember(entries, activeFilter) {
        when (activeFilter) {
            CatalogFilterTab.ALL -> entries
            CatalogFilterTab.ENABLED -> entries.filter { it.isEnabled }
            CatalogFilterTab.DISABLED -> entries.filter { !it.isEnabled }
            CatalogFilterTab.TRAKT -> entries.filter { it.isTrakt }
        }
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = "Seleziona un elemento per attivarlo, spostarlo velocemente, rinominarlo o ordinarlo",
        width = 640.dp,
        suppressFirstKeyUp = false
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                itemsIndexed(CatalogFilterTab.entries) { _, tab ->
                    val count = when (tab) {
                        CatalogFilterTab.ALL -> entries.size
                        CatalogFilterTab.ENABLED -> entries.count { it.isEnabled }
                        CatalogFilterTab.DISABLED -> entries.count { !it.isEnabled }
                        CatalogFilterTab.TRAKT -> entries.count { it.isTrakt }
                    }
                    val selected = tab == activeFilter
                    Card(
                        onClick = { activeFilter = tab },
                        colors = CardDefaults.colors(
                            containerColor = if (selected) NuvioTheme.colors.Secondary.copy(alpha = 0.25f) else NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground
                        ),
                        shape = CardDefaults.shape(RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = "${tab.label} ($count)",
                            style = MaterialTheme.typography.labelMedium,
                            color = NuvioTheme.colors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                Text(
                    text = "Nessun elemento in questo filtro.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(filtered, key = { _, item -> item.key }) { _, item ->
                        val globalPos = entries.indexOfFirst { it.key == item.key } + 1
                        Card(
                            onClick = { selectedEntryKey = item.key },
                            colors = CardDefaults.colors(
                                containerColor = NuvioTheme.colors.BackgroundCard,
                                focusedContainerColor = NuvioTheme.colors.FocusBackground
                            ),
                            shape = CardDefaults.shape(RoundedCornerShape(10.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(NuvioTheme.colors.Secondary.copy(alpha = 0.2f))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "#$globalPos",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = NuvioTheme.colors.Secondary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = NuvioTheme.colors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val metaLine = buildList {
                                        if (item.isTrakt) add("Trakt")
                                        if (item.subtitle.isNotBlank()) add(item.subtitle)
                                        if (showSortOption && item.sortOrder != "DEFAULT") {
                                            val label = CATALOG_SORT_OPTIONS.firstOrNull { it.first == item.sortOrder }?.second ?: item.sortOrder
                                            add("Ordine: $label")
                                        }
                                    }.joinToString(" • ")
                                    if (metaLine.isNotBlank()) {
                                        Text(
                                            text = metaLine,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = NuvioTheme.colors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = if (item.isEnabled) "Attivo" else "Nascosto",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.isEnabled) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextTertiary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val activeEntry = selectedEntryKey?.let { key -> entries.firstOrNull { it.key == key } }
    if (activeEntry != null) {
        val currentIdx = entries.indexOfFirst { it.key == activeEntry.key }.coerceAtLeast(0)
        CatalogEntryActionDialog(
            entry = activeEntry,
            currentIndex = currentIdx,
            totalCount = entries.size,
            showSortOption = showSortOption,
            onToggleEnabled = { onToggleEnabled(activeEntry) },
            onMoveToIndex = { targetIdx ->
                onMoveToPosition(activeEntry.key, targetIdx)
                selectedEntryKey = null
            },
            onSaveAlias = { alias ->
                onRenameAlias(activeEntry.key, alias)
            },
            onSelectSort = onSetSortOrder?.let { cb -> { sort -> cb(activeEntry.key, sort) } },
            onDismiss = { selectedEntryKey = null }
        )
    }
}

@Composable
private fun CatalogEntryActionDialog(
    entry: ManagedCatalogEntry,
    currentIndex: Int,
    totalCount: Int,
    showSortOption: Boolean,
    onToggleEnabled: () -> Unit,
    onMoveToIndex: (Int) -> Unit,
    onSaveAlias: (String) -> Unit,
    onSelectSort: ((String) -> Unit)?,
    onDismiss: () -> Unit
) {
    var targetPos by remember(entry.key, currentIndex) { mutableIntStateOf(currentIndex + 1) }
    var aliasDraft by remember(entry.key, entry.alias) { mutableStateOf(entry.alias.orEmpty()) }

    NuvioDialog(
        onDismiss = onDismiss,
        title = entry.displayName,
        subtitle = "Posizione attuale: #${currentIndex + 1} di $totalCount",
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        LazyColumn(
            modifier = Modifier.heightIn(max = 400.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactActionChip(
                        label = if (entry.isEnabled) "Disattiva" else "Attiva",
                        onClick = onToggleEnabled,
                        modifier = Modifier.weight(1f)
                    )
                    CompactActionChip(
                        label = "In cima (#1)",
                        onClick = { onMoveToIndex(0) },
                        modifier = Modifier.weight(1f)
                    )
                    CompactActionChip(
                        label = "In fondo (#$totalCount)",
                        onClick = { onMoveToIndex((totalCount - 1).coerceAtLeast(0)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Vai alla posizione #$targetPos",
                        style = MaterialTheme.typography.labelLarge,
                        color = NuvioTheme.colors.TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactActionChip("-10", { targetPos = (targetPos - 10).coerceIn(1, totalCount.coerceAtLeast(1)) })
                        CompactActionChip("-1", { targetPos = (targetPos - 1).coerceIn(1, totalCount.coerceAtLeast(1)) })
                        CompactActionChip("+1", { targetPos = (targetPos + 1).coerceIn(1, totalCount.coerceAtLeast(1)) })
                        CompactActionChip("+10", { targetPos = (targetPos + 10).coerceIn(1, totalCount.coerceAtLeast(1)) })
                        CompactActionChip(
                            label = "Sposta a #$targetPos",
                            onClick = { onMoveToIndex((targetPos - 1).coerceIn(0, (totalCount - 1).coerceAtLeast(0))) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Nome personalizzato (alias)",
                        style = MaterialTheme.typography.labelLarge,
                        color = NuvioTheme.colors.TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = aliasDraft,
                            onValueChange = { aliasDraft = it.take(40) },
                            singleLine = true,
                            placeholder = { Text(entry.defaultName, color = NuvioTheme.colors.TextTertiary) },
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = NuvioTheme.colors.TextPrimary,
                                unfocusedTextColor = NuvioTheme.colors.TextPrimary,
                                focusedBorderColor = NuvioTheme.colors.Secondary,
                                unfocusedBorderColor = NuvioTheme.colors.Border
                            )
                        )
                        CompactActionChip("Salva", { onSaveAlias(aliasDraft) })
                        if (!entry.alias.isNullOrBlank()) {
                            CompactActionChip("Reset", {
                                aliasDraft = ""
                                onSaveAlias("")
                            })
                        }
                    }
                }
            }

            if (showSortOption && onSelectSort != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Ordinamento interno del catalogo",
                            style = MaterialTheme.typography.labelLarge,
                            color = NuvioTheme.colors.TextSecondary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(CATALOG_SORT_OPTIONS) { _, (code, label) ->
                                val selected = entry.sortOrder.equals(code, ignoreCase = true)
                                Card(
                                    onClick = { onSelectSort(code) },
                                    colors = CardDefaults.colors(
                                        containerColor = if (selected) NuvioTheme.colors.Secondary.copy(alpha = 0.25f) else NuvioTheme.colors.BackgroundCard,
                                        focusedContainerColor = NuvioTheme.colors.FocusBackground
                                    ),
                                    shape = CardDefaults.shape(RoundedCornerShape(8.dp))
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NuvioTheme.colors.TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.FocusBackground
        ),
        shape = CardDefaults.shape(RoundedCornerShape(8.dp))
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun NavTabOrderDialog(
    currentOrder: List<String>,
    onMoveTab: (tabName: String, availableTabs: List<String>, delta: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultTabs = listOf("Home", "Movies", "Series", "Search", "Library")
    val canonicalByLower = remember { defaultTabs.associateBy { it.lowercase() } }
    val ordered = remember(currentOrder) {
        val normalized = currentOrder.mapNotNull { canonicalByLower[it.trim().lowercase()] }.distinct()
        normalized + defaultTabs.filterNot { it in normalized }
    }
    fun tabLabel(id: String) = when (id.lowercase()) {
        "home" -> "Home"
        "movies" -> "Film"
        "series" -> "Serie TV"
        "search" -> "Cerca"
        "library" -> "Libreria"
        else -> id
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = "Ordine menu laterale",
        subtitle = "Sposta le voci del menu di navigazione in alto o in basso",
        width = 520.dp,
        suppressFirstKeyUp = false
    ) {
        LazyColumn(
            modifier = Modifier.heightIn(max = 340.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(ordered, key = { _, id -> id }) { idx, tabId ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NuvioTheme.colors.BackgroundCard)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "#${idx + 1}  ${tabLabel(tabId)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (idx > 0) {
                        CompactActionChip("▲", { onMoveTab(tabId, ordered, -1) })
                    }
                    if (idx < ordered.lastIndex) {
                        CompactActionChip("▼", { onMoveTab(tabId, ordered, 1) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun ScopedHeroSourcesDialog(
    title: String,
    catalogs: List<CatalogInfo>,
    selectedKeys: Set<String>,
    onToggleKey: (String) -> Unit,
    onDismiss: () -> Unit
) {
    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = "Seleziona i cataloghi da cui pescare il banner Hero (vuoto = automatico)",
        width = 540.dp,
        suppressFirstKeyUp = false
    ) {
        LazyColumn(
            modifier = Modifier.heightIn(max = 340.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(catalogs, key = { _, c -> "hero_${c.key}" }) { _, catalog ->
                SettingsToggleRow(
                    title = catalog.name,
                    subtitle = catalog.addonName,
                    checked = catalog.key in selectedKeys,
                    onToggle = { onToggleKey(catalog.key) }
                )
            }
        }
    }
}
