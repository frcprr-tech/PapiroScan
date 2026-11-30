package com.papiroscan.app.features.tools

import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.cv.NormalizedQuad
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.export.PdfFillSign
import com.papiroscan.app.features.editor.AnnotationEditorScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Firmar o rellenar un PDF que llegó de otra parte (contrato, formulario, permiso escolar…).
 * El PDF NO se convierte en foto: su texto sigue siendo texto y el peso casi no cambia.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfFillSignScreen(
    repository: DocumentRepository,
    initialFile: File? = null,
    initialName: String? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    com.papiroscan.app.core.ui.components.FirstTimeTip("pdfsign", "Firmar o rellenar un PDF", "Toca una página, pon tu firma, texto o marcas, y guarda. Al final toca el botón de firma de arriba para crear el PDF: el texto original se conserva tal cual.")
    val scope = rememberCoroutineScope()

    var source by remember { mutableStateOf(initialFile) }
    var sourceName by remember { mutableStateOf(initialName ?: initialFile?.name ?: "documento.pdf") }
    var pages by remember { mutableStateOf<List<File>>(emptyList()) }
    val edits = remember { mutableStateMapOf<Int, PdfFillSign.PageEdits>() }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<File?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    val workDir = remember { File(context.cacheDir, "pdf_sign").apply { deleteRecursively(); mkdirs() } }

    fun loadPdf(file: File, name: String) {
        source = file; sourceName = name; edits.clear(); result = null
        busy = "Abriendo el PDF…"
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { PdfFillSign.renderPages(file, File(workDir, "p_${System.currentTimeMillis()}")) }
            }
            busy = null
            r.onSuccess { pages = it }
                .onFailure { Toast.makeText(context, it.message ?: "No se pudo abrir el PDF", Toast.LENGTH_LONG).show(); pages = emptyList(); source = null }
        }
    }

    LaunchedEffect(initialFile) { if (initialFile != null && pages.isEmpty()) loadPdf(initialFile, sourceName) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val f = repository.copyExternalPdf(uri)
            if (f == null) Toast.makeText(context, "No se pudo leer el PDF", Toast.LENGTH_SHORT).show()
            else loadPdf(f, repository.displayNameFor(uri) ?: f.name)
        }
    }

    // --- Editor de una página (el mismo de las anotaciones: firma, texto, sellos, ocultar datos…) ---
    val idx = editingIndex
    if (idx != null && idx in pages.indices) {
        val current = edits[idx] ?: PdfFillSign.PageEdits()
        AnnotationEditorScreen(
            repository = repository,
            rawFilePath = pages[idx].absolutePath,
            quad = NormalizedQuad.entirePage(),
            filterPreset = FilterPreset.ORIGINAL,
            adjustments = ImageAdjustments(sharpness = 0f),
            bookTopBow = 0f,
            bookBottomBow = 0f,
            autoDeskew = false,
            initialAnnotations = current.annotations,
            initialEraseMasks = current.eraseMasks,
            showWatermarkTool = false,
            onOpenSignaturePad = {},
            onSave = { ann, _, masks ->
                edits[idx] = PdfFillSign.PageEdits(ann, masks)
                result = null
                editingIndex = null
            },
            onBack = { editingIndex = null }
        )
        return
    }

    BackHandler(enabled = edits.values.any { !it.isEmpty } && result == null) { confirmExit = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Firmar / rellenar PDF", maxLines = 1, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = { if (edits.values.any { !it.isEmpty } && result == null) confirmExit = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = { picker.launch(arrayOf("application/pdf")) }) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = "Elegir otro PDF")
                    }
                    val src = source
                    FilledIconButton(
                        enabled = src != null && busy == null && edits.values.any { !it.isEmpty },
                        onClick = {
                            if (src == null) return@FilledIconButton
                            busy = "Creando el PDF firmado…"
                            scope.launch {
                                val out = File(workDir, sourceName.removeSuffix(".pdf").removeSuffix(".PDF") + "_firmado.pdf")
                                val r = withContext(Dispatchers.IO) { runCatching { PdfFillSign.stamp(src, pages, edits.toMap(), out); out } }
                                busy = null
                                r.onSuccess { result = it }
                                    .onFailure { Toast.makeText(context, it.message ?: "No se pudo crear el PDF", Toast.LENGTH_LONG).show() }
                            }
                        }
                    ) { Icon(Icons.Rounded.Draw, contentDescription = "Crear PDF firmado") }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                busy != null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(); Text(busy ?: "", modifier = Modifier.padding(top = 12.dp))
                }
                pages.isEmpty() -> Column(
                    Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Elige un PDF (contrato, formulario, permiso…). Toca una página para firmar, escribir, marcar casillas u ocultar datos. " +
                            "El texto del PDF se conserva tal cual: no se convierte en foto.",
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text("Elegir PDF") }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    result?.let { file ->
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("PDF firmado listo", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            IconButton(onClick = {
                                val uri = repository.shareUriFor(file)
                                context.startActivity(Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    "Compartir PDF"
                                ))
                            }) { Icon(Icons.Rounded.Share, contentDescription = "Compartir") }
                            IconButton(onClick = {
                                scope.launch {
                                    val ok = repository.savePdfToDownloads(file, file.name)
                                    Toast.makeText(context, if (ok) "Guardado en Documentos/PapiroScan" else "No se pudo guardar", Toast.LENGTH_SHORT).show()
                                }
                            }) { Icon(Icons.Rounded.Download, contentDescription = "Guardar en el teléfono") }
                        }
                    }
                    Text(
                        "$sourceName · ${pages.size} pág. Toca una página para editarla.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                        itemsIndexed(pages) { i, f ->
                            val edited = edits[i]?.isEmpty == false
                            val thumb by produceState<ImageBitmap?>(null, f) {
                                value = withContext(Dispatchers.IO) {
                                    BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
                                }
                            }
                            Column(
                                Modifier.padding(6.dp).clickable { editingIndex = i },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(0.72f)
                                        .border(if (edited) 3.dp else 1.dp, if (edited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    thumb?.let { Image(it, contentDescription = "Página ${i + 1}", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp)) }
                                }
                                Text(if (edited) "Pág. ${i + 1} ✓" else "Pág. ${i + 1}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("¿Salir sin crear el PDF?") },
            text = { Text("Las firmas y textos que pusiste se perderán. Toca el botón de firma (arriba) para crear el PDF.") },
            confirmButton = { TextButton(onClick = { confirmExit = false; onBack() }) { Text("Salir") } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Seguir editando") } }
        )
    }
}
