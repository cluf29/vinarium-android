// Dynamic snackbar messages resolved from the current context inside callbacks.
@file:Suppress("LocalContextGetResourceValueCall")

package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.Currencies
import ch.cluf.vinarium.core.Defaults
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.Cellar
import ch.cluf.vinarium.data.model.CellarTree
import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.SlotWithOccupant
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.FormField
import ch.cluf.vinarium.ui.components.LevelConfigEditor
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.NumberStepper
import ch.cluf.vinarium.ui.components.OutlinedAccentButton
import ch.cluf.vinarium.ui.components.TextInputDialog
import ch.cluf.vinarium.ui.components.WineColorDot
import ch.cluf.vinarium.ui.format.slotRowLabel
import ch.cluf.vinarium.ui.theme.wineColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class CellarData(
    val tree: CellarTree?,
    val cellars: List<Cellar>,
    val parked: List<BottleDetail>,
    val linked: Boolean,
)

private sealed interface CellarDialog {
    data object PickCellar : CellarDialog
    data object CreateCellar : CellarDialog
    data object EditCellar : CellarDialog
    data object DeleteCellar : CellarDialog
    data object CreateShelf : CellarDialog
    data class RenameShelf(val shelfId: Long, val current: String) : CellarDialog
    data class DeleteShelf(val shelfId: Long, val name: String) : CellarDialog
    data class RenameCompartment(val id: Long, val current: String) : CellarDialog
    data class ReconfigureCompartment(
        val id: Long,
        val label: String,
        val config: List<LevelConfig>,
    ) : CellarDialog
    data class DeleteCompartment(val id: Long, val label: String) : CellarDialog
}

