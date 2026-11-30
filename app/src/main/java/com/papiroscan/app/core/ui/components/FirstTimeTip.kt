package com.papiroscan.app.core.ui.components

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Consejo que aparece UNA sola vez la primera vez que se abre una pantalla.
 * Se puede volver a ver todo desde el Manual (botón de ayuda).
 */
@Composable
fun FirstTimeTip(key: String, title: String, text: String) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("first_time_tips", Context.MODE_PRIVATE) }
    var visible by remember { mutableStateOf(!prefs.getBoolean(key, false)) }
    if (!visible) return
    fun close() { prefs.edit().putBoolean(key, true).apply(); visible = false }
    AlertDialog(
        onDismissRequest = { close() },
        icon = { Icon(Icons.Rounded.Lightbulb, contentDescription = null) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { close() }) { Text("Entendido") } }
    )
}
