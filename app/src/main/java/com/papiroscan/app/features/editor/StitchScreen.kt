package com.papiroscan.app.features.editor

import androidx.compose.material.icons.rounded.DeleteSweep
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.ExportFormat
import com.papiroscan.app.core.ui.components.ZoomableImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_STITCH_FILES = Int.MAX_VALUE // sin límite: el resultado se reparte en páginas

private enum class StitchCopyCategory { IMAGE, DOCUMENT }

private val StitchImageFormats = listOf(ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP)
private val StitchDocFormats = listOf(
    ExportFormat.PDF,
    ExportFormat.COMPACT_PDF,
    ExportFormat.DOCX,
    ExportFormat.XLSX,
    ExportFormat.PPTX
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StitchScreen(
    repository: DocumentRepository,
    files: List<File>,
    onFilesChanged: (List<File>) -> Unit,
    onOpenCameraForStitch: () -> Unit,
    onStitchedConfirmed: (List<File>) -> Unit,
    onSaveWithFormat: ((stitchedFiles: List<File>, title: String, format: ExportFormat, saveToPublic: Boolean) -> Unit)? = null,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var verticalOrder by remember { mutableStateOf(true) }
    var marginPx by remember { mutableIntStateOf(28) }
    var gridColumns by remember { mutableIntStateOf(1) }
    var isProcessing by remember { mutableStateOf(false) }
    var stitchedPages by remember { mutableStateOf<List<File>>(emptyList()) }
    var progress by remember { mutableStateOf(0 to 0) }
    var showSaveFormatDialog by remember { mutableStateOf(false) }
    // Salida: imagen (las capturas se unen en una sola) o PDF (cada captura en su página, o unidas)
    var outputPdf by remember { mutableStateOf(false) }
    var onePerPage by remember { mutableStateOf(true) }
    val pagesMode = outputPdf && onePerPage

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val remaining = (MAX_STITCH_FILES - files.size).coerceAtLeast(0)
                if (remaining == 0) {
                    snackbarHostState.showSnackbar("Máximo $MAX_STITCH_FILES capturas por unión")
                    return@launch
                }
                val imported = repository.importUrisToTempFiles(uris.take(remaining))
                if (imported.isNotEmpty()) {
                    stitchedPages = emptyList()
                    onFilesChanged((files + imported).take(MAX_STITCH_FILES))
                    if (uris.size > remaining) {
                        snackbarHostState.showSnackbar("Se agregaron hasta completar el límite de $MAX_STITCH_FILES capturas")
                    }
                } else {
                    snackbarHostState.showSnackbar("No se pudieron importar las imágenes")
                }
            }
        }
    }

    val previewBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = stitchedPages.firstOrNull()?.absolutePath) {
        val target = stitchedPages.firstOrNull()
        value = if (target != null && target.exists()) {
            withContext(Dispatchers.IO) {
                ImageUtils.loadUprightBitmap(target, maxDimension = 2200, preserveElongatedDetail = true)?.asImageBitmap()
            }
        } else null
    }

    val previewDimensions by produceState<Pair<Int, Int>?>(initialValue = null, key1 = stitchedPages.firstOrNull()?.absolutePath) {
        val target = stitchedPages.firstOrNull()
        value = if (target != null && target.exists()) {
            withContext(Dispatchers.IO) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(target.absolutePath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
            }
        } else null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Unir documento grande", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Sin límite • como imagen o como PDF", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") } },
                actions = {
                    if (files.isNotEmpty() && !isProcessing) {
                        IconButton(onClick = { stitchedPages = emptyList(); onFilesChanged(emptyList()) }) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Limpiar")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(modifier = Modifier.weight(1f), enabled = files.size < MAX_STITCH_FILES && !isProcessing, onClick = onOpenCameraForStitch) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Cámara")
                }
                OutlinedButton(modifier = Modifier.weight(1f), enabled = files.size < MAX_STITCH_FILES && !isProcessing, onClick = { galleryLauncher.launch("image/*") }) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Galería (${files.size})")
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Resultado:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FilterChip(
                    selected = !outputPdf, enabled = !isProcessing,
                    onClick = { outputPdf = false; stitchedPages = emptyList() },
                    leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text("Imagen") }
                )
                FilterChip(
                    selected = outputPdf, enabled = !isProcessing,
                    onClick = { outputPdf = true; stitchedPages = emptyList() },
                    leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text("PDF") }
                )
            }

            if (outputPdf) Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                run {
                    FilterChip(selected = onePerPage, enabled = !isProcessing, onClick = { onePerPage = true; stitchedPages = emptyList() }, label = { Text("Una por página") })
                    FilterChip(selected = !onePerPage, enabled = !isProcessing, onClick = { onePerPage = false; stitchedPages = emptyList() }, label = { Text("Unidas") })
                }
            }
            if (!pagesMode) Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = gridColumns == 1 && verticalOrder, enabled = !isProcessing, onClick = { gridColumns = 1; verticalOrder = true; stitchedPages = emptyList() }, label = { Text("Vertical") })
                FilterChip(selected = gridColumns == 1 && !verticalOrder, enabled = !isProcessing, onClick = { gridColumns = 1; verticalOrder = false; stitchedPages = emptyList() }, label = { Text("Horizontal") })
                listOf(2, 3, 4).forEach { cols ->
                    FilterChip(selected = gridColumns == cols, enabled = !isProcessing, onClick = { gridColumns = cols; marginPx = 24; stitchedPages = emptyList() }, label = { Text("Cuadrícula ${cols}col") })
                }
                if (gridColumns == 1) {
                    FilterChip(selected = marginPx > 0, enabled = !isProcessing, onClick = { marginPx = 28; stitchedPages = emptyList() }, label = { Text("Con margen") })
                    FilterChip(selected = marginPx == 0, enabled = !isProcessing, onClick = { marginPx = 0; stitchedPages = emptyList() }, label = { Text("Continuo (ORB)") })
                }
            }

            if (stitchedPages.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (stitchedPages.size > 1) "Resultado: ${stitchedPages.size} páginas (${files.size} capturas)" else "Resultado (${files.size} capturas)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            previewDimensions?.let { (w, h) ->
                                Text("${w} × ${h} px", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = previewBitmap
                            if (bmp != null) ZoomableImage(bitmap = bmp, contentDescription = "Documento unido", resetKey = stitchedPages.firstOrNull()?.absolutePath, modifier = Modifier.fillMaxSize())
                            else CircularProgressIndicator()
                        }
                    }
                }
            } else if (files.isEmpty()) {
                Surface(modifier = Modifier.fillMaxWidth().weight(1f), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
                    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Une 2 o más capturas, sin límite, o arma un PDF con ellas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Text("Conserva la simetría y nitidez original. Usa Vertical, Horizontal o Cuadrícula (2–4 columnas) para organizar muchas capturas sin distorsión.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(files, key = { idx, f -> "${f.absolutePath}_$idx" }) { index, file ->
                        StitchSourceRow(
                            index = index, total = files.size, file = file, enabled = !isProcessing,
                            onMoveUp = {
                                if (index > 0) {
                                    val mutable = files.toMutableList(); val item = mutable.removeAt(index); mutable.add(index - 1, item)
                                    stitchedPages = emptyList(); onFilesChanged(mutable)
                                }
                            },
                            onMoveDown = {
                                if (index < files.lastIndex) {
                                    val mutable = files.toMutableList(); val item = mutable.removeAt(index); mutable.add(index + 1, item)
                                    stitchedPages = emptyList(); onFilesChanged(mutable)
                                }
                            },
                            onRemove = { stitchedPages = emptyList(); onFilesChanged(files.filterIndexed { i, _ -> i != index }) }
                        )
                    }
                }
            }

            HorizontalDivider()

            val readyResult = stitchedPages
            if (readyResult.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(modifier = Modifier.weight(0.9f), enabled = !isProcessing, onClick = { stitchedPages = emptyList() }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Ajustar")
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), enabled = !isProcessing, onClick = { onStitchedConfirmed(readyResult) }) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Editar")
                    }
                    if (onSaveWithFormat != null) {
                        Button(modifier = Modifier.weight(1.2f), enabled = !isProcessing, onClick = { showSaveFormatDialog = true }) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Guardar")
                        }
                    }
                }
            } else {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = files.size >= (if (pagesMode) 1 else 2) && !isProcessing,
                    onClick = {
                        scope.launch {
                            isProcessing = true
                            progress = 0 to files.size
                            val result = if (pagesMode) {
                                // PDF con una captura por página: no se une nada, cada foto va completa a su página
                                withContext(Dispatchers.IO) {
                                    files.mapIndexedNotNull { i, f ->
                                        progress = (i + 1) to files.size
                                        runCatching {
                                            val dst = File(f.parentFile, "pdfpage_${System.currentTimeMillis()}_$i.${f.extension.ifBlank { "jpg" }}")
                                            f.copyTo(dst, overwrite = true)
                                        }.getOrNull()
                                    }
                                }
                            } else {
                                repository.stitchFilesToPages(files, verticalOrder, marginPx, gridColumns) { d, t ->
                                    progress = d to t
                                }
                            }
                            isProcessing = false
                            if (result.isNotEmpty()) {
                                stitchedPages = result
                                if (result.size > 1 && !pagesMode) snackbarHostState.showSnackbar("Listo: ${result.size} páginas continuas (se cortó entre capturas, sin partir renglones)")
                            }
                            else snackbarHostState.showSnackbar("No se pudieron unir las capturas seleccionadas")
                        }
                    }
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(10.dp))
                        Text((if (pagesMode) "Preparando " else "Uniendo ") + "${progress.first} de ${files.size}…")
                    } else {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                pagesMode && files.isEmpty() -> "Agrega al menos 1 captura"
                                pagesMode -> "Crear PDF de ${files.size} página${if (files.size == 1) "" else "s"}"
                                files.size < 2 -> "Agrega al menos 2 capturas"
                                else -> "Unir ${files.size} capturas"
                            }
                        )
                    }
                }
            }
        }
    }

    val readyForSave = stitchedPages
    if (showSaveFormatDialog && readyForSave.isNotEmpty() && onSaveWithFormat != null) {
        StitchSaveFullScreenDialog(
            captureCount = files.size,
            initialPdf = outputPdf,
            onDismiss = { showSaveFormatDialog = false },
            onConfirm = { title, format, saveToPublic ->
                showSaveFormatDialog = false
                onSaveWithFormat(readyForSave, title, format, saveToPublic)
            }
        )
    }
}

