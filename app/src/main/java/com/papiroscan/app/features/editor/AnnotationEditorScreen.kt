package com.papiroscan.app.features.editor

import androidx.compose.material3.FilledIconButton
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.LineWeight
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.papiroscan.app.core.cv.DocumentProcessor
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.cv.NormalizedQuad
import com.papiroscan.app.core.cv.SerializablePoint
import com.papiroscan.app.core.data.AnnotationElement
import com.papiroscan.app.core.data.AnnotationFontFamily
import com.papiroscan.app.core.data.AnnotationHistory
import com.papiroscan.app.core.data.AnnotationRenderer
import com.papiroscan.app.core.data.AnnotationShapeType
import com.papiroscan.app.core.data.ArrowStyle
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.SavedSignature
import com.papiroscan.app.core.data.StampPreset
import com.papiroscan.app.core.data.WatermarkConfig
import com.papiroscan.app.core.ui.components.ColorPickerDialog
import com.papiroscan.app.core.ui.components.isLightColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class AnnotationTool(val label: String, val icon: ImageVector) {
    SELECT("Editar", Icons.Default.OpenWith),
    PEN("Lápiz", Icons.Default.Edit),
    HIGHLIGHTER("Resaltar", Icons.Default.Brush),
    ERASER("Borrador", Icons.Default.CleaningServices),
    SMART_LASSO("Lazo IA", Icons.Default.Gesture),
    TEXT("Texto", Icons.Default.Title),
    ARROW("Flecha", Icons.AutoMirrored.Filled.ArrowForward),
    SHAPE("Forma", Icons.Default.CropSquare),
    STAMP("Sello", Icons.Default.Verified),
    SIGNATURE("Firma", Icons.Default.Draw),
    WATERMARK("Marca", Icons.AutoMirrored.Filled.BrandingWatermark)
}

private enum class EraserSubMode(val label: String) {
    STROKE_PARTIAL("Borrar trazos"),
    PAPER_CLEAN("Limpiar dedos/manchas")
}

private enum class ColorTarget { ACTIVE_TOOL, HIGHLIGHTER, SELECTED_ELEMENT, TEXT_DIALOG }

