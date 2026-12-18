package com.nuvio.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.tmdb.MovieCollectionSummary
import com.nuvio.tv.ui.theme.NuvioTheme
import java.util.Locale

data class CollectionModalMovie(
    val id: String,
    val title: String,
    val posterUrl: String?,
    val year: Int?,
    val imdbRating: Float?,
    val watched: Boolean,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MovieCollectionModal(
    summary: MovieCollectionSummary,
    movies: List<CollectionModalMovie>,
    onMovieClick: (CollectionModalMovie) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocusRequester = remember { FocusRequester() }
    val years = remember(movies) { movies.mapNotNull { it.year }.sorted() }
    val yearRange = when {
        years.isEmpty() -> null
        years.first() == years.last() -> years.first().toString()
        else -> "${years.first()}–${years.last()}"
    }
    val ratings = remember(movies) { movies.mapNotNull { it.imdbRating?.takeIf { r -> r > 0f } } }
    val avgRating = ratings.takeIf { it.isNotEmpty() }?.average()
    val watchedCount = remember(movies) { movies.count { it.watched } }
    val progress = if (movies.isEmpty()) 0f else watchedCount.toFloat() / movies.size.toFloat()

    val metaLine = buildList {
        add("${movies.size} film")
        yearRange?.let(::add)
        avgRating?.let { add(String.format(Locale.US, "★ %.1f", it)) }
        if (watchedCount > 0) add("$watchedCount/${movies.size} visti")
    }.joinToString("  •  ")

    LaunchedEffect(movies.firstOrNull()?.id) {
        if (movies.isNotEmpty()) {
            runCatching { firstFocusRequester.requestFocus() }
        }
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = "",
        width = 820.dp,
        usePlatformDefaultWidth = false,
        contentPadding = 0.dp,
        contentSpacing = 0.dp,
        backgroundContent = {
            if (!summary.backdropUrl.isNullOrBlank()) {
                AsyncImage(
                    model = summary.backdropUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC0D0E12),
                                Color(0xF00D0E12),
                                Color(0xFF0D0E12),
                            ),
                        ),
                    ),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!summary.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = summary.posterUrl,
                        contentDescription = summary.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(86.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "COFANETTO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0D0E12),
                        modifier = Modifier
                            .background(Color(0xFFF59E0B), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                    Text(
                        text = summary.name,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.16f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(Color(0xFF10B981)),
                        )
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                itemsIndexed(movies, key = { _, m -> m.id }) { index, movie ->
                    Column(
                        modifier = Modifier.width(126.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            onClick = { onMovieClick(movie) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .then(
                                    if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier,
                                ),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f),
                            border = ClickableSurfaceDefaults.border(
                                focusedBorder = Border(BorderStroke(2.5.dp, Color.White), shape = RoundedCornerShape(10.dp)),
                            ),
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF1C1F26))) {
                                if (!movie.posterUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = movie.posterUrl,
                                        contentDescription = movie.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                if (movie.watched) {
                                    Text(
                                        text = "✓",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0D0E12),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .background(Color(0xFF10B981), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = movie.title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = NuvioTheme.colors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = listOfNotNull(
                            movie.year?.toString(),
                            movie.imdbRating?.takeIf { it > 0f }?.let { String.format(Locale.US, "★ %.1f", it) },
                        ).joinToString(" • ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = NuvioTheme.colors.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}
