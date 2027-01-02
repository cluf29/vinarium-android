package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.DrinkWindow
import ch.cluf.vinarium.core.ShareText
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.Wine
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.DetailLine
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.OutlinedAccentButton
import ch.cluf.vinarium.ui.components.Pill
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.SectionTitle
import ch.cluf.vinarium.ui.components.WineColorDot
import ch.cluf.vinarium.ui.components.rememberShareLabels
import ch.cluf.vinarium.ui.components.rememberShareLocale
import ch.cluf.vinarium.ui.components.shareTextIntent
import ch.cluf.vinarium.ui.format.Formatters
import ch.cluf.vinarium.ui.format.bottleLocationLabel
import ch.cluf.vinarium.ui.format.bottleStatusLabel
import ch.cluf.vinarium.ui.format.drinkStatusLabel
import ch.cluf.vinarium.ui.format.drinkWindowLabel
import ch.cluf.vinarium.ui.format.wineColorLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class WineData(
    val wine: Wine,
    val producer: Producer?,
    val vintages: List<Vintage>,
    val bottles: List<BottleDetail>,
)

@Composable
fun WineDetailScreen(container: AppContainer, nav: AppNav, wineId: Long) {
    val repository = container.repository
    val context = LocalContext.current
    val currentYear = remember { LocalDate.now().year }
    val shareLabels = rememberShareLabels()
    val shareLocale = rememberShareLocale()
    val shareChooserTitle = stringResource(R.string.share_chooser)
    var data by remember { mutableStateOf<WineData?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(wineId) {
        val result = withContext(Dispatchers.IO) {
            val wine = repository.getWine(wineId) ?: return@withContext null
            val producer = repository.getProducer(wine.producerId)
            val vintages = repository.listVintages(wine.id)
            val bottles = repository.listBottles().filter { it.wine.id == wine.id }
            WineData(wine, producer, vintages, bottles)
        }
        data = result
        loaded = true
    }

    val current = data
    SecondaryScaffold(
        title = current?.wine?.name ?: stringResource(R.string.wine_detail_title),
        onBack = { nav.pop() },
        actions = {
            if (current != null) {
                IconButton(onClick = { nav.push(Dest.EditWine(current.wine.id)) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.action_edit_wine),
                    )
                }
            }
        },
    ) { padding ->
        when {
            !loaded -> LoadingState(Modifier.padding(padding))
            current == null -> Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(title = stringResource(R.string.wine_not_found))
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val colorLabel = wineColorLabel(current.wine.color)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WineColorDot(color = current.wine.color, size = 16)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = current.wine.name,
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    text = current.producer?.name.orEmpty(),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill(text = colorLabel)
                            current.wine.appellation?.takeIf { it.isNotBlank() }?.let {
                                Pill(text = it)
                            }
                        }
                        DetailLine(
                            label = stringResource(R.string.label_barcode),
                            value = current.wine.barcode,
                        )
                        DetailLine(
                            label = stringResource(R.string.label_notes),
                            value = current.wine.notes,
                        )
                        if (current.producer != null) {
                            DetailLine(
                                label = stringResource(R.string.label_producer),
                                value = listOfNotNull(
                                    current.producer.country,
                                    current.producer.region,
                                    current.producer.website,
                                ).joinToString(" · ").ifBlank { current.producer.name },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedAccentButton(
                                text = stringResource(R.string.action_edit_wine),
                                onClick = { nav.push(Dest.EditWine(current.wine.id)) },
                                modifier = Modifier.weight(1f),
                            )
                            if (current.producer != null) {
                                OutlinedAccentButton(
                                    text = stringResource(R.string.action_edit_producer),
                                    onClick = { nav.push(Dest.EditProducer(current.producer.id)) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                SectionTitle(stringResource(R.string.label_vintage))
                if (current.vintages.isEmpty()) {
                    Text(
                        text = stringResource(R.string.wine_no_vintages),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                current.vintages.forEach { vintage ->
                    val vintageBottles = current.bottles.filter { it.vintage.id == vintage.id }
                    val stockCount = vintageBottles.count { it.status == BottleStatus.IN_STORAGE }
                    val status = DrinkWindow.status(vintage, currentYear)
                    val shareText = ShareText.wineSheet(
                        wine = current.wine,
                        producer = current.producer,
                        vintage = vintage,
                        colorLabel = colorLabel,
                        labels = shareLabels,
                        locale = shareLocale,
                    )
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = vintage.year.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.width(8.dp))
                                Pill(
                                    text = stringResource(R.string.catalog_stock_count, stockCount),
                                )
                                if (status != null) {
                                    Spacer(Modifier.width(6.dp))
                                    Pill(text = drinkStatusLabel(status))
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        context.startActivity(shareTextIntent(shareText, shareChooserTitle))
                                    },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_share),
                                        contentDescription = stringResource(R.string.action_share),
                                    )
                                }
                                IconButton(onClick = { nav.push(Dest.EditVintage(vintage.id)) }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_edit),
                                        contentDescription = stringResource(R.string.action_edit_vintage),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.bottle_drink_window) + " : " +
                                    drinkWindowLabel(vintage.drinkFromYear, vintage.drinkUntilYear),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = { nav.push(Dest.AddWizard(vintageId = vintage.id)) },
                            ) {
                                Text(stringResource(R.string.action_add_purchase))
                            }
                            val purchaseGroups = vintageBottles.groupBy { it.purchase.id }
                            if (purchaseGroups.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.vintage_no_bottles),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            purchaseGroups.values.forEach { group ->
                                val purchase = group.first().purchase
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(
                                        R.string.purchase_group_title,
                                        Formatters.formatDate(purchase.purchasedAt),
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                val meta = listOfNotNull(
                                    purchase.vendor?.takeIf { it.isNotBlank() },
                                    Formatters.formatPrice(purchase.unitPrice, purchase.currency),
                                    Formatters.formatBottleSize(purchase.bottleSizeMl),
                                    stringResource(R.string.wine_bottle_count, purchase.quantity),
                                ).joinToString(" · ")
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                group.forEach { detail ->
                                    val label = when {
                                        detail.status == BottleStatus.IN_STORAGE -> when {
                                            detail.location != null -> bottleLocationLabel(detail.location!!)
                                            else -> stringResource(R.string.bottle_parked)
                                        }
                                        else -> bottleStatusLabel(detail.status)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { nav.push(Dest.BottleDetail(detail.bottleId)) }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "• $label",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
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
}
