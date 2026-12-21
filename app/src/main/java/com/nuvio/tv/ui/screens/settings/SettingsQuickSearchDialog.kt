@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

internal enum class QuickSearchAction {
    OPEN_TMDB,
    OPEN_DEBRID,
    OPEN_USENET,
    OPEN_MDBLIST,
    OPEN_PLUGINS,
    OPEN_ADDONS,
    OPEN_LAYOUT,
    OPEN_PLAYBACK,
    OPEN_TRACKING,
    OPEN_ACCOUNT,
    OPEN_PROFILES,
    OPEN_APPEARANCE,
    OPEN_ADVANCED,
    OPEN_ABOUT
}

private data class QuickSearchItem(
    val title: String,
    val sectionLabel: String,
    val keywords: String,
    val action: QuickSearchAction
)

private val QUICK_SEARCH_ITEMS = listOf(
    QuickSearchItem(
        title = "Chiave API TMDB (v3) e metadati",
        sectionLabel = "Servizi → TMDB",
        keywords = "tmdb api key chiave token itastream cofanetti uscite regionali metadati lingua",
        action = QuickSearchAction.OPEN_TMDB
    ),
    QuickSearchItem(
        title = "Ordine menu laterale e scheda Home",
        sectionLabel = "Home, Menu e Cataloghi",
        keywords = "menu laterale sidebar ordine home film serie tv nascondi mostra schede",
        action = QuickSearchAction.OPEN_LAYOUT
    ),
    QuickSearchItem(
        title = "Cataloghi, liste Trakt, alias e ordinamento",
        sectionLabel = "Home, Menu e Cataloghi",
        keywords = "cataloghi liste trakt alias rinomina ordine posizione hero continua a guardare libreria",
        action = QuickSearchAction.OPEN_LAYOUT
    ),
    QuickSearchItem(
        title = "Raggruppa film in cofanetti / saghe",
        sectionLabel = "Home, Menu e Cataloghi",
        keywords = "cofanetti saghe trilogie collezioni tmdb raggruppa film",
        action = QuickSearchAction.OPEN_LAYOUT
    ),
    QuickSearchItem(
        title = "Smart Auto-Play e Fallback P2P / HTTP",
        sectionLabel = "Riproduzione e Auto-Play",
        keywords = "smart autoplay bilanciato http veloce massima qualita fallback buffering torrent player",
        action = QuickSearchAction.OPEN_PLAYBACK
    ),
    QuickSearchItem(
        title = "Plugin e ItaStream",
        sectionLabel = "Addon, Plugin e Fonti",
        keywords = "plugin itastream streamingcommunity easystreams provider test repository",
        action = QuickSearchAction.OPEN_PLUGINS
    ),
    QuickSearchItem(
        title = "Addon e sorgenti cataloghi",
        sectionLabel = "Addon, Plugin e Fonti",
        keywords = "addon stremio cinemeta cataloghi installa rimuovi",
        action = QuickSearchAction.OPEN_ADDONS
    ),
    QuickSearchItem(
        title = "Trakt e Simkl (Cronologia e Watchlist)",
        sectionLabel = "Servizi → Trakt e Simkl",
        keywords = "trakt simkl login scrobble cronologia watchlist liste",
        action = QuickSearchAction.OPEN_TRACKING
    ),
    QuickSearchItem(
        title = "Account, QR Login e Sync Supabase",
        sectionLabel = "Account e Sync",
        keywords = "account login qr email password sync supabase cloud backup",
        action = QuickSearchAction.OPEN_ACCOUNT
    ),
    QuickSearchItem(
        title = "Tema, Colori e Stile interfaccia",
        sectionLabel = "Tema e Colori",
        keywords = "tema colori accento scuro aspetto horizon classic",
        action = QuickSearchAction.OPEN_APPEARANCE
    ),
    QuickSearchItem(
        title = "Servizi Debrid (Real-Debrid, TorBox, ecc.)",
        sectionLabel = "Servizi → Debrid",
        keywords = "debrid realdebrid torbox alldebrid premiumize",
        action = QuickSearchAction.OPEN_DEBRID
    ),
    QuickSearchItem(
        title = "Usenet integrato",
        sectionLabel = "Servizi → Usenet",
        keywords = "usenet nzb indexer",
        action = QuickSearchAction.OPEN_USENET
    ),
    QuickSearchItem(
        title = "MDBList e valutazioni",
        sectionLabel = "Servizi → MDBList",
        keywords = "mdblist imdb valutazioni voti ratings",
        action = QuickSearchAction.OPEN_MDBLIST
    ),
    QuickSearchItem(
        title = "Profili utente",
        sectionLabel = "Profili",
        keywords = "profili utente avatar cambia profilo",
        action = QuickSearchAction.OPEN_PROFILES
    ),
    QuickSearchItem(
        title = "Rete, Cache e Impostazioni di sistema",
        sectionLabel = "Rete e Sistema",
        keywords = "rete cache dns sistema avanzate buffer",
        action = QuickSearchAction.OPEN_ADVANCED
    ),
    QuickSearchItem(
        title = "Informazioni app e versione",
        sectionLabel = "Informazioni",
        keywords = "info versione licenze about",
        action = QuickSearchAction.OPEN_ABOUT
    )
)

@Composable
internal fun SettingsQuickSearchDialog(
    onSelectAction: (QuickSearchAction) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) {
            QUICK_SEARCH_ITEMS
        } else {
            QUICK_SEARCH_ITEMS.filter { item ->
                val haystack = "${item.title} ${item.sectionLabel} ${item.keywords}".lowercase()
                tokens.all { it in haystack }
            }
        }
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = "Cerca nelle impostazioni",
        subtitle = "Scrivi una parola chiave (es. TMDB, ItaStream, Cofanetti, Auto-Play, Menu) o scegli una scorciatoia",
        width = 620.dp,
        suppressFirstKeyUp = false
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Cerca impostazione…",
                        color = NuvioTheme.colors.TextTertiary
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = NuvioTheme.colors.TextPrimary,
                    unfocusedTextColor = NuvioTheme.colors.TextPrimary,
                    focusedBorderColor = NuvioTheme.colors.Secondary,
                    unfocusedBorderColor = NuvioTheme.colors.Border
                )
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.title }) { item ->
                    Card(
                        onClick = { onSelectAction(item.action) },
                        colors = CardDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground
                        ),
                        shape = CardDefaults.shape(RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                    color = NuvioTheme.colors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.sectionLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NuvioTheme.colors.Secondary,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = "›",
                                style = MaterialTheme.typography.titleMedium,
                                color = NuvioTheme.colors.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
