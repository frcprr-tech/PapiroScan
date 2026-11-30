package com.papiroscan.app.features.editor

import android.graphics.Bitmap
import android.graphics.PointF
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import com.papiroscan.app.core.ui.components.IconAction
import com.papiroscan.app.core.ui.components.PrimaryRoundAction
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.cv.DocumentCornerDetector
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.cv.NormalizedQuad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private const val HANDLE_NONE = -1
private const val HANDLE_MOVE_ALL = 8

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(
    rawFilePath: String,
    initialQuad: NormalizedQuad,
    initialRotation: Int = 0,
    preferCardAspect: Boolean = false,
    onConfirm: (NormalizedQuad, Int) -> Unit,
    onDiscard: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    com.papiroscan.app.core.ui.components.FirstTimeTip("crop", "Ajusta las esquinas", "Arrastra cada esquina o el borde; aparece una lupa para precisión. \"Auto\" vuelve a detectar la hoja y \"Completo\" usa toda la foto. Deshacer y Rehacer están arriba.")
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var baseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var displayBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rotationDegrees by remember { mutableIntStateOf(initialRotation) }
    // El cuadrilátero se guarda SIEMPRE en coordenadas de la foto original (sin girar); aquí se muestra
    // girado para que coincida con la imagen en pantalla, y se devuelve sin girar al confirmar.
    var corners by remember(rawFilePath, initialQuad) {
        mutableStateOf(rotateNormalizedPointsCw(initialQuad.asList(), initialRotation))
    }
    // Deshacer/rehacer de esquinas y giro
    val cropUndo = remember { mutableStateListOf<Pair<List<PointF>, Int>>() }
    val cropRedo = remember { mutableStateListOf<Pair<List<PointF>, Int>>() }
    fun snapshotCrop() { cropUndo.add(corners to rotationDegrees); if (cropUndo.size > 60) cropUndo.removeAt(0); cropRedo.clear() }
    var activeHandle by remember { mutableIntStateOf(HANDLE_NONE) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val cornerHitPx = with(density) { 44.dp.toPx() }
    val edgeHitPx = with(density) { 36.dp.toPx() }
    val cornerRadiusPx = with(density) { 9.dp.toPx() }
    val cornerActiveRadiusPx = with(density) { 12.dp.toPx() }
    val innerDotRadiusPx = with(density) { 4.dp.toPx() }
    val edgeRadiusPx = with(density) { 6.dp.toPx() }
    val magRadiusPx = with(density) { 52.dp.toPx() }
    val magPadPx = with(density) { 14.dp.toPx() }

    LaunchedEffect(rawFilePath) {
        withContext(Dispatchers.Default) {
            baseBitmap = ImageUtils.loadUprightBitmap(File(rawFilePath), maxDimension = 2200)
        }
    }

    LaunchedEffect(baseBitmap, rotationDegrees) {
        val base = baseBitmap ?: return@LaunchedEffect
        displayBitmap = withContext(Dispatchers.Default) {
            if (rotationDegrees % 360 == 0) base
            else {
                val mat = ImageUtils.bitmapToRgbaMat(base)
                val rot = ImageUtils.rotateMatDegrees(mat, rotationDegrees)
                mat.release()
                ImageUtils.rgbaMatToBitmap(rot).also { rot.release() }
            }
        }
    }

    // Zoom para afinar esquinas con precisión (barra o pellizco; un dedo sigue moviendo esquinas)
    val zoom = com.papiroscan.app.core.ui.components.rememberZoomPanState()

    val topActions: @Composable () -> Unit = {
                    IconButton(enabled = cropUndo.isNotEmpty(), onClick = {
                        val prev = cropUndo.removeAt(cropUndo.lastIndex)
                        cropRedo.add(corners to rotationDegrees)
                        corners = prev.first; rotationDegrees = prev.second
                    }) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer", tint = if (cropUndo.isNotEmpty()) Color.White else Color.Gray) }
                    IconButton(enabled = cropRedo.isNotEmpty(), onClick = {
                        val next = cropRedo.removeAt(cropRedo.lastIndex)
                        cropUndo.add(corners to rotationDegrees)
                        corners = next.first; rotationDegrees = next.second
                    }) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer", tint = if (cropRedo.isNotEmpty()) Color.White else Color.Gray) }
                    if (onDiscard != null) {
                        IconButton(onClick = onDiscard) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Descartar captura", tint = Color(0xFFF87171))
                        }
                    }
                    IconButton(
                        onClick = {
                            snapshotCrop()
                            rotationDegrees = (rotationDegrees + 90) % 360
                            corners = rotateNormalizedPointsCw(corners, 90)
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotar 90 grados", tint = Color.White)
                    }
    }
    val bottomActions: @Composable () -> Unit = {
                IconAction(
                    icon = Icons.Rounded.CropFree,
                    label = "Completo",
                    onClick = { snapshotCrop(); corners = listOf(PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)) }
                )
                IconAction(
                    icon = Icons.Rounded.AutoFixHigh,
                    label = "Auto",
                    onClick = {
                        val bmp = displayBitmap ?: return@IconAction
                        scope.launch(Dispatchers.Default) {
                            val detected = DocumentCornerDetector.detectFromBitmap(bmp, preferCardAspect = preferCardAspect)
                            withContext(Dispatchers.Main) {
                                if (detected != null) { snapshotCrop(); corners = rotateNormalizedPointsCw(detected.asList(), 0) }
                                else Toast.makeText(context, "No se detectaron bordes claros; ajusta manualmente", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
                PrimaryRoundAction(
                    icon = Icons.Rounded.Check,
                    contentDescription = "Siguiente",
                    onClick = {
                        val unrotated = rotateNormalizedPointsCcw(corners, rotationDegrees)
                        onConfirm(NormalizedQuad.fromPoints(unrotated, confidence = 1f, stage = "Manual"), rotationDegrees)
                    }
                )
    }
    val imageArea: @Composable (Modifier) -> Unit = { areaMod ->
        com.papiroscan.app.core.ui.components.ZoomPanBox(state = zoom, modifier = areaMod) {
        Box(modifier = Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
            val bmp = displayBitmap
            if (bmp == null) {
                CircularProgressIndicator(color = Color(0xFF38BDF8))
            } else {
                val imgBitmap = remember(bmp) { bmp.asImageBitmap() }
                Box(modifier = Modifier.fillMaxSize().onSizeChanged { canvasSize = it }) {
                    val imgRect = remember(canvasSize, bmp.width, bmp.height) {
                        computeFitRect(canvasSize.width.toFloat(), canvasSize.height.toFloat(), bmp.width.toFloat(), bmp.height.toFloat())
                    }

                    Image(bitmap = imgBitmap, contentDescription = "Documento para recortar", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())

                    Canvas(
                        modifier = Modifier.fillMaxSize().pointerInput(imgRect) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    if (corners.size != 4) return@detectDragGestures
                                    snapshotCrop()
                                    var bestIdx = HANDLE_NONE
                                    var bestDist = cornerHitPx
                                    corners.forEachIndexed { idx, pt ->
                                        val sx = imgRect.left + pt.x * imgRect.width
                                        val sy = imgRect.top + pt.y * imgRect.height
                                        val d = hypot(start.x - sx, start.y - sy)
                                        if (d < bestDist) { bestDist = d; bestIdx = idx }
                                    }
                                    if (bestIdx == HANDLE_NONE) {
                                        val edgeMids = edgeMidpoints(corners)
                                        var bestEdgeDist = edgeHitPx
                                        edgeMids.forEachIndexed { eIdx, pt ->
                                            val sx = imgRect.left + pt.x * imgRect.width
                                            val sy = imgRect.top + pt.y * imgRect.height
                                            val d = hypot(start.x - sx, start.y - sy)
                                            if (d < bestEdgeDist) { bestEdgeDist = d; bestIdx = 4 + eIdx }
                                        }
                                    }
                                    if (bestIdx == HANDLE_NONE && imgRect.width > 1f && imgRect.height > 1f) {
                                        val nx = (start.x - imgRect.left) / imgRect.width
                                        val ny = (start.y - imgRect.top) / imgRect.height
                                        if (isPointInsideQuad(nx, ny, corners)) bestIdx = HANDLE_MOVE_ALL
                                    }
                                    activeHandle = bestIdx
                                },
                                onDragEnd = { activeHandle = HANDLE_NONE },
                                onDragCancel = { activeHandle = HANDLE_NONE },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (corners.size != 4 || imgRect.width <= 1f || imgRect.height <= 1f) return@detectDragGestures
                                    val dx = dragAmount.x / imgRect.width
                                    val dy = dragAmount.y / imgRect.height
                                    val mutable = corners.toMutableList()
                                    when (activeHandle) {
                                        in 0..3 -> {
                                            val prev = mutable[activeHandle]
                                            mutable[activeHandle] = PointF((prev.x + dx).coerceIn(0f, 1f), (prev.y + dy).coerceIn(0f, 1f))
                                            corners = mutable
                                        }
                                        in 4..7 -> {
                                            val pair = when (activeHandle) { 4 -> 0 to 1; 5 -> 1 to 2; 6 -> 2 to 3; else -> 3 to 0 }
                                            listOf(pair.first, pair.second).forEach { cIdx ->
                                                val prev = mutable[cIdx]
                                                mutable[cIdx] = PointF((prev.x + dx).coerceIn(0f, 1f), (prev.y + dy).coerceIn(0f, 1f))
                                            }
                                            corners = mutable
                                        }
                                        HANDLE_MOVE_ALL -> {
                                            val minX = mutable.minOf { it.x }; val maxX = mutable.maxOf { it.x }
                                            val minY = mutable.minOf { it.y }; val maxY = mutable.maxOf { it.y }
                                            val clampedDx = dx.coerceIn(-minX, 1f - maxX)
                                            val clampedDy = dy.coerceIn(-minY, 1f - maxY)
                                            corners = mutable.map { PointF(it.x + clampedDx, it.y + clampedDy) }
                                        }
                                    }
                                }
                            )
                        }
                    ) {
                        val pts = corners.map { Offset(imgRect.left + it.x * imgRect.width, imgRect.top + it.y * imgRect.height) }
                        if (pts.size == 4) {
                            val quadPath = Path().apply {
                                moveTo(pts[0].x, pts[0].y); lineTo(pts[1].x, pts[1].y)
                                lineTo(pts[2].x, pts[2].y); lineTo(pts[3].x, pts[3].y); close()
                            }
                            // Interior 100% transparente: sin relleno azul que tiña el documento
                            drawPath(quadPath, color = Color(0xFF22D3EE), style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

                            val mids = edgeMidpoints(corners).map { Offset(imgRect.left + it.x * imgRect.width, imgRect.top + it.y * imgRect.height) }
                            mids.forEachIndexed { eIdx, mPt ->
                                val active = activeHandle == 4 + eIdx
                                drawCircle(color = if (active) Color(0xFF34D399) else Color(0xFF0EA5E9), radius = if (active) edgeRadiusPx * 1.3f else edgeRadiusPx, center = mPt)
                                drawCircle(color = Color.White, radius = edgeRadiusPx * 0.48f, center = mPt)
                            }
                            pts.forEachIndexed { idx, pt ->
                                val active = idx == activeHandle
                                drawCircle(color = if (active) Color(0xFF34D399) else Color(0xFF22D3EE), radius = if (active) cornerActiveRadiusPx else cornerRadiusPx, center = pt)
                                drawCircle(color = Color.White, radius = innerDotRadiusPx, center = pt)
                            }
                        }

                        if (activeHandle in 0..7) {
                            val targetNorm = if (activeHandle in 0..3) corners[activeHandle] else edgeMidpoints(corners)[activeHandle - 4]
                            val placeRight = targetNorm.x < 0.5f
                            val magCenter = Offset(if (placeRight) size.width - magRadiusPx - magPadPx else magRadiusPx + magPadPx, magRadiusPx + magPadPx)
                            val srcPatchW = (bmp.width / 7f).roundToInt().coerceIn(36, bmp.width)
                            val px = (targetNorm.x * bmp.width).roundToInt(); val py = (targetNorm.y * bmp.height).roundToInt()
                            val srcX = (px - srcPatchW / 2).coerceIn(0, (bmp.width - srcPatchW).coerceAtLeast(0))
                            val srcY = (py - srcPatchW / 2).coerceIn(0, (bmp.height - srcPatchW).coerceAtLeast(0))

                            val circlePath = Path().apply { addOval(Rect(magCenter.x - magRadiusPx, magCenter.y - magRadiusPx, magCenter.x + magRadiusPx, magCenter.y + magRadiusPx)) }
                            clipPath(circlePath) {
                                drawRect(Color.Black)
                                drawImage(
                                    image = imgBitmap, srcOffset = IntOffset(srcX, srcY), srcSize = IntSize(srcPatchW, srcPatchW),
                                    dstOffset = IntOffset((magCenter.x - magRadiusPx).roundToInt(), (magCenter.y - magRadiusPx).roundToInt()),
                                    dstSize = IntSize((magRadiusPx * 2f).roundToInt(), (magRadiusPx * 2f).roundToInt())
                                )
                                drawLine(Color(0xFF22D3EE), Offset(magCenter.x - 22f, magCenter.y), Offset(magCenter.x + 22f, magCenter.y), strokeWidth = 3f)
                                drawLine(Color(0xFF22D3EE), Offset(magCenter.x, magCenter.y - 22f), Offset(magCenter.x, magCenter.y + 22f), strokeWidth = 3f)
                            }
                            drawCircle(color = Color(0xFF22D3EE), radius = magRadiusPx, center = magCenter, style = Stroke(width = 5f))
                        }
                    }
                }
            }
        }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B0F17))) {
        if (maxWidth > maxHeight) {
            // Horizontal: imagen al centro, herramientas en columnas con íconos a los lados
            Row(Modifier.fillMaxSize().systemBarsPadding()) {
                Column(
                    Modifier.width(64.dp).fillMaxHeight().background(Color(0xFF121824)).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White) }
                    topActions()
                }
                imageArea(Modifier.weight(1f).fillMaxHeight())
                Column(
                    Modifier.width(88.dp).fillMaxHeight().background(Color(0xFF121824)).padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly
                ) { bottomActions() }
            }
        } else {
    Scaffold(
        containerColor = Color(0xFF0B0F17),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0B0F17),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = { Text("Esquinas", fontWeight = FontWeight.SemiBold, maxLines = 1) },
                actions = { topActions() }
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF121824)).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) { bottomActions() }
        }
    ) { innerPadding ->
        imageArea(Modifier.fillMaxSize().padding(innerPadding))
    }
        }
    }
}

