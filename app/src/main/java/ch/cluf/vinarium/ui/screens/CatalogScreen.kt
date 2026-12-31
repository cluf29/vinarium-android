package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.BottleFilter
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.WineWithProducer
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.WineColorDot
import ch.cluf.vinarium.ui.components.Pill
import ch.cluf.vinarium.ui.format.wineColorLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CatalogScreen(
    container: AppContainer,
    nav: AppNav,
    showProducers: Boolean,
    onShowProducersChange: (Boolean) -> Unit,
) {
    val repository = container.repository
    var wines by remember { mutableStateOf<List<WineWithProducer>>(emptyList()) }
    var producers by remember { mutableStateOf<List<Producer>>(emptyList()) }
    var stockByWine by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var loaded by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey) {
        val result = withContext(Dispatchers.IO) {
            val wineList = repository.listWinesWithProducer()
            val producerList = repository.listProducers()
            val stock = repository.listBottles(BottleFilter(status = BottleStatus.IN_STORAGE))
                .groupingBy { it.wine.id }
                .eachCount()
            Triple(wineList, producerList, stock)
        }
        wines = result.first
        producers = result.second
        stockByWine = result.third
        loaded = true
    }

    SecondaryScaffold(
        title = stringResource(R.string.catalog_title),
        onBack = { nav.pop() },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (showProducers) {
                        nav.push(Dest.EditProducer(null))
                    } else {
                        nav.push(Dest.AddWizard())
                    }
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (showProducers) R.string.catalog_add_producer else R.string.catalog_add_wine,
                    ),
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !showProducers,
                    onClick = { onShowProducersChange(false) },
                    label = { Text(stringResource(R.string.catalog_wines)) },
                )
                FilterChip(
                    selected = showProducers,
                    onClick = { onShowProducersChange(true) },
                    label = { Text(stringResource(R.string.catalog_producers)) },
                )
            }

            when {
                !loaded -> LoadingState()
                showProducers -> {
                    if (producers.isEmpty()) {
                        EmptyState(title = stringResource(R.string.catalog_producers_empty))
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(producers, key = { it.id }) { producer ->
                                Card(
                                    onClick = { nav.push(Dest.EditProducer(producer.id)) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(
                                            text = producer.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val details = listOfNotNull(
                                            producer.region?.takeIf { it.isNotBlank() },
                                            producer.country?.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                        if (details.isNotEmpty()) {
                                            Text(
                                                text = details,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                wines.isEmpty() -> {
                    EmptyState(title = stringResource(R.string.catalog_wines_empty))
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(wines, key = { it.wine.id }) { item ->
                            Card(
                                onClick = { nav.push(Dest.WineDetail(item.wine.id)) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WineColorDot(color = item.wine.color, size = 14)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.wine.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${item.producerName} · ${wineColorLabel(item.wine.color)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Pill(
                                        text = stringResource(
                                            R.string.catalog_stock_count,
                                            stockByWine[item.wine.id] ?: 0,
                                        ),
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
