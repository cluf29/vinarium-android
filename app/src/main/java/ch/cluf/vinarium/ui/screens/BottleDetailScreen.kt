package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.DrinkWindow
import ch.cluf.vinarium.core.ShareText
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.TastingDetail
import ch.cluf.vinarium.data.model.TastingInput
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.DangerButton
import ch.cluf.vinarium.ui.components.DetailLine
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.FormField
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.LocalPhoto
import ch.cluf.vinarium.ui.components.OutlinedAccentButton
import ch.cluf.vinarium.ui.components.PhotoViewerDialog
import ch.cluf.vinarium.ui.components.Pill
import ch.cluf.vinarium.ui.components.RatingBadge
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.toInput
import ch.cluf.vinarium.ui.components.TastingFormContent
import ch.cluf.vinarium.ui.components.TastingFormState
import ch.cluf.vinarium.ui.components.WineColorDot
import ch.cluf.vinarium.ui.components.defaultTastingForm
import ch.cluf.vinarium.ui.components.rememberShareLabels
import ch.cluf.vinarium.ui.components.rememberShareLocale
import ch.cluf.vinarium.ui.components.shareTextIntent
import ch.cluf.vinarium.ui.format.Formatters
import ch.cluf.vinarium.ui.format.bottleLocationLabel
import ch.cluf.vinarium.ui.format.bottleStatusLabel
import ch.cluf.vinarium.ui.format.drinkStatusLabel
import ch.cluf.vinarium.ui.format.drinkWindowLabel
import ch.cluf.vinarium.ui.format.sweetnessLabel
import ch.cluf.vinarium.ui.format.wineColorLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

private data class BottleData(
    val detail: BottleDetail,
    val tastings: List<TastingDetail>,
    val frontPhoto: File?,
    val backPhoto: File?,
)

private sealed interface BottleDialog {
    data object Drink : BottleDialog
    data object Gift : BottleDialog
    data object Lose : BottleDialog
    data object Delete : BottleDialog
}

@Composable
fun BottleDetailScreen(container: AppContainer, nav: AppNav, bottleId: Long) {
    val repository = container.repository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val currentYear = remember { LocalDate.now().year }
    val shareLabels = rememberShareLabels()
    val shareLocale = rememberShareLocale()
    val shareChooserTitle = stringResource(R.string.share_chooser)

    var data by remember { mutableStateOf<BottleData?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<BottleDialog?>(null) }
    var viewerFile by remember { mutableStateOf<File?>(null) }

    val genericError = stringResource(R.string.error_generic)
    val consumedMsg = stringResource(R.string.message_consumed)
    val giftedMsg = stringResource(R.string.message_bottle_gifted)
    val lostMsg = stringResource(R.string.message_bottle_lost)
    val restoredMsg = stringResource(R.string.message_bottle_restored)
    val deletedMsg = stringResource(R.string.message_bottle_deleted)

    LaunchedEffect(bottleId, reloadKey) {
        val result = withContext(Dispatchers.IO) {
            val detail = repository.getBottleDetail(bottleId) ?: return@withContext null
            BottleData(
                detail = detail,
                tastings = repository.listTastings(bottleId),
                frontPhoto = repository.vintagePhotoFile(detail.vintage.id, PhotoSide.FRONT),
                backPhoto = repository.vintagePhotoFile(detail.vintage.id, PhotoSide.BACK),
            )
        }
        data = result
        loaded = true
    }

    val current = data
    SecondaryScaffold(
        title = current?.detail?.wineName ?: stringResource(R.string.bottle_detail_title),
        onBack = { nav.pop() },
        actions = {
            if (current != null) {
                val detail = current.detail
                val shareText = ShareText.wineSheet(
                    detail = detail,
                    colorLabel = wineColorLabel(detail.color),
                    labels = shareLabels,
                    locale = shareLocale,
                )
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
                IconButton(onClick = { nav.push(Dest.EditVintage(detail.vintage.id)) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.action_edit_vintage),
                    )
                }
            }
        },
    ) { padding ->
        when {
            !loaded -> LoadingState(Modifier.padding(padding))
            current == null -> Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(title = stringResource(R.string.bottle_not_found))
            }
            else -> DetailContent(
                data = current,
                currentYear = currentYear,
                busy = busy,
                modifier = Modifier.fillMaxSize().padding(padding),
                onPhotoClick = { viewerFile = it },
                onAction = { action -> dialog = action },
                onMove = { nav.push(Dest.SlotPicker(bottleId)) },
                onSwap = { nav.push(Dest.SwapPicker(bottleId)) },
                onAddTasting = { nav.push(Dest.TastingEdit(null, bottleId)) },
                onOpenTasting = { id -> nav.push(Dest.TastingDetail(id)) },
                onEditVintage = { nav.push(Dest.EditVintage(current.detail.vintage.id)) },
                onEditWine = { nav.push(Dest.EditWine(current.detail.wine.id)) },
                onEditProducer = { nav.push(Dest.EditProducer(current.detail.producer.id)) },
                onRestore = {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) { repository.restoreBottle(bottleId) }
                            }
                            busy = false
                            result.onSuccess {
                                nav.showMessage(restoredMsg)
                                reloadKey++
                            }.onFailure {
                                nav.showMessage(it.message ?: genericError)
                            }
                        }
                    }
                },
            )
        }
    }

    when (dialog) {
        BottleDialog.Drink -> DrinkDialog(
            onDismiss = { dialog = null },
            onConsume = { input ->
                try {
                    withContext(Dispatchers.IO) { repository.consumeBottle(bottleId, input) }
                    nav.showMessage(consumedMsg)
                    reloadKey++
                    null
                } catch (t: Throwable) {
                    t.message ?: genericError
                }
            },
        )
        BottleDialog.Gift -> GiftDialog(
            onDismiss = { dialog = null },
            onGift = { recipient, date, occasion ->
                try {
                    withContext(Dispatchers.IO) {
                        repository.giftBottle(bottleId, recipient, date, occasion)
                    }
                    nav.showMessage(giftedMsg)
                    reloadKey++
                    null
                } catch (t: Throwable) {
                    t.message ?: genericError
                }
            },
        )
        BottleDialog.Lose -> LoseDialog(
            onDismiss = { dialog = null },
            onLose = { date, note ->
                try {
                    withContext(Dispatchers.IO) { repository.loseBottle(bottleId, date, note) }
                    nav.showMessage(lostMsg)
                    reloadKey++
                    null
                } catch (t: Throwable) {
                    t.message ?: genericError
                }
            },
        )
        BottleDialog.Delete -> ConfirmDialog(
            title = stringResource(R.string.bottle_delete_confirm_title),
            message = stringResource(R.string.bottle_delete_confirm_body),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                dialog = null
                if (!busy) {
                    busy = true
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) { repository.deleteBottle(bottleId) }
                        }
                        busy = false
                        result.onSuccess {
                            nav.showMessage(deletedMsg)
                            nav.pop()
                        }.onFailure {
                            nav.showMessage(it.message ?: genericError)
                        }
                    }
                }
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }

    val openViewer = viewerFile
    if (openViewer != null) {
        PhotoViewerDialog(file = openViewer, onDismiss = { viewerFile = null })
    }
}