private fun edgeMidpoints(corners: List<PointF>): List<PointF> {
    if (corners.size != 4) return emptyList()
    return listOf(
        PointF((corners[0].x + corners[1].x) * 0.5f, (corners[0].y + corners[1].y) * 0.5f),
        PointF((corners[1].x + corners[2].x) * 0.5f, (corners[1].y + corners[2].y) * 0.5f),
        PointF((corners[2].x + corners[3].x) * 0.5f, (corners[2].y + corners[3].y) * 0.5f),
        PointF((corners[3].x + corners[0].x) * 0.5f, (corners[3].y + corners[0].y) * 0.5f)
    )
}

private fun isPointInsideQuad(x: Float, y: Float, quad: List<PointF>): Boolean {
    if (quad.size != 4) return false
    var inside = false; var j = 3
    for (i in 0 until 4) {
        val xi = quad[i].x; val yi = quad[i].y; val xj = quad[j].x; val yj = quad[j].y
        if (((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi)) {
            inside = !inside
        }
        j = i
    }
    return inside
}

private fun computeFitRect(viewW: Float, viewH: Float, imgW: Float, imgH: Float): Rect {
    if (viewW <= 0f || viewH <= 0f || imgW <= 0f || imgH <= 0f) return Rect.Zero
    val scale = min(viewW / imgW, viewH / imgH)
    val drawnW = imgW * scale; val drawnH = imgH * scale
    return Rect((viewW - drawnW) / 2f, (viewH - drawnH) / 2f, (viewW + drawnW) / 2f, (viewH + drawnH) / 2f)
}

/** Gira puntos normalizados como se gira la imagen en sentido horario (múltiplos de 90°). */
internal fun rotateNormalizedPointsCw(points: List<PointF>, degrees: Int): List<PointF> {
    val turns = (((degrees % 360) + 360) % 360) / 90
    var pts = points
    repeat(turns) { pts = pts.map { PointF(1f - it.y, it.x) } }
    return pts
}

/** Inverso de [rotateNormalizedPointsCw]: devuelve los puntos al sistema de la foto sin girar. */
internal fun rotateNormalizedPointsCcw(points: List<PointF>, degrees: Int): List<PointF> {
    val turns = (((degrees % 360) + 360) % 360) / 90
    var pts = points
    repeat(turns) { pts = pts.map { PointF(it.y, 1f - it.x) } }
    return pts
}
