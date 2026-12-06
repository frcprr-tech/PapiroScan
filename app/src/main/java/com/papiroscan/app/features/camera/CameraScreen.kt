package com.papiroscan.app.features.camera

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.MediaActionSound
import android.view.OrientationEventListener
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import java.util.concurrent.atomic.AtomicBoolean as SensorFlag
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.papiroscan.app.PapiroScanApplication
import com.papiroscan.app.core.cv.CornerStabilizer
import com.papiroscan.app.core.cv.DocumentCornerDetector
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.cv.LightingHealth
import com.papiroscan.app.core.cv.NormalizedQuad
import com.papiroscan.app.core.cv.SerializablePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.opencv.core.Mat
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScanMode(val label: String, val defaultPreset: FilterPreset) {
    DOCUMENT("Documento", FilterPreset.ORIGINAL), // el filtro real lo decide el usuario en Ajustes
    ID_CARD("Cédula / ID", FilterPreset.ORIGINAL),
    BOOK_CURVED("Libro", FilterPreset.CRISP_DOCUMENT),
    RECEIPT("Recibo", FilterPreset.THERMAL_RECEIPT),
    WHITEBOARD("Pizarra", FilterPreset.CRISP_DOCUMENT),
    QR_BARCODE("QR / Barras", FilterPreset.ORIGINAL)
}

