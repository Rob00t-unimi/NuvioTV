@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.nuvio.tv.R
import com.nuvio.tv.core.util.RegionalReleaseType
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.ui.components.ClassicLayoutPreview
import com.nuvio.tv.ui.components.GridLayoutPreview
import com.nuvio.tv.ui.components.ModernLayoutPreview

@Composable
internal fun LayoutHomeLayoutSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    val firstHomeLayoutFocusRequester = remember { FocusRequester() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsOptionRow(firstHomeLayoutFocusRequester),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        listOf(HomeLayout.MODERN, HomeLayout.GRID, HomeLayout.CLASSIC).forEachIndexed { index, layout ->
            LayoutCard(
                layout = layout,
                isSelected = uiState.selectedLayout == layout,
                onClick = { onEvent(LayoutSettingsEvent.SelectLayout(layout)) },
                modifier = Modifier
                    .weight(1f)
                    .then(if (index == 0) Modifier.focusRequester(firstHomeLayoutFocusRequester) else Modifier)
            )
        }
    }

    if (uiState.selectedLayout == HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_fullscreen_hero_backdrop),
            subtitle = stringResource(R.string.layout_fullscreen_hero_backdrop_sub),
            checked = uiState.modernHeroFullScreenBackdropEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetModernHeroFullScreenBackdropEnabled(!uiState.modernHeroFullScreenBackdropEnabled))
            }
        )
    }

    if (uiState.selectedLayout == HomeLayout.CLASSIC) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_classic_focus_gradient),
            subtitle = stringResource(R.string.layout_classic_focus_gradient_sub),
            checked = uiState.classicFocusGradientEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetClassicFocusGradientEnabled(!uiState.classicFocusGradientEnabled))
            }
        )
    }

    if (uiState.selectedLayout != HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_show_hero),
            subtitle = stringResource(R.string.layout_show_hero_sub),
            checked = uiState.heroSectionEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetHeroSectionEnabled(!uiState.heroSectionEnabled)) }
        )
        if (uiState.heroSectionEnabled && uiState.availableCatalogs.isNotEmpty()) {
            Text(
                text = stringResource(R.string.layout_hero_catalogs),
                style = MaterialTheme.typography.labelLarge,
                color = NuvioTheme.colors.TextSecondary
            )
            Text(
                text = stringResource(R.string.layout_hero_catalogs_sub),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextTertiary
            )
            val firstHeroCatalogFocusRequester = remember { FocusRequester() }
            LazyRow(
                modifier = Modifier.settingsOptionRow(firstHeroCatalogFocusRequester),
                contentPadding = PaddingValues(end = NuvioTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                itemsIndexed(
                    items = uiState.availableCatalogs,
                    key = { _, catalog -> catalog.key }
                ) { catalogIndex, catalog ->
                    CatalogChip(
                        catalogInfo = catalog,
                        isSelected = catalog.key in uiState.heroCatalogKeys,
                        onClick = { onEvent(LayoutSettingsEvent.ToggleHeroCatalog(catalog.key)) },
                        modifier = if (catalogIndex == 0) {
                            Modifier.focusRequester(firstHeroCatalogFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun LayoutHomeContentSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    if (uiState.selectedLayout == HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_poster_labels),
            subtitle = stringResource(R.string.layout_modern_poster_labels_sub),
            checked = uiState.modernPosterLabelsEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetModernPosterLabelsEnabled(!uiState.modernPosterLabelsEnabled)) }
        )
    }
    if (uiState.selectedLayout != HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_poster_labels),
            subtitle = stringResource(R.string.layout_poster_labels_sub),
            checked = uiState.posterLabelsEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetPosterLabelsEnabled(!uiState.posterLabelsEnabled)) }
        )
        SettingsToggleRow(
            title = stringResource(R.string.layout_addon_name),
            subtitle = stringResource(R.string.layout_addon_name_sub),
            checked = uiState.catalogAddonNameEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetCatalogAddonNameEnabled(!uiState.catalogAddonNameEnabled)) }
        )
    }
    SettingsToggleRow(
        title = stringResource(R.string.layout_catalog_type),
        subtitle = stringResource(R.string.layout_catalog_type_sub),
        checked = uiState.catalogTypeSuffixEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetCatalogTypeSuffixEnabled(!uiState.catalogTypeSuffixEnabled)) }
    )
    SettingsToggleRow(
        title = "Raggruppa film in cofanetti / saghe",
        subtitle = "Raggruppa automaticamente trilogie e saghe TMDB in un'unica scheda collezione",
        checked = uiState.groupMoviesByCollection,
        onToggle = { onEvent(LayoutSettingsEvent.SetGroupMoviesByCollection(!uiState.groupMoviesByCollection)) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.layout_hide_unreleased),
        subtitle = stringResource(R.string.layout_hide_unreleased_sub),
        checked = uiState.hideUnreleasedContent,
        onToggle = { onEvent(LayoutSettingsEvent.SetHideUnreleasedContent(!uiState.hideUnreleasedContent)) }
    )
    if (uiState.hideUnreleasedContent) {
        var showCountryDialog by remember { mutableStateOf(false) }
        SettingsActionRow(
            title = stringResource(R.string.layout_hide_unreleased_country),
            subtitle = stringResource(R.string.layout_hide_unreleased_country_sub),
            value = uiState.hideUnreleasedCountry.ifBlank { stringResource(R.string.layout_hide_unreleased_country_global) },
            onClick = { showCountryDialog = true }
        )
        if (showCountryDialog) {
            RegionalCountryPickerDialog(
                currentCountry = uiState.hideUnreleasedCountry,
                onSelectCountry = { code ->
                    onEvent(LayoutSettingsEvent.SetHideUnreleasedCountry(code))
                    showCountryDialog = false
                },
                onDismiss = { showCountryDialog = false }
            )
        }
        if (uiState.hideUnreleasedCountry.isNotBlank()) {
            val nextType = if (uiState.hideUnreleasedReleaseType == RegionalReleaseType.ALL) {
                RegionalReleaseType.DIGITAL_OR_PHYSICAL
            } else {
                RegionalReleaseType.ALL
            }
            val currentTypeLabel = if (uiState.hideUnreleasedReleaseType == RegionalReleaseType.ALL) {
                stringResource(R.string.layout_hide_unreleased_release_type_all)
            } else {
                stringResource(R.string.layout_hide_unreleased_release_type_digital)
            }
            SettingsActionRow(
                title = stringResource(R.string.layout_hide_unreleased_release_type),
                subtitle = stringResource(R.string.layout_hide_unreleased_release_type_sub),
                value = currentTypeLabel,
                onClick = { onEvent(LayoutSettingsEvent.SetHideUnreleasedReleaseType(nextType)) }
            )
        }
    }
    SettingsToggleRow(
        title = stringResource(R.string.layout_overall_ratings),
        subtitle = stringResource(
            if (uiState.homeImdbRatingsVisibility.showRatings) {
                R.string.layout_overall_ratings_sub_on
            } else {
                R.string.layout_overall_ratings_sub_off
            }
        ),
        checked = uiState.homeImdbRatingsVisibility.showRatings,
        onToggle = {
            val visibility = if (uiState.homeImdbRatingsVisibility.showRatings) {
                HomeImdbRatingsVisibility.HIDE_ALL
            } else {
                HomeImdbRatingsVisibility.SHOW_ALL
            }
            onEvent(LayoutSettingsEvent.SetHomeImdbRatingsVisibility(visibility))
        }
    )
    // Classic and Grid only show descriptions in the hero carousel.
    if (uiState.selectedLayout == HomeLayout.MODERN || uiState.heroSectionEnabled) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_hero_description_auto_scroll),
            subtitle = stringResource(R.string.layout_hero_description_auto_scroll_sub),
            checked = uiState.heroDescriptionAutoScrollEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetHeroDescriptionAutoScrollEnabled(!uiState.heroDescriptionAutoScrollEnabled))
            }
        )
    }
}

