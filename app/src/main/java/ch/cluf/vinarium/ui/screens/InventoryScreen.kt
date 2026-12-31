package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.BottleFilter
import ch.cluf.vinarium.core.BottleSort
import ch.cluf.vinarium.core.DashboardStats
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.BottleCard
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.StatTile
import ch.cluf.vinarium.ui.format.Formatters
import ch.cluf.vinarium.ui.format.bottleSortLabel
import ch.cluf.vinarium.ui.format.bottleStatusLabel
import ch.cluf.vinarium.ui.format.wineColorLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun InventoryScreen(container: AppContainer, nav: AppNav) {
    val repository = container.repository
    val currentYear = remember { LocalDate.now().year }

    var stats by remember { mutableStateOf<DashboardStats?>(null) }
    var bottles by remember { mutableStateOf<List<BottleDetail>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<BottleStatus?>(null) }
    var colorFilter by remember { mutableStateOf<WineColor?>(null) }
    var drinkBefore by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(BottleSort.RECENT_PURCHASE) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(query, statusFilter, colorFilter, drinkBefore, sort) {
        val result = withContext(Dispatchers.IO) {
            val filter = BottleFilter(
                status = statusFilter,
                color = colorFilter,
                drinkBeforeYear = if (drinkBefore) currentYear else null,
                query = query.takeIf { it.isNotBlank() },
            )
            repository.listBottles(filter, sort) to repository.dashboardStats()
        }
        bottles = result.first
        stats = result.second
        loaded = true
    }

    val hasActiveFilters = query.isNotBlank() || statusFilter != null || colorFilter != null || drinkBefore

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.inventory_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { nav.push(Dest.Catalog) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.inventory_catalog))
                    }
                }
            }

            item {
                StatsCard(stats = stats)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.inventory_search_hint)) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                            )
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = stringResource(R.string.action_clear),
                                    )
                                }
                            }
                        },
                        singleLine = true,
                    )
                    FilledTonalIconButton(
                        onClick = { nav.push(Dest.Scan) },
                        modifier = Modifier.width(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_scan),
                            contentDescription = stringResource(R.string.action_scan),
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text(stringResource(R.string.status_all)) },
                    )
                    BottleStatus.ALL.forEach { status ->
                        FilterChip(
                            selected = statusFilter == status,
                            onClick = { statusFilter = status },
                            label = { Text(bottleStatusLabel(status)) },
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = colorFilter == null,
                        onClick = { colorFilter = null },
                        label = { Text(stringResource(R.string.inventory_filter_all_colors)) },
                    )
                    WineColor.ALL.forEach { color ->
                        FilterChip(
                            selected = colorFilter == color,
                            onClick = { colorFilter = color },
                            label = { Text(wineColorLabel(color)) },
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = drinkBefore,
                        onClick = { drinkBefore = !drinkBefore },
                        label = { Text(stringResource(R.string.inventory_drink_before, currentYear)) },
                    )
                    Box {
                        OutlinedButton(
                            onClick = { sortMenuOpen = true },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                stringResource(
                                    R.string.inventory_sort,
                                    bottleSortLabel(sort),
                                ),
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_down),
                                contentDescription = stringResource(R.string.cd_sort),
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                        ) {
                            BottleSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(bottleSortLabel(option)) },
                                    onClick = {
                                        sort = option
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            when {
                !loaded -> item { LoadingState(modifier = Modifier.fillMaxWidth().padding(32.dp)) }
                bottles.isEmpty() && !hasActiveFilters -> item {
                    EmptyState(
                        title = stringResource(R.string.inventory_empty_title),
                        subtitle = stringResource(R.string.inventory_empty_body),
                        actionLabel = stringResource(R.string.action_add),
                        onAction = { nav.push(Dest.AddWizard()) },
                    )
                }
                bottles.isEmpty() -> item {
                    EmptyState(
                        title = stringResource(R.string.inventory_no_results_title),
                        subtitle = stringResource(R.string.inventory_no_results_body),
                    )
                }
                else -> items(bottles, key = { it.bottleId }) { detail ->
                    BottleCard(
                        detail = detail,
                        onClick = { nav.push(Dest.BottleDetail(detail.bottleId)) },
                        currentYear = currentYear,
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { nav.push(Dest.AddWizard()) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_add))
        }
    }
}

@Composable
private fun StatsCard(stats: DashboardStats?) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            StatTile(
                value = stats?.inStorageCount?.toString() ?: Formatters.NO_VALUE,
                label = stringResource(R.string.inventory_stat_in_stock),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                value = stats?.toDrinkSoonCount?.toString() ?: Formatters.NO_VALUE,
                label = stringResource(R.string.inventory_stat_soon),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                value = stats?.tastingCount?.toString() ?: Formatters.NO_VALUE,
                label = stringResource(R.string.inventory_stat_tastings),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                value = Formatters.formatRating(stats?.avgTastingRating),
                label = stringResource(R.string.inventory_stat_avg),
                modifier = Modifier.weight(1f),
            )
        }
    }
}