@Composable
fun CellarScreen(container: AppContainer, nav: AppNav) {
    val repository = container.repository
    val prefs = container.prefs
    val sync = container.syncEngine
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var data by remember { mutableStateOf<CellarData?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<CellarDialog?>(null) }

    val genericError = stringResource(R.string.error_generic)
    val emptySlotMsg = stringResource(R.string.cellar_empty_slot_tap)

    LaunchedEffect(reloadKey) {
        val result = withContext(Dispatchers.IO) {
            CellarData(
                tree = repository.getCellarTree(),
                cellars = repository.listCellars(),
                parked = repository.getParkedBottles(),
                linked = prefs.linked,
            )
        }
        data = result
        loaded = true
    }

    fun <T> launchCellar(call: suspend () -> T, onSuccess: (T) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { call() } }
            busy = false
            result.onSuccess(onSuccess).onFailure { nav.showMessage(it.message ?: genericError) }
        }
    }

    if (!loaded) {
        LoadingState()
        return
    }
    val current = data ?: CellarData(
        tree = null,
        cellars = emptyList(),
        parked = emptyList(),
        linked = false,
    )
    val tree = current.tree
    val linked = current.linked

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.cellar_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { dialog = CellarDialog.CreateCellar },
                        enabled = !busy,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = stringResource(R.string.cellar_new),
                        )
                    }
                    if (tree != null) {
                        IconButton(
                            onClick = { dialog = CellarDialog.EditCellar },
                            enabled = !busy,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = stringResource(R.string.cellar_edit),
                            )
                        }
                    }
                    if (tree != null && current.cellars.size > 1) {
                        IconButton(
                            onClick = { dialog = CellarDialog.DeleteCellar },
                            enabled = !busy,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                if (tree != null) {
                    val cellar = tree.cellar
                    Surface(
                        onClick = { dialog = CellarDialog.PickCellar },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = cellar.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val location = cellar.location
                                if (!location.isNullOrBlank()) {
                                    Text(
                                        text = location,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.cellar_occupied,
                                        tree.occupiedCount,
                                        tree.slotCount,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = cellar.currency,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_down),
                                contentDescription = stringResource(R.string.cellar_switch),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (linked) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.cellar_linked_readonly),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else if (!linked) {
                    OutlinedAccentButton(
                        text = stringResource(R.string.cellar_add_shelf),
                        onClick = { dialog = CellarDialog.CreateShelf },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIconRes = R.drawable.ic_add,
                    )
                }
            }
        }

        if (tree == null) {
            item { EmptyState(title = stringResource(R.string.cellar_no_cellar)) }
        } else {
            if (tree.shelves.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.cellar_no_shelves),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(tree.shelves, key = { it.shelf.id }) { shelf ->
                val shelfIndex = tree.shelves.indexOfFirst { it.shelf.id == shelf.shelf.id }
                ShelfCard(
                    shelf = shelf,
                    index = shelfIndex,
                    totalShelves = tree.shelves.size,
                    linked = linked,
                    busy = busy,
                    onMoveUp = {
                        if (shelfIndex > 0) {
                            val ids = tree.shelves.map { it.shelf.id }.toMutableList()
                            val tmp = ids[shelfIndex - 1]
                            ids[shelfIndex - 1] = ids[shelfIndex]
                            ids[shelfIndex] = tmp
                            launchCellar({ repository.reorderShelves(ids) }) { reloadKey++ }
                        }
                    },
                    onMoveDown = {
                        if (shelfIndex >= 0 && shelfIndex < tree.shelves.size - 1) {
                            val ids = tree.shelves.map { it.shelf.id }.toMutableList()
                            val tmp = ids[shelfIndex + 1]
                            ids[shelfIndex + 1] = ids[shelfIndex]
                            ids[shelfIndex] = tmp
                            launchCellar({ repository.reorderShelves(ids) }) { reloadKey++ }
                        }
                    },
                    onRename = { dialog = CellarDialog.RenameShelf(shelf.shelf.id, shelf.shelf.name) },
                    onDelete = { dialog = CellarDialog.DeleteShelf(shelf.shelf.id, shelf.shelf.name) },
                    onAddCompartment = {
                        launchCellar({ repository.addCompartment(shelf.shelf.id) }) { reloadKey++ }
                    },
                    onRenameCompartment = { compartment ->
                        dialog = CellarDialog.RenameCompartment(compartment.id, compartment.label)
                    },
                    onReconfigureCompartment = { compartment, config ->
                        dialog = CellarDialog.ReconfigureCompartment(compartment.id, compartment.label, config)
                    },
                    onDeleteCompartment = { compartment ->
                        dialog = CellarDialog.DeleteCompartment(compartment.id, compartment.label)
                    },
                    onOccupantClick = { occupant -> nav.push(Dest.BottleDetail(occupant.bottleId)) },
                    onFreeSlotClick = { nav.showMessage(emptySlotMsg) },
                )
            }

            item {
                Text(
                    text = stringResource(
                        R.string.cellar_parked_title,
                        current.parked.size,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            val parked = current.parked
            if (parked.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.cellar_no_parked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(parked, key = { "parked-${it.bottleId}" }) { detail ->
                    ParkedBottleRow(
                        detail = detail,
                        onOpen = { nav.push(Dest.BottleDetail(detail.bottleId)) },
                        onPlace = { nav.push(Dest.SlotPicker(detail.bottleId)) },
                    )
                }
            }
        }
    }

    // Dialogs
    when (val activeDialog = dialog) {
        CellarDialog.PickCellar -> {
            val cellars = current.cellars
            val activeUuid = tree?.cellar?.uuid
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.cellar_pick_title)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        cellars.forEach { cellar ->
                            val selected = cellar.uuid == activeUuid
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = {
                                            dialog = null
                                            if (!selected) {
                                                launchCellar({ repository.setActiveCellar(cellar.uuid) }) {
                                                    reloadKey++
                                                }
                                            }
                                        },
                                    )
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Column(modifier = Modifier.padding(start = 8.dp)) {
                                    Text(text = cellar.name, style = MaterialTheme.typography.bodyLarge)
                                    val location = cellar.location
                                    if (!location.isNullOrBlank()) {
                                        Text(
                                            text = location,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = cellar.currency,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dialog = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
        CellarDialog.CreateCellar -> {
            CellarFormDialog(
                title = stringResource(R.string.cellar_new),
                initialName = "",
                initialCurrency = tree?.cellar?.currency ?: Currencies.DEFAULT,
                initialLocation = "",
                confirmLabel = stringResource(R.string.action_save),
                onDismiss = { dialog = null },
                onConfirm = { name, currency, location ->
                    dialog = null
                    launchCellar({
                        val created = if (linked) {
                            sync.createCellar(name, currency, location)
                        } else {
                            repository.createCellar(name, currency, location)
                        }
                        repository.setActiveCellar(created.uuid)
                        created
                    }) { reloadKey++ }
                },
            )
        }
        CellarDialog.EditCellar -> {
            val cellar = tree?.cellar
            if (cellar != null) {
                CellarFormDialog(
                    title = stringResource(R.string.cellar_edit),
                    initialName = cellar.name,
                    initialCurrency = cellar.currency,
                    initialLocation = cellar.location.orEmpty(),
                    confirmLabel = stringResource(R.string.action_save),
                    onDismiss = { dialog = null },
                    onConfirm = { name, currency, location ->
                        dialog = null
                        launchCellar({
                            if (linked) {
                                sync.updateCellar(
                                    uuid = cellar.uuid,
                                    name = name,
                                    currency = currency,
                                    location = location,
                                    updateLocation = true,
                                )
                            } else {
                                repository.updateCellar(
                                    uuid = cellar.uuid,
                                    name = name,
                                    currency = currency,
                                    location = location,
                                    updateLocation = true,
                                )
                            }
                        }) { reloadKey++ }
                    },
                )
            }
        }
        CellarDialog.DeleteCellar -> {
            val cellar = tree?.cellar
            if (cellar != null && current.cellars.size > 1) {
                ConfirmDialog(
                    title = stringResource(R.string.cellar_delete_title),
                    message = stringResource(R.string.cellar_delete_body),
                    confirmLabel = stringResource(R.string.action_delete),
                    destructive = true,
                    onConfirm = {
                        dialog = null
                        launchCellar({
                            if (linked) sync.deleteCellar(cellar.uuid) else repository.deleteCellar(cellar.uuid)
                        }) { moved ->
                            nav.showMessage(context.getString(R.string.cellar_delete_done, moved))
                            reloadKey++
                        }
                    },
                    onDismiss = { dialog = null },
                )
            }
        }
        CellarDialog.CreateShelf -> {
            CreateShelfDialog(
                onDismiss = { dialog = null },
                onCreate = { name, compartmentCount, levels ->
                    try {
                        withContext(Dispatchers.IO) {
                            repository.createShelf(name, compartmentCount, levels)
                        }
                        reloadKey++
                        null
                    } catch (t: Throwable) {
                        t.message ?: genericError
                    }
                },
                onFinished = { dialog = null },
            )
        }
        is CellarDialog.RenameShelf -> {
            TextInputDialog(
                title = stringResource(R.string.cellar_shelf_rename_title),
                label = stringResource(R.string.label_name),
                initialValue = activeDialog.current,
                confirmLabel = stringResource(R.string.action_save),
                onConfirm = { name ->
                    dialog = null
                    launchCellar({ repository.updateShelf(activeDialog.shelfId, name) }) { reloadKey++ }
                },
                onDismiss = { dialog = null },
            )
        }
        is CellarDialog.DeleteShelf -> {
            ConfirmDialog(
                title = stringResource(R.string.cellar_shelf_delete_title),
                message = stringResource(R.string.cellar_shelf_delete_body),
                confirmLabel = stringResource(R.string.action_delete),
                destructive = true,
                onConfirm = {
                    dialog = null
                    launchCellar({ repository.deleteShelf(activeDialog.shelfId) }) { moved ->
                        nav.showMessage(context.getString(R.string.cellar_shelf_delete_done, moved))
                        reloadKey++
                    }
                },
                onDismiss = { dialog = null },
            )
        }
        is CellarDialog.RenameCompartment -> {
            TextInputDialog(
                title = stringResource(R.string.cellar_compartment_rename_title),
                label = stringResource(R.string.label_name),
                initialValue = activeDialog.current,
                confirmLabel = stringResource(R.string.action_save),
                onConfirm = { label ->
                    dialog = null
                    launchCellar({ repository.updateCompartment(activeDialog.id, label) }) { reloadKey++ }
                },
                onDismiss = { dialog = null },
            )
        }
        is CellarDialog.ReconfigureCompartment -> {
            ReconfigureDialog(
                label = activeDialog.label,
                initialConfig = activeDialog.config,
                onDismiss = { dialog = null },
                onConfirm = { config ->
                    dialog = null
                    launchCellar({ repository.reconfigureCompartment(activeDialog.id, config) }) { moved ->
                        nav.showMessage(context.getString(R.string.cellar_reconfigured, moved))
                        reloadKey++
                    }
                },
            )
        }
        is CellarDialog.DeleteCompartment -> {
            ConfirmDialog(
                title = stringResource(R.string.cellar_compartment_delete_title),
                message = stringResource(R.string.cellar_compartment_delete_body),
                confirmLabel = stringResource(R.string.action_delete),
                destructive = true,
                onConfirm = {
                    dialog = null
                    launchCellar({ repository.deleteCompartment(activeDialog.id) }) { moved ->
                        nav.showMessage(context.getString(R.string.cellar_compartment_deleted, moved))
                        reloadKey++
                    }
                },
                onDismiss = { dialog = null },
            )
        }
        null -> Unit
    }
}

@Composable
private fun ShelfCard(
    shelf: ch.cluf.vinarium.data.model.ShelfTree,
    index: Int,
    totalShelves: Int,
    linked: Boolean,
    busy: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onAddCompartment: () -> Unit,
    onRenameCompartment: (ch.cluf.vinarium.data.model.Compartment) -> Unit,
    onReconfigureCompartment: (
        ch.cluf.vinarium.data.model.Compartment,
        List<LevelConfig>,
    ) -> Unit,
    onDeleteCompartment: (ch.cluf.vinarium.data.model.Compartment) -> Unit,
    onOccupantClick: (BottleDetail) -> Unit,
    onFreeSlotClick: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shelf.shelf.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.cellar_occupied,
                            shelf.occupiedCount,
                            shelf.slotCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!linked) {
                    IconButton(onClick = onMoveUp, enabled = !busy && index > 0) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_up),
                            contentDescription = stringResource(R.string.action_up),
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = !busy && index < totalShelves - 1,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_down),
                            contentDescription = stringResource(R.string.action_down),
                        )
                    }
                    IconButton(onClick = onRename, enabled = !busy) {
                        Icon(
                            painter = painterResource(R.drawable.ic_edit),
                            contentDescription = stringResource(R.string.action_rename),
                        )
                    }
                    IconButton(onClick = onDelete, enabled = !busy) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (!linked) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onAddCompartment, enabled = !busy) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.cellar_compartment_add))
                    }
                }
            }
            shelf.compartments.forEach { compartmentTree ->
                val compartment = compartmentTree.compartment
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = compartment.label,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${compartmentTree.occupiedCount}/${compartmentTree.slotCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!linked) {
                                IconButton(
                                    onClick = { onRenameCompartment(compartment) },
                                    enabled = !busy,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_edit),
                                        contentDescription = stringResource(R.string.action_rename),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val config = compartmentTree.levels.map {
                                            LevelConfig(it.level.columnsFront, it.level.columnsBack)
                                        }
                                        onReconfigureCompartment(compartment, config)
                                    },
                                    enabled = !busy,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_settings),
                                        contentDescription = stringResource(R.string.action_configure),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteCompartment(compartment) },
                                    enabled = !busy,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                        compartmentTree.levels.forEach { levelTree ->
                            val front = levelTree.slots
                                .filter { it.slot.row == SlotRow.FRONT }
                                .sortedBy { it.slot.column }
                            val back = levelTree.slots
                                .filter { it.slot.row == SlotRow.BACK }
                                .sortedBy { it.slot.column }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(
                                        R.string.cellar_level_header,
                                        levelTree.level.levelNumber + 1,
                                        levelTree.slots.size,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    CaveSlotRow(
                                        row = SlotRow.FRONT,
                                        slots = front,
                                        onOccupantClick = onOccupantClick,
                                        onFreeClick = onFreeSlotClick,
                                    )
                                    if (back.isNotEmpty()) {
                                        CaveSlotRow(
                                            row = SlotRow.BACK,
                                            slots = back,
                                            onOccupantClick = onOccupantClick,
                                            onFreeClick = onFreeSlotClick,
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

@Composable
private fun CaveSlotRow(
    row: SlotRow,
    slots: List<SlotWithOccupant>,
    onOccupantClick: (BottleDetail) -> Unit,
    onFreeClick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = slotRowLabel(row),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(38.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            slots.forEach { item ->
                val occupant = item.occupant
                if (occupant != null) {
                    val description = stringResource(
                        R.string.cellar_slot_cd_occupied,
                        occupant.wineName,
                    )
                    val color = wineColor(occupant.color)
                    Surface(
                        onClick = { onOccupantClick(occupant) },
                        shape = RoundedCornerShape(6.dp),
                        color = color.copy(alpha = 0.22f),
                        modifier = Modifier
                            .size(width = 48.dp, height = 56.dp)
                            .border(1.5.dp, color, RoundedCornerShape(6.dp))
                            .semantics { contentDescription = description },
                    ) {
                        Column(
                            modifier = Modifier.padding(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(50)),
                            ) {
                                WineColorDot(color = occupant.color, size = 10)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = shortWineName(occupant.wineName),
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    val description = stringResource(
                        R.string.cellar_slot_cd_free,
                        item.slot.column + 1,
                    )
                    Surface(
                        onClick = onFreeClick,
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .size(width = 48.dp, height = 56.dp)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(6.dp),
                            )
                            .semantics { contentDescription = description },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = (item.slot.column + 1).toString(),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun shortWineName(name: String): String {
    val trimmed = name.trim()
    if (trimmed.length <= 10) return trimmed
    return trimmed.take(9) + "…"
}

@Composable
private fun ParkedBottleRow(
    detail: BottleDetail,
    onOpen: () -> Unit,
    onPlace: () -> Unit,
) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WineColorDot(color = detail.color, size = 14)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail.wineName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            }
            TextButton(onClick = onPlace, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_place))
            }
        }
    }
}

@Composable
private fun CellarFormDialog(
    title: String,
    initialName: String,
    initialCurrency: String,
    initialLocation: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, currency: String, location: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var currency by remember {
        mutableStateOf(Currencies.normalize(initialCurrency) ?: Currencies.DEFAULT)
    }
    var location by remember { mutableStateOf(initialLocation) }
    var error by remember { mutableStateOf<String?>(null) }
    val nameRequired = stringResource(R.string.add_name_required)
    val currencyInvalid = stringResource(R.string.cellar_currency_invalid)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FormField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.label_name) + " *",
                )
                FormField(
                    value = location,
                    onValueChange = { location = it },
                    label = stringResource(R.string.label_location),
                )
                Text(
                    text = stringResource(R.string.label_currency),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Currencies.SUGGESTED.forEach { code ->
                        FilterChip(
                            selected = currency == code,
                            onClick = { currency = code },
                            label = { Text(code) },
                        )
                    }
                }
                FormField(
                    value = currency,
                    onValueChange = { input ->
                        currency = input.filter { it.isLetter() }.take(3).uppercase(Locale.ROOT)
                    },
                    label = stringResource(R.string.label_currency),
                )
                if (error != null) {
                    Text(
                        text = error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim()
                    val cleanCurrency = Currencies.normalize(currency).orEmpty()
                    when {
                        cleanName.isEmpty() -> error = nameRequired
                        !Currencies.isValid(cleanCurrency) -> error = currencyInvalid
                        else -> onConfirm(cleanName, cleanCurrency, location.trim())
                    }
                },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun CreateShelfDialog(
    onDismiss: () -> Unit,
    onCreate: suspend (name: String, compartments: Int, levels: List<LevelConfig>) -> String?,
    onFinished: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var compartments by remember { mutableIntStateOf(Defaults.DEFAULT_COMPARTMENTS) }
    var levels by remember { mutableStateOf(Defaults.DEFAULT_LEVELS_CONFIG) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val nameRequired = stringResource(R.string.add_name_required)

    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.cellar_shelf_create_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                FormField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.label_name) + " *",
                )
                Text(
                    text = stringResource(R.string.cellar_shelf_compartments),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NumberStepper(
                    label = stringResource(R.string.cellar_shelf_compartments_range),
                    value = compartments,
                    range = 1..Defaults.MAX_COMPARTMENTS,
                    onValueChange = { compartments = it },
                    enabled = !saving,
                )
                Text(
                    text = stringResource(R.string.cellar_levels_add_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                LevelConfigEditor(
                    levels = levels,
                    onLevelsChange = { levels = it },
                    enabled = !saving,
                )
                if (error != null) {
                    Text(
                        text = error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss, enabled = !saving) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isBlank()) {
                                error = nameRequired
                            } else {
                                saving = true
                                scope.launch {
                                    val message = onCreate(name.trim(), compartments, levels)
                                    saving = false
                                    if (message == null) {
                                        onFinished()
                                    } else {
                                        error = message
                                    }
                                }
                            }
                        },
                        enabled = !saving,
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReconfigureDialog(
    label: String,
    initialConfig: List<LevelConfig>,
    onDismiss: () -> Unit,
    onConfirm: (List<LevelConfig>) -> Unit,
) {
    var levels by remember { mutableStateOf(initialConfig) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.cellar_compartment_reconfigure_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.cellar_compartment_reconfigure_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                LevelConfigEditor(
                    levels = levels,
                    onLevelsChange = { levels = it },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onConfirm(levels) }) {
                        Text(stringResource(R.string.action_confirm))
                    }
                }
            }
        }
    }
}