@Composable
fun CameraScreen(
    initialMode: ScanMode,
    existingBatchCount: Int = 0,
    initialIdCardFrontPath: String? = null,
    onIdCardFrontPathChanged: (String?) -> Unit = {},
    onCaptureReady: (file: File, detectedQuad: NormalizedQuad?, mode: ScanMode) -> Unit,
    onIdCardPairReady: ((frontFile: File, frontQuad: NormalizedQuad?, backFile: File, backQuad: NormalizedQuad?) -> Unit)? = null,
    onImportUris: (uris: List<Uri>, mode: ScanMode) -> Unit,
    onOpenBatchEditor: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    com.papiroscan.app.core.ui.components.FirstTimeTip("camera", "Cómo escanear perfecto", "Pon la hoja sobre un fondo que contraste y con buena luz. Cuando el marco se ponga verde, quédate quieto: se captura solo (puedes cambiar el tiempo con el botón del reloj). Si hay poca luz te ofreceré la linterna, y arriba verás consejos como \"Acércate\" o \"Hay un reflejo\".")
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("PapiroScan", text))
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) { if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA) }

    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    var selectedMode by remember { mutableStateOf(initialMode) }
    var twoSidedIdCard by remember { mutableStateOf(true) }
    var idCardFrontFile by remember(initialIdCardFrontPath) {
        mutableStateOf(initialIdCardFrontPath?.let(::File)?.takeIf { it.exists() })
    }
    var idCardFrontQuad by remember { mutableStateOf<NormalizedQuad?>(null) }

    var torchEnabled by remember { mutableStateOf(false) }
    var showGrid by remember { mutableStateOf(true) }
    // Modo lote: se recuerda entre usos (quien escanea muchas páginas lo deja encendido)
    var isCapturing by remember { mutableStateOf(false) }
    var lastThumb by remember { mutableStateOf<Bitmap?>(null) }
    var localBatchFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    var liveQuad by remember { mutableStateOf<NormalizedQuad?>(null) }
    var manualQuad by remember { mutableStateOf<NormalizedQuad?>(null) }
    var dragStartPt by remember { mutableStateOf<Offset?>(null) }
    var dragCurrentPt by remember { mutableStateOf<Offset?>(null) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }

    var frameAspect by remember { mutableFloatStateOf(3f / 4f) }
    var stabilityProgress by remember { mutableFloatStateOf(0f) }
    var lightingHealth by remember { mutableStateOf(LightingHealth.OK) }
    var detectMs by remember { mutableLongStateOf(0L) }
    var lastAutoShotMs by remember { mutableLongStateOf(0L) }
    var detectedBarcode by remember { mutableStateOf<DetectedBarcode?>(null) }

    // --- Captura automática al mantener el encuadre (útil en tabletas y con una sola mano) ---
    val camPrefs = remember { context.getSharedPreferences("camera_prefs", Context.MODE_PRIVATE) }
    var holdSeconds by remember { mutableIntStateOf(camPrefs.getInt("hold_seconds", 3)) } // 0 = apagado
    var holdStartMs by remember { mutableLongStateOf(0L) }
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var holdArmed by remember { mutableStateOf(true) }
    var lastStableMs by remember { mutableLongStateOf(0L) }
    var lastQuadSeenMs by remember { mutableLongStateOf(0L) }
    var capturedQuad by remember { mutableStateOf<NormalizedQuad?>(null) }
    val shutterSound = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }
    DisposableEffect(Unit) { onDispose { shutterSound.release() } }

    // --- Poca luz: se lee la sensibilidad (ISO) y el tiempo de exposición reales del sensor ---
    val sensorLowLight = remember { SensorFlag(false) }
    var lowLightSinceMs by remember { mutableLongStateOf(0L) }
    var suggestTorch by remember { mutableStateOf(false) }
    // Consejo de encuadre en vivo (acércate, aléjate, de frente, reflejo, fondo) con algo de paciencia para no parpadear
    var guidanceHint by remember { mutableStateOf<String?>(null) }
    var guidanceCandidate by remember { mutableStateOf<String?>(null) }
    var guidanceSinceMs by remember { mutableStateOf(0L) }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    // --- Zoom (pellizcar o botones), brillo (compensación de exposición) y resolución real de la foto ---
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(1f) }
    var showExposure by remember { mutableStateOf(false) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var exposureMin by remember { mutableIntStateOf(0) }
    var exposureMax by remember { mutableIntStateOf(0) }
    var captureMegapixels by remember { mutableStateOf<Float?>(null) }
    fun applyZoom(ratio: Float) {
        val clamped = ratio.coerceIn(minZoom, maxZoom.coerceAtLeast(minZoom))
        zoomRatio = clamped
        boundCamera?.cameraControl?.setZoomRatio(clamped)
    }
    fun applyExposure(index: Int) {
        val clamped = index.coerceIn(exposureMin, exposureMax)
        exposureIndex = clamped
        boundCamera?.cameraControl?.setExposureCompensationIndex(clamped)
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var imageAnalysis by remember { mutableStateOf<ImageAnalysis?>(null) }

    val stabilizer = remember { CornerStabilizer(alpha = 0.24f, requiredStableFrames = 5) }
    val barcodeHelper = remember { BarcodeScannerHelper() }
    val isScanningBarcode = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    val isOptimalCaptureReady = manualQuad != null ||
        (liveQuad != null && stabilityProgress >= 0.72f) ||
        (selectedMode == ScanMode.QR_BARCODE && detectedBarcode != null)

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris -> if (uris.isNotEmpty()) onImportUris(uris, selectedMode) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) onImportUris(uris, selectedMode) }

    fun resetToAutoDetection() {
        manualQuad = null
        stabilizer.resetStability()
        stabilityProgress = 0f
        statusBanner = "Detección automática activada"
    }

    fun mapScreenOffsetToNormalizedFrame(pt: Offset, viewSize: IntSize, aspect: Float): SerializablePoint {
        val viewW = viewSize.width.toFloat().coerceAtLeast(1f)
        val viewH = viewSize.height.toFloat().coerceAtLeast(1f)
        val viewAspect = viewW / viewH
        return if (aspect > viewAspect) {
            val drawnW = viewH * aspect
            val offsetX = (viewW - drawnW) / 2f
            SerializablePoint(((pt.x - offsetX) / drawnW).coerceIn(0.01f, 0.99f), (pt.y / viewH).coerceIn(0.01f, 0.99f))
        } else {
            val drawnH = viewW / aspect.coerceAtLeast(0.1f)
            val offsetY = (viewH - drawnH) / 2f
            SerializablePoint((pt.x / viewW).coerceIn(0.01f, 0.99f), ((pt.y - offsetY) / drawnH).coerceIn(0.01f, 0.99f))
        }
    }

    /** Enfoca en el centro (donde está el documento) antes de la captura automática. */
    fun focusCenter() {
        val cam = boundCamera ?: return
        runCatching {
            val point = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(0.5f, 0.5f)
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                .build()
            cam.cameraControl.startFocusAndMetering(action)
        }
    }

    fun quadDistance(a: NormalizedQuad, b: NormalizedQuad): Float {
        val pa = a.asList(); val pb = b.asList()
        var d = 0f
        for (i in 0 until 4) d += kotlin.math.hypot(pa[i].x - pb[i].x, pa[i].y - pb[i].y)
        return d / 4f
    }

    fun triggerCapture(autoTriggered: Boolean = false) {
        val capture = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true
        // filesDir: la caché puede vaciarse antes de que el usuario guarde o pase a Borradores
        val scansDir = File(context.filesDir, "captures").apply { mkdirs() }
        val outFile = File(scansDir, "cap_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        val quadSnapshot = manualQuad ?: liveQuad ?: if (selectedMode == ScanMode.ID_CARD) {
            NormalizedQuad.cardGuideFrame()
        } else null

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    scope.launch(Dispatchers.Default) {
                        val thumb = ImageUtils.loadUprightBitmap(outFile, maxDimension = 220)
                        if (thumb != null) lastThumb = thumb
                    }

                    if (selectedMode == ScanMode.ID_CARD && twoSidedIdCard && onIdCardPairReady != null) {
                        val front = idCardFrontFile
                        if (front == null) {
                            idCardFrontFile = outFile
                            idCardFrontQuad = quadSnapshot
                            onIdCardFrontPathChanged(outFile.absolutePath)
                            manualQuad = null
                            stabilizer.resetStability()
                            statusBanner = "Frente guardado. Ahora escanea el REVERSO"
                            return
                        } else {
                            val fQuad = idCardFrontQuad
                            idCardFrontFile = null
                            idCardFrontQuad = null
                            onIdCardFrontPathChanged(null)
                            manualQuad = null
                            localBatchFiles = localBatchFiles + outFile
                            onIdCardPairReady(front, fQuad, outFile, quadSnapshot)
                            return
                        }
                    }

                    localBatchFiles = localBatchFiles + outFile
                    manualQuad = null
                    if (existingBatchCount > 0 || localBatchFiles.size > 1) {
                        stabilizer.resetStability()
                        statusBanner = if (autoTriggered) "Auto-captura #${existingBatchCount + localBatchFiles.size}"
                        else "Página #${existingBatchCount + localBatchFiles.size} agregada al lote"
                    }
                    onCaptureReady(outFile, quadSnapshot, selectedMode)
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    val prefs = context.getSharedPreferences("camera_prefs", android.content.Context.MODE_PRIVATE)
                    if (prefs.getBoolean(CAMERA_MAX_QUALITY_KEY, true) && prefs.getBoolean(CAMERA_SENSOR_FULL_RES_KEY, true)) {
                        // Algunos teléfonos aceptan la resolución completa pero fallan al disparar: se apaga
                        // sola para que la próxima vez funcione, y queda registrado para el reporte.
                        prefs.edit().putBoolean(CAMERA_SENSOR_FULL_RES_KEY, false).apply()
                        com.papiroscan.app.core.diagnostics.EventLog.record(context, "Cámara: falló la captura con resolución completa (${exception.imageCaptureError}); se desactivó")
                        statusBanner = "Tu cámara no admite la resolución completa. Se desactivó: sal y vuelve a abrir la cámara."
                    } else {
                        statusBanner = "Error al capturar: ${exception.message}"
                    }
                }
            }
        )
    }

    /**
     * Se llama con cada análisis. Si el documento se mantiene estable [holdSeconds] segundos, toma la
     * foto sola. Para volver a disparar hay que cambiar de página o mover el encuadre (no repite fotos).
     */
    fun onDetectionTick(now: Long, stable: Boolean, quad: NormalizedQuad?) {
        if (quad != null) lastQuadSeenMs = now
        val moved = quad != null && capturedQuad?.let { quadDistance(it, quad) > 0.06f } == true
        if ((quad == null && now - lastQuadSeenMs > 300L) || moved) {
            holdArmed = true
            capturedQuad = null
        }
        if (!stable || quad == null) {
            if (now - lastStableMs > 350L) { holdStartMs = 0L; holdProgress = 0f }
            return
        }
        lastStableMs = now
        val holdMs = holdSeconds * 1000L
        if (holdMs <= 0L || manualQuad != null || selectedMode == ScanMode.QR_BARCODE || isCapturing || !holdArmed) {
            holdStartMs = 0L; holdProgress = 0f
            return
        }
        if (holdStartMs == 0L) {
            holdStartMs = now
            focusCenter()
        }
        holdProgress = ((now - holdStartMs).toFloat() / holdMs).coerceIn(0f, 1f)
        if (now - holdStartMs >= holdMs) {
            holdArmed = false
            capturedQuad = quad
            holdStartMs = 0L
            holdProgress = 0f
            runCatching { shutterSound.play(MediaActionSound.SHUTTER_CLICK) }
            triggerCapture(autoTriggered = true)
        }
    }

    LaunchedEffect(focusPoint) { if (focusPoint != null) { delay(1000); focusPoint = null } }
    LaunchedEffect(statusBanner) { if (statusBanner != null) { delay(2000); statusBanner = null } }
    LaunchedEffect(selectedMode) { stabilizer.resetStability(); liveQuad = null; manualQuad = null; stabilityProgress = 0f }

    DisposableEffect(context) {
        var lastTargetRotation = -1
        val orientationListener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val rot = when (orientation) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                imageCapture?.targetRotation = rot
                imageAnalysis?.targetRotation = rot
                if (rot != lastTargetRotation) {
                    // Al girar el teléfono cambia la orientación del cuadro analizado: un marco ajustado
                    // a mano o suavizado con el giro anterior queda descuadrado. Se vuelve a detectar.
                    if (lastTargetRotation != -1) {
                        manualQuad = null
                        liveQuad = null
                        stabilizer.resetAll()
                        holdStartMs = 0L; holdProgress = 0f
                    }
                    lastTargetRotation = rot
                }
            }
        }
        if (orientationListener.canDetectOrientation()) orientationListener.enable()
        onDispose {
            orientationListener.disable()
            analysisExecutor.shutdown()
            barcodeHelper.close()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCameraPermission) {
            val previewView = remember {
                PreviewView(context).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
            }

            DisposableEffect(lifecycleOwner) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val mainExecutor = ContextCompat.getMainExecutor(context)
                var lastAnalyzedMs = 0L

                val listener = Runnable {
                    val cameraProvider = cameraProviderFuture.get()
                    val sharedResolutionSelector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .build()

                    // Foto: por defecto la resolución más alta del sensor (máxima nitidez). La memoria ya no
                    // es problema: al procesar, una foto de 50 MP se abre reducida desde el decodificador.
                    // Opción «normal»: la mayor que no pase de ~13 MP (nunca una más baja por error, como
                    // pasó en 1.0.2, que en algunos teléfonos caía a 8 MP).
                    val maxQuality = camPrefs.getBoolean(CAMERA_MAX_QUALITY_KEY, true)
                    // Resolución completa del sensor: sin esto, CameraX solo ofrece los tamaños «normales» y
                    // muchos teléfonos de 50/64 MP entregan fotos de 12 MP. Puede hacer el disparo más lento.
                    val sensorFullRes = maxQuality && camPrefs.getBoolean(CAMERA_SENSOR_FULL_RES_KEY, true)
                    fun buildCaptureSelector(fullRes: Boolean) = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                        .apply {
                            if (!maxQuality) setResolutionFilter { sizes, _ ->
                                val limit = 13_500_000L
                                val (fit, over) = sizes.partition { it.width.toLong() * it.height <= limit }
                                fit.sortedByDescending { it.width.toLong() * it.height } + over.sortedBy { it.width.toLong() * it.height }
                            }
                            if (fullRes) setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
                        }
                        .build()
                    // Análisis: 640x480 basta para detectar bordes y gasta mucha menos batería
                    val analysisSelector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(
                            ResolutionStrategy(android.util.Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                        )
                        .build()

                    val previewBuilder = Preview.Builder().setResolutionSelector(sharedResolutionSelector)
                    attachLowLightProbe(previewBuilder, sensorLowLight)
                    val preview = previewBuilder.build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    fun buildCapture(fullRes: Boolean) = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setJpegQuality(97)
                        .setResolutionSelector(buildCaptureSelector(fullRes))
                        .build()
                    var capture = buildCapture(sensorFullRes)
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .setResolutionSelector(analysisSelector)
                        .build()

                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                        if (!isResumed || isCapturing || detectedBarcode != null) {
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        val now = System.currentTimeMillis()
                        // ~7 análisis/s con documento a la vista, ~4/s sin él: suficiente y ahorra batería
                        val minInterval = if (now - lastQuadSeenMs < 1500L) 140L else 240L
                        if (now - lastAnalyzedMs < minInterval) {
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        lastAnalyzedMs = now

                        try {
                            val bmp = imageProxy.toBitmap()
                            val rot = imageProxy.imageInfo.rotationDegrees

                            if (selectedMode == ScanMode.QR_BARCODE) {
                                if (detectedBarcode == null && isScanningBarcode.compareAndSet(false, true)) {
                                    val mat = ImageUtils.bitmapToRgbaMat(bmp)
                                    val rotated = ImageUtils.rotateMatDegrees(mat, rot)
                                    val uprightBmp = ImageUtils.rgbaMatToBitmap(rotated)
                                    mat.release(); rotated.release()
                                    barcodeHelper.scanBitmap(uprightBmp) { code ->
                                        if (code != null) detectedBarcode = code
                                        uprightBmp.recycle()
                                        isScanningBarcode.set(false)
                                    }
                                }
                            } else if (PapiroScanApplication.isOpenCvReady) {
                                val rgba = ImageUtils.bitmapToRgbaMat(bmp)
                                val rotated: Mat = ImageUtils.rotateMatDegrees(rgba, rot)
                                rgba.release()

                                val aspect = rotated.cols().toFloat() / rotated.rows().toFloat().coerceAtLeast(1f)
                                val res = DocumentCornerDetector.detectFromRgbaMat(rotated, preferCardAspect = (selectedMode == ScanMode.ID_CARD))
                                val glare = res.quad?.let { q -> glareFraction(rotated, q) } ?: 0f
                                rotated.release()
                                val hintNow = framingHint(res.quad, glare, selectedMode == ScanMode.ID_CARD)

                                val smoothed = stabilizer.update(res.quad)
                                val stab = stabilizer.stabilityProgress()
                                val stableNow = stabilizer.isReadyForAutoCapture()
                                val lowLight = res.lighting == LightingHealth.LOW_LIGHT || sensorLowLight.get()

                                mainExecutor.execute {
                                    frameAspect = aspect
                                    liveQuad = smoothed
                                    lightingHealth = if (lowLight) LightingHealth.LOW_LIGHT else res.lighting
                                    detectMs = res.elapsedMs
                                    stabilityProgress = stab
                                    // Sugerir la linterna si hay poca luz durante más de 1,5 s
                                    if (lowLight && !torchEnabled) {
                                        if (lowLightSinceMs == 0L) lowLightSinceMs = now
                                        suggestTorch = now - lowLightSinceMs > 1500L
                                    } else {
                                        lowLightSinceMs = 0L
                                        suggestTorch = false
                                    }
                                    onDetectionTick(now, stableNow, smoothed)
                                    // El consejo debe mantenerse 0,9 s antes de mostrarse (y se quita al instante si ya no aplica)
                                    if (hintNow != guidanceCandidate) { guidanceCandidate = hintNow; guidanceSinceMs = now }
                                    guidanceHint = if (hintNow != null && now - guidanceSinceMs > 900L && !suggestTorch) hintNow else null
                                }
                            }
                            bmp.recycle()
                        } catch (_: Throwable) {
                            isScanningBarcode.set(false)
                        } finally {
                            imageProxy.close()
                        }
                    }

                    cameraProvider.unbindAll()
                    // Si el teléfono no acepta la resolución completa junto con la vista previa, se vuelve
                    // a la máxima normal en vez de dejar la cámara en negro.
                    val camera = try {
                        cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                    } catch (e: Exception) {
                        if (!sensorFullRes) throw e
                        com.papiroscan.app.core.diagnostics.EventLog.record(context, "Cámara: resolución completa no admitida (${e.javaClass.simpleName}); se usa la máxima normal")
                        cameraProvider.unbindAll()
                        capture = buildCapture(false)
                        cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                    }
                    boundCamera = camera
                    runCatching {
                        camera.cameraInfo.zoomState.value?.let { z -> minZoom = z.minZoomRatio; maxZoom = z.maxZoomRatio }
                        if (zoomRatio != 1f) camera.cameraControl.setZoomRatio(zoomRatio.coerceIn(minZoom, maxZoom))
                        val exp = camera.cameraInfo.exposureState
                        if (exp.isExposureCompensationSupported) {
                            exposureMin = exp.exposureCompensationRange.lower; exposureMax = exp.exposureCompensationRange.upper
                            exposureIndex = exp.exposureCompensationIndex
                        }
                        capture.resolutionInfo?.resolution?.let { r ->
                            val mp = r.width.toFloat() * r.height / 1_000_000f
                            captureMegapixels = mp
                            camPrefs.edit().putFloat(CAMERA_LAST_MP_KEY, mp).putString(CAMERA_LAST_SIZE_KEY, "${r.width}×${r.height}").apply()
                        }
                    }
                    imageCapture = capture
                    imageAnalysis = analysis
                }

                cameraProviderFuture.addListener(listener, mainExecutor)
                onDispose { runCatching { cameraProviderFuture.get().unbindAll() } }
            }

            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { overlaySize = it }
                    // Zoom con dos dedos. Se procesa antes que el toque (enfocar) y el arrastre (marco manual)
                    // y solo actúa con dos o más dedos, así que esos gestos siguen igual con un dedo.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.count { it.pressed } >= 2) {
                                    val factor = event.calculateZoom()
                                    if (factor != 1f) applyZoom(zoomRatio * factor)
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(selectedMode, overlaySize, frameAspect) {
                        detectTapGestures { pt ->
                            val point = previewView.meteringPointFactory.createPoint(pt.x, pt.y)
                            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
                                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                .build()
                            boundCamera?.cameraControl?.startFocusAndMetering(action)
                            focusPoint = pt
                        }
                    }
                    .pointerInput(selectedMode, overlaySize, frameAspect) {
                        if (selectedMode == ScanMode.QR_BARCODE) return@pointerInput
                        detectDragGestures(
                            onDragStart = { start -> dragStartPt = start; dragCurrentPt = start },
                            onDrag = { change, _ -> change.consume(); dragCurrentPt = change.position },
                            onDragEnd = {
                                val s = dragStartPt; val e = dragCurrentPt
                                if (s != null && e != null && abs(e.x - s.x) > 48f && abs(e.y - s.y) > 48f) {
                                    val minPt = Offset(min(s.x, e.x), min(s.y, e.y))
                                    val maxPt = Offset(max(s.x, e.x), max(s.y, e.y))
                                    val tl = mapScreenOffsetToNormalizedFrame(minPt, overlaySize, frameAspect)
                                    val br = mapScreenOffsetToNormalizedFrame(maxPt, overlaySize, frameAspect)
                                    manualQuad = NormalizedQuad(
                                        topLeft = tl,
                                        topRight = SerializablePoint(br.x, tl.y),
                                        bottomRight = br,
                                        bottomLeft = SerializablePoint(tl.x, br.y),
                                        confidence = 1f,
                                        stageName = "Manual"
                                    )
                                    statusBanner = "Selección manual fijada (toca Auto para volver)"
                                }
                                dragStartPt = null; dragCurrentPt = null
                            },
                            onDragCancel = { dragStartPt = null; dragCurrentPt = null }
                        )
                    }
            )

            if (showGrid) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val color = Color.White.copy(alpha = 0.16f)
                    val w = size.width; val h = size.height
                    drawLine(color, Offset(w / 3f, 0f), Offset(w / 3f, h), 1.5f)
                    drawLine(color, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), 1.5f)
                    drawLine(color, Offset(0f, h / 3f), Offset(w, h / 3f), 1.5f)
                    drawLine(color, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), 1.5f)
                }
            }

            if (selectedMode == ScanMode.ID_CARD && manualQuad == null && dragStartPt == null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val guideW = min(size.width * 0.80f, size.height * 0.65f * 1.586f)
                    val guideH = guideW / 1.586f
                    val left = (size.width - guideW) / 2f
                    val top = (size.height - guideH) / 2.25f
                    val guideColor = if (isOptimalCaptureReady) Color(0xFF10B981) else Color(0xFF38BDF8).copy(alpha = 0.82f)
                    drawRoundRect(
                        color = guideColor,
                        topLeft = Offset(left, top),
                        size = Size(guideW, guideH),
                        cornerRadius = CornerRadius(24f, 24f),
                        style = Stroke(width = if (isOptimalCaptureReady) 6f else 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f))
                    )
                }
            }

            if (selectedMode == ScanMode.QR_BARCODE) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val boxSide = min(size.width, size.height) * 0.56f
                    val left = (size.width - boxSide) / 2f
                    val top = (size.height - boxSide) / 2.2f
                    val qrColor = if (detectedBarcode != null) Color(0xFF10B981) else Color(0xFF38BDF8)
                    drawRoundRect(color = qrColor, topLeft = Offset(left, top), size = Size(boxSide, boxSide), cornerRadius = CornerRadius(28f, 28f), style = Stroke(width = 6f))
                }
            }

            val dStart = dragStartPt; val dCurr = dragCurrentPt
            if (dStart != null && dCurr != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val left = min(dStart.x, dCurr.x); val top = min(dStart.y, dCurr.y)
                    val width = abs(dCurr.x - dStart.x); val height = abs(dCurr.y - dStart.y)
                    drawRect(Color(0xFF10B981), Offset(left, top), Size(width, height), style = Stroke(width = 5f))
                }
            } else if (selectedMode != ScanMode.QR_BARCODE) {
                (manualQuad ?: liveQuad)?.let { quad ->
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val viewW = size.width; val viewH = size.height
                        val viewAspect = viewW / viewH.coerceAtLeast(1f)
                        if (frameAspect > viewAspect) {
                            val drawnW = viewH * frameAspect; val offsetX = (viewW - drawnW) / 2f
                            fun mapPt(x: Float, y: Float) = Offset(offsetX + x * drawnW, y * viewH)
                            drawQuadOverlay(
                                mapPt(quad.topLeft.x, quad.topLeft.y), mapPt(quad.topRight.x, quad.topRight.y),
                                mapPt(quad.bottomRight.x, quad.bottomRight.y), mapPt(quad.bottomLeft.x, quad.bottomLeft.y),
                                quad.confidence, if (manualQuad != null) 1f else stabilityProgress
                            )
                        } else {
                            val drawnH = viewW / frameAspect.coerceAtLeast(0.1f); val offsetY = (viewH - drawnH) / 2f
                            fun mapPt(x: Float, y: Float) = Offset(x * viewW, offsetY + y * drawnH)
                            drawQuadOverlay(
                                mapPt(quad.topLeft.x, quad.topLeft.y), mapPt(quad.topRight.x, quad.topRight.y),
                                mapPt(quad.bottomRight.x, quad.bottomRight.y), mapPt(quad.bottomLeft.x, quad.bottomLeft.y),
                                quad.confidence, if (manualQuad != null) 1f else stabilityProgress
                            )
                        }
                    }
                }
            }

            focusPoint?.let { pt ->
                Box(modifier = Modifier.offset { IntOffset((pt.x - 36).roundToInt(), (pt.y - 36).roundToInt()) }.size(56.dp).border(2.dp, Color(0xFF22D3EE), CircleShape))
            }

            if (showExposure && exposureMax > exposureMin) {
                Surface(
                    shape = RoundedCornerShape(20.dp), color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 96.dp).fillMaxWidth(0.72f)
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Exposure, contentDescription = "Brillo", tint = Color(0xFF22D3EE), modifier = Modifier.size(20.dp))
                        Slider(
                            value = exposureIndex.toFloat(),
                            onValueChange = { applyExposure(kotlin.math.round(it).toInt()) },
                            valueRange = exposureMin.toFloat()..exposureMax.toFloat(),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text(if (exposureIndex > 0) "+$exposureIndex" else "$exposureIndex", color = Color.White, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.clickable { applyExposure(0) })
                    }
                }
            }

            val isLandscapeCam = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (isLandscapeCam) {
                // ===== Horizontal: controles en columnas delgadas a los lados; la vista queda libre =====
                Column(
                    modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().width(64.dp)
                        .background(Color.Black.copy(alpha = 0.42f)).systemBarsPadding().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White) }
                    IconButton(onClick = {
                        holdSeconds = when (holdSeconds) { 3 -> 2; 2 -> 0; else -> 3 }
                        camPrefs.edit().putInt("hold_seconds", holdSeconds).apply()
                        holdStartMs = 0L; holdProgress = 0f
                        statusBanner = if (holdSeconds == 0) "Captura automática apagada"
                        else "Captura automática: mantén quieto ${holdSeconds} s"
                    }) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Icon(
                                if (holdSeconds == 0) Icons.Rounded.TimerOff else Icons.Rounded.Timer,
                                contentDescription = "Captura automática",
                                tint = if (holdSeconds == 0) Color.White else Color(0xFF34D399)
                            )
                            if (holdSeconds > 0) {
                                Text("${holdSeconds}s", color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    IconButton(onClick = { showGrid = !showGrid }) {
                        Icon(if (showGrid) Icons.Rounded.GridOn else Icons.Rounded.GridOff, contentDescription = "Cuadrícula", tint = Color.White)
                    }
                    IconButton(onClick = { torchEnabled = !torchEnabled; boundCamera?.cameraControl?.enableTorch(torchEnabled) }) {
                        Icon(if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, contentDescription = "Linterna", tint = if (torchEnabled) Color(0xFFFACC15) else Color.White)
                    }
                    if (maxZoom > 1.05f) {
                        IconButton(onClick = { applyZoom(when { zoomRatio < 1.5f -> 2f; zoomRatio < 2.5f && maxZoom >= 3f -> 3f; else -> 1f }) }) {
                            Text(zoomLabel(zoomRatio), color = if (zoomRatio > 1.05f) Color(0xFF22D3EE) else Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (exposureMax > exposureMin) {
                        IconButton(onClick = { showExposure = !showExposure }) {
                            Icon(Icons.Rounded.Exposure, contentDescription = "Brillo", tint = if (showExposure || exposureIndex != 0) Color(0xFF22D3EE) else Color.White)
                        }
                    }
                        IconButton(onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Galería", tint = Color.White)
                        }
                        IconButton(onClick = { filePicker.launch(arrayOf("application/pdf", "image/*")) }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Archivos", tint = Color.White)
                        }

                }
            Column(
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 52.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(visible = suggestTorch && !torchEnabled, enter = fadeIn(), exit = fadeOut()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFFACC15),
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                            torchEnabled = true
                            boundCamera?.cameraControl?.enableTorch(true)
                            suggestTorch = false
                        }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.FlashOn, contentDescription = null, tint = Color(0xFF1F2937), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Poca luz · Toca para encender la linterna", color = Color(0xFF1F2937), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                AnimatedVisibility(visible = guidanceHint != null && statusBanner == null, enter = fadeIn(), exit = fadeOut()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF0F172A).copy(alpha = 0.88f)) {
                        Text(guidanceHint.orEmpty(), color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
                AnimatedVisibility(visible = statusBanner != null, enter = fadeIn(), exit = fadeOut()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF0F172A).copy(alpha = 0.92f)) {
                        Text(statusBanner.orEmpty(), color = Color(0xFF38BDF8), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (selectedMode == ScanMode.ID_CARD) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (twoSidedIdCard) Color(0xFF0284C7) else Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable {
                                twoSidedIdCard = !twoSidedIdCard
                                if (!twoSidedIdCard) { idCardFrontFile = null; idCardFrontQuad = null; onIdCardFrontPathChanged(null) }
                            }
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.CreditCard, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text(if (twoSidedIdCard) "2 Caras (Frente + Reverso)" else "1 Cara", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (idCardFrontFile != null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xFF7F1D1D).copy(alpha = 0.88f),
                                modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable {
                                    idCardFrontFile = null; idCardFrontQuad = null; onIdCardFrontPathChanged(null); statusBanner = "Frente reiniciado"
                                }
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Repetir frente", tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text("Repetir frente", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
                // Estado arriba al centro, pequeño
                Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp)) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isOptimalCaptureReady) Color(0xFF065F46).copy(alpha = 0.90f) else Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable(enabled = manualQuad != null) { resetToAutoDetection() }
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val indicatorColor = when {
                            isOptimalCaptureReady -> Color(0xFF34D399)
                            selectedMode == ScanMode.QR_BARCODE -> Color(0xFF22D3EE)
                            lightingHealth != LightingHealth.OK -> Color(0xFFFACC15)
                            liveQuad != null -> Color(0xFF38BDF8)
                            else -> Color(0xFF94A3B8)
                        }
                        Icon(
                            imageVector = when {
                                isOptimalCaptureReady -> Icons.Rounded.CheckCircle
                                lightingHealth != LightingHealth.OK -> Icons.Rounded.WarningAmber
                                else -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = indicatorColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        val label = when {
                            manualQuad != null -> "Manual • Toca para Auto"
                            selectedMode == ScanMode.QR_BARCODE && detectedBarcode != null -> "Código listo"
                            selectedMode == ScanMode.QR_BARCODE -> "Apunta a un QR o código"
                            selectedMode == ScanMode.ID_CARD && idCardFrontFile != null ->
                                if (isOptimalCaptureReady) "REVERSO listo • Captura" else "Paso 2/2: REVERSO"
                            selectedMode == ScanMode.ID_CARD && twoSidedIdCard ->
                                if (isOptimalCaptureReady) "FRENTE listo • Captura" else "Paso 1/2: FRENTE"
                            holdProgress > 0f -> "No te muevas… ${kotlin.math.ceil(holdSeconds * (1f - holdProgress)).toInt().coerceAtLeast(1)}"
                            lightingHealth == LightingHealth.LOW_LIGHT -> if (torchEnabled) "Poca luz" else "Poca luz: enciende la linterna"
                            lightingHealth == LightingHealth.GLARE_DETECTED -> "Reflejo fuerte detectado"
                            isOptimalCaptureReady -> "Listo para capturar • ${detectMs}ms"
                            liveQuad != null -> "Estabilizando ${selectedMode.label}..."
                            else -> "Encuadra o arrastra para marcar"
                        }
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
                }
                Column(
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(112.dp)
                        .background(Color.Black.copy(alpha = 0.55f)).systemBarsPadding().padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
                ) {
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                    items(ScanMode.entries) { mode ->
                        val selected = mode == selectedMode
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { selectedMode = mode }
                        ) {
                            Text(
                                text = mode.label,
                                color = if (selected) Color(0xFF062336) else Color.White,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelMedium, maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    }
                    Box(modifier = Modifier.size(78.dp).semantics { contentDescription = "Capturar foto" }, contentAlignment = Alignment.Center) {
                        if (holdProgress > 0f && selectedMode != ScanMode.QR_BARCODE) {
                            CircularProgressIndicator(
                                progress = { holdProgress },
                                modifier = Modifier.size(78.dp),
                                color = Color(0xFF34D399),
                                strokeWidth = 6.dp
                            )
                        } else if (stabilityProgress > 0.08f && selectedMode != ScanMode.QR_BARCODE) {
                            CircularProgressIndicator(
                                progress = { stabilityProgress },
                                modifier = Modifier.size(78.dp),
                                color = if (isOptimalCaptureReady) Color(0xFF10B981) else Color(0xFF38BDF8),
                                strokeWidth = 4.dp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .border(3.dp, if (isOptimalCaptureReady) Color(0xFF34D399) else Color.White, CircleShape)
                                .padding(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isCapturing -> Color(0xFF38BDF8)
                                        isOptimalCaptureReady -> Color(0xFF10B981)
                                        else -> Color.White
                                    }
                                )
                                .clickable { triggerCapture(autoTriggered = false) }
                        )
                    }

                    val totalBatch = existingBatchCount + localBatchFiles.size
                    if (totalBatch > 0) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF22D3EE),
                            modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpenBatchEditor)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                lastThumb?.let { bmp ->
                                    Image(bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text("Listo ($totalBatch)", color = Color(0xFF062336), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                }
            } else {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.42f)).statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isOptimalCaptureReady) Color(0xFF065F46).copy(alpha = 0.90f) else Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable(enabled = manualQuad != null) { resetToAutoDetection() }
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val indicatorColor = when {
                            isOptimalCaptureReady -> Color(0xFF34D399)
                            selectedMode == ScanMode.QR_BARCODE -> Color(0xFF22D3EE)
                            lightingHealth != LightingHealth.OK -> Color(0xFFFACC15)
                            liveQuad != null -> Color(0xFF38BDF8)
                            else -> Color(0xFF94A3B8)
                        }
                        Icon(
                            imageVector = when {
                                isOptimalCaptureReady -> Icons.Rounded.CheckCircle
                                lightingHealth != LightingHealth.OK -> Icons.Rounded.WarningAmber
                                else -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = indicatorColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        val label = when {
                            manualQuad != null -> "Manual • Toca para Auto"
                            selectedMode == ScanMode.QR_BARCODE && detectedBarcode != null -> "Código listo"
                            selectedMode == ScanMode.QR_BARCODE -> "Apunta a un QR o código"
                            selectedMode == ScanMode.ID_CARD && idCardFrontFile != null ->
                                if (isOptimalCaptureReady) "REVERSO listo • Captura" else "Paso 2/2: REVERSO"
                            selectedMode == ScanMode.ID_CARD && twoSidedIdCard ->
                                if (isOptimalCaptureReady) "FRENTE listo • Captura" else "Paso 1/2: FRENTE"
                            holdProgress > 0f -> "No te muevas… ${kotlin.math.ceil(holdSeconds * (1f - holdProgress)).toInt().coerceAtLeast(1)}"
                            lightingHealth == LightingHealth.LOW_LIGHT -> if (torchEnabled) "Poca luz" else "Poca luz: enciende la linterna"
                            lightingHealth == LightingHealth.GLARE_DETECTED -> "Reflejo fuerte detectado"
                            isOptimalCaptureReady -> "Listo para capturar • ${detectMs}ms"
                            liveQuad != null -> "Estabilizando ${selectedMode.label}..."
                            else -> "Encuadra o arrastra para marcar"
                        }
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        holdSeconds = when (holdSeconds) { 3 -> 2; 2 -> 0; else -> 3 }
                        camPrefs.edit().putInt("hold_seconds", holdSeconds).apply()
                        holdStartMs = 0L; holdProgress = 0f
                        statusBanner = if (holdSeconds == 0) "Captura automática apagada"
                        else "Captura automática: mantén quieto ${holdSeconds} s"
                    }) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Icon(
                                if (holdSeconds == 0) Icons.Rounded.TimerOff else Icons.Rounded.Timer,
                                contentDescription = "Captura automática",
                                tint = if (holdSeconds == 0) Color.White else Color(0xFF34D399)
                            )
                            if (holdSeconds > 0) {
                                Text("${holdSeconds}s", color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    IconButton(onClick = { showGrid = !showGrid }) {
                        Icon(if (showGrid) Icons.Rounded.GridOn else Icons.Rounded.GridOff, contentDescription = "Cuadrícula", tint = Color.White)
                    }
                    IconButton(onClick = { torchEnabled = !torchEnabled; boundCamera?.cameraControl?.enableTorch(torchEnabled) }) {
                        Icon(if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, contentDescription = "Linterna", tint = if (torchEnabled) Color(0xFFFACC15) else Color.White)
                    }
                }
            }

            Column(
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(visible = suggestTorch && !torchEnabled, enter = fadeIn(), exit = fadeOut()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFFACC15),
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                            torchEnabled = true
                            boundCamera?.cameraControl?.enableTorch(true)
                            suggestTorch = false
                        }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.FlashOn, contentDescription = null, tint = Color(0xFF1F2937), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Poca luz · Toca para encender la linterna", color = Color(0xFF1F2937), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                AnimatedVisibility(visible = guidanceHint != null && statusBanner == null, enter = fadeIn(), exit = fadeOut()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF0F172A).copy(alpha = 0.88f)) {
                        Text(guidanceHint.orEmpty(), color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
                AnimatedVisibility(visible = statusBanner != null, enter = fadeIn(), exit = fadeOut()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF0F172A).copy(alpha = 0.92f)) {
                        Text(statusBanner.orEmpty(), color = Color(0xFF38BDF8), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (selectedMode == ScanMode.ID_CARD) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (twoSidedIdCard) Color(0xFF0284C7) else Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable {
                                twoSidedIdCard = !twoSidedIdCard
                                if (!twoSidedIdCard) { idCardFrontFile = null; idCardFrontQuad = null; onIdCardFrontPathChanged(null) }
                            }
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.CreditCard, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text(if (twoSidedIdCard) "2 Caras (Frente + Reverso)" else "1 Cara", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (idCardFrontFile != null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xFF7F1D1D).copy(alpha = 0.88f),
                                modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable {
                                    idCardFrontFile = null; idCardFrontQuad = null; onIdCardFrontPathChanged(null); statusBanner = "Frente reiniciado"
                                }
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Repetir frente", tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text("Repetir frente", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).navigationBarsPadding().padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (selectedMode != ScanMode.QR_BARCODE) {
                    CameraZoomRow(
                        zoomRatio = zoomRatio, maxZoom = maxZoom, megapixels = captureMegapixels,
                        exposureAvailable = exposureMax > exposureMin, exposureActive = showExposure || exposureIndex != 0,
                        onZoom = { applyZoom(it) }, onToggleExposure = { showExposure = !showExposure }
                    )
                }
                if (selectedMode != ScanMode.QR_BARCODE) {
                    Row(
                        modifier = Modifier.padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isManual = manualQuad != null
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isManual) Color(0xFF0284C7) else Color(0xFF065F46).copy(alpha = 0.88f),
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable { resetToAutoDetection() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (isManual) "Manual activo • Toca para Auto" else "Detección Auto ON",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ScanMode.entries) { mode ->
                        val selected = mode == selectedMode
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { selectedMode = mode }
                        ) {
                            Text(
                                text = mode.label,
                                color = if (selected) Color(0xFF062336) else Color.White,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Galería", tint = Color.White)
                        }
                        IconButton(onClick = { filePicker.launch(arrayOf("application/pdf", "image/*")) }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Archivos", tint = Color.White)
                        }
                    }

                    Box(modifier = Modifier.size(78.dp).semantics { contentDescription = "Capturar foto" }, contentAlignment = Alignment.Center) {
                        if (holdProgress > 0f && selectedMode != ScanMode.QR_BARCODE) {
                            CircularProgressIndicator(
                                progress = { holdProgress },
                                modifier = Modifier.size(78.dp),
                                color = Color(0xFF34D399),
                                strokeWidth = 6.dp
                            )
                        } else if (stabilityProgress > 0.08f && selectedMode != ScanMode.QR_BARCODE) {
                            CircularProgressIndicator(
                                progress = { stabilityProgress },
                                modifier = Modifier.size(78.dp),
                                color = if (isOptimalCaptureReady) Color(0xFF10B981) else Color(0xFF38BDF8),
                                strokeWidth = 4.dp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .border(3.dp, if (isOptimalCaptureReady) Color(0xFF34D399) else Color.White, CircleShape)
                                .padding(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isCapturing -> Color(0xFF38BDF8)
                                        isOptimalCaptureReady -> Color(0xFF10B981)
                                        else -> Color.White
                                    }
                                )
                                .clickable { triggerCapture(autoTriggered = false) }
                        )
                    }

                    val totalBatch = existingBatchCount + localBatchFiles.size
                    if (totalBatch > 0) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF22D3EE),
                            modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpenBatchEditor)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                lastThumb?.let { bmp ->
                                    Image(bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text("Listo ($totalBatch)", color = Color(0xFF062336), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    } else {
                        Spacer(Modifier.width(72.dp))
                    }
                }
            }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("PapiroScan necesita acceso a la cámara", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text("O puedes importar imágenes o PDFs existentes directamente.", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(20.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("Conceder permiso") }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Text("Importar de Galería", color = Color.White)
                }
            }
        }

        detectedBarcode?.let { barcode ->
            AlertDialog(
                onDismissRequest = { detectedBarcode = null },
                icon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null) },
                title = { Text("${barcode.formatLabel} detectado") },
                text = { Text(barcode.rawValue) },
                confirmButton = {
                    if (barcode.isUrl) {
                        Button(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(barcode.rawValue))); detectedBarcode = null }) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Abrir enlace")
                        }
                    } else {
                        Button(onClick = { copyToClipboard(barcode.rawValue); statusBanner = "Texto copiado"; detectedBarcode = null }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copiar")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { copyToClipboard(barcode.rawValue); detectedBarcode = null }) { Text("Copiar y cerrar") }
                }
            )
        }
    }
}