@Composable
private fun RegionalCountryPickerDialog(
    currentCountry: String,
    onSelectCountry: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(currentCountry) { mutableStateOf(currentCountry) }
    val presets = listOf(
        "" to stringResource(R.string.layout_hide_unreleased_country_global),
        "IT" to "IT - Italia",
        "US" to "US - USA",
        "GB" to "GB - UK",
        "ES" to "ES - España",
        "FR" to "FR - France",
        "DE" to "DE - Deutschland"
    )
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.layout_hide_unreleased_country),
        subtitle = stringResource(R.string.layout_hide_unreleased_country_dialog_hint),
        width = 520.dp,
        suppressFirstKeyUp = false
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { input ->
                        draft = input.uppercase().filter { it in 'A'..'Z' }.take(2)
                    },
                    singleLine = true,
                    placeholder = { Text("IT", color = NuvioTheme.colors.TextTertiary) },
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = NuvioTheme.colors.TextPrimary,
                        unfocusedTextColor = NuvioTheme.colors.TextPrimary,
                        focusedBorderColor = NuvioTheme.colors.Secondary,
                        unfocusedBorderColor = NuvioTheme.colors.Border
                    )
                )
                Card(
                    onClick = { onSelectCountry(draft) },
                    modifier = Modifier.weight(0.6f),
                    colors = CardDefaults.colors(
                        containerColor = NuvioTheme.colors.FocusBackground,
                        focusedContainerColor = NuvioTheme.colors.Secondary
                    ),
                    shape = CardDefaults.shape(RoundedCornerShape(8.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.action_save),
                            color = NuvioTheme.colors.TextPrimary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
            ) {
                itemsIndexed(presets) { _, (code, label) ->
                    val selected = code == currentCountry
                    Card(
                        onClick = { onSelectCountry(code) },
                        colors = CardDefaults.colors(
                            containerColor = if (selected) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground
                        ),
                        shape = CardDefaults.shape(RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = label,
                            color = NuvioTheme.colors.TextPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LayoutSidebarSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    SettingsToggleRow(
        title = stringResource(R.string.layout_modern_sidebar),
        subtitle = stringResource(R.string.layout_modern_sidebar_sub),
        checked = uiState.modernSidebarEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetModernSidebarEnabled(!uiState.modernSidebarEnabled)) }
    )
    if (uiState.modernSidebarEnabled) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            SettingsToggleRow(
                title = stringResource(R.string.layout_modern_sidebar_blur),
                subtitle = stringResource(R.string.layout_modern_sidebar_blur_sub),
                checked = uiState.modernSidebarBlurEnabled,
                onToggle = { onEvent(LayoutSettingsEvent.SetModernSidebarBlurEnabled(!uiState.modernSidebarBlurEnabled)) }
            )
        }
        SettingsToggleRow(
            title = stringResource(R.string.layout_hide_floating_pill),
            subtitle = stringResource(R.string.layout_hide_floating_pill_sub),
            checked = uiState.sidebarCollapsedByDefault,
            onToggle = { onEvent(LayoutSettingsEvent.SetSidebarCollapsed(!uiState.sidebarCollapsedByDefault)) }
        )
    } else {
        SettingsToggleRow(
            title = stringResource(R.string.layout_collapse_sidebar),
            subtitle = stringResource(R.string.layout_collapse_sidebar_sub),
            checked = uiState.sidebarCollapsedByDefault,
            onToggle = { onEvent(LayoutSettingsEvent.SetSidebarCollapsed(!uiState.sidebarCollapsedByDefault)) }
        )
    }
    DiscoverLocationRow(
        selectedLocation = uiState.discoverLocation,
        rememberedLocation = uiState.lastNonOffDiscoverLocation,
        onLocationSelected = { location -> onEvent(LayoutSettingsEvent.SetDiscoverLocation(location)) }
    )
    var showNavOrderDialog by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = "Ordine menu laterale",
        subtitle = "Personalizza l'ordine di Home, Film, Serie TV, Cerca, Libreria e Impostazioni",
        value = "Riordina",
        onClick = { showNavOrderDialog = true }
    )
    if (showNavOrderDialog) {
        NavTabOrderDialog(
            currentOrder = uiState.navTabOrder,
            onMoveTab = { tab, all, delta -> onEvent(LayoutSettingsEvent.MoveNavTab(tab, all, delta)) },
            onDismiss = { showNavOrderDialog = false }
        )
    }

    SettingsToggleRow(
        title = "Mostra scheda Home",
        subtitle = "Attiva o nascondi la sezione Home nel menu laterale",
        checked = uiState.homeTabEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetHomeTabEnabled(!uiState.homeTabEnabled)) }
    )
    if (uiState.homeTabEnabled) {
        SettingsToggleRow(
            title = "Home: Continua a guardare",
            subtitle = "Mostra la riga Continua a guardare nella sezione Home",
            checked = uiState.homeContinueWatchingEnabled,
            onToggle = {
                onEvent(
                    LayoutSettingsEvent.SetScopedContinueWatchingEnabled(
                        com.nuvio.tv.ui.screens.home.HomeTabScope.HOME,
                        !uiState.homeContinueWatchingEnabled
                    )
                )
            }
        )
        ScopedUnifiedCatalogManagerRow(
            title = "Home — Cataloghi e Liste Trakt",
            scope = com.nuvio.tv.ui.screens.home.HomeTabScope.HOME,
            catalogs = uiState.availableCatalogs,
            traktSections = uiState.availableTraktSections,
            orderKeys = uiState.homeCatalogOrderKeys,
            disabledKeys = uiState.homeDisabledCatalogKeys,
            enabledTraktKeys = uiState.homeTraktSectionKeys,
            customTitles = uiState.scopedCustomTitles,
            sortOrders = uiState.scopedCatalogSortOrders,
            onEvent = onEvent
        )
    }

    SettingsToggleRow(
        title = stringResource(R.string.layout_show_movies_tab),
        subtitle = stringResource(R.string.layout_show_movies_tab_sub),
        checked = uiState.moviesTabEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetMoviesTabEnabled(!uiState.moviesTabEnabled)) }
    )
    if (uiState.moviesTabEnabled) {
        SettingsToggleRow(
            title = "${stringResource(R.string.nav_movies)}: ${stringResource(R.string.layout_show_hero)}",
            subtitle = stringResource(R.string.layout_show_hero_sub),
            checked = uiState.moviesHeroSectionEnabled,
            onToggle = {
                onEvent(
                    LayoutSettingsEvent.SetScopedHeroEnabled(
                        com.nuvio.tv.ui.screens.home.HomeTabScope.MOVIES,
                        !uiState.moviesHeroSectionEnabled
                    )
                )
            }
        )
        if (uiState.moviesHeroSectionEnabled) {
            var showMoviesHeroDialog by remember { mutableStateOf(false) }
            val movieCatalogs = uiState.availableCatalogs.filter { it.key.contains("_movie_", ignoreCase = true) }
            SettingsActionRow(
                title = "${stringResource(R.string.nav_movies)}: Sorgenti Hero",
                subtitle = if (uiState.moviesHeroSourceKeys.isEmpty()) "Automatico" else "${uiState.moviesHeroSourceKeys.size} selezionati",
                value = "${uiState.moviesHeroSourceKeys.size}",
                onClick = { showMoviesHeroDialog = true }
            )
            if (showMoviesHeroDialog) {
                ScopedHeroSourcesDialog(
                    title = "${stringResource(R.string.nav_movies)}: Sorgenti Hero",
                    catalogs = movieCatalogs,
                    selectedKeys = uiState.moviesHeroSourceKeys,
                    onToggleKey = { key ->
                        onEvent(LayoutSettingsEvent.ToggleScopedHeroSourceKey(com.nuvio.tv.ui.screens.home.HomeTabScope.MOVIES, key))
                    },
                    onDismiss = { showMoviesHeroDialog = false }
                )
            }
        }
        SettingsToggleRow(
            title = "${stringResource(R.string.nav_movies)}: Continua a guardare",
            subtitle = "Mostra la riga Continua a guardare nella sezione Film",
            checked = uiState.moviesContinueWatchingEnabled,
            onToggle = {
                onEvent(
                    LayoutSettingsEvent.SetScopedContinueWatchingEnabled(
                        com.nuvio.tv.ui.screens.home.HomeTabScope.MOVIES,
                        !uiState.moviesContinueWatchingEnabled
                    )
                )
            }
        )
        ScopedUnifiedCatalogManagerRow(
            title = "${stringResource(R.string.nav_movies)} — Cataloghi e Liste Trakt",
            scope = com.nuvio.tv.ui.screens.home.HomeTabScope.MOVIES,
            catalogs = uiState.availableCatalogs.filter { it.key.contains("_movie_", ignoreCase = true) },
            traktSections = uiState.availableTraktSections.filter {
                it.key != com.nuvio.tv.data.repository.TraktLibraryService.HISTORY_SERIES_KEY
            },
            orderKeys = uiState.moviesCatalogOrderKeys,
            disabledKeys = uiState.moviesDisabledCatalogKeys,
            enabledTraktKeys = uiState.moviesTraktSectionKeys,
            customTitles = uiState.scopedCustomTitles,
            sortOrders = uiState.scopedCatalogSortOrders,
            onEvent = onEvent
        )
    }
    SettingsToggleRow(
        title = stringResource(R.string.layout_show_series_tab),
        subtitle = stringResource(R.string.layout_show_series_tab_sub),
        checked = uiState.seriesTabEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetSeriesTabEnabled(!uiState.seriesTabEnabled)) }
    )
    if (uiState.seriesTabEnabled) {
        SettingsToggleRow(
            title = "${stringResource(R.string.nav_series)}: ${stringResource(R.string.layout_show_hero)}",
            subtitle = stringResource(R.string.layout_show_hero_sub),
            checked = uiState.seriesHeroSectionEnabled,
            onToggle = {
                onEvent(
                    LayoutSettingsEvent.SetScopedHeroEnabled(
                        com.nuvio.tv.ui.screens.home.HomeTabScope.SERIES,
                        !uiState.seriesHeroSectionEnabled
                    )
                )
            }
        )
        if (uiState.seriesHeroSectionEnabled) {
            var showSeriesHeroDialog by remember { mutableStateOf(false) }
            val seriesCatalogs = uiState.availableCatalogs.filter {
                it.key.contains("_series_", ignoreCase = true) || it.key.contains("_tv_", ignoreCase = true)
            }
            SettingsActionRow(
                title = "${stringResource(R.string.nav_series)}: Sorgenti Hero",
                subtitle = if (uiState.seriesHeroSourceKeys.isEmpty()) "Automatico" else "${uiState.seriesHeroSourceKeys.size} selezionati",
                value = "${uiState.seriesHeroSourceKeys.size}",
                onClick = { showSeriesHeroDialog = true }
            )
            if (showSeriesHeroDialog) {
                ScopedHeroSourcesDialog(
                    title = "${stringResource(R.string.nav_series)}: Sorgenti Hero",
                    catalogs = seriesCatalogs,
                    selectedKeys = uiState.seriesHeroSourceKeys,
                    onToggleKey = { key ->
                        onEvent(LayoutSettingsEvent.ToggleScopedHeroSourceKey(com.nuvio.tv.ui.screens.home.HomeTabScope.SERIES, key))
                    },
                    onDismiss = { showSeriesHeroDialog = false }
                )
            }
        }
        SettingsToggleRow(
            title = "${stringResource(R.string.nav_series)}: Continua a guardare",
            subtitle = "Mostra la riga Continua a guardare nella sezione Serie TV",
            checked = uiState.seriesContinueWatchingEnabled,
            onToggle = {
                onEvent(
                    LayoutSettingsEvent.SetScopedContinueWatchingEnabled(
                        com.nuvio.tv.ui.screens.home.HomeTabScope.SERIES,
                        !uiState.seriesContinueWatchingEnabled
                    )
                )
            }
        )
        ScopedUnifiedCatalogManagerRow(
            title = "${stringResource(R.string.nav_series)} — Cataloghi e Liste Trakt",
            scope = com.nuvio.tv.ui.screens.home.HomeTabScope.SERIES,
            catalogs = uiState.availableCatalogs.filter {
                it.key.contains("_series_", ignoreCase = true) || it.key.contains("_tv_", ignoreCase = true)
            },
            traktSections = uiState.availableTraktSections.filter {
                it.key != com.nuvio.tv.data.repository.TraktLibraryService.HISTORY_MOVIES_KEY
            },
            orderKeys = uiState.seriesCatalogOrderKeys,
            disabledKeys = uiState.seriesDisabledCatalogKeys,
            enabledTraktKeys = uiState.seriesTraktSectionKeys,
            customTitles = uiState.scopedCustomTitles,
            sortOrders = uiState.scopedCatalogSortOrders,
            onEvent = onEvent
        )
    }

    if (uiState.availableTraktSections.isNotEmpty()) {
        var showLibraryTraktDialog by remember { mutableStateOf(false) }
        val libEntries = remember(
            uiState.availableTraktSections,
            uiState.libraryTraktOrderKeys,
            uiState.libraryTraktHiddenKeys,
            uiState.libraryTraktCustomNames
        ) {
            val byKey = uiState.availableTraktSections.associateBy { it.key }
            val orderedKeys = uiState.libraryTraktOrderKeys.filter { it in byKey } +
                uiState.availableTraktSections.map { it.key }.filterNot { it in uiState.libraryTraktOrderKeys }
            orderedKeys.mapNotNull { key ->
                val sec = byKey[key] ?: return@mapNotNull null
                ManagedCatalogEntry(
                    key = key,
                    defaultName = sec.name,
                    alias = uiState.libraryTraktCustomNames[key],
                    subtitle = sec.addonName,
                    isTrakt = true,
                    isEnabled = key !in uiState.libraryTraktHiddenKeys
                )
            }
        }
        val activeCount = libEntries.count { it.isEnabled }
        SettingsActionRow(
            title = "Libreria — Liste Trakt (Ordine, Visibilità, Alias)",
            subtitle = "$activeCount / ${libEntries.size} visibili in Libreria",
            value = "Gestisci",
            onClick = { showLibraryTraktDialog = true }
        )
        if (showLibraryTraktDialog) {
            FastCatalogManagerDialog(
                title = "Libreria — Liste Trakt",
                entries = libEntries,
                showSortOption = false,
                onToggleEnabled = { entry -> onEvent(LayoutSettingsEvent.ToggleLibraryTraktHidden(entry.key)) },
                onMoveToPosition = { key, targetIndex ->
                    onEvent(LayoutSettingsEvent.MoveLibraryTraktListToPosition(key, libEntries.map { it.key }, targetIndex))
                },
                onRenameAlias = { key, alias -> onEvent(LayoutSettingsEvent.SetLibraryTraktCustomName(key, alias)) },
                onDismiss = { showLibraryTraktDialog = false }
            )
        }
    }
}