@Composable
private fun DetailContent(
    data: BottleData,
    currentYear: Int,
    busy: Boolean,
    modifier: Modifier,
    onPhotoClick: (File) -> Unit,
    onAction: (BottleDialog) -> Unit,
    onMove: () -> Unit,
    onSwap: () -> Unit,
    onAddTasting: () -> Unit,
    onOpenTasting: (Long) -> Unit,
    onEditVintage: () -> Unit,
    onEditWine: () -> Unit,
    onEditProducer: () -> Unit,
    onRestore: () -> Unit,
) {
    val detail = data.detail
    val windowStatus = DrinkWindow.status(detail.vintage, currentYear)
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WineColorDot(color = detail.color, size = 18)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detail.wineName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(
                                R.string.wine_producer_year,
                                detail.producerName,
                                detail.year,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(text = wineColorLabel(detail.color))
                    Pill(text = bottleStatusLabel(detail.status))
                    if (windowStatus != null && detail.status == BottleStatus.IN_STORAGE) {
                        Pill(text = drinkStatusLabel(windowStatus))
                    }
                    RatingBadge(detail.avgRating)
                }
                Spacer(Modifier.height(4.dp))
                detail.location?.let { location ->
                    Text(
                        text = bottleLocationLabel(location),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (detail.isParked) {
                    Text(
                        text = stringResource(R.string.bottle_parked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.bottle_drink_window) + " : " +
                        drinkWindowLabel(detail.vintage.drinkFromYear, detail.vintage.drinkUntilYear),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (detail.status == BottleStatus.GIFTED && detail.bottle.eventRecipient != null) {
                    Text(
                        text = stringResource(R.string.bottle_gifted_to, detail.bottle.eventRecipient),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (detail.status == BottleStatus.GIFTED || detail.status == BottleStatus.LOST) {
                    DetailLine(
                        label = stringResource(R.string.bottle_event_date),
                        value = detail.bottle.eventDate?.let { Formatters.formatDate(it) },
                    )
                    DetailLine(
                        label = stringResource(R.string.bottle_lose_note),
                        value = detail.bottle.eventNote,
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Text(
                    text = stringResource(R.string.bottle_section_details),
                    style = MaterialTheme.typography.titleMedium,
                )
                DetailLine(
                    label = stringResource(R.string.label_appellation),
                    value = detail.wine.appellation,
                )
                detail.vintage.sweetness?.let {
                    DetailLine(
                        label = stringResource(R.string.label_sweetness),
                        value = sweetnessLabel(it),
                    )
                }
                DetailLine(
                    label = stringResource(R.string.label_grapes),
                    value = detail.vintage.grapeVarieties,
                )
                DetailLine(
                    label = stringResource(R.string.label_alcohol),
                    value = Formatters.formatPercent(detail.vintage.alcoholPercent),
                )
                detail.vintage.externalRating?.let { rating ->
                    val source = detail.vintage.externalRatingSource?.takeIf { it.isNotBlank() }
                    DetailLine(
                        label = stringResource(R.string.label_external_rating),
                        value = listOfNotNull(
                            Formatters.formatRating(rating),
                            source,
                        ).joinToString(" · "),
                    )
                }
                DetailLine(
                    label = stringResource(R.string.label_description),
                    value = detail.vintage.description,
                )
                DetailLine(
                    label = stringResource(R.string.label_reference_url),
                    value = detail.vintage.referenceUrl,
                )
                DetailLine(
                    label = stringResource(R.string.label_notes),
                    value = detail.wine.notes,
                )
                DetailLine(
                    label = stringResource(R.string.bottle_avg_rating),
                    value = detail.avgRating?.let { Formatters.formatRating(it) + " / 10" },
                )
                DetailLine(
                    label = stringResource(R.string.bottle_location),
                    value = when {
                        detail.location != null -> bottleLocationLabel(detail.location!!)
                        detail.isParked -> stringResource(R.string.bottle_parked)
                        else -> bottleStatusLabel(detail.status)
                    },
                )
                DetailLine(
                    label = stringResource(R.string.label_notes),
                    value = detail.bottle.notes,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Text(
                    text = stringResource(R.string.bottle_section_purchase),
                    style = MaterialTheme.typography.titleMedium,
                )
                DetailLine(
                    label = stringResource(R.string.label_purchase_date),
                    value = Formatters.formatDate(detail.purchase.purchasedAt),
                )
                DetailLine(
                    label = stringResource(R.string.label_vendor),
                    value = detail.purchase.vendor,
                )
                DetailLine(
                    label = stringResource(R.string.label_unit_price),
                    value = Formatters.formatPrice(detail.purchase.unitPrice, detail.purchase.currency),
                )
                DetailLine(
                    label = stringResource(R.string.label_bottle_size),
                    value = Formatters.formatBottleSize(detail.purchase.bottleSizeMl),
                )
                DetailLine(
                    label = stringResource(R.string.label_quantity),
                    value = detail.purchase.quantity.toString(),
                )
                DetailLine(
                    label = stringResource(R.string.label_notes),
                    value = detail.purchase.notes,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.bottle_section_actions),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (detail.status == BottleStatus.IN_STORAGE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onAction(BottleDialog.Drink) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.bottle_drink_action))
                        }
                        OutlinedAccentButton(
                            text = stringResource(R.string.action_move),
                            onClick = onMove,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedAccentButton(
                            text = stringResource(R.string.bottle_swap_action),
                            onClick = onSwap,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedAccentButton(
                            text = stringResource(R.string.bottle_gift_action),
                            onClick = { onAction(BottleDialog.Gift) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedAccentButton(
                            text = stringResource(R.string.bottle_lose_action),
                            onClick = { onAction(BottleDialog.Lose) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                        DangerButton(
                            text = stringResource(R.string.action_delete),
                            onClick = { onAction(BottleDialog.Delete) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else if (
                    detail.status == BottleStatus.GIFTED || detail.status == BottleStatus.LOST
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRestore,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.bottle_restore_action))
                        }
                        DangerButton(
                            text = stringResource(R.string.action_delete),
                            onClick = { onAction(BottleDialog.Delete) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    DangerButton(
                        text = stringResource(R.string.action_delete),
                        onClick = { onAction(BottleDialog.Delete) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.bottle_section_photos),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (data.frontPhoto == null && data.backPhoto == null) {
                    Text(
                        text = stringResource(R.string.bottle_no_photo),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.frontPhoto?.let { file ->
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.photo_front),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Spacer(Modifier.height(4.dp))
                                LocalPhoto(
                                    file = file,
                                    contentDescription = stringResource(R.string.photo_front),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(160.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                    onClick = { onPhotoClick(file) },
                                )
                            }
                        }
                        data.backPhoto?.let { file ->
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.photo_back),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Spacer(Modifier.height(4.dp))
                                LocalPhoto(
                                    file = file,
                                    contentDescription = stringResource(R.string.photo_back),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(160.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                    onClick = { onPhotoClick(file) },
                                )
                            }
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.bottle_section_tastings),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (detail.status == BottleStatus.IN_STORAGE) {
                        TextButton(
                            onClick = onAddTasting,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.action_add_tasting))
                        }
                    }
                }
                if (data.tastings.isEmpty()) {
                    Text(
                        text = stringResource(R.string.bottle_no_tastings),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    data.tastings.forEach { tasting ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenTasting(tasting.tastingId) }
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = Formatters.formatDateTime(tasting.tasting.tastedAt),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                RatingBadge(tasting.rating)
                            }
                            tasting.tasting.occasion?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            tasting.tasting.notes?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                Text(
                    text = stringResource(R.string.bottle_section_catalog),
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedAccentButton(
                    text = stringResource(R.string.action_edit_vintage),
                    onClick = onEditVintage,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedAccentButton(
                    text = stringResource(R.string.action_edit_wine),
                    onClick = onEditWine,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedAccentButton(
                    text = stringResource(R.string.action_edit_producer),
                    onClick = onEditProducer,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun FormDialog(
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    saving: Boolean,
    confirmEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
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
                Text(text = title, style = MaterialTheme.typography.titleLarge)
                content()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss, enabled = !saving) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onConfirm, enabled = !saving && confirmEnabled) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrinkDialog(
    onDismiss: () -> Unit,
    onConsume: suspend (TastingInput) -> String?,
) {
    val scope = rememberCoroutineScope()
    var form by remember { mutableStateOf<TastingFormState>(defaultTastingForm()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val dateError = stringResource(R.string.error_date_invalid)

    FormDialog(
        title = stringResource(R.string.drink_dialog_title),
        confirmLabel = stringResource(R.string.action_save),
        onDismiss = onDismiss,
        onConfirm = {
            val input = form.toInput()
            if (input == null) {
                error = dateError
            } else {
                error = null
                saving = true
                scope.launch {
                    val message = onConsume(input)
                    saving = false
                    if (message == null) onDismiss() else error = message
                }
            }
        },
        saving = saving,
    ) {
        TastingFormContent(
            state = form,
            onChange = { form = it },
        )
        if (error != null) {
            Text(
                text = error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun GiftDialog(
    onDismiss: () -> Unit,
    onGift: suspend (recipient: String, date: String?, occasion: String?) -> String?,
) {
    val scope = rememberCoroutineScope()
    var recipient by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var occasion by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val nameRequired = stringResource(R.string.add_name_required)

    FormDialog(
        title = stringResource(R.string.bottle_gift_dialog_title),
        confirmLabel = stringResource(R.string.action_save),
        onDismiss = onDismiss,
        onConfirm = {
            if (recipient.isBlank()) {
                error = nameRequired
            } else {
                error = null
                saving = true
                scope.launch {
                    val message = onGift(
                        recipient.trim(),
                        date.trim().ifEmpty { null },
                        occasion.trim().ifEmpty { null },
                    )
                    saving = false
                    if (message == null) onDismiss() else error = message
                }
            }
        },
        saving = saving,
    ) {
        FormField(
            value = recipient,
            onValueChange = { recipient = it },
            label = stringResource(R.string.bottle_gift_recipient) + " *",
        )
        FormField(
            value = date,
            onValueChange = { date = it },
            label = stringResource(R.string.bottle_event_date),
            placeholder = stringResource(R.string.field_date_format_hint),
        )
        FormField(
            value = occasion,
            onValueChange = { occasion = it },
            label = stringResource(R.string.label_occasion),
        )
        if (error != null) {
            Text(
                text = error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun LoseDialog(
    onDismiss: () -> Unit,
    onLose: suspend (date: String?, note: String?) -> String?,
) {
    val scope = rememberCoroutineScope()
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var note by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    FormDialog(
        title = stringResource(R.string.bottle_lose_dialog_title),
        confirmLabel = stringResource(R.string.action_confirm),
        onDismiss = onDismiss,
        onConfirm = {
            error = null
            saving = true
            scope.launch {
                val message = onLose(date.trim().ifEmpty { null }, note.trim().ifEmpty { null })
                saving = false
                if (message == null) onDismiss() else error = message
            }
        },
        saving = saving,
    ) {
        FormField(
            value = date,
            onValueChange = { date = it },
            label = stringResource(R.string.bottle_event_date),
            placeholder = stringResource(R.string.field_date_format_hint),
        )
        FormField(
            value = note,
            onValueChange = { note = it },
            label = stringResource(R.string.bottle_lose_note),
            singleLine = false,
            minLines = 2,
        )
        if (error != null) {
            Text(
                text = error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