private fun DrawScope.drawQuadOverlay(
    tl: Offset, tr: Offset, br: Offset, bl: Offset,
    confidence: Float, stability: Float
) {
    val lineColor = when {
        stability >= 0.72f -> Color(0xFF10B981)
        confidence >= 0.72f -> Color(0xFF22D3EE)
        else -> Color(0xFF38BDF8)
    }
    val path = Path().apply { moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close() }
    // Interior 100% transparente: solo contorno nítido sin relleno azul sobre el documento
    drawPath(path = path, color = lineColor, style = Stroke(width = if (stability >= 0.72f) 6.5f else 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    listOf(tl, tr, br, bl).forEach { corner ->
        drawCircle(color = lineColor, radius = 12f, center = corner)
        drawCircle(color = Color.White, radius = 5.5f, center = corner)
    }
}

/**
 * Lee del sensor la sensibilidad (ISO) y el tiempo de exposición de cada fotograma de la vista previa.
 * Si la cámara tiene que subir mucho el ISO o alargar la exposición, hay poca luz aunque la imagen
 * se vea clara en pantalla (la cámara la compensa), y es entonces cuando conviene la linterna.
 */
@OptIn(ExperimentalCamera2Interop::class)
private fun attachLowLightProbe(builder: Preview.Builder, flag: java.util.concurrent.atomic.AtomicBoolean) {
    Camera2Interop.Extender(builder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
            val exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
            flag.set(iso >= 1000 || exposureNs >= 40_000_000L)
        }
    })
}

