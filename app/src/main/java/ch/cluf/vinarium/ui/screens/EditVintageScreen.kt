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
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.VintageInput
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.DangerButton
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.FormField
import ch.cluf.vinarium.ui.components.LabelPhotoEditor
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.SelectField
import ch.cluf.vinarium.ui.components.SelectOption
import ch.cluf.vinarium.ui.format.Formatters
import ch.cluf.vinarium.ui.format.sweetnessLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EditVintageScreen(container: AppContainer, nav: AppNav, vintageId: Long) {
    val repository = container.repository
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var notFound by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var contextLabel by remember { mutableStateOf("") }

    var year by remember { mutableStateOf("") }
    var sweetness by remember { mutableStateOf<Sweetness?>(null) }
    var alcohol by remember { mutableStateOf("") }
    var grapes by remember { mutableStateOf("") }
    var drinkFrom by remember { mutableStateOf("") }
    var drinkUntil by remember { mutableStateOf("") }
    var externalRating by remember { mutableStateOf("") }
    var ratingSource by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var referenceUrl by remember { mutableStateOf("") }

    val savedMsg = stringResource(R.string.message_vintage_saved)
    val deletedMsg = stringResource(R.string.message_vintage_deleted)
    val genericError = stringResource(R.string.error_generic)
    val yearInvalid = stringResource(R.string.add_year_invalid)
    val alcoholInvalid = stringResource(R.string.add_alcohol_invalid)
    val ratingInvalid = stringResource(R.string.add_external_rating_invalid)
    val drinkYearInvalid = stringResource(R.string.add_drink_year_invalid)

    LaunchedEffect(vintageId) {
        val result = withContext(Dispatchers.IO) {
            val vintage = repository.getVintage(vintageId) ?: return@withContext null
            val wine = repository.getWine(vintage.wineId)
            val producer = wine?.let { repository.getProducer(it.producerId) }
            Triple(vintage, wine, producer)
        }
        if (result == null) {
            notFound = true
        } else {
            val vintage = result.first
            val wine = result.second
            val producer = result.third
            if (wine != null) {
                contextLabel = listOfNotNull(producer?.name, wine.name, vintage.year.toString()).joinToString(" · ")
            }
            year = vintage.year.toString()
            sweetness = vintage.sweetness
            alcohol = vintage.alcoholPercent?.let { formatOptionalNumber(it) }.orEmpty()
            grapes = vintage.grapeVarieties.orEmpty()
            drinkFrom = vintage.drinkFromYear?.toString().orEmpty()
            drinkUntil = vintage.drinkUntilYear?.toString().orEmpty()
            externalRating = vintage.externalRating?.let { formatOptionalNumber(it) }.orEmpty()
            ratingSource = vintage.externalRatingSource.orEmpty()
            description = vintage.description.orEmpty()
            referenceUrl = vintage.referenceUrl.orEmpty()
        }
        loading = false
    }

    val sweetnessOptions = listOf(
        SelectOption<Sweetness?>(null, stringResource(R.string.label_unspecified)),
    ) + Sweetness.ALL.map { option ->
        SelectOption<Sweetness?>(option, sweetnessLabel(option))
    }

    fun save() {
        if (saving) return
        val parsedYear = Formatters.parseInt(year)
        if (parsedYear == null) {
            nav.showMessage(yearInvalid)
            return
        }
        val parsedAlcohol = if (alcohol.isBlank()) null else Formatters.parseDecimal(alcohol)
        if (alcohol.isNotBlank() && parsedAlcohol == null) {
            nav.showMessage(alcoholInvalid)
            return
        }
        val parsedExternal = if (externalRating.isBlank()) null else Formatters.parseDecimal(externalRating)
        if (externalRating.isNotBlank() && parsedExternal == null) {
            nav.showMessage(ratingInvalid)
            return
        }
        val parsedFrom = if (drinkFrom.isBlank()) null else Formatters.parseInt(drinkFrom)
        val parsedUntil = if (drinkUntil.isBlank()) null else Formatters.parseInt(drinkUntil)
        if ((drinkFrom.isNotBlank() && parsedFrom == null) || (drinkUntil.isNotBlank() && parsedUntil == null)) {
            nav.showMessage(drinkYearInvalid)
            return
        }
        saving = true
        val input = VintageInput(
            year = parsedYear,
            sweetness = sweetness,
            alcoholPercent = parsedAlcohol,
            grapeVarieties = grapes.trim().ifEmpty { null },
            drinkFromYear = parsedFrom,
            drinkUntilYear = parsedUntil,
            externalRating = parsedExternal,
            externalRatingSource = ratingSource.trim().ifEmpty { null },
            description = description.trim().ifEmpty { null },
            referenceUrl = referenceUrl.trim().ifEmpty { null },
        )
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.updateVintage(vintageId, input) }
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
        title = stringResource(R.string.edit_vintage_title),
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
                if (contextLabel.isNotEmpty()) {
                    Text(
                        text = contextLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FormField(
                    value = year,
                    onValueChange = { year = it },
                    label = stringResource(R.string.label_year) + " *",
                    keyboardType = KeyboardType.Number,
                )
                SelectField(
                    label = stringResource(R.string.label_sweetness),
                    selectedLabel = sweetnessLabel(sweetness),
                    options = sweetnessOptions,
                    onSelect = { sweetness = it },
                )
                FormField(
                    value = alcohol,
                    onValueChange = { alcohol = it },
                    label = stringResource(R.string.label_alcohol),
                    keyboardType = KeyboardType.Decimal,
                )
                FormField(
                    value = grapes,
                    onValueChange = { grapes = it },
                    label = stringResource(R.string.label_grapes),
                    singleLine = false,
                )
                FormField(
                    value = drinkFrom,
                    onValueChange = { drinkFrom = it },
                    label = stringResource(R.string.label_drink_from),
                    keyboardType = KeyboardType.Number,
                )
                FormField(
                    value = drinkUntil,
                    onValueChange = { drinkUntil = it },
                    label = stringResource(R.string.label_drink_until),
                    keyboardType = KeyboardType.Number,
                )
                FormField(
                    value = externalRating,
                    onValueChange = { externalRating = it },
                    label = stringResource(R.string.label_external_rating),
                    keyboardType = KeyboardType.Decimal,
                )
                FormField(
                    value = ratingSource,
                    onValueChange = { ratingSource = it },
                    label = stringResource(R.string.label_external_rating_source),
                )
                FormField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.label_description),
                    singleLine = false,
                    minLines = 3,
                )
                FormField(
                    value = referenceUrl,
                    onValueChange = { referenceUrl = it },
                    label = stringResource(R.string.label_reference_url),
                    placeholder = "https://",
                )
                Button(
                    onClick = { save() },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (saving) R.string.add_saving else R.string.action_save))
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.add_section_photos),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.edit_vintage_photos_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LabelPhotoEditor(
                            repository = repository,
                            vintageId = vintageId,
                            side = PhotoSide.FRONT,
                            onMessage = { nav.showMessage(it) },
                        )
                        LabelPhotoEditor(
                            repository = repository,
                            vintageId = vintageId,
                            side = PhotoSide.BACK,
                            onMessage = { nav.showMessage(it) },
                        )
                    }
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
            title = stringResource(R.string.delete_vintage_title),
            message = stringResource(R.string.delete_vintage_body),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) { repository.deleteVintage(vintageId) }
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

private fun formatOptionalNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(java.util.Locale.ROOT, "%.1f", value)
