package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.data.model.WineInput
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.DangerButton
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.FormField
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.format.wineColorLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EditWineScreen(container: AppContainer, nav: AppNav, wineId: Long) {
    val repository = container.repository
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var notFound by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(WineColor.RED) }
    var appellation by remember { mutableStateOf("") }
    var barcode by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val savedMsg = stringResource(R.string.message_wine_saved)
    val deletedMsg = stringResource(R.string.message_wine_deleted)
    val genericError = stringResource(R.string.error_generic)
    val nameRequired = stringResource(R.string.add_name_required)

    LaunchedEffect(wineId) {
        val wine = withContext(Dispatchers.IO) { repository.getWine(wineId) }
        if (wine == null) {
            notFound = true
        } else {
            name = wine.name
            color = wine.color
            appellation = wine.appellation.orEmpty()
            barcode = wine.barcode.orEmpty()
            notes = wine.notes.orEmpty()
        }
        loading = false
    }

    fun save() {
        if (name.isBlank()) {
            nav.showMessage(nameRequired)
            return
        }
        if (saving) return
        saving = true
        val input = WineInput(
            name = name.trim(),
            color = color,
            appellation = appellation.trim().ifEmpty { null },
            notes = notes.trim().ifEmpty { null },
            barcode = barcode.trim().ifEmpty { null },
        )
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.updateWine(wineId, input) }
            }
            saving = false
            result.onSuccess {
                nav.showMessage(savedMsg)
                nav.pop()
            }.onFailure {
                nav.showMessage(it.message ?: genericError)
            }
        }
    }

    SecondaryScaffold(
        title = stringResource(R.string.edit_wine_title),
        onBack = { nav.pop() },
    ) { padding ->
        when {
            loading -> LoadingState(Modifier.padding(padding))
            notFound -> Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(title = stringResource(R.string.wine_not_found))
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FormField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.label_name) + " *",
                )
                Text(
                    text = stringResource(R.string.label_color),
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WineColor.ALL.forEach { option ->
                        FilterChip(
                            selected = color == option,
                            onClick = { color = option },
                            label = { Text(wineColorLabel(option)) },
                        )
                    }
                }
                FormField(
                    value = appellation,
                    onValueChange = { appellation = it },
                    label = stringResource(R.string.label_appellation),
                )
                FormField(
                    value = barcode,
                    onValueChange = { barcode = it },
                    label = stringResource(R.string.label_barcode),
                )
                FormField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = stringResource(R.string.label_notes),
                    singleLine = false,
                    minLines = 3,
                )
                Button(
                    onClick = { save() },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (saving) R.string.add_saving else R.string.action_save))
                }
                DangerButton(
                    text = stringResource(R.string.action_delete),
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                )
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_wine_title),
            message = stringResource(R.string.delete_wine_body),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) { repository.deleteWine(wineId) }
                    }
                    result.onSuccess {
                        nav.showMessage(deletedMsg)
                        nav.pop()
                    }.onFailure {
                        nav.showMessage(it.message ?: genericError)
                    }
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
