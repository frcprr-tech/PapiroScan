package com.papiroscan.app.features.editor

import androidx.compose.material3.FilledIconButton
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.cv.BookDewarper
import com.papiroscan.app.core.cv.DocumentProcessor
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.cv.NormalizedQuad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class DraggingCurveNode {
    NONE,
    TOP,
    BOTTOM
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BookCurveScreen(
    rawFilePath: String,
    quad: NormalizedQuad,
    initialTopBow: Float,
    initialBottomBow: Float,
    onApply: (topBow: Float, bottomBow: Float) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var topBow by remember { mutableFloatStateOf(initialTopBow.coerceIn(-0.16f, 0.16f)) }
    var bottomBow by remember { mutableFloatStateOf(initialBottomBow.coerceIn(-0.16f, 0.16f)) }

    // Deshacer/rehacer: cada ajuste que se asienta (deslizador, arrastre, auto, reiniciar) es un paso
    val bowHistory = remember { mutableStateListOf(topBow to bottomBow) }
    var bowIndex by remember { mutableIntStateOf(0) }
    var restoringBow by remember { mutableStateOf(false) }
    LaunchedEffect(topBow, bottomBow) {
        kotlinx.coroutines.delay(450)
        if (restoringBow) { restoringBow = false; return@LaunchedEffect }
        val cur = topBow to bottomBow
        if (bowHistory.getOrNull(bowIndex) != cur) {
            while (bowHistory.lastIndex > bowIndex) bowHistory.removeAt(bowHistory.lastIndex)
            bowHistory.add(cur)
            bowIndex = bowHistory.lastIndex
        }
    }
    var showFlattenedPreview by remember { mutableStateOf(false) }
    var isDetecting by remember { mutableStateOf(false) }
    var detectedInliers by remember { mutableIntStateOf(0) }
    var didAutoDetectOnOpen by remember { mutableStateOf(false) }

    val warpedSource by produceState<Bitmap?>(initialValue = null, rawFilePath, quad) {
        value = withContext(Dispatchers.Default) {
            val raw = ImageUtils.loadUprightBitmap(File(rawFilePath), maxDimension = 1200)
                ?: return@withContext null
            val warped = DocumentProcessor.warpDocument(raw, quad)
            raw.recycle()
            warped
        }
    }

    var flattenedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }

    // Si el usuario entra por primera vez (ambos en 0), estimar curvatura automáticamente con RANSAC
    LaunchedEffect(warpedSource) {
        val src = warpedSource ?: return@LaunchedEffect
        if (!didAutoDetectOnOpen && abs(initialTopBow) < 0.001f && abs(initialBottomBow) < 0.001f) {
            didAutoDetectOnOpen = true
            isDetecting = true
            val estimate = withContext(Dispatchers.Default) {
                BookDewarper.estimateBookCurveRansac(src)
            }
            if (estimate.inliersCount >= 12) {
                topBow = estimate.topBow
                bottomBow = estimate.bottomBow
            }
            detectedInliers = estimate.inliersCount
            isDetecting = false
        }
    }

    // Vista previa en vivo del aplanado cuando el usuario cambia a "Vista aplanada"
    LaunchedEffect(warpedSource, topBow, bottomBow, showFlattenedPreview) {
        val src = warpedSource ?: return@LaunchedEffect
        if (!showFlattenedPreview) return@LaunchedEffect
        isRenderingPreview = true
        delay(80)
        val result = withContext(Dispatchers.Default) {
            BookDewarper.applyBookDewarp(src, topBow, bottomBow)
        }
        flattenedBitmap = result
        isRenderingPreview = false
    }

    val zoom = com.papiroscan.app.core.ui.components.rememberZoomPanState()
    val curveActions: @Composable () -> Unit = {
                    IconButton(enabled = bowIndex > 0, onClick = {
                        bowIndex--; restoringBow = true
                        topBow = bowHistory[bowIndex].first; bottomBow = bowHistory[bowIndex].second
                    }) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Deshacer") }
                    IconButton(enabled = bowIndex < bowHistory.lastIndex, onClick = {
                        bowIndex++; restoringBow = true
                        topBow = bowHistory[bowIndex].first; bottomBow = bowHistory[bowIndex].second
                    }) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Rehacer") }
                    FilledIconButton(onClick = { onApply(topBow, bottomBow) }) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = "Aplicar")
                    }
    }
    val viewChips: @Composable () -> Unit = {
                FilterChip(
                    selected = !showFlattenedPreview,
                    onClick = { showFlattenedPreview = false },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Ajustar nodos") }
                )
                FilterChip(
                    selected = showFlattenedPreview,
                    onClick = { showFlattenedPreview = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Vista aplanada") }
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (isDetecting || isRenderingPreview) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
    }
    val imageArea: @Composable (Modifier) -> Unit = { areaMod ->
        com.papiroscan.app.core.ui.components.ZoomPanBox(state = zoom, modifier = areaMod) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                val displayBmp = if (showFlattenedPreview) flattenedBitmap ?: warpedSource else warpedSource
                if (displayBmp == null) {
                    CircularProgressIndicator()
                } else {
                    val density = LocalDensity.current
                    val maxWpx = with(density) { maxWidth.toPx() }
                    val maxHpx = with(density) { maxHeight.toPx() }
                    val fitScale = min(
                        maxWpx / displayBmp.width.coerceAtLeast(1),
                        maxHpx / displayBmp.height.coerceAtLeast(1)
                    )
                    val pageWdp = with(density) { (displayBmp.width * fitScale).toDp() }
                    val pageHdp = with(density) { (displayBmp.height * fitScale).toDp() }
                    val imgBmp = remember(displayBmp) { displayBmp.asImageBitmap() }

                    var activeNode by remember { mutableStateOf(DraggingCurveNode.NONE) }

                    Box(
                        modifier = Modifier
                            .size(pageWdp, pageHdp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            .pointerInput(showFlattenedPreview) {
                                if (showFlattenedPreview) return@pointerInput
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val w = size.width.coerceAtLeast(1).toFloat()
                                        val h = size.height.coerceAtLeast(1).toFloat()
                                        val topHandle = Offset(w * 0.5f, h * 0.16f + topBow * h)
                                        val botHandle = Offset(w * 0.5f, h * 0.84f + bottomBow * h)
                                        val dTop = hypot(start.x - topHandle.x, start.y - topHandle.y)
                                        val dBot = hypot(start.x - botHandle.x, start.y - botHandle.y)
                                        activeNode = when {
                                            dTop <= dBot && dTop < 110f -> DraggingCurveNode.TOP
                                            dBot < dTop && dBot < 110f -> DraggingCurveNode.BOTTOM
                                            start.y < h * 0.5f -> DraggingCurveNode.TOP
                                            else -> DraggingCurveNode.BOTTOM
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val h = size.height.coerceAtLeast(1).toFloat()
                                        val deltaBow = dragAmount.y / h
                                        when (activeNode) {
                                            DraggingCurveNode.TOP -> {
                                                topBow = (topBow + deltaBow).coerceIn(-0.16f, 0.16f)
                                            }
                                            DraggingCurveNode.BOTTOM -> {
                                                bottomBow = (bottomBow + deltaBow).coerceIn(-0.16f, 0.16f)
                                            }
                                            DraggingCurveNode.NONE -> Unit
                                        }
                                    },
                                    onDragEnd = { activeNode = DraggingCurveNode.NONE },
                                    onDragCancel = { activeNode = DraggingCurveNode.NONE }
                                )
                            }
                    ) {
                        Image(
                            bitmap = imgBmp,
                            contentDescription = "Curvatura de página",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (!showFlattenedPreview) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val w = size.width
                                val h = size.height
                                drawParabolicGuide(
                                    w = w,
                                    h = h,
                                    baseYRatio = 0.16f,
                                    bow = topBow,
                                    color = Color(0xFF0EA5E9),
                                    highlighted = activeNode == DraggingCurveNode.TOP
                                )
                                drawParabolicGuide(
                                    w = w,
                                    h = h,
                                    baseYRatio = 0.84f,
                                    bow = bottomBow,
                                    color = Color(0xFFF59E0B),
                                    highlighted = activeNode == DraggingCurveNode.BOTTOM
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    val controls: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Curva superior: ${(topBow * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFF0284C7)
                        )
                        Text(
                            text = "Curva inferior: ${(bottomBow * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFFD97706)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sup", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(30.dp))
                        Slider(
                            value = topBow,
                            onValueChange = { topBow = it },
                            valueRange = -0.16f..0.16f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Inf", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(30.dp))
                        Slider(
                            value = bottomBow,
                            onValueChange = { bottomBow = it },
                            valueRange = -0.16f..0.16f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isDetecting && warpedSource != null,
                            onClick = {
                                val src = warpedSource ?: return@OutlinedButton
                                scope.launch {
                                    isDetecting = true
                                    val est = withContext(Dispatchers.Default) {
                                        BookDewarper.estimateBookCurveRansac(src)
                                    }
                                    topBow = est.topBow
                                    bottomBow = est.bottomBow
                                    detectedInliers = est.inliersCount
                                    isDetecting = false
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Auto RANSAC")
                        }

                        OutlinedButton(
                            onClick = {
                                topBow = 0f
                                bottomBow = 0f
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cero")
                        }

                        Button(
                            onClick = { onApply(topBow, bottomBow) }
                        ) {
                            Text("Aplicar")
                        }
                    }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    if (maxWidth > maxHeight && maxWidth >= 560.dp) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Row(Modifier.fillMaxSize().systemBarsPadding()) {
                Column(
                    Modifier.width(64.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                    curveActions()
                }
                imageArea(Modifier.weight(1f).fillMaxHeight())
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = Modifier.width(300.dp).fillMaxHeight()) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { viewChips() }
                        controls()
                    }
                }
            }
        }
    } else {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Curva libro",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (detectedInliers > 0) {
                                "RANSAC: $detectedInliers puntos de línea"
                            } else {
                                "Ajusta los nodos superior e inferior"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                },
                actions = { curveActions() }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Selector de vista: nodos sobre la página o resultado aplanado en vivo
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                viewChips()
            }

            // Área de imagen con curvas parabólicas interactivas
            imageArea(Modifier.weight(1f).fillMaxWidth())

            // Panel inferior de control preciso y botón RANSAC
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    controls()
                }
            }
        }
    }
    }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawParabolicGuide(
    w: Float,
    h: Float,
    baseYRatio: Float,
    bow: Float,
    color: Color,
    highlighted: Boolean
) {
    val baseY = h * baseYRatio
    val steps = 36
    val path = Path()
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        val x = t * w
        val xn = t * 2f - 1f
        val y = (baseY + bow * h * (1f - xn * xn)).coerceIn(8f, h - 8f)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    drawPath(
        path = path,
        color = color.copy(alpha = 0.92f),
        style = Stroke(width = if (highlighted) 6f else 4f, cap = StrokeCap.Round)
    )

    val centerY = (baseY + bow * h).coerceIn(14f, h - 14f)
    val handleCenter = Offset(w * 0.5f, centerY)
    drawCircle(
        color = Color.White,
        radius = if (highlighted) 20f else 16f,
        center = handleCenter
    )
    drawCircle(
        color = color,
        radius = if (highlighted) 15f else 12f,
        center = handleCenter
    )
}
