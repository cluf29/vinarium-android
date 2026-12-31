// Error strings resolved from the current context inside camera callbacks.
@file:Suppress("LocalContextGetResourceValueCall")

package ch.cluf.vinarium.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.Validation
import ch.cluf.vinarium.data.model.WineWithProducer
import ch.cluf.vinarium.data.net.OpenFoodFactsResult
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.Dest
import ch.cluf.vinarium.ui.components.SecondaryScaffold
import ch.cluf.vinarium.ui.components.WineColorDot
import ch.cluf.vinarium.ui.format.wineColorLabel
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.ReaderException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

private data class ScanLookup(
    val code: String,
    val matches: List<WineWithProducer>,
)

private enum class OnlineLookupState {
    IDLE,
    LOADING,
    NOT_FOUND,
    ERROR,
}

class BarcodeAnalyzer(private val onDetected: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader().apply {
        val hints = mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(
                BarcodeFormat.EAN_13,
                BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_128,
            ),
            DecodeHintType.TRY_HARDER to true,
        )
        setHints(hints)
    }

    @Volatile
    var paused: Boolean = false

    private var lastCode: String? = null
    private var lastAt = 0L
    private var lastFrameAt = 0L

    override fun analyze(image: ImageProxy) {
        try {
            if (paused) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastFrameAt < 120) return
            lastFrameAt = now
            val raw = image.toBitmap()
            val rotation = image.imageInfo.rotationDegrees
            val bitmap: Bitmap = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                if (rotated !== raw) raw.recycle()
                rotated
            } else {
                raw
            }
            try {
                val width = bitmap.width
                val height = bitmap.height
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                val source = RGBLuminanceSource(width, height, pixels)
                val binary = BinaryBitmap(HybridBinarizer(source))
                val result = try {
                    reader.decodeWithState(binary)
                } catch (_: ReaderException) {
                    null
                } finally {
                    reader.reset()
                }
                if (result != null) {
                    val code = result.text.trim()
                    if (code.isNotEmpty() && (code != lastCode || now - lastAt > 2500)) {
                        lastCode = code
                        lastAt = now
                        onDetected(code)
                    }
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } catch (_: Throwable) {
            // Unreadable frame: keep scanning.
        } finally {
            image.close()
        }
    }
}