/** Consejo de encuadre a partir de la hoja detectada (o null si todo va bien). */
private fun framingHint(quad: NormalizedQuad?, glare: Float, isCard: Boolean): String? {
    if (quad == null) return "Pon la hoja sobre un fondo que contraste (mesa oscura, por ejemplo)"
    val pts = quad.asList()
    val margin = 0.012f
    if (pts.any { it.x < margin || it.y < margin || it.x > 1f - margin || it.y > 1f - margin }) return "Aléjate un poco: la hoja se sale del cuadro"
    // Área del cuadrilátero (fórmula del zapato)
    var area = 0f
    for (i in pts.indices) { val a = pts[i]; val b = pts[(i + 1) % 4]; area += a.x * b.y - b.x * a.y }
    area = kotlin.math.abs(area) / 2f
    if (area < (if (isCard) 0.12f else 0.22f)) return "Acércate un poco"
    fun dist(a: android.graphics.PointF, b: android.graphics.PointF) = kotlin.math.hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()
    val top = dist(pts[0], pts[1]); val bottom = dist(pts[3], pts[2]); val left = dist(pts[0], pts[3]); val right = dist(pts[1], pts[2])
    val ratioH = kotlin.math.min(top, bottom) / kotlin.math.max(top, bottom).coerceAtLeast(1e-4f)
    val ratioV = kotlin.math.min(left, right) / kotlin.math.max(left, right).coerceAtLeast(1e-4f)
    if (ratioH < 0.72f || ratioV < 0.72f) return "Ponte más de frente a la hoja"
    if (glare > 0.012f) return "Hay un reflejo: inclina un poco el teléfono"
    return null
}

