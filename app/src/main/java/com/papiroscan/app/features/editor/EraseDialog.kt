package com.papiroscan.app.features.editor

import androidx.compose.foundation.Canvas
import com.papiroscan.app.core.ui.components.rememberZoomPanState
import com.papiroscan.app.core.ui.components.ZoomPanBox
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.papiroscan.app.core.cv.EraseStroke
import com.papiroscan.app.core.cv.SerializablePoint

/**
 * Borrador manual: el usuario pinta con el dedo lo que quiere quitar (un dedo que la detección
 * automática no vio, una mancha, una grapa) y la app lo rellena con el papel de alrededor.
 * Los trazos se guardan con la página, así que se pueden deshacer o editar después.
 */
@Composable
fun EraseDialog(
    image: ImageBitmap,
    initialStrokes: List<EraseStroke>,
    onDismiss: () -> Unit,
    onApply: (List<EraseStroke>) -> Unit
) {
    val strokes = remember { mutableStateListOf<EraseStroke>().apply { addAll(initialStrokes) } }
    var current by remember { mutableStateOf<List<SerializablePoint>>(emptyList()) }
    var radius by remember { mutableFloatStateOf(0.035f) } // relativo al ancho de la página
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    fun toNorm(o: Offset): SerializablePoint {
        val w = boxSize.width.coerceAtLeast(1).toFloat()
        val h = boxSize.height.coerceAtLeast(1).toFloat()
        return SerializablePoint((o.x / w).coerceIn(0f, 1f), (o.y / h).coerceIn(0f, 1f))
    }

    val zoom = rememberZoomPanState()

    val canUndo = strokes.isNotEmpty()
    // Con zoom, el pincel se achica en la misma proporción: más zoom = trazo más fino y preciso
    val effRadius = radius / zoom.scale

    @Composable
    fun ToolButtons(vertical: Boolean) {
        val items: @Composable () -> Unit = {
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cancelar", tint = Color.White) }
            IconButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer", tint = if (canUndo) Color.White else Color.Gray)
            }
            IconButton(onClick = { strokes.clear() }, enabled = canUndo) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = "Borrar todo lo pintado", tint = if (canUndo) Color.White else Color.Gray)
            }
            FilledIconButton(
                onClick = { onApply(strokes.toList()) },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF38BDF8))
            ) { Icon(Icons.Rounded.Check, contentDescription = "Aplicar", tint = Color(0xFF0B1224)) }
        }
        if (vertical) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { items() }
        else Row(verticalAlignment = Alignment.CenterVertically) { items() }
    }

    @Composable
    fun BrushSize(vertical: Boolean, mod: Modifier) {
        if (vertical) {
            Column(mod, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size((8 + radius * 400).coerceAtMost(28f).dp)) { drawCircle(Color(0xFFEF4444)) }
                }
                IconButton(onClick = { radius = (radius + 0.008f).coerceAtMost(0.08f) }) { Icon(Icons.Rounded.Add, contentDescription = "Pincel más grueso", tint = Color.White) }
                IconButton(onClick = { radius = (radius - 0.008f).coerceAtLeast(0.01f) }) { Icon(Icons.Rounded.Remove, contentDescription = "Pincel más fino", tint = Color.White) }
            }
        } else {
            Row(mod, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size((8 + radius * 400).coerceAtMost(28f).dp)) { drawCircle(Color(0xFFEF4444)) }
                }
                Slider(value = radius, onValueChange = { radius = it }, valueRange = 0.01f..0.08f, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(4.dp))
            }
        }
    }

    @Composable
    fun Canvasarea(mod: Modifier) {
        ZoomPanBox(state = zoom, modifier = mod) {
            Box(
                modifier = Modifier
                    .padding(12.dp)
                    .aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1).toFloat())
                    .onSizeChanged { boxSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures { o -> strokes.add(EraseStroke(listOf(toNorm(o)), radius / zoom.scale)) }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { o -> current = listOf(toNorm(o)) },
                            onDrag = { change, _ -> current = current + toNorm(change.position) },
                            onDragEnd = {
                                if (current.isNotEmpty()) strokes.add(EraseStroke(current, radius / zoom.scale))
                                current = emptyList()
                            },
                            onDragCancel = { current = emptyList() }
                        )
                    }
            ) {
                Image(bitmap = image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val paint = Color(0xFFEF4444).copy(alpha = 0.45f)
                    fun draw(points: List<SerializablePoint>, r: Float) {
                        val px = r * size.width
                        if (points.size == 1) {
                            drawCircle(paint, radius = px, center = Offset(points[0].x * size.width, points[0].y * size.height))
                            return
                        }
                        val path = Path().apply {
                            moveTo(points[0].x * size.width, points[0].y * size.height)
                            for (p in points.drop(1)) lineTo(p.x * size.width, p.y * size.height)
                        }
                        drawPath(path, paint, style = Stroke(width = 2 * px, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    strokes.forEach { draw(it.points, it.radius) }
                    if (current.isNotEmpty()) draw(current, effRadius)
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().background(Color(0xFF0B1224)).statusBarsPadding().navigationBarsPadding()
        ) {
            val landscape = maxWidth > maxHeight
            if (landscape) {
                // Horizontal: la imagen ocupa el centro y las herramientas van en columnas a los lados
                Row(Modifier.fillMaxSize()) {
                    BrushSize(vertical = true, mod = Modifier.width(64.dp).fillMaxHeight().padding(vertical = 12.dp))
                    Canvasarea(Modifier.weight(1f).fillMaxHeight())
                    Box(Modifier.width(64.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { ToolButtons(vertical = true) }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Pinta lo que quieres borrar", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
                        ToolButtons(vertical = false)
                    }
                    Canvasarea(Modifier.weight(1f).fillMaxWidth())
                    BrushSize(vertical = false, mod = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp))
                }
            }
        }
    }
}
