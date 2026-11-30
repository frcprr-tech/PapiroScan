package com.papiroscan.app.features.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.papiroscan.app.BuildConfig
import com.papiroscan.app.core.update.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** CAMBIOS.md completo, tal como viaja dentro de la app. */
fun readChangelog(context: Context): String =
    runCatching { context.assets.open("CAMBIOS.md").bufferedReader().use { it.readText() } }.getOrDefault("")

/** Solo la sección de la versión más reciente (hasta la primera línea «---»). */
fun latestChangelogSection(context: Context): String =
    readChangelog(context).substringBefore("\n---").trim()

/** Muestra un texto tipo Markdown simple (títulos y viñetas) sin librerías. */
@Composable
fun SimpleMarkdown(text: String, modifier: Modifier = Modifier) {
    // Une las líneas de continuación (sangría) con su viñeta
    val blocks = mutableListOf<String>()
    text.lines().forEach { raw ->
        val line = raw.replace("`", "").replace("**", "")
        if (line.isBlank() || line.trim() == "---") { blocks += ""; return@forEach }
        if (line.startsWith("  ") && blocks.isNotEmpty() && blocks.last().isNotBlank() && !line.trimStart().startsWith("- ")) {
            blocks[blocks.lastIndex] = blocks.last() + " " + line.trim()
        } else blocks += line
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        blocks.forEach { b ->
            when {
                b.isBlank() -> Spacer(Modifier.size(4.dp))
                b.startsWith("# ") -> Text(b.removePrefix("# "), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                b.startsWith("## ") -> Text(b.removePrefix("## "), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                b.trimStart().startsWith("- ") -> {
                    val indent = (b.length - b.trimStart().length) / 2
                    Row(Modifier.padding(start = (8 + indent * 12).dp)) {
                        Text("•  ", style = MaterialTheme.typography.bodySmall)
                        Text(b.trimStart().removePrefix("- "), style = MaterialTheme.typography.bodySmall)
                    }
                }
                else -> Text(b, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** «Novedades»: se muestra una vez, la primera vez que se abre una versión nueva. */
@Composable
fun WhatsNewDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val section = remember { latestChangelogSection(context) }
    if (section.isBlank()) { onDismiss(); return }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.NewReleases, contentDescription = null) },
        title = { Text("Novedades de la versión ${BuildConfig.VERSION_NAME}") },
        text = { SimpleMarkdown(section.lines().drop(1).joinToString("\n"), Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Entendido") } }
    )
}

/** Hay una versión nueva: novedades, descarga con avance, verificación de firma e instalador. */
@Composable
fun UpdateDialog(release: UpdateChecker.Release, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needsPermission by remember { mutableStateOf(false) }
    var downloaded by remember { mutableStateOf<java.io.File?>(null) }

    fun install(file: java.io.File) {
        if (!UpdateChecker.canInstall(context)) { needsPermission = true; return }
        needsPermission = false
        runCatching { context.startActivity(UpdateChecker.installIntent(context, file)) }
            .onFailure { error = "No se pudo abrir el instalador: ${it.message}" }
    }

    AlertDialog(
        onDismissRequest = { if (progress == null || downloaded != null || error != null) onDismiss() },
        icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null) },
        title = { Text("Nueva versión ${release.versionName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tienes la ${BuildConfig.VERSION_NAME}. Se instala encima: no pierdes nada.", style = MaterialTheme.typography.bodyMedium)
                if (release.notes.isNotBlank()) {
                    SimpleMarkdown(release.notes, Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()))
                }
                progress?.let { p ->
                    if (downloaded == null && error == null) {
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                        Text("Descargando… ${(p * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (needsPermission) {
                    Text(
                        "Android pide permiso para que PapiroScan instale su propia actualización. Actívalo en la pantalla que se abre y vuelve aquí.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            when {
                needsPermission -> Row {
                    TextButton(onClick = { runCatching { context.startActivity(UpdateChecker.installPermissionIntent(context)) } }) { Text("Dar permiso") }
                    TextButton(onClick = { downloaded?.let { install(it) } }) { Text("Instalar") }
                }
                downloaded != null -> TextButton(onClick = { install(downloaded!!) }) { Text("Instalar") }
                progress != null && error == null -> {}
                else -> Button(onClick = {
                    error = null; progress = 0f
                    scope.launch {
                        try {
                            val f = UpdateChecker.download(context, release) { progress = it }
                            downloaded = f
                            install(f)
                        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                            error = e.message ?: "No se pudo descargar."
                            progress = null
                        }
                    }
                }) { Text(if (error != null) "Reintentar" else "Actualizar") }
            }
        },
        dismissButton = {
            if (progress == null || error != null) Row {
                TextButton(onClick = { UpdateChecker.skip(context, release.versionName); onDismiss() }) { Text("Omitir") }
                TextButton(onClick = onDismiss) { Text("Ahora no") }
            }
        }
    )
}

/** «Acerca de PapiroScan»: versión, novedades, actualizaciones, licencia y créditos. */
@Composable
fun AboutDialog(offlineOnly: Boolean, onDismiss: () -> Unit, onUpdateFound: (UpdateChecker.Release) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var autoCheck by remember { mutableStateOf(UpdateChecker.isEnabled(context)) }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var showChangelog by remember { mutableStateOf(false) }
    val changelog = remember { readChangelog(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Info, contentDescription = null) },
        title = { Text("PapiroScan ${BuildConfig.VERSION_NAME}") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Versión ${BuildConfig.VERSION_NAME} (compilación ${BuildConfig.VERSION_CODE})" +
                        if (BuildConfig.DEBUG) " · versión de pruebas" else "",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
                )
                Text("Escáner de documentos libre y gratuito, sin publicidad ni suscripciones. Todo se procesa en tu teléfono.", style = MaterialTheme.typography.bodySmall)

                HorizontalDivider()
                Text("Actualizaciones", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (UpdateChecker.isConfigured) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Avisarme de nuevas versiones", style = MaterialTheme.typography.bodyMedium)
                            Text("Revisa una vez al día. Nunca en Modo sin conexión.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoCheck, onCheckedChange = { autoCheck = it; UpdateChecker.setEnabled(context, it) })
                    }
                    OutlinedButton(
                        enabled = !checking,
                        onClick = {
                            checking = true; status = null
                            scope.launch {
                                try {
                                    val r = UpdateChecker.checkNow(context, offlineOnly)
                                    if (r != null) onUpdateFound(r) else status = "Tienes la versión más reciente."
                                } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                                    status = e.message ?: "No se pudo revisar (¿sin internet?)."
                                } finally { checking = false }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null); Spacer(Modifier.width(8.dp))
                        Text(if (checking) "Buscando…" else "Buscar actualizaciones")
                    }
                    status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.repoUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Página del proyecto: ${UpdateChecker.repoUrl.removePrefix("https://")}") }
                } else {
                    Text("Esta copia no tiene configurada una página de publicación: las versiones nuevas se instalan a mano.", style = MaterialTheme.typography.bodySmall)
                }

                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Historial de cambios", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showChangelog = !showChangelog }) { Text(if (showChangelog) "Ocultar" else "Ver") }
                }
                if (showChangelog) SimpleMarkdown(changelog)

                HorizontalDivider()
                Text("Licencia y créditos", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "PapiroScan es software libre (licencia Apache 2.0).\n\n" +
                        "Usa: OpenCV (Apache 2.0) · PDFBox-Android (Apache 2.0) · ONNX Runtime (MIT) · " +
                        "modelos PaddleOCR (Apache 2.0) · DocCornerNet de scanic-ml (MIT) · AndroidX, Jetpack Compose y Material Components (Apache 2.0) · " +
                        "kotlinx.serialization (Apache 2.0) · Google ML Kit (gratuito, no es de código abierto; se usa para QR, detección de idioma, traducción y OCR de respaldo; procesa en el teléfono, y la traducción descarga su diccionario la primera vez).",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}
