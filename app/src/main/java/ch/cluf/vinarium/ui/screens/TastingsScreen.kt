package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.TastingStats
import ch.cluf.vinarium.data.model.TastingDetail
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.MainTab
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.LocalPhoto
import ch.cluf.vinarium.ui.components.RatingBadge
import ch.cluf.vinarium.ui.components.StatTile
import ch.cluf.vinarium.ui.format.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class TastingsData(
    val stats: TastingStats?,
    val tastings: List<TastingDetail>,
    val thumbnails: Map<Long, File>,
)

@Composable
fun TastingsScreen(container: AppContainer, nav: AppNav) {
    val repository = container.repository
    val photoStore = container.photoStore
    var data by remember { mutableStateOf<TastingsData?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            val tastings = repository.listTastings()
            val thumbnails = tastings.mapNotNull { detail ->
                val firstPath = repository.tastingPhotoPaths(detail.tastingId).firstOrNull()
                    ?: return@mapNotNull null
                val file = runCatching { photoStore.resolve(firstPath) }.getOrNull()
                    ?.takeIf { it.isFile }
                    ?: return@mapNotNull null
                detail.tastingId to file
            }.toMap()
            TastingsData(
                stats = repository.tastingStats(),
                tastings = tastings,
                thumbnails = thumbnails,
            )
        }
        data = result
        loaded = true
    }

    if (!loaded) {
        LoadingState()
        return
    }
    val current = data ?: TastingsData(null, emptyList(), emptyMap())

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.tastings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            item {
                TastingStatsCard(current.stats)
            }
            if (current.tastings.isEmpty()) {
                item {
                    EmptyState(
                        title = stringResource(R.string.tastings_empty_title),
                        subtitle = stringResource(R.string.tastings_empty_body),
                        actionLabel = stringResource(R.string.nav_inventory),
                        onAction = { nav.switchTab(MainTab.INVENTORY) },
                    )
                }
            } else {
                items(current.tastings, key = { it.tastingId }) { detail ->
                    TastingCard(
                        detail = detail,
                        thumbnail = current.thumbnails[detail.tastingId],
                        onClick = { nav.push(Dest.TastingDetail(detail.tastingId)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TastingStatsCard(stats: TastingStats?) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatTile(
                    value = stats?.countCurrentYear?.toString() ?: Formatters.NO_VALUE,
                    label = stringResource(R.string.tastings_stat_year),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = stats?.countCurrentMonth?.toString() ?: Formatters.NO_VALUE,
                    label = stringResource(R.string.tastings_stat_month),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = stats?.totalCount?.toString() ?: Formatters.NO_VALUE,
                    label = stringResource(R.string.tastings_stat_total),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = Formatters.formatRating(stats?.avgRating),
                    label = stringResource(R.string.tastings_stat_avg),
                    modifier = Modifier.weight(1f),
                )
            }
            val best = stats?.best
            if (best != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.tastings_stat_best,
                        best.wineName,
                        Formatters.formatRating(best.rating),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TastingCard(
    detail: TastingDetail,
    thumbnail: File?,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (thumbnail != null) {
                LocalPhoto(
                    file = thumbnail,
                    contentDescription = stringResource(R.string.cd_photo),
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    maxDimension = 256,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = detail.wineName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    RatingBadge(rating = detail.rating)
                }
                Text(
                    text = stringResource(
                        R.string.wine_producer_year,
                        detail.producerName,
                        detail.year,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = Formatters.formatDateTime(detail.tasting.tastedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                detail.tasting.occasion?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                detail.tasting.notes?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