/** Fracción de píxeles quemados (reflejo) dentro del rectángulo que contiene la hoja. */
private fun glareFraction(rgba: Mat, q: NormalizedQuad): Float {
    val pts = q.asList()
    val x0 = (pts.minOf { it.x } * rgba.cols()).toInt().coerceIn(0, rgba.cols() - 1)
    val y0 = (pts.minOf { it.y } * rgba.rows()).toInt().coerceIn(0, rgba.rows() - 1)
    val x1 = (pts.maxOf { it.x } * rgba.cols()).toInt().coerceIn(x0 + 1, rgba.cols())
    val y1 = (pts.maxOf { it.y } * rgba.rows()).toInt().coerceIn(y0 + 1, rgba.rows())
    val roi = rgba.submat(y0, y1, x0, x1)
    val gray = Mat(); val bright = Mat()
    return try {
        org.opencv.imgproc.Imgproc.cvtColor(roi, gray, org.opencv.imgproc.Imgproc.COLOR_RGBA2GRAY)
        org.opencv.imgproc.Imgproc.threshold(gray, bright, 250.0, 255.0, org.opencv.imgproc.Imgproc.THRESH_BINARY)
        org.opencv.core.Core.countNonZero(bright).toFloat() / (gray.rows() * gray.cols()).coerceAtLeast(1)
    } finally { roi.release(); gray.release(); bright.release() }
}

