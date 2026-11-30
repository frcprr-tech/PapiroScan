package com.papiroscan.app.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.graphics.Color as AndroidColor

data class NamedColor(val name: String, val argb: Long)

val PapiroQuickColorPalette: List<NamedColor> = listOf(
    NamedColor("Negro", 0xFF0F172AL),
    NamedColor("Blanco", 0xFFFFFFFFL),
    NamedColor("Gris oscuro", 0xFF475569L),
    NamedColor("Gris claro", 0xFFCBD5E1L),
    NamedColor("Azul tinta", 0xFF1D4ED8L),
    NamedColor("Azul marino", 0xFF1E3A8AL),
    NamedColor("Cian", 0xFF0EA5E9L),
    NamedColor("Turquesa", 0xFF0D9488L),
    NamedColor("Verde", 0xFF16A34AL),
    NamedColor("Lima", 0xFF65A30DL),
    NamedColor("Amarillo", 0xFFFACC15L),
    NamedColor("Dorado", 0xFFD97706L),
    NamedColor("Naranja", 0xFFEA580CL),
    NamedColor("Rojo", 0xFFDC2626L),
    NamedColor("Carmesí", 0xFF991B1BL),
    NamedColor("Rosa", 0xFFDB2777L),
    NamedColor("Morado", 0xFF7C3AEDL),
    NamedColor("Café", 0xFF78350FL)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    initialColorArgb: Long,
    title: String = "Seleccionar color",
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val initHsv = remember(initialColorArgb) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(initialColorArgb.toInt(), hsv)
        hsv
    }
    var hue by remember { mutableFloatStateOf(initHsv[0]) }
    var sat by remember { mutableFloatStateOf(initHsv[1]) }
    var value by remember { mutableFloatStateOf(initHsv[2]) }
    var searchName by remember { mutableStateOf("") }
    var hexDraft by remember(initialColorArgb) {
        mutableStateOf(String.format("#%06X", initialColorArgb.toInt() and 0xFFFFFF))
    }

    val currentColorInt = remember(hue, sat, value) {
        AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
    }
    val currentColorArgb = remember(currentColorInt) {
        (0xFF000000L or (currentColorInt.toLong() and 0xFFFFFFL))
    }

    fun applyColorArgb(argb: Long) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(argb.toInt(), hsv)
        hue = hsv[0]
        sat = hsv[1]
        value = hsv[2]
        hexDraft = String.format("#%06X", argb.toInt() and 0xFFFFFF)
    }

    val filteredNamedColors = remember(searchName) {
        val q = searchName.trim().lowercase()
        if (q.isEmpty()) PapiroQuickColorPalette
        else PapiroQuickColorPalette.filter { it.name.lowercase().contains(q) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Vista previa + Hex
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(currentColorArgb))
                            .border(
                                1.5.dp,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(12.dp)
                            )
                    )
                    OutlinedTextField(
                        value = hexDraft,
                        onValueChange = { raw ->
                            hexDraft = raw.uppercase()
                            val clean = raw.trim().removePrefix("#")
                            if (clean.length == 6 && clean.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) {
                                val parsed = runCatching { clean.toLong(16) or 0xFF000000L }.getOrNull()
                                if (parsed != null) applyColorArgb(parsed)
                            }
                        },
                        label = { Text("Código Hex (#RRGGBB)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Buscar por nombre (ej: blanco, azul, dorado...)
                OutlinedTextField(
                    value = searchName,
                    onValueChange = { input ->
                        searchName = input
                        val exact = PapiroQuickColorPalette.firstOrNull {
                            it.name.equals(input.trim(), ignoreCase = true)
                        }
                        if (exact != null) applyColorArgb(exact.argb)
                    },
                    label = { Text("Buscar color por nombre (ej. Blanco)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Paleta rápida estilo WhatsApp
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filteredNamedColors.forEach { named ->
                        val selected = (named.argb and 0xFFFFFFL) == (currentColorArgb and 0xFFFFFFL)
                        val isLight = isLightColor(named.argb)
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(named.argb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                    },
                                    shape = CircleShape
                                )
                                .clickable { applyColorArgb(named.argb) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = named.name,
                                    tint = if (isLight) Color.Black else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Barra táctil de tono arcoíris estilo WhatsApp
                Text("Tono libre", style = MaterialTheme.typography.labelMedium)
                HueSpectrumBar(
                    hue = hue,
                    onHueChange = { newHue ->
                        hue = newHue
                        val col = AndroidColor.HSVToColor(floatArrayOf(newHue, sat.coerceAtLeast(0.15f), value.coerceAtLeast(0.2f)))
                        if (sat < 0.05f && value > 0.95f) {
                            sat = 0.85f
                        } else if (value < 0.1f) {
                            value = 0.85f
                        }
                        hexDraft = String.format("#%06X", col and 0xFFFFFF)
                    }
                )

                Text("Intensidad (Saturación): ${(sat * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = sat,
                    onValueChange = {
                        sat = it
                        val col = AndroidColor.HSVToColor(floatArrayOf(hue, it, value))
                        hexDraft = String.format("#%06X", col and 0xFFFFFF)
                    },
                    valueRange = 0f..1f
                )

                Text("Luminosidad (Negro ↔ Blanco): ${(value * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = value,
                    onValueChange = {
                        value = it
                        val col = AndroidColor.HSVToColor(floatArrayOf(hue, sat, it))
                        hexDraft = String.format("#%06X", col and 0xFFFFFF)
                    },
                    valueRange = 0f..1f
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(currentColorArgb) }) {
                Text("Usar color")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun HueSpectrumBar(
    hue: Float,
    onHueChange: (Float) -> Unit
) {
    val rainbow = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onHueChange(fraction * 360f)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onHueChange(fraction * 360f)
                }
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRect(brush = Brush.horizontalGradient(rainbow))
            val markerX = ((hue / 360f).coerceIn(0f, 1f)) * size.width
            drawCircle(
                color = Color.White,
                radius = size.height * 0.42f,
                center = Offset(markerX, size.height / 2f)
            )
            drawCircle(
                color = Color.Black,
                radius = size.height * 0.24f,
                center = Offset(markerX, size.height / 2f)
            )
        }
    }
}

fun isLightColor(argb: Long): Boolean {
    val c = argb.toInt()
    val r = AndroidColor.red(c)
    val g = AndroidColor.green(c)
    val b = AndroidColor.blue(c)
    val luma = 0.299 * r + 0.587 * g + 0.114 * b
    return luma > 186.0
}