@Composable
private fun StitchSaveFullScreenDialog(
    captureCount: Int,
    initialPdf: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (title: String, format: ExportFormat, saveToPublic: Boolean) -> Unit
) {
    val defaultTitle = remember {
        val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
        "Unido ${fmt.format(Date())}"
    }
    var title by remember { mutableStateOf(defaultTitle) }
    var category by remember { mutableStateOf(if (initialPdf) StitchCopyCategory.DOCUMENT else StitchCopyCategory.IMAGE) }
    var selectedImgFormat by remember { mutableStateOf(ExportFormat.JPG) }
    var selectedDocFormat by remember { mutableStateOf(ExportFormat.PDF) }
    var saveToPublic by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Save, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Guardar documento unido", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("$captureCount capturas combinadas", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cerrar") }
                }

                HorizontalDivider()

                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nombre del archivo") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    Text("Tipo de archivo de salida:", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = category == StitchCopyCategory.IMAGE,
                            onClick = { category = StitchCopyCategory.IMAGE },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            label = { Text("Imagen (Galería)") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = category == StitchCopyCategory.DOCUMENT,
                            onClick = { category = StitchCopyCategory.DOCUMENT },
                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            label = { Text("Documento") },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (category == StitchCopyCategory.IMAGE) {
                                Text("Formato de Imagen (Galería → Pictures/PapiroScan):", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(StitchImageFormats) { fmt ->
                                        FilterChip(selected = selectedImgFormat == fmt, onClick = { selectedImgFormat = fmt }, label = { Text(".${fmt.extension.uppercase()}") })
                                    }
                                }
                                Text(selectedImgFormat.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text("Formato de Documento (Explorador → Documents/PapiroScan):", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(StitchDocFormats) { fmt ->
                                        FilterChip(selected = selectedDocFormat == fmt, onClick = { selectedDocFormat = fmt }, label = { Text(".${fmt.extension.uppercase()}") })
                                    }
                                }
                                Text(selectedDocFormat.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth().clickable { saveToPublic = !saveToPublic }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = saveToPublic, onCheckedChange = { saveToPublic = it })
                        Text("Guardar también copia visible fuera de la app (PapiroScan)", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                HorizontalDivider()

                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(50.dp)) {
                            Text("Cancelar")
                        }
                        Button(
                            onClick = {
                                val resolved = if (category == StitchCopyCategory.IMAGE) selectedImgFormat else selectedDocFormat
                                onConfirm(title.trim(), resolved, saveToPublic)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.4f).height(50.dp)
                        ) {
                            Text("Guardar y exportar", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StitchSourceRow(
    index: Int, total: Int, file: File, enabled: Boolean,
    onMoveUp: () -> Unit, onMoveDown: () -> Unit, onRemove: () -> Unit
) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, key1 = file.absolutePath) {
        value = withContext(Dispatchers.IO) {
            ImageUtils.loadUprightBitmap(file, maxDimension = 260, preserveElongatedDetail = false)?.asImageBitmap()
        }
    }
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text("${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Box(
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) Image(bitmap = bmp, contentDescription = "Captura ${index + 1}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Sección ${index + 1}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(file.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = enabled && index > 0, onClick = onMoveUp) { Icon(Icons.Default.ArrowUpward, contentDescription = "Subir") }
                IconButton(enabled = enabled && index < total - 1, onClick = onMoveDown) { Icon(Icons.Default.ArrowDownward, contentDescription = "Bajar") }
                IconButton(enabled = enabled, onClick = onRemove) { Icon(Icons.Default.Close, contentDescription = "Quitar") }
            }
        }
    }
}