private val QuickAnnotationColors = listOf(0xFF0F172AL, 0xFFFFFFFFL, 0xFF1D4ED8L, 0xFFDC2626L, 0xFF16A34AL, 0xFFEA580CL)
private val HighlighterPalette = listOf(0xFFFACC15L, 0xFF4ADE80L, 0xFF38BDF8L, 0xFFF472B6L)
private val WordFontSizesPt = listOf(6f, 8f, 10f, 12f, 14f, 18f, 24f, 36f, 48f, 72f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationEditorScreen(
    repository: DocumentRepository,
    rawFilePath: String,
    quad: NormalizedQuad,
    filterPreset: FilterPreset,
    adjustments: ImageAdjustments,
    bookTopBow: Float,
    bookBottomBow: Float,
    autoDeskew: Boolean,
    initialAnnotations: List<AnnotationElement>,
    initialEraseMasks: List<String> = emptyList(),
    initialWatermark: WatermarkConfig? = null,
    showWatermarkTool: Boolean = true,
    pendingSignature: SavedSignature? = null,
    onConsumePendingSignature: () -> Unit = {},
    onBeforeOpenSignaturePad: (currentAnnotations: List<AnnotationElement>) -> Unit = {},
    onOpenSignaturePad: () -> Unit,
    onBaseBitmapReplaced: ((Bitmap) -> Unit)? = null,
    onSave: (annotations: List<AnnotationElement>, watermark: WatermarkConfig?, eraseMasks: List<String>) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    com.papiroscan.app.core.ui.components.FirstTimeTip("annotate", "Firmar, escribir y marcar", "Elige una herramienta abajo. Toca cualquier elemento que ya pusiste para moverlo, cambiarle el tamaño o el color, sin importar la herramienta activa. En Forma está \"Ocultar dato\": tapa en negro números o datos sensibles y, al exportar, no queda nada debajo.")
    val scope = rememberCoroutineScope()
    val savedSignatures by repository.signatures.collectAsState()
    val history = remember { AnnotationHistory(initialAnnotations) }
    var annotations by remember { mutableStateOf(history.current) }
    var historyTick by remember { mutableIntStateOf(0) }
    var watermark by remember { mutableStateOf(initialWatermark) }

    var activeTool by remember { mutableStateOf(AnnotationTool.PEN) }
    var selectedColorArgb by remember { mutableLongStateOf(QuickAnnotationColors[3]) }
    var highlighterColorArgb by remember { mutableLongStateOf(HighlighterPalette[0]) }
    var penWidthNorm by remember { mutableFloatStateOf(0.006f) }
    var eraserSubMode by remember { mutableStateOf(EraserSubMode.STROKE_PARTIAL) }
    var eraserSizeNorm by remember { mutableFloatStateOf(0.025f) }
    var shapeType by remember { mutableStateOf(AnnotationShapeType.RECTANGLE) }
    var shapeFilled by remember { mutableStateOf(false) }
    var arrowStyle by remember { mutableStateOf(ArrowStyle.SINGLE) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    // La pantalla de firmas se abre ENCIMA del editor (no se navega): así nada de lo agregado se pierde
    var showSignaturePadInline by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var showZoomBar by remember { mutableStateOf(false) }
    var hideChromeBars by remember { mutableStateOf(false) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val activeStrokePoints = remember { mutableStateListOf<SerializablePoint>() }
    val activeLassoPoints = remember { mutableStateListOf<SerializablePoint>() }
    var completedLassoPoints by remember { mutableStateOf<List<SerializablePoint>?>(null) }
    var isLassoBusy by remember { mutableStateOf(false) }

    var activeArrow by remember { mutableStateOf<AnnotationElement.ArrowAnnotation?>(null) }
    var activeShape by remember { mutableStateOf<AnnotationElement.ShapeAnnotation?>(null) }
    var dragBaseAnnotations by remember { mutableStateOf<List<AnnotationElement>?>(null) }

    var showTextDialogForPoint by remember { mutableStateOf<Offset?>(null) }
    var editingTextElement by remember { mutableStateOf<AnnotationElement.TextAnnotation?>(null) }
    var textInputDraft by remember { mutableStateOf("") }
    var textFontFamily by remember { mutableStateOf(AnnotationFontFamily.SANS) }
    var textSizePtInput by remember { mutableStateOf("14") }
    var textBold by remember { mutableStateOf(true) }
    var textItalic by remember { mutableStateOf(false) }
    var textColorArgb by remember { mutableLongStateOf(QuickAnnotationColors[0]) }

    var editingStampElement by remember { mutableStateOf<AnnotationElement.StampAnnotation?>(null) }
    var stampTextDraft by remember { mutableStateOf("") }

    var showStampSheet by remember { mutableStateOf(false) }
    var customStampDraft by remember { mutableStateOf("") }
    var showSignatureSheet by remember { mutableStateOf(false) }
    var showWatermarkDialog by remember { mutableStateOf(false) }
    var colorPickerTarget by remember { mutableStateOf<ColorTarget?>(null) }

    val signatureBitmaps = remember { mutableStateMapOf<String, Bitmap?>() }
    var workingBaseOverride by remember { mutableStateOf<Bitmap?>(null) }
    var eraseMasks by remember { mutableStateOf(initialEraseMasks) }

    val renderedBaseBitmap by produceState<Bitmap?>(
        initialValue = null,
        rawFilePath, quad, filterPreset, adjustments, bookTopBow, bookBottomBow, autoDeskew
    ) {
        value = repository.renderProcessedPage(
            rawFilePath, quad, filterPreset, adjustments, bookTopBow, bookBottomBow, autoDeskew,
            emptyList(), null, 1800
        )
    }
    val baseBitmap = workingBaseOverride ?: renderedBaseBitmap

    val signaturePathsKey = remember(annotations) {
        annotations.filterIsInstance<AnnotationElement.SignatureAnnotation>().map { it.imagePath }.distinct()
    }
    LaunchedEffect(signaturePathsKey) {
        for (path in signaturePathsKey) {
            if (!signatureBitmaps.containsKey(path)) {
                signatureBitmaps[path] = withContext(Dispatchers.IO) {
                    val f = File(path); if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
                }
            }
        }
    }

    // Lo borrado con el Lazo IA viaja en el mismo historial: deshacer/rehacer lo restaura también
    val baseUndo = remember { ArrayDeque<Pair<Bitmap?, List<String>>>() }
    val baseRedo = remember { ArrayDeque<Pair<Bitmap?, List<String>>>() }
    fun commit(next: List<AnnotationElement>) {
        baseUndo.addLast(workingBaseOverride to eraseMasks); baseRedo.clear()
        history.commit(next); annotations = history.current; historyTick++
    }
    fun commitWithBase(next: List<AnnotationElement>, newBase: Bitmap?, newMasks: List<String>) {
        commit(next); workingBaseOverride = newBase; eraseMasks = newMasks
    }
    fun undo() {
        if (!history.canUndo) return
        baseRedo.addLast(workingBaseOverride to eraseMasks)
        baseUndo.removeLastOrNull()?.let { (b, m) -> workingBaseOverride = b; eraseMasks = m }
        annotations = history.undo(); selectedId = null; historyTick++
    }
    fun redo() {
        if (!history.canRedo) return
        baseUndo.addLast(workingBaseOverride to eraseMasks)
        baseRedo.removeLastOrNull()?.let { (b, m) -> workingBaseOverride = b; eraseMasks = m }
        annotations = history.redo(); selectedId = null; historyTick++
    }

    fun insertSignature(sig: SavedSignature) {
        val loaded = BitmapFactory.decodeFile(sig.imagePath)
        val aspect = if (loaded != null && loaded.height > 0) (loaded.width.toFloat() / loaded.height.toFloat()).coerceIn(0.6f, 4.0f) else 2.4f
        loaded?.recycle()
        val halfW = 0.18f; val halfH = (halfW / aspect).coerceIn(0.04f, 0.18f)
        val element = AnnotationElement.SignatureAnnotation(UUID.randomUUID().toString(), sig.imagePath, 0.5f - halfW, 0.62f - halfH, 0.5f + halfW, 0.62f + halfH)
        commit(annotations + element); selectedId = element.id; activeTool = AnnotationTool.SELECT
    }

    LaunchedEffect(pendingSignature) {
        if (pendingSignature != null) { insertSignature(pendingSignature); onConsumePendingSignature() }
    }

    if (showSignaturePadInline) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showSignaturePadInline = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize()) {
                SignaturePadScreen(
                    repository = repository,
                    onSignatureSelected = { sig ->
                        showSignaturePadInline = false
                        insertSignature(sig)
                    },
                    onBack = { showSignaturePadInline = false }
                )
            }
        }
    }

    fun clampPan(raw: Offset, s: Float, vp: IntSize): Offset {
        if (s <= 1.01f || vp.width <= 0 || vp.height <= 0) return Offset.Zero
        val maxX = ((s - 1f) * vp.width) * 0.55f + vp.width * 0.12f
        val maxY = ((s - 1f) * vp.height) * 0.55f + vp.height * 0.12f
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    val canUndo = remember(historyTick) { history.canUndo }
    val canRedo = remember(historyTick) { history.canRedo }
    val selectedElement = remember(annotations, selectedId) { annotations.firstOrNull { it.id == selectedId } }

    val latestAnnotations by rememberUpdatedState(annotations)
    val latestTool by rememberUpdatedState(activeTool)
    val latestColor by rememberUpdatedState(selectedColorArgb)
    val latestHlColor by rememberUpdatedState(highlighterColorArgb)
    val latestPenWidth by rememberUpdatedState(penWidthNorm)
    val latestEraserMode by rememberUpdatedState(eraserSubMode)
    val latestEraserSize by rememberUpdatedState(eraserSizeNorm)
    val latestShapeType by rememberUpdatedState(shapeType)
    val latestShapeFilled by rememberUpdatedState(shapeFilled)
    val latestArrowStyle by rememberUpdatedState(arrowStyle)
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestPan by rememberUpdatedState(panOffset)

    val controlsAndOptions: @Composable () -> Unit = {
        selectedElement?.let { sel ->
            SelectedElementControlsBar(
                element = sel,
                onPickColor = { colorPickerTarget = ColorTarget.SELECTED_ELEMENT },
                onClearSignatureTint = {
                    if (sel is AnnotationElement.SignatureAnnotation) commit(annotations.map { if (it.id == sel.id) sel.copy(tintColorArgb = null) else it })
                },
                onScale = { factor -> commit(annotations.map { if (it.id == sel.id) scaleAnnotation(it, factor) else it }) },
                onCycleThickness = { commit(annotations.map { if (it.id == sel.id) cycleThicknessAnnotation(it) else it }) },
                onCycleFont = {
                    if (sel is AnnotationElement.TextAnnotation) {
                        val entries = AnnotationFontFamily.entries
                        commit(annotations.map { if (it.id == sel.id) sel.copy(fontFamily = entries[(sel.fontFamily.ordinal + 1) % entries.size]) else it })
                    }
                },
                onCycleShape = {
                    if (sel is AnnotationElement.ShapeAnnotation) {
                        val entries = AnnotationShapeType.entries
                        commit(annotations.map { if (it.id == sel.id) sel.copy(shapeType = entries[(sel.shapeType.ordinal + 1) % entries.size]) else it })
                    }
                },
                onToggleShapeFilled = {
                    if (sel is AnnotationElement.ShapeAnnotation) commit(annotations.map { if (it.id == sel.id) sel.copy(filled = !sel.filled) else it })
                },
                onCycleArrowStyle = {
                    if (sel is AnnotationElement.ArrowAnnotation) {
                        val entries = ArrowStyle.entries
                        commit(annotations.map { if (it.id == sel.id) sel.copy(style = entries[(sel.style.ordinal + 1) % entries.size]) else it })
                    }
                },
                onRotateStamp = { deltaDeg ->
                    if (sel is AnnotationElement.StampAnnotation) commit(annotations.map { if (it.id == sel.id) sel.copy(rotationDeg = sel.rotationDeg + deltaDeg) else it })
                },
                onEditStampText = {
                    if (sel is AnnotationElement.StampAnnotation) { editingStampElement = sel; stampTextDraft = sel.label }
                },
                onEditText = {
                    if (sel is AnnotationElement.TextAnnotation) {
                        editingTextElement = sel; textInputDraft = sel.text; textFontFamily = sel.fontFamily
                        textSizePtInput = sel.fontSizePt.toInt().toString(); textBold = sel.isBold
                        textItalic = sel.isItalic; textColorArgb = sel.colorArgb
                        showTextDialogForPoint = Offset(sel.xNorm, sel.yNorm)
                    }
                },
                onDelete = { commit(annotations.filterNot { it.id == sel.id }); selectedId = null }
            )
        }
        ToolOptionsStrip(
            activeTool = activeTool, selectedColorArgb = selectedColorArgb, highlighterColorArgb = highlighterColorArgb,
            penWidthNorm = penWidthNorm, eraserSubMode = eraserSubMode, eraserSizeNorm = eraserSizeNorm,
            shapeType = shapeType, shapeFilled = shapeFilled, arrowStyle = arrowStyle,
            onSelectPenColor = { selectedColorArgb = it },
            onOpenColorPicker = { colorPickerTarget = if (activeTool == AnnotationTool.HIGHLIGHTER) ColorTarget.HIGHLIGHTER else ColorTarget.ACTIVE_TOOL },
            onSelectHighlighterColor = { highlighterColorArgb = it }, onSelectPenWidth = { penWidthNorm = it },
            onSelectEraserMode = { eraserSubMode = it }, onSelectEraserSize = { eraserSizeNorm = it },
            onSelectShapeType = { shapeType = it }, onToggleShapeFilled = { shapeFilled = !shapeFilled }, onSelectArrowStyle = { arrowStyle = it }
        )
    }

    Scaffold(
        topBar = {
            if (!hideChromeBars) {
                TopAppBar(
                    title = { Text("Anotar y borrar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") } },
                    actions = {
                        IconButton(onClick = { showZoomBar = !showZoomBar }) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom", tint = if (showZoomBar || abs(zoomScale - 1f) > 0.03f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton(enabled = canUndo, onClick = { undo() }) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Deshacer") }
                        IconButton(enabled = canRedo, onClick = { redo() }) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Rehacer") }
                        FilledIconButton(onClick = { onSave(annotations, watermark, eraseMasks) }) {
                            Icon(Icons.Default.Check, contentDescription = "Listo")
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

            val canvasSection: @Composable (Modifier) -> Unit = { mod ->
                BoxWithConstraints(
                    modifier = mod.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)).clipToBounds().onSizeChanged { viewportSize = it },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = baseBitmap
                    if (bmp == null) {
                        CircularProgressIndicator()
                    } else {
                        val density = LocalDensity.current
                        val maxWpx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                        val maxHpx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                        val fitScale = min((maxWpx - 16f).coerceAtLeast(32f) / bmp.width.coerceAtLeast(1), (maxHpx - 16f).coerceAtLeast(32f) / bmp.height.coerceAtLeast(1))
                        val pageWpx = (bmp.width * fitScale).coerceAtLeast(32f)
                        val pageHpx = (bmp.height * fitScale).coerceAtLeast(32f)
                        val pageWdp = with(density) { pageWpx.toDp() }
                        val pageHdp = with(density) { pageHpx.toDp() }
                        val pageImageBitmap = remember(bmp) { bmp.asImageBitmap() }

                        fun screenToPageNorm(pos: Offset): Pair<Float, Float> {
                            val cx = maxWpx / 2f; val cy = maxHpx / 2f
                            val ux = (pos.x - cx - latestPan.x) / latestZoom.coerceAtLeast(0.15f) + cx
                            val uy = (pos.y - cy - latestPan.y) / latestZoom.coerceAtLeast(0.15f) + cy
                            val pageLeft = (maxWpx - pageWpx) / 2f; val pageTop = (maxHpx - pageHpx) / 2f
                            return ((ux - pageLeft) / pageWpx).coerceIn(0f, 1f) to ((uy - pageTop) / pageHpx).coerceIn(0f, 1f)
                        }

                        Box(
                            modifier = Modifier.fillMaxSize().pointerInput(pageWpx, pageHpx, maxWpx, maxHpx) {
                                awaitEachGesture {
                                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                                    val startPos = firstDown.position
                                    var wasMultiTouch = false; var movedEnough = false; var lastPos = startPos
                                    val (startNx, startNy) = screenToPageNorm(startPos)
                                    val toolAtStart = latestTool
                                    var didStartDrag = false

                                    fun beginSingleTouchTool() {
                                        if (didStartDrag) return; didStartDrag = true
                                        when (toolAtStart) {
                                            AnnotationTool.SELECT -> {
                                                val hit = hitTestAnnotation(latestAnnotations, startNx, startNy)
                                                if (hit != null) { selectedId = hit.id; dragBaseAnnotations = latestAnnotations }
                                                else if (selectedId != null) { dragBaseAnnotations = latestAnnotations }
                                            }
                                            AnnotationTool.PEN, AnnotationTool.HIGHLIGHTER -> { selectedId = null; activeStrokePoints.clear(); activeStrokePoints.add(SerializablePoint(startNx, startNy)) }
                                            AnnotationTool.ERASER -> {
                                                selectedId = null
                                                if (latestEraserMode == EraserSubMode.PAPER_CLEAN) { activeStrokePoints.clear(); activeStrokePoints.add(SerializablePoint(startNx, startNy)) }
                                                else { dragBaseAnnotations = latestAnnotations }
                                            }
                                            AnnotationTool.SMART_LASSO -> { selectedId = null; activeLassoPoints.clear(); activeLassoPoints.add(SerializablePoint(startNx, startNy)) }
                                            AnnotationTool.ARROW -> { selectedId = null; activeArrow = AnnotationElement.ArrowAnnotation(UUID.randomUUID().toString(), startNx, startNy, startNx, startNy, latestColor, latestPenWidth, latestArrowStyle) }
                                            AnnotationTool.SHAPE -> { selectedId = null; activeShape = AnnotationElement.ShapeAnnotation(UUID.randomUUID().toString(), latestShapeType, startNx, startNy, startNx, startNy, latestColor, latestShapeFilled, latestPenWidth.coerceAtLeast(0.004f)) }
                                            else -> Unit
                                        }
                                    }

                                    do {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.size >= 2) {
                                            if (!wasMultiTouch && didStartDrag) {
                                                activeStrokePoints.clear(); activeLassoPoints.clear(); activeArrow = null; activeShape = null
                                                dragBaseAnnotations?.let { annotations = it }; dragBaseAnnotations = null
                                            }
                                            wasMultiTouch = true
                                            val nextZoom = (zoomScale * event.calculateZoom()).coerceIn(0.25f, 4.0f)
                                            zoomScale = nextZoom; panOffset = clampPan(panOffset + event.calculatePan(), nextZoom, viewportSize)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        } else if (!wasMultiTouch && pressed.size == 1) {
                                            val ch = pressed.first()
                                            if ((ch.position - startPos).getDistance() > 6f) { movedEnough = true; beginSingleTouchTool() }
                                            if (didStartDrag) {
                                                val (nx, ny) = screenToPageNorm(ch.position)
                                                val (prevNx, prevNy) = screenToPageNorm(lastPos)
                                                when (toolAtStart) {
                                                    AnnotationTool.SELECT -> selectedId?.let { tid ->
                                                        annotations = annotations.map { if (it.id == tid) translateAnnotation(it, nx - prevNx, ny - prevNy) else it }
                                                    }
                                                    AnnotationTool.PEN, AnnotationTool.HIGHLIGHTER -> {
                                                        val last = activeStrokePoints.lastOrNull()
                                                        if (last == null || hypot(nx - last.x, ny - last.y) >= 0.003f) activeStrokePoints.add(SerializablePoint(nx, ny))
                                                    }
                                                    AnnotationTool.ERASER -> {
                                                        if (latestEraserMode == EraserSubMode.PAPER_CLEAN) {
                                                            val last = activeStrokePoints.lastOrNull()
                                                            if (last == null || hypot(nx - last.x, ny - last.y) >= 0.0035f) activeStrokePoints.add(SerializablePoint(nx, ny))
                                                        } else annotations = eraseStrokesAtPoint(annotations, nx, ny, latestEraserSize)
                                                    }
                                                    AnnotationTool.SMART_LASSO -> {
                                                        val last = activeLassoPoints.lastOrNull()
                                                        if (last == null || hypot(nx - last.x, ny - last.y) >= 0.007f) activeLassoPoints.add(SerializablePoint(nx, ny))
                                                    }
                                                    AnnotationTool.ARROW -> activeArrow = activeArrow?.copy(endX = nx, endY = ny)
                                                    AnnotationTool.SHAPE -> activeShape = activeShape?.copy(right = nx, bottom = ny)
                                                    else -> Unit
                                                }
                                                lastPos = ch.position; ch.consume()
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })

                                    if (!wasMultiTouch) {
                                        // Tocar un elemento ya creado lo selecciona para editarlo, con cualquier herramienta
                                        val tapped = if (!movedEnough && toolAtStart != AnnotationTool.SELECT &&
                                            toolAtStart != AnnotationTool.ERASER && toolAtStart != AnnotationTool.SMART_LASSO
                                        ) hitTestAnnotation(latestAnnotations, startNx, startNy)
                                            ?.takeUnless { it is AnnotationElement.InkStroke && it.isBackgroundEraser } else null
                                        if (tapped != null) {
                                            selectedId = tapped.id
                                            activeTool = AnnotationTool.SELECT
                                        } else if (!movedEnough) {
                                            when (toolAtStart) {
                                                AnnotationTool.TEXT -> { textInputDraft = ""; editingTextElement = null; textColorArgb = latestColor; showTextDialogForPoint = Offset(startNx, startNy) }
                                                AnnotationTool.SELECT -> selectedId = hitTestAnnotation(latestAnnotations, startNx, startNy)?.id
                                                AnnotationTool.ERASER -> {
                                                    if (latestEraserMode == EraserSubMode.STROKE_PARTIAL) {
                                                        val updated = eraseStrokesAtPoint(latestAnnotations, startNx, startNy, latestEraserSize)
                                                        if (updated != latestAnnotations) commit(updated)
                                                    } else {
                                                        commit(latestAnnotations + AnnotationElement.InkStroke(UUID.randomUUID().toString(), listOf(SerializablePoint(startNx, startNy)), 0L, latestEraserSize, isBackgroundEraser = true))
                                                    }
                                                }
                                                else -> Unit
                                            }
                                        } else if (didStartDrag) {
                                            when (toolAtStart) {
                                                AnnotationTool.SELECT -> {
                                                    val base = dragBaseAnnotations
                                                    if (base != null && base != annotations) { val moved = annotations; annotations = base; commit(moved) }
                                                    dragBaseAnnotations = null
                                                }
                                                AnnotationTool.PEN -> {
                                                    if (activeStrokePoints.size >= 2) commit(annotations + AnnotationElement.InkStroke(UUID.randomUUID().toString(), activeStrokePoints.toList(), latestColor, latestPenWidth))
                                                    activeStrokePoints.clear()
                                                }
                                                AnnotationTool.HIGHLIGHTER -> {
                                                    if (activeStrokePoints.size >= 2) commit(annotations + AnnotationElement.InkStroke(UUID.randomUUID().toString(), activeStrokePoints.toList(), latestHlColor, 0.024f, isHighlighter = true))
                                                    activeStrokePoints.clear()
                                                }
                                                AnnotationTool.ERASER -> {
                                                    if (latestEraserMode == EraserSubMode.PAPER_CLEAN) {
                                                        if (activeStrokePoints.isNotEmpty()) commit(annotations + AnnotationElement.InkStroke(UUID.randomUUID().toString(), activeStrokePoints.toList(), 0L, latestEraserSize, isBackgroundEraser = true))
                                                        activeStrokePoints.clear()
                                                    } else {
                                                        val base = dragBaseAnnotations
                                                        if (base != null && base != annotations) { val erased = annotations; annotations = base; commit(erased) }
                                                        dragBaseAnnotations = null
                                                    }
                                                }
                                                AnnotationTool.SMART_LASSO -> { if (activeLassoPoints.size >= 5) completedLassoPoints = activeLassoPoints.toList(); activeLassoPoints.clear() }
                                                AnnotationTool.ARROW -> {
                                                    val arrow = activeArrow
                                                    if (arrow != null && hypot(arrow.endX - arrow.startX, arrow.endY - arrow.startY) >= 0.02f) {
                                                        commit(annotations + arrow); selectedId = arrow.id
                                                    }
                                                    activeArrow = null
                                                }
                                                AnnotationTool.SHAPE -> {
                                                    val shp = activeShape
                                                    if (shp != null && (abs(shp.right - shp.left) >= 0.02f || abs(shp.bottom - shp.top) >= 0.02f)) {
                                                        commit(annotations + shp); selectedId = shp.id
                                                    }
                                                    activeShape = null
                                                }
                                                else -> Unit
                                            }
                                        }
                                    }
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.size(pageWdp, pageHdp).graphicsLayer { scaleX = zoomScale; scaleY = zoomScale; translationX = panOffset.x; translationY = panOffset.y }
                                    .clip(RoundedCornerShape(4.dp)).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            ) {
                                Image(bitmap = pageImageBitmap, contentDescription = "Página a anotar", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val w = size.width; val h = size.height; val maxDim = max(w, h)
                                    drawIntoCanvas { canvas ->
                                        val nc = canvas.nativeCanvas
                                        for (item in annotations) drawElementOnNativeCanvas(nc, bmp, item, w, h, maxDim, signatureBitmaps)
                                        if (activeStrokePoints.size >= 2) {
                                            val isHl = activeTool == AnnotationTool.HIGHLIGHTER
                                            val isBgEraser = activeTool == AnnotationTool.ERASER && eraserSubMode == EraserSubMode.PAPER_CLEAN
                                            drawElementOnNativeCanvas(
                                                nc, bmp,
                                                AnnotationElement.InkStroke("preview", activeStrokePoints.toList(), when { isBgEraser -> 0L; isHl -> highlighterColorArgb; else -> selectedColorArgb }, when { isBgEraser -> eraserSizeNorm; isHl -> 0.024f; else -> penWidthNorm }, isHl, isBgEraser),
                                                w, h, maxDim, signatureBitmaps
                                            )
                                        }
                                        activeArrow?.let { drawElementOnNativeCanvas(nc, bmp, it, w, h, maxDim, signatureBitmaps) }
                                        activeShape?.let { drawElementOnNativeCanvas(nc, bmp, it, w, h, maxDim, signatureBitmaps) }
                                        watermark?.takeIf { it.text.isNotBlank() }?.let { drawWatermarkOnNativeCanvas(nc, it, w, h, maxDim) }
                                    }
                                    if (activeLassoPoints.size >= 2) {
                                        val path = androidx.compose.ui.graphics.Path().apply { moveTo(activeLassoPoints.first().x * w, activeLassoPoints.first().y * h); activeLassoPoints.drop(1).forEach { lineTo(it.x * w, it.y * h) } }
                                        drawPath(path, Color(0xFF0EA5E9), style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)))
                                    }
                                    selectedElement?.let { sel ->
                                        annotationBoundsNorm(sel)?.let { b ->
                                            val l = (b.left * w - 6f).coerceAtLeast(0f); val t = (b.top * h - 6f).coerceAtLeast(0f)
                                            val r = (b.right * w + 6f).coerceAtMost(w); val bt = (b.bottom * h + 6f).coerceAtMost(h)
                                            drawRect(Color(0xFF0284C7), Offset(l, t), androidx.compose.ui.geometry.Size((r - l).coerceAtLeast(12f), (bt - t).coerceAtLeast(12f)), style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)))
                                        }
                                    }
                                }
                            }
                        }

                        Row(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (hideChromeBars || isLandscape) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), tonalElevation = 4.dp) {
                                    IconButton(onClick = { showZoomBar = !showZoomBar }, modifier = Modifier.size(38.dp)) { Icon(Icons.Default.ZoomIn, contentDescription = "Zoom", modifier = Modifier.size(20.dp)) }
                                }
                            }
                            if (isLandscape || hideChromeBars) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), tonalElevation = 4.dp) {
                                    IconButton(onClick = { hideChromeBars = !hideChromeBars }, modifier = Modifier.size(38.dp)) {
                                        Icon(if (hideChromeBars) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, contentDescription = "Barras", modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }

                        if (abs(zoomScale - 1f) > 0.03f && !showZoomBar) {
                            Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF0F172A).copy(alpha = 0.82f), modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(16.dp)).clickable { showZoomBar = true }) {
                                Text("${(zoomScale * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                            }
                        }

                        if (showZoomBar) {
                            VerticalZoomBarOverlay(
                                zoomScale = zoomScale,
                                onZoomChange = { next -> zoomScale = next.coerceIn(0.25f, 4.0f); panOffset = clampPan(panOffset, zoomScale, viewportSize) },
                                onReset = { zoomScale = 1f; panOffset = Offset.Zero },
                                onApplyAndClose = { showZoomBar = false },
                                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp)
                            )
                        }
                    }

                    if (isLassoBusy) {
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
                            Row(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp); Text("Detectando contorno exacto...")
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        canvasSection(Modifier.weight(1f).fillMaxWidth())
                        if (!hideChromeBars) controlsAndOptions()
                    }
                    if (!hideChromeBars) {
                        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = Modifier.fillMaxHeight().width(76.dp)) {
                            val visibleTools = if (showWatermarkTool) AnnotationTool.entries else AnnotationTool.entries.filterNot { it == AnnotationTool.WATERMARK }
                            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp, horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                visibleTools.forEach { tool ->
                                    val selected = activeTool == tool
                                    Surface(shape = RoundedCornerShape(12.dp), color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                        when (tool) {
                                            AnnotationTool.STAMP -> showStampSheet = true
                                            AnnotationTool.SIGNATURE -> showSignatureSheet = true
                                            AnnotationTool.WATERMARK -> showWatermarkDialog = true
                                            else -> activeTool = tool
                                        }
                                    }) {
                                        Column(modifier = Modifier.padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Icon(tool.icon, contentDescription = tool.label, tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                            Text(tool.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    canvasSection(Modifier.weight(1f).fillMaxWidth())
                    controlsAndOptions()
                    HorizontalDivider()
                    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val visibleTools = if (showWatermarkTool) AnnotationTool.entries else AnnotationTool.entries.filterNot { it == AnnotationTool.WATERMARK }
                            visibleTools.forEach { tool ->
                                val selected = activeTool == tool
                                Surface(shape = RoundedCornerShape(12.dp), color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                                    when (tool) {
                                        AnnotationTool.STAMP -> showStampSheet = true
                                        AnnotationTool.SIGNATURE -> showSignatureSheet = true
                                        AnnotationTool.WATERMARK -> showWatermarkDialog = true
                                        else -> activeTool = tool
                                    }
                                }) {
                                    Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Icon(tool.icon, contentDescription = tool.label, tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                        Text(tool.label, style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingStampElement?.let { stamp ->
        AlertDialog(
            onDismissRequest = { editingStampElement = null },
            title = { Text("Editar texto del sello") },
            text = { OutlinedTextField(value = stampTextDraft, onValueChange = { stampTextDraft = it.uppercase() }, label = { Text("Texto del sello") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(enabled = stampTextDraft.isNotBlank(), onClick = {
                    commit(annotations.map { if (it.id == stamp.id) stamp.copy(label = stampTextDraft.trim()) else it })
                    editingStampElement = null
                }) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { editingStampElement = null }) { Text("Cancelar") } }
        )
    }

    completedLassoPoints?.let { lassoPts ->
        val bmp = baseBitmap
        AlertDialog(
            onDismissRequest = { completedLassoPoints = null },
            title = { Text("Objeto detectado por borde") },
            text = { Text("Se ajustará la selección al contorno real dentro de tu trazo. ¿Qué deseas hacer con este objeto?") },
            confirmButton = {
                Button(enabled = bmp != null && !isLassoBusy, onClick = {
                    val currentBmp = bmp ?: return@Button; completedLassoPoints = null; isLassoBusy = true
                    scope.launch {
                        val result = withContext(Dispatchers.Default) { DocumentProcessor.segmentAndCleanWithSmartLasso(currentBmp, lassoPts) }
                        if (result != null) {
                            val maskPath = result.removalMask?.let { m -> repository.saveEraseMask(m).also { m.recycle() } }
                            val newMasks = if (maskPath != null) eraseMasks + maskPath else eraseMasks
                            val objBmp = result.extractedObjectBitmap
                            if (objBmp != null) {
                                val pngFile = repository.saveTempPngFromBitmap(objBmp, "lasso_obj"); objBmp.recycle()
                                val element = AnnotationElement.SignatureAnnotation(UUID.randomUUID().toString(), pngFile.absolutePath, result.objectBoundsNorm.left, result.objectBoundsNorm.top, result.objectBoundsNorm.right, result.objectBoundsNorm.bottom)
                                commitWithBase(annotations + element, result.cleanedBackgroundBitmap, newMasks); selectedId = element.id; activeTool = AnnotationTool.SELECT
                            } else {
                                commitWithBase(annotations, result.cleanedBackgroundBitmap, newMasks)
                            }
                        } else Toast.makeText(context, "Dibuja un lazo alrededor de un objeto claro", Toast.LENGTH_SHORT).show()
                        isLassoBusy = false
                    }
                }) { Text("Mover / Extraer") }
            },
            dismissButton = {
                Row {
                    TextButton(enabled = bmp != null && !isLassoBusy, onClick = {
                        val currentBmp = bmp ?: return@TextButton; completedLassoPoints = null; isLassoBusy = true
                        scope.launch {
                            val result = withContext(Dispatchers.Default) { DocumentProcessor.segmentAndCleanWithSmartLasso(currentBmp, lassoPts) }
                            if (result != null) {
                                result.extractedObjectBitmap?.recycle()
                                val maskPath = result.removalMask?.let { m -> repository.saveEraseMask(m).also { m.recycle() } }
                                commitWithBase(annotations, result.cleanedBackgroundBitmap, if (maskPath != null) eraseMasks + maskPath else eraseMasks)
                            }
                            isLassoBusy = false
                        }
                    }) { Text("Borrar objeto", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { completedLassoPoints = null }) { Text("Cancelar") }
                }
            }
        )
    }

    showTextDialogForPoint?.let { pt ->
        AlertDialog(
            onDismissRequest = { showTextDialogForPoint = null; editingTextElement = null },
            title = { Text(if (editingTextElement == null) "Texto (estilo Word)" else "Editar texto") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textInputDraft, onValueChange = { textInputDraft = it }, placeholder = { Text("Escribe aquí...") },
                        textStyle = TextStyle(fontFamily = textFontFamily.toComposeFontFamily(), fontWeight = if (textBold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (textItalic) FontStyle.Italic else FontStyle.Normal, fontSize = 18.sp),
                        minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth()
                    )
                    Text("Tipografía: ${textFontFamily.label}", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AnnotationFontFamily.entries) { fam -> FilterChip(selected = textFontFamily == fam, onClick = { textFontFamily = fam }, label = { Text(fam.label, fontFamily = fam.toComposeFontFamily()) }) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = textSizePtInput, onValueChange = { raw -> if (raw.length <= 3 && raw.all { it.isDigit() || it == '.' }) textSizePtInput = raw }, label = { Text("Tamaño (pt)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        FilterChip(selected = textBold, onClick = { textBold = !textBold }, label = { Icon(Icons.Default.FormatBold, contentDescription = "Negrita") })
                        FilterChip(selected = textItalic, onClick = { textItalic = !textItalic }, label = { Icon(Icons.Default.FormatItalic, contentDescription = "Cursiva") })
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(WordFontSizesPt) { ptOpt -> FilterChip(selected = textSizePtInput.toFloatOrNull() == ptOpt, onClick = { textSizePtInput = ptOpt.toInt().toString() }, label = { Text("${ptOpt.toInt()}pt") }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Color:", style = MaterialTheme.typography.labelMedium)
                        QuickAnnotationColors.forEach { argb -> ColorDot(Color(argb), (textColorArgb and 0xFFFFFFL) == (argb and 0xFFFFFFL)) { textColorArgb = argb } }
                        IconButton(onClick = { colorPickerTarget = ColorTarget.TEXT_DIALOG }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Palette, contentDescription = "Más colores", tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            },
            confirmButton = {
                Button(enabled = textInputDraft.isNotBlank(), onClick = {
                    val ptVal = (textSizePtInput.toFloatOrNull() ?: 14f).coerceIn(4f, 160f)
                    val normSize = AnnotationRenderer.ptToNormSize(ptVal)
                    val existing = editingTextElement
                    if (existing != null) {
                        val updated = existing.copy(text = textInputDraft.trim(), colorArgb = textColorArgb, fontSizePt = ptVal, fontSizeNorm = normSize, fontFamily = textFontFamily, isBold = textBold, isItalic = textItalic)
                        commit(annotations.map { if (it.id == existing.id) updated else it }); selectedId = updated.id
                    } else {
                        val created = AnnotationElement.TextAnnotation(UUID.randomUUID().toString(), textInputDraft.trim(), pt.x.coerceIn(0.04f, 0.85f), pt.y.coerceIn(0.06f, 0.94f), textColorArgb, normSize, ptVal, textFontFamily, textBold, textItalic)
                        commit(annotations + created); selectedId = created.id; activeTool = AnnotationTool.SELECT
                    }
                    showTextDialogForPoint = null; editingTextElement = null
                }) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { showTextDialogForPoint = null; editingTextElement = null }) { Text("Cancelar") } }
        )
    }

    colorPickerTarget?.let { target ->
        val initColor = when (target) {
            ColorTarget.ACTIVE_TOOL -> selectedColorArgb
            ColorTarget.HIGHLIGHTER -> highlighterColorArgb
            ColorTarget.TEXT_DIALOG -> textColorArgb
            ColorTarget.SELECTED_ELEMENT -> elementColorOrNull(selectedElement) ?: selectedColorArgb
        }
        ColorPickerDialog(initialColorArgb = initColor, title = "Elegir color", onDismiss = { colorPickerTarget = null }) { chosen ->
            when (target) {
                ColorTarget.ACTIVE_TOOL -> selectedColorArgb = chosen
                ColorTarget.HIGHLIGHTER -> highlighterColorArgb = chosen
                ColorTarget.TEXT_DIALOG -> textColorArgb = chosen
                ColorTarget.SELECTED_ELEMENT -> selectedElement?.let { sel -> commit(annotations.map { if (it.id == sel.id) recolorElement(it, chosen) else it }) }
            }
            colorPickerTarget = null
        }
    }

    if (showStampSheet) {
        ModalBottomSheet(onDismissRequest = { showStampSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Insertar sello", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(StampPreset.entries) { preset ->
                        Card(modifier = Modifier.clickable {
                            val stamp = AnnotationElement.StampAnnotation(UUID.randomUUID().toString(), preset.label, colorArgb = preset.colorArgb)
                            commit(annotations + stamp); selectedId = stamp.id; activeTool = AnnotationTool.SELECT; showStampSheet = false
                        }, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.5.dp, Color(preset.colorArgb))) {
                            Text(preset.label, color = Color(preset.colorArgb), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = customStampDraft, onValueChange = { customStampDraft = it.uppercase() }, placeholder = { Text("Sello personalizado") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(enabled = customStampDraft.isNotBlank(), onClick = {
                        val stamp = AnnotationElement.StampAnnotation(UUID.randomUUID().toString(), customStampDraft.trim(), colorArgb = selectedColorArgb)
                        commit(annotations + stamp); selectedId = stamp.id; activeTool = AnnotationTool.SELECT; customStampDraft = ""; showStampSheet = false
                    }) { Text("Crear") }
                }
            }
        }
    }

    if (showSignatureSheet) {
        ModalBottomSheet(onDismissRequest = { showSignatureSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Insertar firma", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { showSignatureSheet = false; showSignaturePadInline = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Dibujar / Editar")
                    }
                }
                if (savedSignatures.isEmpty()) Text("Todavía no tienes firmas guardadas.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(savedSignatures, key = { it.id }) { sig -> SignatureQuickPickCard(sig) { insertSignature(sig); showSignatureSheet = false } }
                }
            }
        }
    }

    if (showWatermarkDialog) {
        WatermarkConfigDialog(
            initial = watermark ?: WatermarkConfig(text = "CONFIDENCIAL"),
            onApply = { cfg -> watermark = cfg.takeIf { it.text.isNotBlank() }; showWatermarkDialog = false },
            onClear = { watermark = null; showWatermarkDialog = false },
            onDismiss = { showWatermarkDialog = false }
        )
    }
}

@Composable
private fun VerticalZoomBarOverlay(zoomScale: Float, onZoomChange: (Float) -> Unit, onReset: () -> Unit, onApplyAndClose: () -> Unit, modifier: Modifier = Modifier) {
    val minZ = 0.25f; val maxZ = 4.0f
    val fraction = ((zoomScale - minZ) / (maxZ - minZ)).coerceIn(0f, 1f)
    Surface(modifier = modifier, shape = RoundedCornerShape(24.dp), color = Color(0xFF0F172A).copy(alpha = 0.86f), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)), tonalElevation = 8.dp) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.14f), modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onZoomChange(zoomScale + 0.35f) }) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, contentDescription = "Acercar", tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            Box(
                modifier = Modifier.width(34.dp).height(145.dp)
                    .pointerInput(Unit) { detectTapGestures { pos -> onZoomChange(minZ + (1f - (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)) * (maxZ - minZ)) } }
                    .pointerInput(Unit) { detectVerticalDragGestures { ch, _ -> ch.consume(); onZoomChange(minZ + (1f - (ch.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)) * (maxZ - minZ)) } },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f; val topY = 10f; val botY = size.height - 10f; val span = (botY - topY).coerceAtLeast(1f); val thumbY = botY - fraction * span
                    drawLine(Color.White.copy(alpha = 0.28f), Offset(cx, topY), Offset(cx, botY), strokeWidth = 5f, cap = StrokeCap.Round)
                    drawLine(Color(0xFF38BDF8), Offset(cx, thumbY), Offset(cx, botY), strokeWidth = 6f, cap = StrokeCap.Round)
                    for (tick in 0..8) { val ty = topY + (span * tick / 8f); drawLine(Color.White.copy(alpha = 0.32f), Offset(cx - 8f, ty), Offset(cx - 4f, ty), strokeWidth = 2f); drawLine(Color.White.copy(alpha = 0.32f), Offset(cx + 4f, ty), Offset(cx + 8f, ty), strokeWidth = 2f) }
                    drawCircle(Color(0xFF38BDF8), radius = 12f, center = Offset(cx, thumbY)); drawCircle(Color.White, radius = 5f, center = Offset(cx, thumbY))
                }
            }
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.14f), modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onZoomChange(zoomScale - 0.35f) }) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Remove, contentDescription = "Alejar", tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            Text("${(zoomScale * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(shape = RoundedCornerShape(10.dp), color = Color.White.copy(alpha = 0.14f), modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onZoomChange(0.25f) }) {
                    Text("25%", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
                Surface(shape = RoundedCornerShape(10.dp), color = Color.White.copy(alpha = 0.14f), modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onZoomChange(4.0f) }) {
                    Text("400%", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onReset, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Refresh, contentDescription = "Restablecer", tint = Color.White, modifier = Modifier.size(16.dp)) }
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF38BDF8), modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onApplyAndClose)) {
                    Icon(Icons.Default.Check, contentDescription = "Listo", tint = Color(0xFF062336), modifier = Modifier.padding(6.dp).size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SignatureQuickPickCard(signature: SavedSignature, onClick: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = signature.imagePath) {
        value = withContext(Dispatchers.IO) { val f = File(signature.imagePath); if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null }
    }
    Card(modifier = Modifier.width(140.dp).clickable(onClick = onClick), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF94A3B8).copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                bmp?.let { Image(bitmap = it, contentDescription = signature.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(6.dp)) }
            }
            Spacer(Modifier.height(6.dp)); Text(signature.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SelectedElementControlsBar(
    element: AnnotationElement,
    onPickColor: () -> Unit,
    onClearSignatureTint: () -> Unit,
    onScale: (Float) -> Unit,
    onCycleThickness: () -> Unit,
    onCycleFont: () -> Unit,
    onCycleShape: () -> Unit,
    onToggleShapeFilled: () -> Unit,
    onCycleArrowStyle: () -> Unit,
    onRotateStamp: (Float) -> Unit,
    onEditStampText: () -> Unit,
    onEditText: () -> Unit,
    onDelete: () -> Unit
) {
    val typeLabel = when (element) {
        is AnnotationElement.SignatureAnnotation -> "Firma/Objeto"
        is AnnotationElement.StampAnnotation -> "Sello: ${element.label}"
        is AnnotationElement.TextAnnotation -> "Texto (${element.fontSizePt.toInt()}pt)"
        is AnnotationElement.ShapeAnnotation -> element.shapeType.label
        is AnnotationElement.ArrowAnnotation -> "Flecha (${element.style.label})"
        is AnnotationElement.InkStroke -> when {
            element.isBackgroundEraser -> "Limpieza"
            element.isHighlighter -> "Resaltado"
            else -> "Trazo"
        }
    }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(typeLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 6.dp))
            IconButton(onClick = onPickColor) { Icon(Icons.Default.Palette, contentDescription = "Color") }
            if (element is AnnotationElement.SignatureAnnotation && element.tintColorArgb != null) {
                FilterChip(selected = false, onClick = onClearSignatureTint, label = { Text("Color orig.") })
            }
            if (element is AnnotationElement.InkStroke || element is AnnotationElement.ArrowAnnotation || element is AnnotationElement.ShapeAnnotation) {
                IconButton(onClick = onCycleThickness) { Icon(Icons.Default.LineWeight, contentDescription = "Grosor") }
            }
            if (element is AnnotationElement.TextAnnotation) {
                FilterChip(selected = false, onClick = onCycleFont, label = { Text("Fuente: ${element.fontFamily.label}") })
                IconButton(onClick = onEditText) { Icon(Icons.Default.Edit, contentDescription = "Editar texto") }
            }
            if (element is AnnotationElement.ShapeAnnotation) {
                FilterChip(selected = false, onClick = onCycleShape, label = { Text("Forma") })
                FilterChip(selected = element.filled, onClick = onToggleShapeFilled, label = { Text(if (element.filled) "Relleno" else "Borde") })
            }
            if (element is AnnotationElement.ArrowAnnotation) FilterChip(selected = false, onClick = onCycleArrowStyle, label = { Text(element.style.label) })
            if (element is AnnotationElement.StampAnnotation) {
                IconButton(onClick = onEditStampText) { Icon(Icons.Default.Edit, contentDescription = "Editar sello") }
                IconButton(onClick = { onRotateStamp(12f) }) { Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotar") }
            }
            IconButton(onClick = { onScale(0.86f) }) { Icon(Icons.Default.Remove, contentDescription = "Reducir") }
            IconButton(onClick = { onScale(1.16f) }) { Icon(Icons.Default.Add, contentDescription = "Agrandar") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun ToolOptionsStrip(
    activeTool: AnnotationTool, selectedColorArgb: Long, highlighterColorArgb: Long, penWidthNorm: Float,
    eraserSubMode: EraserSubMode, eraserSizeNorm: Float, shapeType: AnnotationShapeType, shapeFilled: Boolean, arrowStyle: ArrowStyle,
    onSelectPenColor: (Long) -> Unit, onOpenColorPicker: () -> Unit, onSelectHighlighterColor: (Long) -> Unit,
    onSelectPenWidth: (Float) -> Unit, onSelectEraserMode: (EraserSubMode) -> Unit, onSelectEraserSize: (Float) -> Unit,
    onSelectShapeType: (AnnotationShapeType) -> Unit, onToggleShapeFilled: () -> Unit, onSelectArrowStyle: (ArrowStyle) -> Unit
) {
    when (activeTool) {
        AnnotationTool.PEN, AnnotationTool.ARROW, AnnotationTool.TEXT -> {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickAnnotationColors.forEach { argb -> ColorDot(Color(argb), (selectedColorArgb and 0xFFFFFFL) == (argb and 0xFFFFFFL)) { onSelectPenColor(argb) } }
                IconButton(onClick = onOpenColorPicker, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Palette, contentDescription = "Más colores", tint = MaterialTheme.colorScheme.primary) }
                if (activeTool != AnnotationTool.TEXT) listOf("Fino" to 0.0035f, "Medio" to 0.006f, "Grueso" to 0.011f).forEach { (lbl, w) -> FilterChip(selected = abs(penWidthNorm - w) < 0.001f, onClick = { onSelectPenWidth(w) }, label = { Text(lbl) }) }
                if (activeTool == AnnotationTool.ARROW) ArrowStyle.entries.forEach { st -> FilterChip(selected = arrowStyle == st, onClick = { onSelectArrowStyle(st) }, label = { Text(st.label) }) }
            }
        }
        AnnotationTool.HIGHLIGHTER -> {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Color:", style = MaterialTheme.typography.labelMedium)
                HighlighterPalette.forEach { argb -> ColorDot(Color(argb), highlighterColorArgb == argb) { onSelectHighlighterColor(argb) } }
                IconButton(onClick = onOpenColorPicker, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Palette, contentDescription = "Más colores", tint = MaterialTheme.colorScheme.primary) }
            }
        }
        AnnotationTool.ERASER -> {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EraserSubMode.entries.forEach { m -> FilterChip(selected = eraserSubMode == m, onClick = { onSelectEraserMode(m) }, label = { Text(m.label) }) }
                listOf("Pequeño" to 0.016f, "Medio" to 0.028f, "Grande" to 0.048f).forEach { (lbl, sz) -> FilterChip(selected = abs(eraserSizeNorm - sz) < 0.004f, onClick = { onSelectEraserSize(sz) }, label = { Text(lbl) }) }
            }
        }
        AnnotationTool.SMART_LASSO -> Text("Rodea un objeto para detectar su borde real y extraerlo o borrarlo (2 dedos = zoom).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        AnnotationTool.SHAPE -> {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickAnnotationColors.forEach { argb -> ColorDot(Color(argb), (selectedColorArgb and 0xFFFFFFL) == (argb and 0xFFFFFFL)) { onSelectPenColor(argb) } }
                IconButton(onClick = onOpenColorPicker, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Palette, contentDescription = "Más colores", tint = MaterialTheme.colorScheme.primary) }
                AnnotationShapeType.entries.forEach { st -> FilterChip(selected = shapeType == st, onClick = { onSelectShapeType(st) }, label = { Text(st.label) }) }
                FilterChip(selected = shapeFilled, onClick = onToggleShapeFilled, label = { Text(if (shapeFilled) "Relleno" else "Borde") })
            }
        }
        AnnotationTool.SELECT -> Text("Toca cualquier elemento (trazo, línea, flecha, resaltado, sello, texto o firma) para editarlo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        else -> Unit
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    val light = isLightColor((color.value shr 32).toLong())
    Box(
        modifier = Modifier.size(26.dp).clip(CircleShape).background(color).border(if (selected) 2.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = if (light) Color.Black else Color.White, modifier = Modifier.size(14.dp)) }
}

@Composable
private fun WatermarkConfigDialog(initial: WatermarkConfig, onApply: (WatermarkConfig) -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial.text) }; var opacity by remember { mutableFloatStateOf(initial.opacity) }
    var angle by remember { mutableFloatStateOf(initial.angleDeg) }; var colorArgb by remember { mutableLongStateOf(initial.colorArgb) }
    var showColorPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Marca de agua") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Texto diagonal") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(listOf("CONFIDENCIAL", "BORRADOR", "COPIA", "PRIVADO")) { p -> FilterChip(selected = text == p, onClick = { text = p }, label = { Text(p) }) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(0xFF334155L, 0xFFDC2626L, 0xFF1D4ED8L, 0xFFFFFFFFL).forEach { c -> ColorDot(Color(c), colorArgb == c) { colorArgb = c } }
                    IconButton(onClick = { showColorPicker = true }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Palette, contentDescription = "Más colores") }
                }
                Text("Opacidad: ${(opacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.08f..0.60f)
                Text("Ángulo: ${angle.toInt()}°", style = MaterialTheme.typography.labelMedium)
                Slider(value = angle, onValueChange = { angle = it }, valueRange = -60f..60f)
            }
        },
        confirmButton = { Button(onClick = { onApply(WatermarkConfig(text.trim(), opacity, colorArgb, angle)) }) { Text("Aplicar") } },
        dismissButton = { Row { TextButton(onClick = onClear) { Text("Quitar", color = MaterialTheme.colorScheme.error) }; TextButton(onClick = onDismiss) { Text("Cancelar") } } }
    )
    if (showColorPicker) ColorPickerDialog(initialColorArgb = colorArgb, onDismiss = { showColorPicker = false }) { colorArgb = it; showColorPicker = false }
}

