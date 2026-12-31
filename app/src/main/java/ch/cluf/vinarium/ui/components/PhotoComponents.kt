package ch.cluf.vinarium.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import ch.cluf.vinarium.R
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.photo.PhotoStore
import ch.cluf.vinarium.data.repo.VinariumRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun decodeSampled(file: File, maxDimension: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = PhotoStore.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        BitmapFactory.decodeFile(file.absolutePath, options)
    } catch (_: Throwable) {
        null
    }
}

@Composable
fun LocalPhoto(
    file: File?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxDimension: Int = 800,
    contentScale: ContentScale = ContentScale.Crop,
    onClick: (() -> Unit)? = null,
) {
    val fileKey = file?.absolutePath
    val modifiedKey = file?.let { if (it.isFile) it.lastModified() else 0L } ?: 0L
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = fileKey, key2 = modifiedKey) {
        value = withContext(Dispatchers.IO) {
            file?.takeIf { it.isFile }?.let { decodeSampled(it, maxDimension) }
        }
    }
    val bmp = bitmap
    val baseModifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = baseModifier,
        )
    } else {
        Box(
            modifier = baseModifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_camera),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PhotoViewerDialog(file: File?, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            if (file != null) {
                LocalPhoto(
                    file = file,
                    contentDescription = stringResource(R.string.cd_photo),
                    modifier = Modifier.fillMaxSize(),
                    maxDimension = 2000,
                    contentScale = ContentScale.Fit,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.action_close),
                    tint = Color.White,
                )
            }
        }
    }
}

class ImageAcquirer internal constructor(
    val capture: () -> Unit,
    val pickFromGallery: () -> Unit,
)

/**
 * Handles the camera permission, a FileProvider-backed TakePicture capture in
 * the app cache directory, and the system photo picker. [onImage] is called
 * with the resulting content/capture [Uri] and may suspend (IO import).
 */
@Composable
fun rememberImageAcquirer(
    onImage: suspend (Uri) -> Unit,
    onCameraDenied: () -> Unit,
    onFailure: (Throwable) -> Unit,
): ImageAcquirer {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pendingFile = remember { mutableStateOf<File?>(null) }
    val pendingUri = remember { mutableStateOf<Uri?>(null) }
    val imageState = rememberUpdatedState(onImage)
    val deniedState = rememberUpdatedState(onCameraDenied)
    val failureState = rememberUpdatedState(onFailure)

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingUri.value
        val file = pendingFile.value
        pendingUri.value = null
        pendingFile.value = null
        if (success && uri != null) {
            scope.launch {
                try {
                    imageState.value(uri)
                } catch (t: Throwable) {
                    failureState.value(t)
                } finally {
                    file?.delete()
                }
            }
        } else {
            file?.delete()
        }
    }

    fun launchCapture() {
        try {
            val captureDir = File(context.cacheDir, "captures").apply { mkdirs() }
            val file = File.createTempFile("vinarium_capture_", ".jpg", captureDir)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingFile.value = file
            pendingUri.value = uri
            takePicture.launch(uri)
        } catch (t: Throwable) {
            failureState.value(t)
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCapture() else deniedState.value()
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    imageState.value(uri)
                } catch (t: Throwable) {
                    failureState.value(t)
                }
            }
        }
    }

    return ImageAcquirer(
        capture = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            if (granted) launchCapture() else permission.launch(Manifest.permission.CAMERA)
        },
        pickFromGallery = {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
    )
}

@Composable
fun LabelPhotoEditor(
    repository: VinariumRepository,
    vintageId: Long,
    side: PhotoSide,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPhotoChanged: (() -> Unit)? = null,
    refreshKey: Int = 0,
) {
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<File?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    var viewerOpen by remember { mutableStateOf(false) }

    val cameraDeniedMsg = stringResource(R.string.error_camera_permission)
    val genericError = stringResource(R.string.error_generic)
    val label = stringResource(
        if (side == PhotoSide.FRONT) R.string.photo_front else R.string.photo_back,
    )
    val photoDesc = stringResource(R.string.cd_photo)

    LaunchedEffect(vintageId, side, reloadKey, refreshKey) {
        file = withContext(Dispatchers.IO) { repository.vintagePhotoFile(vintageId, side) }
    }

    val acquirer = rememberImageAcquirer(
        onImage = { uri ->
            try {
                withContext(Dispatchers.IO) {
                    repository.saveVintagePhoto(vintageId, side, uri)
                }
                reloadKey++
                onPhotoChanged?.invoke()
            } catch (t: Throwable) {
                onMessage(t.message ?: genericError)
            }
        },
        onCameraDenied = { onMessage(cameraDeniedMsg) },
        onFailure = { t -> onMessage(t.message ?: genericError) },
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.size(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LocalPhoto(
                file = file,
                contentDescription = photoDesc,
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(8.dp)),
                onClick = if (file != null) ({ viewerOpen = true }) else null,
            )
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row {
                    FilledTonalIconButton(onClick = { acquirer.capture() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_camera),
                            contentDescription = stringResource(R.string.action_take_photo),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    FilledTonalIconButton(onClick = { acquirer.pickFromGallery() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_gallery),
                            contentDescription = stringResource(R.string.action_pick_gallery),
                        )
                    }
                    if (file != null) {
                        Spacer(Modifier.width(4.dp))
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = stringResource(R.string.action_delete_photo),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (viewerOpen && file != null) {
        PhotoViewerDialog(file = file, onDismiss = { viewerOpen = false })
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.photo_delete_title)) },
            text = { Text(stringResource(R.string.photo_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                repository.deleteVintagePhoto(vintageId, side)
                            }
                            reloadKey++
                            onPhotoChanged?.invoke()
                        } catch (t: Throwable) {
                            onMessage(t.message ?: genericError)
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
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