@Composable
fun ScanScreen(container: AppContainer, nav: AppNav) {
    val repository = container.repository
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    var paused by remember { mutableStateOf(false) }
    var busyLookup by remember { mutableStateOf(false) }
    var scanResult by remember { mutableStateOf<ScanLookup?>(null) }
    var onlineState by remember { mutableStateOf(OnlineLookupState.IDLE) }
    var manualCode by remember { mutableStateOf("") }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val genericError = stringResource(R.string.error_generic)
    val emptyCodeMsg = stringResource(R.string.scan_empty_code)

    fun closeResult() {
        scanResult = null
        paused = false
        onlineState = OnlineLookupState.IDLE
    }

    fun lookupCode(code: String) {
        val clean = code.trim()
        if (clean.isEmpty()) {
            nav.showMessage(emptyCodeMsg)
            return
        }
        if (busyLookup) return
        paused = true
        busyLookup = true
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                repository.findWinesByBarcode(clean).mapNotNull { wine ->
                    val producer = repository.getProducer(wine.producerId) ?: return@mapNotNull null
                    WineWithProducer(wine, producer.name)
                }
            }
            busyLookup = false
            onlineState = OnlineLookupState.IDLE
            scanResult = ScanLookup(clean, found)
        }
    }

    fun lookupOnline(code: String) {
        if (onlineState == OnlineLookupState.LOADING) return
        if (!Validation.isLookupableBarcode(code)) return
        val pending = scanResult ?: return
        onlineState = OnlineLookupState.LOADING
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { container.openFoodFacts.lookup(code) }
            if (scanResult !== pending) return@launch
            when (outcome) {
                is OpenFoodFactsResult.Found -> {
                    closeResult()
                    nav.push(Dest.AddWizard(barcode = code, lookup = outcome.product))
                }
                OpenFoodFactsResult.NotFound -> onlineState = OnlineLookupState.NOT_FOUND
                OpenFoodFactsResult.InvalidCode -> onlineState = OnlineLookupState.ERROR
                OpenFoodFactsResult.Failed -> onlineState = OnlineLookupState.ERROR
            }
        }
    }

    val onCodeState = rememberUpdatedState<(String) -> Unit> { code ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        lookupCode(code)
    }
    val analyzer = remember {
        BarcodeAnalyzer { code ->
            mainExecutor.execute { onCodeState.value(code) }
        }
    }
    SideEffect { analyzer.paused = paused || scanResult != null }

    DisposableEffect(hasPermission, lifecycleOwner) {
        var provider: ProcessCameraProvider? = null
        var analysis: ImageAnalysis? = null
        var active = true
        if (hasPermission) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    if (!active) return@addListener
                    try {
                        val cameraProvider = future.get()
                        provider = cameraProvider
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val imageAnalysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        imageAnalysis.setAnalyzer(analysisExecutor, analyzer)
                        analysis = imageAnalysis
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalysis,
                        )
                    } catch (t: Throwable) {
                        cameraError = t.message ?: context.getString(R.string.error_generic)
                    }
                },
                mainExecutor,
            )
        }
        onDispose {
            active = false
            analysis?.clearAnalyzer()
            provider?.unbindAll()
        }
    }
    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    SecondaryScaffold(
        title = stringResource(R.string.scan_title),
        onBack = { nav.pop() },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (!hasPermission) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.scan_permission_needed),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.padding(4.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.action_camera_permission))
                        }
                    }
                } else {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize(),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.scan_instruction),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                val error = cameraError
                if (error != null) {
                    Text(
                        text = stringResource(R.string.scan_camera_error, error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(8.dp),
                    )
                }
            }

            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it },
                        label = { Text(stringResource(R.string.scan_manual_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { lookupCode(manualCode) },
                        enabled = !busyLookup,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.action_search))
                    }
                }
            }
        }
    }

    val result = scanResult
    if (result != null) {
        if (result.matches.isEmpty()) {
            val canLookupOnline = Validation.isLookupableBarcode(result.code)
            AlertDialog(
                onDismissRequest = { closeResult() },
                title = { Text(stringResource(R.string.scan_not_found_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.scan_not_found_body, result.code))
                        when (onlineState) {
                            OnlineLookupState.NOT_FOUND -> Text(
                                text = stringResource(R.string.scan_online_not_found),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            OnlineLookupState.ERROR -> Text(
                                text = stringResource(R.string.scan_online_error),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            else -> Unit
                        }
                        if (!canLookupOnline) {
                            Text(
                                text = stringResource(R.string.scan_online_unsupported_code),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { lookupOnline(result.code) },
                            enabled = canLookupOnline && onlineState != OnlineLookupState.LOADING,
                        ) {
                            Text(
                                stringResource(
                                    if (onlineState == OnlineLookupState.LOADING) {
                                        R.string.scan_online_searching
                                    } else {
                                        R.string.scan_online_search
                                    },
                                ),
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        closeResult()
                        nav.push(Dest.AddWizard(barcode = result.code))
                    }) {
                        Text(stringResource(R.string.scan_add_with_code))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { closeResult() }) {
                        Text(stringResource(R.string.scan_continue))
                    }
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { closeResult() },
                title = { Text(stringResource(R.string.scan_found_title, result.code)) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        result.matches.forEach { item ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    WineColorDot(color = item.wine.color, size = 12)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.wine.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${item.producerName} · ${wineColorLabel(item.wine.color)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = {
                                        closeResult()
                                        nav.push(Dest.WineDetail(item.wine.id))
                                    }) {
                                        Text(stringResource(R.string.scan_wine_details))
                                    }
                                    TextButton(onClick = {
                                        closeResult()
                                        nav.push(
                                            Dest.AddWizard(
                                                barcode = result.code,
                                                wineId = item.wine.id,
                                            ),
                                        )
                                    }) {
                                        Text(stringResource(R.string.scan_add_purchase))
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { closeResult() }) {
                        Text(stringResource(R.string.scan_continue))
                    }
                },
            )
        }
    }
}