private fun eraseStrokesAtPoint(list: List<AnnotationElement>, nx: Float, ny: Float, radiusNorm: Float): List<AnnotationElement> {
    var changed = false; val out = mutableListOf<AnnotationElement>()
    for (item in list) {
        if (item !is AnnotationElement.InkStroke || item.isBackgroundEraser) { out += item; continue }
        if (item.points.none { hypot(it.x - nx, it.y - ny) <= radiusNorm }) { out += item; continue }
        changed = true; val seg = mutableListOf<SerializablePoint>()
        for (pt in item.points) {
            if (hypot(pt.x - nx, pt.y - ny) <= radiusNorm) { if (seg.size >= 2) out += item.copy(id = UUID.randomUUID().toString(), points = seg.toList()); seg.clear() }
            else seg += pt
        }
        if (seg.size >= 2) out += item.copy(id = UUID.randomUUID().toString(), points = seg.toList())
    }
    return if (changed) out else list
}

private fun elementColorOrNull(el: AnnotationElement?): Long? = when (el) {
    is AnnotationElement.InkStroke -> el.colorArgb
    is AnnotationElement.TextAnnotation -> el.colorArgb
    is AnnotationElement.ArrowAnnotation -> el.colorArgb
    is AnnotationElement.ShapeAnnotation -> el.colorArgb
    is AnnotationElement.StampAnnotation -> el.colorArgb
    is AnnotationElement.SignatureAnnotation -> el.tintColorArgb
    null -> null
}