@Composable
private fun ScopedUnifiedCatalogManagerRow(
    title: String,
    scope: com.nuvio.tv.ui.screens.home.HomeTabScope,
    catalogs: List<CatalogInfo>,
    traktSections: List<CatalogInfo>,
    orderKeys: List<String>,
    disabledKeys: Set<String>,
    enabledTraktKeys: Set<String>,
    customTitles: Map<String, String>,
    sortOrders: Map<String, String>,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    var dialogOpen by remember(scope) { mutableStateOf(false) }
    val entries = remember(catalogs, traktSections, orderKeys, disabledKeys, enabledTraktKeys, customTitles, sortOrders, scope) {
        val raw = buildList {
            catalogs.forEach { cat ->
                val sortKey = "${scope.name}|${cat.key}"
                add(
                    ManagedCatalogEntry(
                        key = cat.key,
                        defaultName = cat.name,
                        alias = customTitles[cat.key],
                        subtitle = cat.addonName,
                        isTrakt = false,
                        isEnabled = cat.key !in disabledKeys,
                        sortOrder = sortOrders[sortKey] ?: "DEFAULT"
                    )
                )
            }
            traktSections.forEach { sec ->
                val rowKey = "trakt:${sec.key}"
                val sortKey = "${scope.name}|$rowKey"
                add(
                    ManagedCatalogEntry(
                        key = rowKey,
                        defaultName = sec.name,
                        alias = customTitles[rowKey] ?: customTitles[sec.key],
                        subtitle = sec.addonName,
                        isTrakt = true,
                        isEnabled = sec.key in enabledTraktKeys,
                        sortOrder = sortOrders[sortKey] ?: "DEFAULT"
                    )
                )
            }
        }
        val byKey = raw.associateBy { it.key }
        val orderedKeys = orderKeys.filter { it in byKey } + raw.map { it.key }.filterNot { it in orderKeys }
        orderedKeys.mapNotNull { byKey[it] }
    }
    if (entries.isEmpty()) return
    val activeCount = entries.count { it.isEnabled }
    SettingsActionRow(
        title = title,
        subtitle = "$activeCount / ${entries.size} attivi • Ordine, Alias e Ordinamento",
        value = "Gestisci",
        onClick = { dialogOpen = true }
    )
    if (dialogOpen) {
        FastCatalogManagerDialog(
            title = title,
            entries = entries,
            showSortOption = true,
            onToggleEnabled = { entry ->
                if (entry.isTrakt) {
                    val rawTraktKey = entry.key.removePrefix("trakt:")
                    onEvent(LayoutSettingsEvent.ToggleScopedTraktSectionKey(scope, rawTraktKey))
                } else {
                    onEvent(LayoutSettingsEvent.ToggleScopedCatalogKey(scope, entry.key))
                }
            },
            onMoveToPosition = { key, targetIndex ->
                onEvent(LayoutSettingsEvent.MoveScopedCatalogToPosition(scope, key, entries.map { it.key }, targetIndex))
            },
            onRenameAlias = { key, alias -> onEvent(LayoutSettingsEvent.SetScopedCustomTitle(key, alias)) },
            onSetSortOrder = { key, sort -> onEvent(LayoutSettingsEvent.SetScopedCatalogSortOrder(scope, key, sort)) },
            onDismiss = { dialogOpen = false }
        )
    }
}

