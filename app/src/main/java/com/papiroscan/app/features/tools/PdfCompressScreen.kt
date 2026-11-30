package com.papiroscan.app.features.tools

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.export.PdfCompressor
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Reducir el peso de un PDF (generado por la app o externo) a un tamaño objetivo en MB, o eligiendo
 * la calidad con una barra. El texto real del PDF no se toca; solo se recomprimen las imágenes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfCompressScreen(
    repository: DocumentRepository,
    initialFile: File?,
    initialName: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var source by remember { mutableStateOf(initialFile) }
    var sourceName by remember { mutableStateOf(initialName ?: initialFile?.name ?: "") }
    var byTarget by remember { mutableStateOf(true) }
    var targetMbText by remember { mutableStateOf("") }
    var levelPos by remember { mutableFloatStateOf(1f) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<PdfCompressor.Result?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadingSource by remember { mutableStateOf(false) }
    var savedCount by remember { mutableIntStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            loadingSource = true
            scope.launch {
                val f = repository.copyExternalPdf(uri)
                loadingSource = false
                if (f == null) {
                    error = "No se pudo abrir el PDF"
                } else {
                    source = f
                    sourceName = f.name.substringAfter('_').substringAfter('_')
                    result = null
                    error = null
                }
            }
        }
    }

    val originalBytes = source?.length() ?: 0L
    if (targetMbText.isEmpty() && originalBytes > 0) {
        // Sugerencia inicial: la mitad del tamaño (redondeada), mínimo 0,5 MB
        val half = (originalBytes / 2.0) / (1024 * 1024)
        targetMbText = String.format(Locale.US, "%.1f", half.coerceAtLeast(0.5))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reducir peso de PDF", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (source == null) "Elige un PDF" else sourceName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (source != null) {
                        Text("Peso actual: ${formatBytes(originalBytes)}", style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf")) }, enabled = !working) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (source == null) "Elegir PDF del teléfono" else "Elegir otro PDF")
                    }
                    if (loadingSource) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            if (source != null) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = byTarget,
                        onClick = { byTarget = true },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                    ) { Text("Peso máximo") }
                    SegmentedButton(
                        selected = !byTarget,
                        onClick = { byTarget = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                    ) { Text("Calidad") }
                }

                if (byTarget) {
                    OutlinedTextField(
                        value = targetMbText,
                        onValueChange = { v -> targetMbText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(6) },
                        label = { Text("Tamaño máximo (MB)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("0.5", "1", "2", "5", "10").forEach { mb ->
                            FilterChip(
                                selected = targetMbText.replace(',', '.') == mb,
                                onClick = { targetMbText = mb },
                                label = { Text("$mb MB") }
                            )
                        }
                    }
                    Text(
                        "Se busca automáticamente la MEJOR calidad que quepa en ese peso.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val idx = levelPos.toInt().coerceIn(0, PdfCompressor.LEVELS.lastIndex)
                    Text(PdfCompressor.LEVELS[idx].label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = levelPos,
                        onValueChange = { levelPos = it },
                        valueRange = 0f..PdfCompressor.LEVELS.lastIndex.toFloat(),
                        steps = PdfCompressor.LEVELS.size - 2
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Mejor calidad", style = MaterialTheme.typography.labelSmall)
                        Text("Menor peso", style = MaterialTheme.typography.labelSmall)
                    }
                }

                Text(
                    "El texto del PDF se conserva tal cual (nítido y buscable). Solo se recomprimen las imágenes; " +
                        "en los primeros niveles la diferencia no se nota a simple vista.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        val src = source ?: return@Button
                        val target = if (byTarget) {
                            val mb = targetMbText.replace(',', '.').toDoubleOrNull()
                            if (mb == null || mb <= 0.0) { error = "Escribe un tamaño válido en MB"; return@Button }
                            (mb * 1024 * 1024).toLong()
                        } else null
                        working = true; error = null; result = null; progress = "Preparando…"
                        val outName = sourceName.removeSuffix(".pdf").removeSuffix(".PDF") + "_reducido.pdf"
                        scope.launch {
                            try {
                                result = repository.compressPdf(src, outName, target, levelPos.toInt()) { msg ->
                                    scope.launch { progress = msg }
                                }
                            } catch (e: PdfCompressor.ProtectedPdfException) {
                                error = "Este PDF tiene contraseña de apertura. Quítala primero e inténtalo de nuevo."
                            } catch (e: OutOfMemoryError) {
                                error = "El PDF es demasiado grande para este teléfono."
                            } catch (e: Exception) {
                                error = "No se pudo reducir: ${e.message ?: "error desconocido"}"
                            } finally {
                                working = false
                            }
                        }
                    },
                    enabled = !working,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reducir peso")
                }

                if (working) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(progress, style = MaterialTheme.typography.bodySmall)
                }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            result?.let { r ->
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val saved = if (r.originalBytes > 0) 100 - (r.bytes * 100 / r.originalBytes) else 0
                        Text("${formatBytes(r.originalBytes)} → ${formatBytes(r.bytes)}  (−$saved %)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        when {
                            r.levelIndex < 0 -> Text("El PDF ya pesaba menos de lo pedido: se entrega sin cambios.")
                            r.bytes >= r.originalBytes -> Text("Este PDF casi no tiene imágenes que reducir (solo texto); se entrega igual.")
                            byTarget && !r.metTarget -> Text("No cabe en ese peso sin perder legibilidad; este es el mínimo alcanzable (${PdfCompressor.LEVELS[r.levelIndex].label}).")
                            else -> Text("Calidad usada: ${PdfCompressor.LEVELS[r.levelIndex].label}")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val uri = repository.shareUriFor(r.file)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Compartir PDF"))
                            }) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Compartir")
                            }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val ok = repository.savePdfToDownloads(r.file, r.file.name)
                                    if (ok) savedCount++
                                    Toast.makeText(
                                        context,
                                        if (ok) "Guardado en Documentos/PapiroScan" else "No se pudo guardar",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Guardar")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(b: Long): String = when {
    b >= 1024L * 1024 -> String.format(Locale.getDefault(), "%.2f MB", b / (1024.0 * 1024.0))
    b >= 1024L -> String.format(Locale.getDefault(), "%.0f KB", b / 1024.0)
    else -> "$b B"
}