private fun recolorElement(el: AnnotationElement, newColor: Long): AnnotationElement = when (el) {
    is AnnotationElement.InkStroke -> el.copy(colorArgb = newColor)
    is AnnotationElement.TextAnnotation -> el.copy(colorArgb = newColor)
    is AnnotationElement.ArrowAnnotation -> el.copy(colorArgb = newColor)
    is AnnotationElement.ShapeAnnotation -> el.copy(colorArgb = newColor)
    is AnnotationElement.StampAnnotation -> el.copy(colorArgb = newColor)
    is AnnotationElement.SignatureAnnotation -> el.copy(tintColorArgb = newColor)
}

private fun cycleThicknessAnnotation(el: AnnotationElement): AnnotationElement = when (el) {
    is AnnotationElement.InkStroke -> {
        val widths = if (el.isHighlighter || el.isBackgroundEraser) listOf(0.015f, 0.025f, 0.042f) else listOf(0.0035f, 0.006f, 0.011f, 0.018f)
        val idx = widths.indexOfFirst { abs(it - el.strokeWidthNorm) < 0.002f }
        el.copy(strokeWidthNorm = widths[(idx + 1) % widths.size])
    }
    is AnnotationElement.ArrowAnnotation -> {
        val widths = listOf(0.0035f, 0.006f, 0.011f, 0.016f)
        val idx = widths.indexOfFirst { abs(it - el.strokeWidthNorm) < 0.002f }
        el.copy(strokeWidthNorm = widths[(idx + 1) % widths.size])
    }
    is AnnotationElement.ShapeAnnotation -> {
        val widths = listOf(0.0035f, 0.006f, 0.010f, 0.016f)
        val idx = widths.indexOfFirst { abs(it - el.strokeWidthNorm) < 0.002f }
        el.copy(strokeWidthNorm = widths[(idx + 1) % widths.size])
    }
    else -> el
}

