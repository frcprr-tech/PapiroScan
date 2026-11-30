package com.papiroscan.app.features.tools

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.export.PdfPageTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Unir, dividir/reordenar y girar PDF de cualquier origen, conservando su texto. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPageToolsScreen(repository: DocumentRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    val mergeList = remember { mutableStateListOf<Pair<File, String>>() }
    var single by remember { mutableStateOf<Triple<File, String, Int>?>(null) }
    var ranges by remember { mutableStateOf("") }
    var degrees by remember { mutableIntStateOf(90) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<File?>(null) }
    val outDir = remember { File(context.cacheDir, "pdf_tools").apply { mkdirs() } }

    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            for (u in uris) {
                val f = repository.copyExternalPdf(u)
                if (f != null) mergeList += f to (repository.displayNameFor(u) ?: f.name)
            }
            busy = false; result = null
        }
    }
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val f = repository.copyExternalPdf(uri)
            val count = f?.let { withContext(Dispatchers.IO) { runCatching { PdfPageTools.pageCount(it) } } }
            busy = false; result = null
            when {
                f == null -> Toast.makeText(context, "No se pudo leer el PDF", Toast.LENGTH_SHORT).show()
                count!!.isFailure -> Toast.makeText(context, count.exceptionOrNull()?.message ?: "PDF no válido", Toast.LENGTH_LONG).show()
                else -> { single = Triple(f, repository.displayNameFor(uri) ?: f.name, count.getOrThrow()); ranges = "" }
            }
        }
    }

    fun run(name: String, block: (File) -> Unit) {
        busy = true; result = null
        scope.launch {
            val out = File(outDir, name)
            val r = withContext(Dispatchers.IO) { runCatching { block(out); out } }
            busy = false
            r.onSuccess { result = it }.onFailure { Toast.makeText(context, it.message ?: "No se pudo crear el PDF", Toast.LENGTH_LONG).show() }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Unir, dividir y girar PDF", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver") } }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SecondaryTabRow(selectedTabIndex = tab) {
                listOf("Unir", "Páginas", "Girar").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i; result = null }, text = { Text(t) })
                }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    0 -> {
                        Text("Elige 2 o más PDF y ordénalos con las flechas. Se unen en ese orden.", style = MaterialTheme.typography.bodyMedium)
                        mergeList.forEachIndexed { i, (_, name) ->
                            Card {
                                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${i + 1}. $name", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    IconButton(enabled = i > 0, onClick = { mergeList.add(i - 1, mergeList.removeAt(i)) }) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir") }
                                    IconButton(enabled = i < mergeList.lastIndex, onClick = { mergeList.add(i + 1, mergeList.removeAt(i)) }) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Bajar") }
                                    IconButton(onClick = { mergeList.removeAt(i) }) { Icon(Icons.Rounded.Close, contentDescription = "Quitar") }
                                }
                            }
                        }
                        OutlinedButton(onClick = { pickMany.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) { Text("Agregar PDF") }
                        Button(enabled = mergeList.size >= 2 && !busy, onClick = {
                            val files = mergeList.map { it.first }
                            run("PDF_unido_${System.currentTimeMillis() / 1000}.pdf") { PdfPageTools.merge(files, it) }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Unir ${mergeList.size} PDF") }
                    }
                    else -> {
                        val s = single
                        OutlinedButton(onClick = { pickOne.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (s == null) "Elegir PDF" else "${s.second} · ${s.third} pág.", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (s != null) {
                            if (tab == 1) {
                                Text("Escribe las páginas que quieres en el PDF nuevo, en el orden que quieras. Sirve para dividir, sacar páginas o reordenar.", style = MaterialTheme.typography.bodyMedium)
                                OutlinedTextField(value = ranges, onValueChange = { ranges = it }, label = { Text("Páginas") }, placeholder = { Text("Ej.: 1-3, 5, 8-  ·  o 3,1,2") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Button(enabled = ranges.isNotBlank() && !busy, onClick = {
                                    val pages = runCatching { PdfPageTools.parseRanges(ranges, s.third) }
                                    pages.onSuccess { p -> run(s.second.removeSuffix(".pdf") + "_paginas.pdf") { PdfPageTools.extract(s.first, p, it) } }
                                        .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Crear PDF con esas páginas") }
                            } else {
                                Text("Gira todas las páginas, o solo las que escribas.", style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(90 to "90° →", 180 to "180°", 270 to "90° ←").forEach { (d, l) ->
                                        FilterChip(selected = degrees == d, onClick = { degrees = d }, label = { Text(l) })
                                    }
                                }
                                OutlinedTextField(value = ranges, onValueChange = { ranges = it }, label = { Text("Páginas (vacío = todas)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Button(enabled = !busy, onClick = {
                                    val pages = if (ranges.isBlank()) Result.success(emptyList()) else runCatching { PdfPageTools.parseRanges(ranges, s.third) }
                                    pages.onSuccess { p -> run(s.second.removeSuffix(".pdf") + "_girado.pdf") { PdfPageTools.rotate(s.first, p, degrees, it) } }
                                        .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Girar") }
                            }
                        }
                    }
                }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(); Text("Trabajando…")
                }
                result?.let { file ->
                    Card {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Listo: ${file.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("%.2f MB".format(file.length() / 1_048_576.0), style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = {
                                val uri = repository.shareUriFor(file)
                                context.startActivity(Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir PDF"))
                            }) { Icon(Icons.Rounded.Share, contentDescription = "Compartir") }
                            IconButton(onClick = {
                                scope.launch {
                                    val ok = repository.savePdfToDownloads(file, file.name)
                                    Toast.makeText(context, if (ok) "Guardado en Documentos/PapiroScan" else "No se pudo guardar", Toast.LENGTH_SHORT).show()
                                }
                            }) { Icon(Icons.Rounded.Download, contentDescription = "Guardar en el teléfono") }
                        }
                    }
                }
            }
        }
    }
}