/** Preferencia (camera_prefs): fotos a la resolución máxima del sensor. */
const val CAMERA_MAX_QUALITY_KEY = "max_quality"
const val CAMERA_SENSOR_FULL_RES_KEY = "sensor_full_res"
const val CAMERA_LAST_MP_KEY = "last_capture_mp"
const val CAMERA_LAST_SIZE_KEY = "last_capture_size"

private fun zoomLabel(ratio: Float): String =
    if (kotlin.math.abs(ratio - kotlin.math.round(ratio)) < 0.05f) "${kotlin.math.round(ratio).toInt()}×"
    else String.format(java.util.Locale.US, "%.1f×", ratio)

/** Fila de zoom (1×, 2×, 3×), botón de brillo y megapíxeles reales de la foto. */
@Composable
private fun CameraZoomRow(
    zoomRatio: Float, maxZoom: Float, megapixels: Float?, exposureAvailable: Boolean, exposureActive: Boolean,
    onZoom: (Float) -> Unit, onToggleExposure: () -> Unit
) {
    Row(modifier = Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        megapixels?.let { mp ->
            Text("${kotlin.math.round(mp).toInt()} MP", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(end = 4.dp))
        }
        if (maxZoom > 1.05f) {
            val stops = listOf(1f, 2f, 3f).filter { it <= maxZoom + 0.01f }
            val nearest = stops.minByOrNull { kotlin.math.abs(it - zoomRatio) } ?: 1f
            Surface(shape = RoundedCornerShape(18.dp), color = Color.White.copy(alpha = 0.12f)) {
                Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    stops.forEach { stop ->
                        val active = stop == nearest
                        Box(
                            modifier = Modifier.size(width = 44.dp, height = 30.dp).clip(RoundedCornerShape(15.dp))
                                .background(if (active) Color(0xFF22D3EE) else Color.Transparent)
                                .clickable { onZoom(stop) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (active) zoomLabel(zoomRatio) else zoomLabel(stop), color = if (active) Color(0xFF062336) else Color.White,
                                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        if (exposureAvailable) {
            IconButton(onClick = onToggleExposure, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Exposure, contentDescription = "Brillo", tint = if (exposureActive) Color(0xFF22D3EE) else Color.White)
            }
        }
    }
}