private data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

private fun annotationBoundsNorm(item: AnnotationElement): NormRect? = when (item) {
    is AnnotationElement.SignatureAnnotation -> NormRect(item.left, item.top, item.right, item.bottom)
    is AnnotationElement.StampAnnotation -> { val hw = 0.14f * item.scale; val hh = 0.055f * item.scale; NormRect(item.centerX - hw, item.centerY - hh, item.centerX + hw, item.centerY + hh) }
    is AnnotationElement.ShapeAnnotation -> NormRect(min(item.left, item.right), min(item.top, item.bottom), max(item.left, item.right), max(item.top, item.bottom))
    is AnnotationElement.ArrowAnnotation -> NormRect(min(item.startX, item.endX), min(item.startY, item.endY), max(item.startX, item.endX), max(item.startY, item.endY))
    is AnnotationElement.TextAnnotation -> {
        val normSz = AnnotationRenderer.ptToNormSize(item.fontSizePt)
        NormRect(item.xNorm - 0.01f, item.yNorm - normSz * 1.1f, (item.xNorm + item.text.length * normSz * 0.58f).coerceAtMost(0.98f), (item.yNorm + 0.02f).coerceAtMost(0.99f))
    }
    is AnnotationElement.InkStroke -> if (item.points.isEmpty()) null else NormRect(item.points.minOf { it.x }, item.points.minOf { it.y }, item.points.maxOf { it.x }, item.points.maxOf { it.y })
}

