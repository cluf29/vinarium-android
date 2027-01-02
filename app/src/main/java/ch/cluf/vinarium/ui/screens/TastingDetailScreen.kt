package ch.cluf.vinarium.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.ShareText
import ch.cluf.vinarium.data.model.TastingDetail
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.DangerButton
import ch.cluf.vinarium.ui.components.DetailLine
import ch.cluf.vinarium.ui.components.EmptyState
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.components.LocalPhoto
import ch.cluf.vinarium.ui.components.OutlinedAccentButton
import ch.cluf.vinarium.ui.components.PhotoViewerDialog
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.rememberImageAcquirer
import ch.cluf.vinarium.ui.components.rememberShareLabels
import ch.cluf.vinarium.ui.components.rememberShareLocale
import ch.cluf.vinarium.ui.components.shareTextIntent
import ch.cluf.vinarium.ui.format.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class TastingDetailData(
    val detail: TastingDetail,
    val photos: List<Pair<String, File>>,
)

@Composable
fun TastingDetailScreen(container: AppContainer, nav: AppNav, tastingId: Long) {
    val repository = container.repository
    val photoStore = container.photoStore
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val shareLabels = rememberShareLabels()
    val shareLocale = rememberShareLocale()
    val shareChooserTitle = stringResource(R.string.share_chooser)

    var data by remember { mutableStateOf<TastingDetailData?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var confirmDeleteTasting by remember { mutableStateOf(false) }
    var photoToDelete by remember { mutableStateOf<String?>(null) }
    var viewerFile by remember { mutableStateOf<File?>(null) }

    val genericError = stringResource(R.string.error_generic)
    val cameraDeniedMsg = stringResource(R.string.error_camera_permission)
    val photoDeletedMsg = stringResource(R.string.message_photo_deleted)
    val tastingDeletedMsg = stringResource(R.string.message_tasting_deleted)

    LaunchedEffect(tastingId, reloadKey) {
        val result = withContext(Dispatchers.IO) {
            val detail = repository.getTasting(tastingId) ?: return@withContext null
            val photos = repository.tastingPhotoPaths(tastingId).mapNotNull { relative ->
                val file = runCatching { photoStore.resolve(relative) }.getOrNull()
                    ?.takeIf { it.isFile }
                    ?: return@mapNotNull null
                relative to file
            }
            TastingDetailData(detail, photos)
        }
        data = result
        loaded = true
    }

    val acquirer = rememberImageAcquirer(
        onImage = { uri ->
            busy = true
            try {
                withContext(Dispatchers.IO) { repository.addTastingPhoto(tastingId, uri) }
                reloadKey++
            } finally {
                busy = false
            }
        },
        onCameraDenied = { nav.showMessage(cameraDeniedMsg) },
        onFailure = { nav.showMessage(it.message ?: genericError) },
    )

    SecondaryScaffold(
        title = stringResource(R.string.tasting_detail_title),
        onBack = { nav.pop() },
        actions = {
            val currentData = data
            if (currentData != null) {
                val shareText = ShareText.tasting(
                    detail = currentData.detail,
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
                IconButton(onClick = { nav.push(Dest.TastingEdit(tastingId, null)) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.action_edit),
                    )
                }
            }
        },
    ) { padding ->
        val current = data
        when {
            !loaded -> LoadingState(Modifier.padding(padding))
            current == null -> Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(title = stringResource(R.string.tasting_not_found))
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val detail = current.detail
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = detail.wineName,
                            style = MaterialTheme.typography.titleLarge,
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
                        Text(
                            text = Formatters.formatDateTime(detail.tasting.tastedAt),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = if (detail.rating != null) {
                                stringResource(
                                    R.string.rating_value_format,
                                    Formatters.formatRating(detail.rating),
                                )
                            } else {
                                stringResource(R.string.label_unspecified)
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        TextButton(
                            onClick = { nav.push(Dest.BottleDetail(detail.bottle.id)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.tasting_bottle_link))
                        }
                    }
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        DetailLine(
                            label = stringResource(R.string.label_notes_tasting),
                            value = detail.tasting.notes,
                        )
                        DetailLine(
                            label = stringResource(R.string.label_occasion),
                            value = detail.tasting.occasion,
                        )
                        DetailLine(
                            label = stringResource(R.string.label_companions),
                            value = detail.tasting.companions,
                        )
                        DetailLine(
                            label = stringResource(R.string.label_would_rebuy),
                            value = when (detail.tasting.wouldRebuy) {
                                true -> stringResource(R.string.label_yes)
                                false -> stringResource(R.string.label_no)
                                null -> stringResource(R.string.label_unspecified)
                            },
                        )
                    }
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tasting_photos),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (current.photos.isEmpty()) {
                            Text(
                                text = stringResource(R.string.tasting_photos_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            current.photos.forEach { (relative, file) ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    LocalPhoto(
                                        file = file,
                                        contentDescription = stringResource(R.string.cd_photo),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(200.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                        maxDimension = 1200,
                                        onClick = { viewerFile = file },
                                    )
                                    IconButton(
                                        onClick = { photoToDelete = relative },
                                        modifier = Modifier.align(Alignment.TopEnd),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_delete),
                                            contentDescription = stringResource(R.string.action_delete_photo),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedAccentButton(
                                text = stringResource(R.string.action_take_photo),
                                onClick = { acquirer.capture() },
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                leadingIconRes = R.drawable.ic_camera,
                            )
                            OutlinedAccentButton(
                                text = stringResource(R.string.action_pick_gallery),
                                onClick = { acquirer.pickFromGallery() },
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                leadingIconRes = R.drawable.ic_gallery,
                            )
                        }
                        val serverPhotos = detail.tasting.photoFileIds.size
                        if (serverPhotos > 0) {
                            Text(
                                text = stringResource(R.string.tasting_server_photos, serverPhotos),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { nav.push(Dest.TastingEdit(tastingId, null)) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.action_edit))
                    }
                    DangerButton(
                        text = stringResource(R.string.action_delete),
                        onClick = { confirmDeleteTasting = true },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (confirmDeleteTasting) {
        ConfirmDialog(
            title = stringResource(R.string.tasting_delete_title),
            message = stringResource(R.string.tasting_delete_body),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmDeleteTasting = false
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) { repository.deleteTasting(tastingId) }
                    }
                    result.onSuccess {
                        nav.showMessage(tastingDeletedMsg)
                        nav.pop()
                    }.onFailure {
                        nav.showMessage(it.message ?: genericError)
                    }
                }
            },
            onDismiss = { confirmDeleteTasting = false },
        )
    }

    val pendingPhoto = photoToDelete
    if (pendingPhoto != null) {
        AlertDialog(
            onDismissRequest = { photoToDelete = null },
            title = { Text(stringResource(R.string.tasting_delete_photo_title)) },
            text = { Text(stringResource(R.string.tasting_delete_photo_body)) },
            confirmButton = {
                TextButton(onClick = {
                    photoToDelete = null
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                repository.deleteLocalTastingPhoto(tastingId, pendingPhoto)
                            }
                        }
                        result.onSuccess {
                            nav.showMessage(photoDeletedMsg)
                            reloadKey++
                        }.onFailure {
                            nav.showMessage(it.message ?: genericError)
                        }
                    }
                }) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { photoToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val openViewer = viewerFile
    if (openViewer != null) {
        PhotoViewerDialog(file = openViewer, onDismiss = { viewerFile = null })
    }
}
