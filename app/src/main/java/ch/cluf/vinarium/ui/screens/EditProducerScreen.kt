package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.data.model.ProducerInput
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.DangerButton
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.FormField
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EditProducerScreen(container: AppContainer, nav: AppNav, producerId: Long?) {
    val repository = container.repository
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(producerId != null) }
    var notFound by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val savedMsg = stringResource(R.string.message_producer_saved)
    val deletedMsg = stringResource(R.string.message_producer_deleted)
    val genericError = stringResource(R.string.error_generic)
    val nameRequired = stringResource(R.string.add_name_required)

    LaunchedEffect(producerId) {
        if (producerId != null) {
            val producer = withContext(Dispatchers.IO) { repository.getProducer(producerId) }
            if (producer == null) {
                notFound = true
            } else {
                name = producer.name
                country = producer.country.orEmpty()
                region = producer.region.orEmpty()
                website = producer.website.orEmpty()
                notes = producer.notes.orEmpty()
            }
            loading = false
        }
    }

    fun save() {
        if (name.isBlank()) {
            nav.showMessage(nameRequired)
            return
        }
        if (saving) return
        saving = true
        val input = ProducerInput(
            name = name.trim(),
            country = country.trim().ifEmpty { null },
            region = region.trim().ifEmpty { null },
            website = website.trim().ifEmpty { null },
            notes = notes.trim().ifEmpty { null },
        )
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (producerId == null) repository.createProducer(input)
                    else repository.updateProducer(producerId, input)
                }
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
        title = stringResource(
            if (producerId == null) R.string.edit_producer_new_title else R.string.edit_producer_title,
        ),
        onBack = { nav.pop() },
    ) { padding ->
        when {
            loading -> LoadingState(Modifier.padding(padding))
            notFound -> Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(title = stringResource(R.string.error_generic))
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
                FormField(
                    value = country,
                    onValueChange = { country = it },
                    label = stringResource(R.string.label_country),
                )
                FormField(
                    value = region,
                    onValueChange = { region = it },
                    label = stringResource(R.string.label_region),
                )
                FormField(
                    value = website,
                    onValueChange = { website = it },
                    label = stringResource(R.string.label_website),
                    placeholder = "https://",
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
                if (producerId != null) {
                    DangerButton(
                        text = stringResource(R.string.action_delete),
                        onClick = { confirmDelete = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                    )
                }
            }
        }
    }

    if (confirmDelete && producerId != null) {
        ConfirmDialog(
            title = stringResource(R.string.delete_producer_title),
            message = stringResource(R.string.delete_producer_body),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) { repository.deleteProducer(producerId) }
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