private fun hitTestAnnotation(annotations: List<AnnotationElement>, nx: Float, ny: Float): AnnotationElement? {
    for (item in annotations.asReversed()) {
        val hit = when (item) {
            is AnnotationElement.SignatureAnnotation -> nx in (item.left - 0.025f)..(item.right + 0.025f) && ny in (item.top - 0.025f)..(item.bottom + 0.025f)
            is AnnotationElement.StampAnnotation -> abs(nx - item.centerX) <= 0.16f * item.scale && abs(ny - item.centerY) <= 0.07f * item.scale
            is AnnotationElement.ShapeAnnotation -> {
                if (item.shapeType == AnnotationShapeType.LINE) distanceToSegment(nx, ny, item.left, item.top, item.right, item.bottom) <= 0.045f
                else nx in (min(item.left, item.right) - 0.025f)..(max(item.left, item.right) + 0.025f) && ny in (min(item.top, item.bottom) - 0.025f)..(max(item.top, item.bottom) + 0.025f)
            }
            is AnnotationElement.TextAnnotation -> { val b = annotationBoundsNorm(item); b != null && nx in (b.left - 0.025f)..(b.right + 0.035f) && ny in (b.top - 0.025f)..(b.bottom + 0.025f) }
            is AnnotationElement.ArrowAnnotation -> distanceToSegment(nx, ny, item.startX, item.startY, item.endX, item.endY) <= 0.048f
            is AnnotationElement.InkStroke -> {
                val tol = max(0.038f, item.strokeWidthNorm * 1.4f)
                (0 until item.points.size - 1).any { i -> distanceToSegment(nx, ny, item.points[i].x, item.points[i].y, item.points[i + 1].x, item.points[i + 1].y) <= tol } ||
                    item.points.any { hypot(it.x - nx, it.y - ny) <= tol }
            }
        }
        if (hit) return item
    }
    return null
}

