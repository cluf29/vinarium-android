package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.SlotOccupiedException
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.CellarTree
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.SlotWithOccupant
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.components.DetailLine
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.WineColorDot
import ch.cluf.vinarium.ui.format.bottleLocationLabel
import ch.cluf.vinarium.ui.format.slotRowLabel
import ch.cluf.vinarium.ui.theme.wineColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SlotPickerData(
    val bottle: BottleDetail?,
    val tree: CellarTree?,
)

@Composable
fun SlotPickerScreen(container: AppContainer, nav: AppNav, bottleId: Long) {
    val repository = container.repository
    val scope = rememberCoroutineScope()

    var data by remember { mutableStateOf<SlotPickerData?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    val movedMsg = stringResource(R.string.message_bottle_moved)
    val parkedMsg = stringResource(R.string.message_bottle_parked)
    val occupiedMsg = stringResource(R.string.message_slot_occupied)
    val genericError = stringResource(R.string.error_generic)

    LaunchedEffect(reloadKey) {
        val result = withContext(Dispatchers.IO) {
            SlotPickerData(
                bottle = repository.getBottleDetail(bottleId),
                tree = repository.getCellarTree(),
            )
        }
        data = result
        loaded = true
    }

    fun moveTo(slotId: Long?) {
        if (busy) return
        busy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.moveBottle(bottleId, slotId) }
            }
            busy = false
            result.onSuccess {
                nav.showMessage(if (slotId == null) parkedMsg else movedMsg)
                nav.pop()
            }.onFailure { error ->
                nav.showMessage(
                    if (error is SlotOccupiedException) occupiedMsg else (error.message ?: genericError),
                )
                if (error is SlotOccupiedException) reloadKey++
            }
        }
    }

    SecondaryScaffold(
        title = stringResource(R.string.slot_picker_title),
        onBack = { nav.pop() },
    ) { padding ->
        val current = data
        when {
            !loaded -> LoadingState(Modifier.padding(padding))
            current?.tree == null -> Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(title = stringResource(R.string.cellar_no_cellar))
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val bottle = current.bottle
                if (bottle != null) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = bottle.wineName,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(
                                    R.string.wine_producer_year,
                                    bottle.producerName,
                                    bottle.year,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DetailLine(
                                label = stringResource(R.string.bottle_location),
                                value = when {
                                    bottle.location != null -> bottleLocationLabel(bottle.location!!)
                                    bottle.isParked -> stringResource(R.string.bottle_parked)
                                    else -> null
                                },
                            )
                            if (bottle.slotId != null) {
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { moveTo(null) },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                ) {
                                    Text(stringResource(R.string.slot_picker_park))
                                }
                            }
                        }
                    }
                }

                current.tree.shelves.forEach { shelf ->
                    Text(
                        text = shelf.shelf.name,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    shelf.compartments.forEach { compartment ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = compartment.compartment.label,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            compartment.levels.forEach { level ->
                                Text(
                                    text = stringResource(
                                        R.string.cellar_level_header,
                                        level.level.levelNumber + 1,
                                        level.slots.size,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val front = level.slots
                                    .filter { it.slot.row == SlotRow.FRONT }
                                    .sortedBy { it.slot.column }
                                val back = level.slots
                                    .filter { it.slot.row == SlotRow.BACK }
                                    .sortedBy { it.slot.column }
                                Column(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    PickerSlotRow(
                                        row = SlotRow.FRONT,
                                        slots = front,
                                        busy = busy,
                                        onFreeClick = { moveTo(it.slot.id) },
                                        onOccupiedClick = { nav.showMessage(occupiedMsg) },
                                    )
                                    if (back.isNotEmpty()) {
                                        PickerSlotRow(
                                            row = SlotRow.BACK,
                                            slots = back,
                                            busy = busy,
                                            onFreeClick = { moveTo(it.slot.id) },
                                            onOccupiedClick = { nav.showMessage(occupiedMsg) },
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSlotRow(
    row: SlotRow,
    slots: List<SlotWithOccupant>,
    busy: Boolean,
    onFreeClick: (SlotWithOccupant) -> Unit,
    onOccupiedClick: (SlotWithOccupant) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = slotRowLabel(row).take(1),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(18.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            slots.forEach { item ->
                val occupant = item.occupant
                if (occupant == null) {
                    val description = stringResource(R.string.cellar_slot_cd_free, item.slot.column + 1)
                    Surface(
                        onClick = { if (!busy) onFreeClick(item) },
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .size(width = 48.dp, height = 52.dp)
                            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                            .semantics { contentDescription = description },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "+",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = (item.slot.column + 1).toString(),
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    val description = stringResource(R.string.cellar_slot_cd_occupied, occupant.wineName)
                    Surface(
                        onClick = { onOccupiedClick(item) },
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(width = 48.dp, height = 52.dp)
                            .alpha(0.7f)
                            .semantics { contentDescription = description },
                    ) {
                        Column(
                            modifier = Modifier.padding(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            WineColorDot(color = occupant.color, size = 10)
                            Text(
                                text = occupant.wineName,
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
