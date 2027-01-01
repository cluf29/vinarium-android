package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.Currencies
import ch.cluf.vinarium.core.Validation
import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.ProducerInput
import ch.cluf.vinarium.data.model.PurchaseInput
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.VintageInput
import ch.cluf.vinarium.data.model.Wine
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.data.model.WineInput
import ch.cluf.vinarium.data.net.OpenFoodFactsProduct
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.FormField
import ch.cluf.vinarium.ui.components.LabelPhotoEditor
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.SelectField
import ch.cluf.vinarium.ui.components.SelectOption
import ch.cluf.vinarium.ui.format.Formatters
import ch.cluf.vinarium.ui.format.bottleSizeLabel
import ch.cluf.vinarium.ui.format.sweetnessLabel
import ch.cluf.vinarium.ui.format.wineColorLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private const val NONE_ID = -1L

private data class AddInit(
    val producers: List<Producer>,
    val wines: List<Wine>,
    val vintages: List<Vintage>,
    val presetVintage: Vintage?,
    val presetWine: Wine?,
    val defaultCurrency: String,
)

@Composable
fun AddWizardScreen(
    container: AppContainer,
    nav: AppNav,
    presetBarcode: String?,
    presetVintageId: Long?,
    presetWineId: Long?,
    presetLookup: OpenFoodFactsProduct? = null,
) {
    val repository = container.repository
    val scope = rememberCoroutineScope()
    val currentYear = remember { LocalDate.now().year }

    var loading by remember { mutableStateOf(true) }
    var producers by remember { mutableStateOf<List<Producer>>(emptyList()) }
    var wines by remember { mutableStateOf<List<Wine>>(emptyList()) }
    var vintages by remember { mutableStateOf<List<Vintage>>(emptyList()) }

    var producerId by remember { mutableStateOf<Long?>(null) }
    var wineId by remember { mutableStateOf<Long?>(null) }
    var vintageId by remember { mutableStateOf<Long?>(null) }

    // New producer fields
    var producerName by remember { mutableStateOf(presetLookup?.producer.orEmpty()) }
    var producerCountry by remember { mutableStateOf("") }
    var producerRegion by remember { mutableStateOf("") }
    var producerWebsite by remember { mutableStateOf("") }
    var producerNotes by remember { mutableStateOf("") }

    // New wine fields
    var wineName by remember { mutableStateOf(presetLookup?.name.orEmpty()) }
    var wineColor by remember { mutableStateOf(presetLookup?.color ?: WineColor.RED) }
    var wineAppellation by remember { mutableStateOf("") }
    var wineBarcode by remember { mutableStateOf(presetBarcode.orEmpty()) }
    var wineNotes by remember { mutableStateOf("") }

    // New vintage fields
    var yearText by remember { mutableStateOf(currentYear.toString()) }
    var sweetness by remember { mutableStateOf<Sweetness?>(null) }
    var alcoholText by remember { mutableStateOf("") }
    var grapesText by remember { mutableStateOf("") }
    var drinkFromText by remember { mutableStateOf("") }
    var drinkUntilText by remember { mutableStateOf("") }
    var externalRatingText by remember { mutableStateOf("") }
    var ratingSourceText by remember { mutableStateOf("") }
    var descriptionText by remember { mutableStateOf("") }
    var referenceUrlText by remember { mutableStateOf("") }

    // Purchase fields
    var purchaseDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var vendor by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("EUR") }
    var quantityText by remember { mutableStateOf("1") }
    var sizeMl by remember { mutableStateOf(750) }
    var purchaseNotes by remember { mutableStateOf("") }

    var saving by remember { mutableStateOf(false) }
    var savedVintageId by remember { mutableStateOf<Long?>(null) }
    var savedBottleId by remember { mutableStateOf<Long?>(null) }
    var savedBottleCount by remember { mutableStateOf(0) }
    var offPhotoDownloading by remember { mutableStateOf(false) }
    var offPhotoSaved by remember { mutableStateOf(false) }
    var frontPhotoAdded by remember { mutableStateOf(false) }
    var frontPhotoRefreshKey by remember { mutableIntStateOf(0) }

    val newProducerLabel = stringResource(R.string.add_new_producer)
    val newWineLabel = stringResource(R.string.add_new_wine)
    val newVintageLabel = stringResource(R.string.add_new_vintage)
    val nameRequired = stringResource(R.string.add_name_required)
    val yearInvalid = stringResource(R.string.add_year_invalid)
    val quantityInvalid = stringResource(R.string.add_quantity_invalid)
    val priceInvalid = stringResource(R.string.add_price_invalid)
    val alcoholInvalid = stringResource(R.string.add_alcohol_invalid)
    val externalRatingInvalid = stringResource(R.string.add_external_rating_invalid)
    val drinkYearInvalid = stringResource(R.string.add_drink_year_invalid)
    val genericError = stringResource(R.string.error_generic)
    val savedMsg = stringResource(R.string.add_success_title)
    val offPhotoFailed = stringResource(R.string.add_photo_off_failed)

    LaunchedEffect(Unit) {
        val init = withContext(Dispatchers.IO) {
            AddInit(
                producers = repository.listProducers(),
                wines = repository.listWines(),
                vintages = repository.listVintages(),
                presetVintage = presetVintageId?.let { repository.getVintage(it) },
                presetWine = presetWineId?.let { repository.getWine(it) },
                defaultCurrency = repository.activeCellar()?.currency ?: Currencies.DEFAULT,
            )
        }
        producers = init.producers
        wines = init.wines
        vintages = init.vintages
        currency = init.defaultCurrency
        val pv = init.presetVintage
        val pw = init.presetWine
        if (pv != null) {
            val w = init.wines.firstOrNull { it.id == pv.wineId }
            if (w != null) {
                producerId = w.producerId
                wineId = w.id
                vintageId = pv.id
            }
        } else if (pw != null) {
            producerId = pw.producerId
            wineId = pw.id
            vintageId = null
        } else if (presetLookup != null) {
            producerId = null
            wineId = null
            vintageId = null
        } else {
            producerId = init.producers.firstOrNull()?.id
            wineId = null
            vintageId = null
        }
        loading = false
    }

    val producerWines = wines.filter { it.producerId == producerId }
    val wineVintages = vintages.filter { it.wineId == wineId }

    val producerOptions = producers.map { SelectOption(it.id, it.name) } +
        SelectOption(NONE_ID, newProducerLabel)
    val wineOptions = producerWines.map { SelectOption(it.id, it.name) } +
        SelectOption(NONE_ID, newWineLabel)
    val vintageOptions = wineVintages.map { SelectOption(it.id, it.year.toString()) } +
        SelectOption(NONE_ID, newVintageLabel)
    val sweetnessOptions = listOf(
        SelectOption<Sweetness?>(null, stringResource(R.string.label_unspecified)),
    ) + Sweetness.ALL.map { option ->
        SelectOption<Sweetness?>(option, sweetnessLabel(option))
    }
    val sizeOptions = Validation.ALLOWED_BOTTLE_SIZES_ML.map { SelectOption(it, bottleSizeLabel(it)) }

    fun save() {
        if (saving) return
        if (producerId == null && producerName.isBlank()) {
            nav.showMessage(nameRequired)
            return
        }
        if (wineId == null && wineName.isBlank()) {
            nav.showMessage(nameRequired)
            return
        }
        val parsedYear = if (vintageId == null) Formatters.parseInt(yearText) else null
        if (vintageId == null && parsedYear == null) {
            nav.showMessage(yearInvalid)
            return
        }
        val parsedAlcohol = if (alcoholText.isBlank()) null else Formatters.parseDecimal(alcoholText)
        if (alcoholText.isNotBlank() && parsedAlcohol == null) {
            nav.showMessage(alcoholInvalid)
            return
        }
        val parsedExternal = if (externalRatingText.isBlank()) null else Formatters.parseDecimal(externalRatingText)
        if (externalRatingText.isNotBlank() && parsedExternal == null) {
            nav.showMessage(externalRatingInvalid)
            return
        }
        val parsedFrom = if (drinkFromText.isBlank()) null else Formatters.parseInt(drinkFromText)
        val parsedUntil = if (drinkUntilText.isBlank()) null else Formatters.parseInt(drinkUntilText)
        if ((drinkFromText.isNotBlank() && parsedFrom == null) ||
            (drinkUntilText.isNotBlank() && parsedUntil == null)
        ) {
            nav.showMessage(drinkYearInvalid)
            return
        }
        val parsedPrice = if (priceText.isBlank()) null else Formatters.parseDecimal(priceText)
        if (priceText.isNotBlank() && parsedPrice == null) {
            nav.showMessage(priceInvalid)
            return
        }
        val quantity = Formatters.parseInt(quantityText)
        if (quantity == null || quantity !in 1..Validation.MAX_QUANTITY) {
            nav.showMessage(quantityInvalid)
            return
        }

        val newProducerInput = ProducerInput(
            name = producerName.trim(),
            country = producerCountry.trim().ifEmpty { null },
            region = producerRegion.trim().ifEmpty { null },
            website = producerWebsite.trim().ifEmpty { null },
            notes = producerNotes.trim().ifEmpty { null },
        )
        val newWineInput = WineInput(
            name = wineName.trim(),
            color = wineColor,
            appellation = wineAppellation.trim().ifEmpty { null },
            notes = wineNotes.trim().ifEmpty { null },
            barcode = wineBarcode.trim().ifEmpty { null },
        )
        val newVintageInput = VintageInput(
            year = parsedYear ?: currentYear,
            sweetness = sweetness,
            alcoholPercent = parsedAlcohol,
            grapeVarieties = grapesText.trim().ifEmpty { null },
            drinkFromYear = parsedFrom,
            drinkUntilYear = parsedUntil,
            externalRating = parsedExternal,
            externalRatingSource = ratingSourceText.trim().ifEmpty { null },
            description = descriptionText.trim().ifEmpty { null },
            referenceUrl = referenceUrlText.trim().ifEmpty { null },
        )
        val purchaseInput = PurchaseInput(
            purchasedAt = purchaseDate.trim().ifEmpty { null },
            vendor = vendor.trim().ifEmpty { null },
            unitPrice = parsedPrice,
            currency = currency.trim().ifEmpty { null },
            quantity = quantity,
            bottleSizeMl = sizeMl,
            notes = purchaseNotes.trim().ifEmpty { null },
        )

        saving = true
        scope.launch {
            try {
                val pid = producerId ?: run {
                    val created = withContext(Dispatchers.IO) { repository.createProducer(newProducerInput) }
                    producers = withContext(Dispatchers.IO) { repository.listProducers() }
                    producerId = created.id
                    created.id
                }
                val wid = wineId ?: run {
                    val created = withContext(Dispatchers.IO) { repository.createWine(pid, newWineInput) }
                    wines = withContext(Dispatchers.IO) { repository.listWines() }
                    wineId = created.id
                    created.id
                }
                val vid = vintageId ?: run {
                    val created = withContext(Dispatchers.IO) { repository.createVintage(wid, newVintageInput) }
                    vintages = withContext(Dispatchers.IO) { repository.listVintages() }
                    vintageId = created.id
                    created.id
                }
                val result = withContext(Dispatchers.IO) { repository.createPurchase(vid, purchaseInput) }
                savedVintageId = vid
                savedBottleCount = result.bottles.size
                savedBottleId = result.bottles.firstOrNull()?.id
                nav.showMessage(savedMsg)
            } catch (t: Throwable) {
                nav.showMessage(t.message ?: genericError)
            } finally {
                saving = false
            }
        }
    }

    SecondaryScaffold(
        title = stringResource(R.string.add_title),
        onBack = {
            if (savedVintageId != null) nav.backToInventory() else nav.pop()
        },
    ) { padding ->
        when {
            loading -> LoadingState(Modifier.padding(padding))
            savedVintageId != null -> {
                val savedId = savedVintageId!!
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.add_success_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.add_success_body, savedBottleCount),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { nav.backToInventory() },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.action_done))
                                }
                                if (savedBottleId != null) {
                                    TextButton(
                                        onClick = { nav.replaceTop(Dest.BottleDetail(savedBottleId!!)) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.add_view_bottle))
                                    }
                                }
                            }
                        }
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val offPhotoUrl = presetLookup?.imageUrl
                            Text(
                                text = stringResource(R.string.add_section_photos),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.add_photos_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (offPhotoUrl != null && (!frontPhotoAdded || offPhotoSaved)) {
                                Text(
                                    text = stringResource(R.string.add_photo_off_attribution),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (!offPhotoSaved) {
                                    TextButton(
                                        onClick = {
                                            if (!offPhotoDownloading) {
                                                offPhotoDownloading = true
                                                scope.launch {
                                                    val bytes = withContext(Dispatchers.IO) {
                                                        container.openFoodFacts.downloadImage(offPhotoUrl)
                                                    }
                                                    if (bytes == null) {
                                                        offPhotoDownloading = false
                                                        nav.showMessage(offPhotoFailed)
                                                        return@launch
                                                    }
                                                    try {
                                                        withContext(Dispatchers.IO) {
                                                            repository.saveVintagePhotoBytes(
                                                                savedId,
                                                                PhotoSide.FRONT,
                                                                bytes,
                                                            )
                                                        }
                                                        offPhotoSaved = true
                                                        frontPhotoRefreshKey++
                                                    } catch (t: Throwable) {
                                                        nav.showMessage(t.message ?: offPhotoFailed)
                                                    } finally {
                                                        offPhotoDownloading = false
                                                    }
                                                }
                                            }
                                        },
                                        enabled = !offPhotoDownloading,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            stringResource(
                                                if (offPhotoDownloading) {
                                                    R.string.add_photo_off_downloading
                                                } else {
                                                    R.string.add_photo_off_action
                                                },
                                            ),
                                        )
                                    }
                                }
                            }
                            LabelPhotoEditor(
                                repository = repository,
                                vintageId = savedId,
                                side = PhotoSide.FRONT,
                                onMessage = { nav.showMessage(it) },
                                refreshKey = frontPhotoRefreshKey,
                                onPhotoChanged = {
                                    frontPhotoAdded = true
                                    offPhotoSaved = false
                                },
                            )
                            LabelPhotoEditor(
                                repository = repository,
                                vintageId = savedId,
                                side = PhotoSide.BACK,
                                onMessage = { nav.showMessage(it) },
                            )
                        }
                    }
                }
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Producer
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader(stringResource(R.string.add_section_producer))
                        if (producers.isNotEmpty()) {
                            SelectField(
                                label = stringResource(R.string.label_producer),
                                selectedLabel = producers.firstOrNull { it.id == producerId }?.name
                                    ?: newProducerLabel,
                                options = producerOptions,
                                onSelect = { value ->
                                    producerId = if (value == NONE_ID) null else value
                                    wineId = null
                                    vintageId = null
                                },
                            )
                        } else {
                            Text(
                                text = newProducerLabel,
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        if (producerId == null) {
                            FormField(
                                value = producerName,
                                onValueChange = { producerName = it },
                                label = stringResource(R.string.label_name) + " *",
                            )
                            FormField(
                                value = producerCountry,
                                onValueChange = { producerCountry = it },
                                label = stringResource(R.string.label_country),
                            )
                            FormField(
                                value = producerRegion,
                                onValueChange = { producerRegion = it },
                                label = stringResource(R.string.label_region),
                            )
                            FormField(
                                value = producerWebsite,
                                onValueChange = { producerWebsite = it },
                                label = stringResource(R.string.label_website),
                                placeholder = "https://",
                            )
                            FormField(
                                value = producerNotes,
                                onValueChange = { producerNotes = it },
                                label = stringResource(R.string.label_notes),
                                singleLine = false,
                                minLines = 2,
                            )
                        }
                    }
                }

                // Wine
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader(stringResource(R.string.add_section_wine))
                        if (producerId != null && producerWines.isNotEmpty()) {
                            SelectField(
                                label = stringResource(R.string.label_wine),
                                selectedLabel = wines.firstOrNull { it.id == wineId }?.name ?: newWineLabel,
                                options = wineOptions,
                                onSelect = { value ->
                                    wineId = if (value == NONE_ID) null else value
                                    vintageId = null
                                },
                            )
                        } else if (wineId == null) {
                            Text(text = newWineLabel, style = MaterialTheme.typography.titleSmall)
                        }
                        if (wineId == null) {
                            FormField(
                                value = wineName,
                                onValueChange = { wineName = it },
                                label = stringResource(R.string.label_name) + " *",
                            )
                            Text(
                                text = stringResource(R.string.label_color),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                WineColor.ALL.forEach { option ->
                                    FilterChip(
                                        selected = wineColor == option,
                                        onClick = { wineColor = option },
                                        label = { Text(wineColorLabel(option)) },
                                    )
                                }
                            }
                            FormField(
                                value = wineAppellation,
                                onValueChange = { wineAppellation = it },
                                label = stringResource(R.string.label_appellation),
                            )
                            FormField(
                                value = wineBarcode,
                                onValueChange = { wineBarcode = it },
                                label = stringResource(R.string.label_barcode),
                                keyboardType = KeyboardType.Number,
                            )
                            FormField(
                                value = wineNotes,
                                onValueChange = { wineNotes = it },
                                label = stringResource(R.string.label_notes),
                                singleLine = false,
                                minLines = 2,
                            )
                        }
                    }
                }

                // Vintage
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader(stringResource(R.string.add_section_vintage))
                        if (wineId != null && wineVintages.isNotEmpty()) {
                            SelectField(
                                label = stringResource(R.string.label_vintage),
                                selectedLabel = vintages.firstOrNull { it.id == vintageId }?.year?.toString()
                                    ?: newVintageLabel,
                                options = vintageOptions,
                                onSelect = { value ->
                                    vintageId = if (value == NONE_ID) null else value
                                },
                            )
                        } else if (vintageId == null) {
                            Text(text = newVintageLabel, style = MaterialTheme.typography.titleSmall)
                        }
                        if (vintageId == null) {
                            FormField(
                                value = yearText,
                                onValueChange = { yearText = it },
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
                                value = alcoholText,
                                onValueChange = { alcoholText = it },
                                label = stringResource(R.string.label_alcohol),
                                keyboardType = KeyboardType.Decimal,
                            )
                            FormField(
                                value = grapesText,
                                onValueChange = { grapesText = it },
                                label = stringResource(R.string.label_grapes),
                                singleLine = false,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FormField(
                                    value = drinkFromText,
                                    onValueChange = { drinkFromText = it },
                                    label = stringResource(R.string.label_drink_from),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f),
                                )
                                FormField(
                                    value = drinkUntilText,
                                    onValueChange = { drinkUntilText = it },
                                    label = stringResource(R.string.label_drink_until),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FormField(
                                    value = externalRatingText,
                                    onValueChange = { externalRatingText = it },
                                    label = stringResource(R.string.label_external_rating),
                                    keyboardType = KeyboardType.Decimal,
                                    modifier = Modifier.weight(1f),
                                )
                                FormField(
                                    value = ratingSourceText,
                                    onValueChange = { ratingSourceText = it },
                                    label = stringResource(R.string.label_external_rating_source),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            FormField(
                                value = descriptionText,
                                onValueChange = { descriptionText = it },
                                label = stringResource(R.string.label_description),
                                singleLine = false,
                                minLines = 2,
                            )
                            FormField(
                                value = referenceUrlText,
                                onValueChange = { referenceUrlText = it },
                                label = stringResource(R.string.label_reference_url),
                                placeholder = "https://",
                            )
                        }
                    }
                }

                // Purchase
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader(stringResource(R.string.add_section_purchase))
                        FormField(
                            value = purchaseDate,
                            onValueChange = { purchaseDate = it },
                            label = stringResource(R.string.label_purchase_date),
                            placeholder = stringResource(R.string.field_date_format_hint),
                        )
                        FormField(
                            value = vendor,
                            onValueChange = { vendor = it },
                            label = stringResource(R.string.label_vendor),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormField(
                                value = priceText,
                                onValueChange = { priceText = it },
                                label = stringResource(R.string.label_unit_price),
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(1.3f),
                            )
                            FormField(
                                value = currency,
                                onValueChange = { currency = it },
                                label = stringResource(R.string.label_currency),
                                modifier = Modifier.weight(0.8f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormField(
                                value = quantityText,
                                onValueChange = { quantityText = it },
                                label = stringResource(R.string.label_quantity),
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f),
                            )
                            SelectField(
                                label = stringResource(R.string.label_bottle_size),
                                selectedLabel = bottleSizeLabel(sizeMl),
                                options = sizeOptions,
                                onSelect = { sizeMl = it },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        FormField(
                            value = purchaseNotes,
                            onValueChange = { purchaseNotes = it },
                            label = stringResource(R.string.label_notes),
                            singleLine = false,
                            minLines = 2,
                        )
                    }
                }

                Button(
                    onClick = { save() },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Text(
                        stringResource(if (saving) R.string.add_saving else R.string.add_save),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
}