private fun distanceToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x2 - x1; val dy = y2 - y1; val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-6f) return hypot(px - x1, py - y1)
    val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
}

private fun translateAnnotation(item: AnnotationElement, dx: Float, dy: Float): AnnotationElement = when (item) {
    is AnnotationElement.SignatureAnnotation -> item.copy(left = (item.left + dx).coerceIn(0f, 0.95f), top = (item.top + dy).coerceIn(0f, 0.95f), right = (item.right + dx).coerceIn(0.05f, 1f), bottom = (item.bottom + dy).coerceIn(0.05f, 1f))
    is AnnotationElement.StampAnnotation -> item.copy(centerX = (item.centerX + dx).coerceIn(0.05f, 0.95f), centerY = (item.centerY + dy).coerceIn(0.05f, 0.95f))
    is AnnotationElement.TextAnnotation -> item.copy(xNorm = (item.xNorm + dx).coerceIn(0.02f, 0.92f), yNorm = (item.yNorm + dy).coerceIn(0.04f, 0.96f))
    is AnnotationElement.ArrowAnnotation -> item.copy(startX = (item.startX + dx).coerceIn(0f, 1f), startY = (item.startY + dy).coerceIn(0f, 1f), endX = (item.endX + dx).coerceIn(0f, 1f), endY = (item.endY + dy).coerceIn(0f, 1f))
    is AnnotationElement.ShapeAnnotation -> item.copy(left = (item.left + dx).coerceIn(0f, 1f), top = (item.top + dy).coerceIn(0f, 1f), right = (item.right + dx).coerceIn(0f, 1f), bottom = (item.bottom + dy).coerceIn(0f, 1f))
    is AnnotationElement.InkStroke -> item.copy(points = item.points.map { SerializablePoint((it.x + dx).coerceIn(0f, 1f), (it.y + dy).coerceIn(0f, 1f)) })
}

private fun scaleAnnotation(item: AnnotationElement, factor: Float): AnnotationElement = when (item) {
    is AnnotationElement.SignatureAnnotation -> {
        val cx = (item.left + item.right) / 2f; val cy = (item.top + item.bottom) / 2f
        val hw = ((item.right - item.left) / 2f * factor).coerceIn(0.04f, 0.48f); val hh = ((item.bottom - item.top) / 2f * factor).coerceIn(0.02f, 0.45f)
        item.copy(left = (cx - hw).coerceIn(0f, 0.95f), top = (cy - hh).coerceIn(0f, 0.95f), right = (cx + hw).coerceIn(0.05f, 1f), bottom = (cy + hh).coerceIn(0.05f, 1f))
    }
    is AnnotationElement.StampAnnotation -> item.copy(scale = (item.scale * factor).coerceIn(0.5f, 2.2f))
    is AnnotationElement.TextAnnotation -> { val nextPt = (item.fontSizePt * factor).coerceIn(6f, 140f); item.copy(fontSizePt = nextPt, fontSizeNorm = AnnotationRenderer.ptToNormSize(nextPt)) }
    is AnnotationElement.ShapeAnnotation -> {
        val cx = (item.left + item.right) / 2f; val cy = (item.top + item.bottom) / 2f
        val hw = ((item.right - item.left) / 2f * factor).coerceIn(-0.48f, 0.48f); val hh = ((item.bottom - item.top) / 2f * factor).coerceIn(-0.48f, 0.48f)
        item.copy(left = (cx - hw).coerceIn(0f, 1f), top = (cy - hh).coerceIn(0f, 1f), right = (cx + hw).coerceIn(0f, 1f), bottom = (cy + hh).coerceIn(0f, 1f))
    }
    is AnnotationElement.ArrowAnnotation -> {
        val cx = (item.startX + item.endX) / 2f; val cy = (item.startY + item.endY) / 2f
        val dx = ((item.endX - item.startX) / 2f) * factor; val dy = ((item.endY - item.startY) / 2f) * factor
        item.copy(startX = (cx - dx).coerceIn(0.01f, 0.99f), startY = (cy - dy).coerceIn(0.01f, 0.99f), endX = (cx + dx).coerceIn(0.01f, 0.99f), endY = (cy + dy).coerceIn(0.01f, 0.99f))
    }
    is AnnotationElement.InkStroke -> {
        if (item.points.isEmpty()) item else {
            val cx = item.points.map { it.x }.average().toFloat(); val cy = item.points.map { it.y }.average().toFloat()
            item.copy(points = item.points.map { SerializablePoint((cx + (it.x - cx) * factor).coerceIn(0f, 1f), (cy + (it.y - cy) * factor).coerceIn(0f, 1f)) })
        }
    }
}