@Composable
private fun ScopedTraktSectionsConfigRow(
    title: String,
    sections: List<CatalogInfo>,
    selectedKeys: Set<String>,
    onToggleSection: (String) -> Unit
) {
    if (sections.isEmpty()) return
    var dialogOpen by remember { mutableStateOf(false) }
    val selectedCount = sections.count { it.key in selectedKeys }
    SettingsActionRow(
        title = title,
        subtitle = "${selectedCount}/${sections.size}",
        value = "$selectedCount",
        onClick = { dialogOpen = true }
    )
    if (dialogOpen) {
        NuvioDialog(
            onDismiss = { dialogOpen = false },
            title = title,
            width = 520.dp,
            suppressFirstKeyUp = false
        ) {
            LazyColumn(
                modifier = Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(sections, key = { _, item -> "trakt_sec_${item.key}" }) { _, item ->
                    val enabled = item.key in selectedKeys
                    SettingsToggleRow(
                        title = item.name,
                        subtitle = item.addonName,
                        checked = enabled,
                        onToggle = { onToggleSection(item.key) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScopedCatalogsConfigRow(
    title: String,
    scope: com.nuvio.tv.ui.screens.home.HomeTabScope,
    catalogs: List<CatalogInfo>,
    disabledKeys: Set<String>,
    onToggleCatalog: (String) -> Unit
) {
    if (catalogs.isEmpty()) return
    var showDialog by remember(scope) { mutableStateOf(false) }
    val enabledCount = catalogs.count { it.key !in disabledKeys }
    SettingsActionRow(
        title = title,
        subtitle = "$enabledCount / ${catalogs.size}",
        onClick = { showDialog = true }
    )
    if (showDialog) {
        NuvioDialog(
            onDismiss = { showDialog = false },
            title = title,
            width = 540.dp,
            suppressFirstKeyUp = false
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                catalogs.take(12).forEach { catalog ->
                    val enabled = catalog.key !in disabledKeys
                    SettingsToggleRow(
                        title = catalog.name,
                        subtitle = catalog.addonName,
                        checked = enabled,
                        onToggle = { onToggleCatalog(catalog.key) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LayoutCard(
    layout: HomeLayout,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val animatePreview = isSelected || isFocused

    Card(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                }
            }
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.Background,
            focusedContainerColor = NuvioTheme.colors.Background
        ),
        border = CardDefaults.border(
            border = if (isSelected) Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.hairline),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            ) else Border.None,
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(SettingsSecondaryCardRadius)),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                when (layout) {
                    HomeLayout.CLASSIC -> ClassicLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                    HomeLayout.GRID -> GridLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                    HomeLayout.MODERN -> ModernLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = NuvioTheme.colors.FocusRing,
                        modifier = Modifier
                            .size(NuvioTheme.spacing.lg)
                            .padding(end = 6.dp)
                    )
                }
                Text(
                    text = when (layout) {
                        HomeLayout.CLASSIC -> stringResource(R.string.layout_classic)
                        HomeLayout.GRID -> stringResource(R.string.layout_grid)
                        HomeLayout.MODERN -> stringResource(R.string.layout_modern)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected || isFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun CatalogChip(
    catalogInfo: CatalogInfo,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsChoiceChip(
        modifier = modifier,
        label = catalogInfo.name,
        selected = isSelected,
        onClick = onClick,
        multiSelect = true
    )
}

@Composable
private fun DiscoverLocationRow(
    selectedLocation: DiscoverLocation,
    rememberedLocation: DiscoverLocation,
    onLocationSelected: (DiscoverLocation) -> Unit
) {
    val sectionEnabled = selectedLocation != DiscoverLocation.OFF
    var dialogOpen by remember { mutableStateOf(false) }

    SettingsToggleRow(
        title = stringResource(R.string.layout_show_discover),
        subtitle = stringResource(R.string.layout_show_discover_sub),
        checked = sectionEnabled,
        onToggle = {
            onLocationSelected(
                when (selectedLocation) {
                    DiscoverLocation.OFF -> rememberedLocation
                    DiscoverLocation.IN_SEARCH,
                    DiscoverLocation.IN_SIDEBAR -> DiscoverLocation.OFF
                }
            )
        }
    )
    if (sectionEnabled) {
        val currentLabel = when (selectedLocation) {
            DiscoverLocation.IN_SIDEBAR -> stringResource(R.string.layout_discover_location_in_sidebar)
            DiscoverLocation.IN_SEARCH -> stringResource(R.string.layout_discover_location_in_search)
            DiscoverLocation.OFF -> ""
        }
        SettingsActionRow(
            title = stringResource(R.string.layout_discover_location_action),
            subtitle = null,
            value = currentLabel,
            onClick = { dialogOpen = true }
        )
    }

    if (dialogOpen) {
        DiscoverLocationDialog(
            selectedLocation = selectedLocation,
            onLocationSelected = { location ->
                onLocationSelected(location)
                dialogOpen = false
            },
            onDismiss = { dialogOpen = false }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscoverLocationDialog(
    selectedLocation: DiscoverLocation,
    onLocationSelected: (DiscoverLocation) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        SettingsPickerOption(
            DiscoverLocation.IN_SEARCH,
            stringResource(R.string.layout_discover_location_in_search),
            stringResource(R.string.layout_discover_location_in_search_desc)
        ),
        SettingsPickerOption(
            DiscoverLocation.IN_SIDEBAR,
            stringResource(R.string.layout_discover_location_in_sidebar),
            stringResource(R.string.layout_discover_location_in_sidebar_desc)
        )
    )

    val effectiveSelected = if (selectedLocation == DiscoverLocation.OFF) {
        DiscoverLocation.IN_SEARCH
    } else {
        selectedLocation
    }

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.layout_discover_location_dialog_title),
        options = options,
        selectedValue = effectiveSelected,
        onOptionSelected = onLocationSelected,
        onDismiss = onDismiss,
        width = 460.dp,
        maxHeight = 320.dp
    )
}
