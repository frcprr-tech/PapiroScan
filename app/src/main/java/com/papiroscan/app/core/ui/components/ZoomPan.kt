package com.papiroscan.app.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Estado de zoom/desplazamiento compartido por los editores. */
@Stable
class ZoomPanState(val minScale: Float = 1f, val maxScale: Float = 6f) {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    internal var viewport: IntSize = IntSize.Zero

    fun setScale(value: Float, focus: Offset? = null) {
        val old = scale
        val s = value.coerceIn(minScale, maxScale)
        val f = focus ?: Offset(viewport.width / 2f, viewport.height / 2f)
        // mantener fijo el punto bajo el foco
        val c = Offset(viewport.width / 2f, viewport.height / 2f)
        val p = (f - c - offset) / old
        offset = clamp(f - c - p * s, s)
        scale = s
    }

    fun panBy(delta: Offset) { offset = clamp(offset + delta, scale) }

    fun reset() { scale = 1f; offset = Offset.Zero }

    private fun clamp(o: Offset, s: Float): Offset {
        val mx = viewport.width * (s - 1f) / 2f
        val my = viewport.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }
}

@Composable
fun rememberZoomPanState(maxScale: Float = 6f) = remember { ZoomPanState(maxScale = maxScale) }

/**
 * Contenedor con zoom para editar imágenes con precisión:
 * - Barra de zoom vertical (botón de lupa) para acercar sin tocar la imagen: evita borrados accidentales.
 * - Pellizco con dos dedos para acercar y arrastre con dos dedos para moverse.
 * - Un solo dedo sigue siendo para dibujar/borrar/mover esquinas: el contenido recibe sus toques en
 *   sus propias coordenadas (sin zoom), así que no hay que convertir nada.
 * - Minimapa en la esquina que muestra qué parte de la página se está viendo.
 */
@Composable
fun ZoomPanBox(
    state: ZoomPanState,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    var showBar by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { state.viewport = it }
            .pointerInput(state) {
                // Dos dedos: zoom y desplazamiento. Se consumen ANTES que el contenido (pase inicial)
                awaitPointerEventScope {
                    var prevCentroid: Offset? = null
                    var prevSpan = 0f
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val c = pressed.fold(Offset.Zero) { a, ch -> a + ch.position } / pressed.size.toFloat()
                            val span = pressed.map { (it.position - c).getDistance() }.average().toFloat()
                            val pc = prevCentroid
                            if (pc != null && prevSpan > 0f) {
                                state.setScale(state.scale * (span / prevSpan), c)
                                state.panBy(c - pc)
                            }
                            prevCentroid = c; prevSpan = span
                            ev.changes.forEach { it.consume() }
                        } else {
                            prevCentroid = null; prevSpan = 0f
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = state.scale; scaleY = state.scale
                translationX = state.offset.x; translationY = state.offset.y
                transformOrigin = TransformOrigin.Center
            },
            contentAlignment = Alignment.Center,
            content = content
        )
        overlay()

        // Indicador de zoom + botón de la barra
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = CircleShape, color = Color(0xFF0F172A).copy(alpha = 0.82f)) {
                IconButton(onClick = { showBar = !showBar }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom", tint = Color.White)
                }
            }
            if (state.scale > 1.02f) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF0F172A).copy(alpha = 0.82f)) {
                    Text("${(state.scale * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
        }
        if (showBar) {
            ZoomBar(state, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) { showBar = false }
        }
        if (state.scale > 1.02f) MiniMap(state, Modifier.align(Alignment.BottomStart).padding(8.dp))
    }
}

@Composable
private fun ZoomBar(state: ZoomPanState, modifier: Modifier, onClose: () -> Unit) {
    val minZ = state.minScale; val maxZ = state.maxScale
    val fraction = ((state.scale - minZ) / (maxZ - minZ)).coerceIn(0f, 1f)
    Surface(modifier = modifier, shape = RoundedCornerShape(24.dp), color = Color(0xFF0F172A).copy(alpha = 0.88f), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.14f), modifier = Modifier.size(34.dp).clip(CircleShape).clickable { state.setScale(state.scale + 0.5f) }) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, contentDescription = "Acercar", tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            Box(
                Modifier.width(34.dp).height(150.dp)
                    .pointerInput(Unit) { detectTapGestures { p -> state.setScale(minZ + (1f - (p.y / size.height).coerceIn(0f, 1f)) * (maxZ - minZ)) } }
                    .pointerInput(Unit) { detectVerticalDragGestures { ch, _ -> ch.consume(); state.setScale(minZ + (1f - (ch.position.y / size.height).coerceIn(0f, 1f)) * (maxZ - minZ)) } }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val cx = size.width / 2; val top = 10f; val bot = size.height - 10f; val y = bot - fraction * (bot - top)
                    drawLine(Color.White.copy(alpha = 0.28f), Offset(cx, top), Offset(cx, bot), 5f, StrokeCap.Round)
                    drawLine(Color(0xFF38BDF8), Offset(cx, y), Offset(cx, bot), 6f, StrokeCap.Round)
                    drawCircle(Color(0xFF38BDF8), 12f, Offset(cx, y)); drawCircle(Color.White, 5f, Offset(cx, y))
                }
            }
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.14f), modifier = Modifier.size(34.dp).clip(CircleShape).clickable { state.setScale(state.scale - 0.5f) }) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Remove, contentDescription = "Alejar", tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            Text("${(state.scale * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = { state.reset(); onClose() }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Ver página completa", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun MiniMap(state: ZoomPanState, modifier: Modifier) {
    val vw = state.viewport.width.toFloat().coerceAtLeast(1f); val vh = state.viewport.height.toFloat().coerceAtLeast(1f)
    val w = 64.dp; val h = (64f * vh / vw).coerceIn(30f, 110f).dp
    Surface(modifier = modifier.size(w, h), shape = RoundedCornerShape(6.dp), color = Color(0xFF0F172A).copy(alpha = 0.6f), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f))) {
        Canvas(Modifier.fillMaxSize()) {
            val s = state.scale
            // parte visible en coordenadas del contenido (0..1)
            val cx = 0.5f - state.offset.x / (vw * s); val cy = 0.5f - state.offset.y / (vh * s)
            val rw = 1f / s; val rh = 1f / s
            drawRect(
                Color(0xFF38BDF8),
                topLeft = Offset((cx - rw / 2) * size.width, (cy - rh / 2) * size.height),
                size = Size(rw * size.width, rh * size.height),
                style = Stroke(3f)
            )
        }
    }
}