private fun sampleCanvasPaperColor(bmp: Bitmap?, xNorm: Float, yNorm: Float): Int {
    if (bmp == null || bmp.isRecycled || bmp.width < 4 || bmp.height < 4) return AndroidColor.WHITE
    val cx = (xNorm * bmp.width).toInt().coerceIn(0, bmp.width - 1); val cy = (yNorm * bmp.height).toInt().coerceIn(0, bmp.height - 1)
    val r = max(8, min(bmp.width, bmp.height) / 40)
    val pts = listOf((cx - r).coerceIn(0, bmp.width - 1) to cy, (cx + r).coerceIn(0, bmp.width - 1) to cy, cx to (cy - r).coerceIn(0, bmp.height - 1), cx to (cy + r).coerceIn(0, bmp.height - 1))
    return pts.maxByOrNull { (px, py) -> val c = bmp.getPixel(px, py); 0.299 * AndroidColor.red(c) + 0.587 * AndroidColor.green(c) + 0.114 * AndroidColor.blue(c) }?.let { (px, py) -> bmp.getPixel(px, py) } ?: AndroidColor.WHITE
}

private fun drawElementOnNativeCanvas(nc: android.graphics.Canvas, surfaceBitmap: Bitmap?, item: AnnotationElement, w: Float, h: Float, maxDim: Float, signatureBitmaps: Map<String, Bitmap?>) {
    when (item) {
        is AnnotationElement.InkStroke -> {
            if (item.points.isEmpty()) return
            val resolvedColor = if (item.isBackgroundEraser) { if (item.colorArgb != 0L) item.colorArgb.toInt() else sampleCanvasPaperColor(surfaceBitmap, item.points.first().x, item.points.first().y) } else item.colorArgb.toInt()
            val strokePx = (item.strokeWidthNorm * maxDim).coerceAtLeast(3f)
            if (item.points.size == 1) { nc.drawCircle(item.points.first().x * w, item.points.first().y * h, strokePx / 2f, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = resolvedColor; style = AndroidPaint.Style.FILL }); return }
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = resolvedColor; style = AndroidPaint.Style.STROKE; strokeCap = if (item.isHighlighter) AndroidPaint.Cap.SQUARE else AndroidPaint.Cap.ROUND; strokeJoin = AndroidPaint.Join.ROUND; strokeWidth = strokePx; if (item.isHighlighter) alpha = 95 }
            val path = AndroidPath().apply { moveTo(item.points.first().x * w, item.points.first().y * h) }
            for (i in 1 until item.points.size) { val p = item.points[i - 1]; val c = item.points[i]; path.quadTo(p.x * w, p.y * h, ((p.x + c.x) * 0.5f) * w, ((p.y + c.y) * 0.5f) * h) }
            path.lineTo(item.points.last().x * w, item.points.last().y * h); nc.drawPath(path, paint)
        }
        is AnnotationElement.TextAnnotation -> {
            val normSz = if (item.fontSizePt > 0f) AnnotationRenderer.ptToNormSize(item.fontSizePt) else item.fontSizeNorm
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = item.colorArgb.toInt(); textSize = (normSz * maxDim).coerceAtLeast(12f); item.fontFamily.applyToPaint(this, item.isBold, item.isItalic) }
            var y = item.yNorm * h; for (line in item.text.split("\n")) { nc.drawText(line, item.xNorm * w, y, paint); y += paint.fontSpacing }
        }
        is AnnotationElement.ArrowAnnotation -> {
            val sx = item.startX * w; val sy = item.startY * h; val ex = item.endX * w; val ey = item.endY * h
            val thickness = (item.strokeWidthNorm * maxDim).coerceAtLeast(3f)
            val linePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = item.colorArgb.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = thickness; strokeCap = AndroidPaint.Cap.ROUND; strokeJoin = AndroidPaint.Join.ROUND; if (item.style == ArrowStyle.DASHED) pathEffect = DashPathEffect(floatArrayOf(thickness * 3f, thickness * 2.2f), 0f) }
            nc.drawLine(sx, sy, ex, ey, linePaint)
            val headPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = item.colorArgb.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = thickness; strokeCap = AndroidPaint.Cap.ROUND; strokeJoin = AndroidPaint.Join.ROUND }
            fun drawHead(tx: Float, ty: Float, fx: Float, fy: Float) {
                val angle = atan2((ty - fy).toDouble(), (tx - fx).toDouble()); val len = (thickness * 4.2f).coerceAtLeast(18f); val sp = Math.toRadians(28.0)
                nc.drawPath(AndroidPath().apply { moveTo(tx, ty); lineTo(tx - len * cos(angle - sp).toFloat(), ty - len * sin(angle - sp).toFloat()); moveTo(tx, ty); lineTo(tx - len * cos(angle + sp).toFloat(), ty - len * sin(angle + sp).toFloat()) }, headPaint)
            }
            drawHead(ex, ey, sx, sy); if (item.style == ArrowStyle.DOUBLE) drawHead(sx, sy, ex, ey)
        }
        is AnnotationElement.ShapeAnnotation -> {
            val rect = RectF(min(item.left, item.right) * w, min(item.top, item.bottom) * h, max(item.left, item.right) * w, max(item.top, item.bottom) * h)
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = item.colorArgb.toInt(); style = if (item.filled && item.shapeType != AnnotationShapeType.LINE) AndroidPaint.Style.FILL else AndroidPaint.Style.STROKE; strokeWidth = (item.strokeWidthNorm * maxDim).coerceAtLeast(3f); strokeCap = AndroidPaint.Cap.ROUND; if (item.filled && item.shapeType != AnnotationShapeType.LINE) alpha = 85
                if (item.shapeType == AnnotationShapeType.REDACT) { color = android.graphics.Color.BLACK; style = AndroidPaint.Style.FILL; alpha = 255 } }
            when (item.shapeType) {
                AnnotationShapeType.RECTANGLE, AnnotationShapeType.REDACT -> nc.drawRect(rect, paint)
                AnnotationShapeType.ROUNDED_RECT -> { val r = min(rect.width(), rect.height()) * 0.16f; nc.drawRoundRect(rect, r, r, paint) }
                AnnotationShapeType.OVAL -> nc.drawOval(rect, paint)
                AnnotationShapeType.LINE -> nc.drawLine(item.left * w, item.top * h, item.right * w, item.bottom * h, paint)
            }
        }
        is AnnotationElement.StampAnnotation -> {
            val cx = item.centerX * w; val cy = item.centerY * h
            val tp = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = item.colorArgb.toInt(); textSize = (0.042f * maxDim * item.scale).coerceAtLeast(18f); typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD); letterSpacing = 0.12f; textAlign = AndroidPaint.Align.CENTER; alpha = 215 }
            val tw = tp.measureText(item.label); val fm = tp.fontMetrics; val th = fm.descent - fm.ascent
            val outer = RectF(-tw / 2f - th * 0.6f, -th / 2f - th * 0.35f, tw / 2f + th * 0.6f, th / 2f + th * 0.35f)
            val inner = RectF(outer.left + 4f, outer.top + 4f, outer.right - 4f, outer.bottom - 4f)
            val bp = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = item.colorArgb.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = (0.006f * maxDim * item.scale).coerceAtLeast(3f); alpha = 215 }
            val thin = AndroidPaint(bp).apply { strokeWidth = (bp.strokeWidth * 0.45f).coerceAtLeast(1.5f) }
            nc.save(); nc.translate(cx, cy); nc.rotate(item.rotationDeg); nc.drawRoundRect(outer, 12f, 12f, bp); nc.drawRoundRect(inner, 8f, 8f, thin); nc.drawText(item.label, 0f, -(fm.ascent + fm.descent) / 2f, tp); nc.restore()
        }
        is AnnotationElement.SignatureAnnotation -> {
            val bmp = signatureBitmaps[item.imagePath] ?: return
            val dst = RectF(item.left * w, item.top * h, item.right * w, item.bottom * h)
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply { item.tintColorArgb?.let { tint -> colorFilter = PorterDuffColorFilter(tint.toInt(), PorterDuff.Mode.SRC_IN) } }
            nc.drawBitmap(bmp, null, dst, paint)
        }
    }
}

private fun drawWatermarkOnNativeCanvas(nc: android.graphics.Canvas, watermark: WatermarkConfig, w: Float, h: Float, maxDim: Float) {
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = watermark.colorArgb.toInt(); alpha = (watermark.opacity.coerceIn(0.05f, 0.85f) * 255).toInt(); textSize = (0.040f * maxDim).coerceAtLeast(18f); typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD); textAlign = AndroidPaint.Align.CENTER }
    val stepX = (paint.measureText(watermark.text) + maxDim * 0.16f).coerceAtLeast(120f); val stepY = maxDim * 0.22f
    nc.save(); nc.rotate(watermark.angleDeg, w / 2f, h / 2f)
    var y = -h * 0.4f; while (y < h * 1.4f) { var x = -w * 0.4f; while (x < w * 1.4f) { nc.drawText(watermark.text, x, y, paint); x += stepX }; y += stepY }
    nc.restore()
}
