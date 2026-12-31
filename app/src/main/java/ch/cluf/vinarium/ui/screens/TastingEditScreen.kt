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
import androidx.compose.material3.MaterialTheme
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
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.toInput
import ch.cluf.vinarium.ui.components.TastingFormContent
import ch.cluf.vinarium.ui.components.TastingFormState
import ch.cluf.vinarium.ui.components.defaultTastingForm
import ch.cluf.vinarium.ui.format.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

@Composable
fun TastingEditScreen(
    container: AppContainer,
    nav: AppNav,
    tastingId: Long?,
    bottleId: Long?,
) {
    val repository = container.repository
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var notFound by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var headerLabel by remember { mutableStateOf("") }
    var originalTastedAt by remember { mutableStateOf<String?>(null) }
    var form by remember { mutableStateOf<TastingFormState?>(null) }

    val genericError = stringResource(R.string.error_generic)
    val dateError = stringResource(R.string.error_date_invalid)
    val savedMsg = stringResource(R.string.message_tasting_saved)

    LaunchedEffect(tastingId, bottleId) {
        val result = withContext(Dispatchers.IO) {
            if (tastingId != null) {
                val detail = repository.getTasting(tastingId) ?: return@withContext null
                HeaderAndForm(
                    header = listOf(detail.producerName, detail.wineName, detail.year.toString())
                        .joinToString(" · "),
                    originalTastedAt = detail.tasting.tastedAt,
                    form = defaultTastingForm(
                        tastedAt = detail.tasting.tastedAt,
                        rating = detail.tasting.rating,
                        notes = detail.tasting.notes,
                        occasion = detail.tasting.occasion,
                        companions = detail.tasting.companions,
                        wouldRebuy = detail.tasting.wouldRebuy,
                    ),
                )
            } else if (bottleId != null) {
                val detail = repository.getBottleDetail(bottleId) ?: return@withContext null
                HeaderAndForm(
                    header = listOf(detail.producerName, detail.wineName, detail.year.toString())
                        .joinToString(" · "),
                    originalTastedAt = null,
                    form = defaultTastingForm(),
                )
            } else {
                null
            }
        }
        if (result == null) {
            notFound = true
        } else {
            headerLabel = result.header
            originalTastedAt = result.originalTastedAt
            form = result.form
        }
        loading = false
    }

    fun save() {
        val currentForm = form ?: return
        if (saving) return
        val input = currentForm.toInput()
        if (input == null) {
            nav.showMessage(dateError)
            return
        }
        val original = originalTastedAt
        val effectiveInput = if (original != null) {
            val zone = ZoneId.systemDefault()
            val (origDate, origTime) = Formatters.splitTimestampToLocalFields(original, zone)
            if (origDate == currentForm.dateText.trim() && origTime == currentForm.timeText.trim()) {
                input.copy(tastedAt = original)
            } else {
                input
            }
        } else {
            input
        }
        saving = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (tastingId == null) {
                        repository.createTasting(bottleId!!, effectiveInput)
                    } else {
                        repository.updateTasting(tastingId, effectiveInput)
                    }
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
            if (tastingId == null) R.string.tasting_new_title else R.string.tasting_edit_title,
        ),
        onBack = { nav.pop() },
    ) { padding ->
        val currentForm = form
        when {
            loading -> LoadingState(Modifier.padding(padding))
            notFound || currentForm == null -> Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(title = stringResource(R.string.bottle_not_found))
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (headerLabel.isNotEmpty()) {
                    Text(
                        text = headerLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TastingFormContent(
                    state = currentForm,
                    onChange = { form = it },
                )
                Button(
                    onClick = { save() },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (saving) R.string.add_saving else R.string.action_save))
                }
            }
        }
    }
}

private data class HeaderAndForm(
    val header: String,
    val originalTastedAt: String?,
    val form: TastingFormState,
)
