package com.papiroscan.app.features.detail

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.automirrored.filled.ShortText
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.papiroscan.app.core.ai.LocalDocumentIntelligence
import com.papiroscan.app.core.ai.SmartMetadataSuggestion
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.ExportFormat
import com.papiroscan.app.core.data.ScannedDocument
import com.papiroscan.app.core.data.ScannedPage
import com.papiroscan.app.core.data.WatermarkConfig
import com.papiroscan.app.core.export.DocumentPrintHelper
import com.papiroscan.app.core.export.PdfProtectionOptions
import com.papiroscan.app.core.ocr.OcrEngineMode
import com.papiroscan.app.core.ocr.PaddleOnnxOcrEngine
import com.papiroscan.app.core.ui.components.ZoomableImage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentDetailScreen(
    document: ScannedDocument,
    repository: DocumentRepository,
    justSavedBanner: Boolean = false,
    onConsumeJustSavedBanner: () -> Unit = {},
    onEditPage: (ScannedPage) -> Unit,
    onAnnotatePage: (ScannedPage) -> Unit,
    onOpenOcr: (ScannedPage?) -> Unit,
    onToggleVaultLock: (Boolean) -> Unit,
    onAddPages: () -> Unit,
    onOpenDocument: (String) -> Unit = {},
    onReducePdf: (ScannedDocument) -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    com.papiroscan.app.core.ui.components.FirstTimeTip("detail", "Tu documento", "En el menú ⋮ puedes leerlo en voz alta, crear un recordatorio de pago, imprimir la cédula a tamaño real, reducir el peso del PDF, extraer páginas y más.")
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val pagerState = rememberPagerState(pageCount = { document.pages.size.coerceAtLeast(1) })
    val currentPageIndex = pagerState.currentPage.coerceIn(0, (document.pages.size - 1).coerceAtLeast(0))
    val currentPage = document.pages.getOrNull(currentPageIndex)

    var showMoreMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showWatermarkDialog by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showPdfPasswordDialog by remember { mutableStateOf(false) }
    var showSplitDialog by remember { mutableStateOf(false) }
    var aiSuggestion by remember { mutableStateOf<SmartMetadataSuggestion?>(null) }
    var showDeletePageConfirm by remember { mutableStateOf(false) }
    var showTrashDocConfirm by remember { mutableStateOf(false) }
    var showCardPrintDialog by remember { mutableStateOf(false) }

    var isBusy by remember { mutableStateOf(false) }
    var busyLabel by remember { mutableStateOf("") }

    // --- Leer en voz alta (motor de voz del teléfono, sin internet) ---
    var tts by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    var isSpeaking by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { tts?.stop(); tts?.shutdown(); tts = null }
    }
    fun speak(text: String) {
        val chunks = text.replace(Regex("\\s+"), " ").split(Regex("(?<=[.!?;:])\\s+"))
            .fold(mutableListOf<StringBuilder>()) { acc, sentence ->
                if (acc.isEmpty() || acc.last().length + sentence.length > 3500) acc.add(StringBuilder())
                acc.last().append(sentence).append(' '); acc
            }.map { it.toString() }.filter { it.isNotBlank() }
        fun start(engine: android.speech.tts.TextToSpeech) {
            engine.language = java.util.Locale.getDefault()
            engine.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { if (id == "last") isSpeaking = false }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { isSpeaking = false }
            })
            chunks.forEachIndexed { i, c ->
                engine.speak(c, if (i == 0) android.speech.tts.TextToSpeech.QUEUE_FLUSH else android.speech.tts.TextToSpeech.QUEUE_ADD, null, if (i == chunks.lastIndex) "last" else "p$i")
            }
            isSpeaking = true
        }
        val existing = tts
        if (existing != null) { start(existing); return }
        var created: android.speech.tts.TextToSpeech? = null
        created = android.speech.tts.TextToSpeech(context) { status ->
            val engine = created
            if (status == android.speech.tts.TextToSpeech.SUCCESS && engine != null) { tts = engine; start(engine) }
            else scope.launch { snackbarHostState.showSnackbar("Este teléfono no tiene motor de voz instalado") }
        }
    }

    /** Asegura el OCR del documento y devuelve su texto completo (o vacío). */
    suspend fun ensureText(): String {
        var doc = document
        if (!doc.hasOcrContent) {
            isBusy = true; busyLabel = "Leyendo el texto (OCR)..."
            runCatching { PaddleOnnxOcrEngine(context).use { repository.ensureOcrForDocument(document.id, it, OcrEngineMode.AUTO) } }.getOrNull()?.let { doc = it }
            isBusy = false
        }
        return doc.pages.joinToString("\n\n") { it.effectiveOcrText }.trim()
    }
    var didTriggerBack by remember { mutableStateOf(false) }

    fun safeBack() {
        if (!didTriggerBack) {
            didTriggerBack = true
            onConsumeJustSavedBanner()
            onBack()
        }
    }

    LaunchedEffect(document.pages.size) {
        if (document.pages.isEmpty()) safeBack()
        else if (pagerState.currentPage >= document.pages.size) pagerState.scrollToPage((document.pages.size - 1).coerceAtLeast(0))
    }

    fun shareDocumentInFormat(format: ExportFormat) {
        val needsOcr = format in setOf(
            ExportFormat.SEARCHABLE_PDF, ExportFormat.PDFA, ExportFormat.TXT,
            ExportFormat.RTF, ExportFormat.DOCX, ExportFormat.PPTX, ExportFormat.CSV, ExportFormat.XLSX
        )
        scope.launch {
            isBusy = true
            var docToExport = document
            if (needsOcr && !document.hasOcrContent) {
                busyLabel = "Ejecutando OCR antes de exportar..."
                runCatching {
                    PaddleOnnxOcrEngine(context).use { engine ->
                        repository.ensureOcrForDocument(document.id, engine, OcrEngineMode.AUTO)
                    }
                }.getOrNull()?.let { docToExport = it }
            }
            busyLabel = "Generando ${format.label}..."
            val uris = runCatching { repository.exportDocument(docToExport, format) }.getOrElse { emptyList() }
            isBusy = false
            if (uris.isEmpty()) {
                snackbarHostState.showSnackbar("No se pudo generar el archivo")
            } else {
                val shareIntent = if (uris.size == 1) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = format.mimeType; putExtra(Intent.EXTRA_STREAM, uris.first()); putExtra(Intent.EXTRA_SUBJECT, docToExport.title); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = format.mimeType; putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                context.startActivity(Intent.createChooser(shareIntent, "Compartir ${docToExport.title}"))
            }
        }
    }

    /** Comparte solo el texto reconocido (OCR), para pegarlo en un chat o un correo. */
    fun shareRecognizedText() {
        scope.launch {
            val text = ensureText()
            if (text.isBlank()) { snackbarHostState.showSnackbar("No se encontró texto en este documento"); return@launch }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, document.title); putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, "Compartir texto de ${document.title}"))
        }
    }

    fun saveCopyToDeviceFolder(format: ExportFormat) {
        scope.launch {
            isBusy = true; busyLabel = "Guardando copia en PapiroScan..."
            val count = runCatching { repository.saveDocumentToPublicFolder(document, format) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrDefault(0)
            isBusy = false
            val msg = if (count == 0 && document.isVaultLocked) "No disponible para documentos en Carpeta Segura"
            else com.papiroscan.app.publicCopyMessage(count, format)
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(document.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${document.pages.size} pág. • ${document.folder}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = { safeBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") } },
                actions = {
                    IconButton(onClick = { repository.toggleFavorite(document.id) }) {
                        Icon(if (document.isFavorite) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = "Favorito", tint = if (document.isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(enabled = !isBusy && !document.isVaultLocked && document.pages.isNotEmpty(), onClick = { showExportSheet = true }) {
                        Icon(Icons.Default.SaveAlt, contentDescription = "Guardar copia en el teléfono")
                    }
                    IconButton(enabled = !isBusy, onClick = { showWatermarkDialog = true }) {
                        Icon(Icons.AutoMirrored.Filled.BrandingWatermark, contentDescription = "Marca de agua", tint = if (document.watermark != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Más opciones") }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) }, text = { Text("Inspeccionar OCR y traducir") }, onClick = { showMoreMenu = false; onOpenOcr(currentPage) })
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                text = { Text("Auto-organizar con IA") },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch {
                                        isBusy = true; var docForAi = document
                                        if (!document.hasOcrContent) {
                                            busyLabel = "Analizando texto con OCR..."
                                            runCatching { PaddleOnnxOcrEngine(context).use { repository.ensureOcrForDocument(document.id, it, OcrEngineMode.AUTO) } }.getOrNull()?.let { docForAi = it }
                                        }
                                        val suggestion = LocalDocumentIntelligence.classifyAndSuggestMetadata(docForAi)
                                        isBusy = false; aiSuggestion = suggestion
                                    }
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null) },
                                text = { Text(if (isSpeaking) "Detener lectura" else "Leer en voz alta") },
                                onClick = {
                                    showMoreMenu = false
                                    if (isSpeaking) { tts?.stop(); isSpeaking = false }
                                    else scope.launch {
                                        val text = ensureText()
                                        if (text.isBlank()) snackbarHostState.showSnackbar("No se encontró texto para leer")
                                        else speak(text)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Alarm, contentDescription = null) },
                                text = { Text("Recordatorio de pago") },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch {
                                        val info = com.papiroscan.app.core.ai.DueDateExtractor.extract(ensureText())
                                        val begin = info.dueDateMillis ?: (System.currentTimeMillis() + 86_400_000L)
                                        val title = buildString {
                                            append("Pagar")
                                            info.issuer?.let { append(": ").append(it) } ?: append(": ").append(document.title)
                                            info.amount?.let { append(" (").append(it).append(")") }
                                        }
                                        val intent = android.content.Intent(android.content.Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI)
                                            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                                            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, begin + 3_600_000L)
                                            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                                            .putExtra(android.provider.CalendarContract.Events.TITLE, title)
                                            .putExtra(android.provider.CalendarContract.Events.DESCRIPTION, "Documento en PapiroScan: ${document.title}")
                                        runCatching { context.startActivity(intent) }
                                            .onFailure { snackbarHostState.showSnackbar("No hay una app de calendario instalada") }
                                            .onSuccess {
                                                if (info.dueDateMillis == null) snackbarHostState.showSnackbar("No encontré la fecha de vencimiento: ajústala en el calendario")
                                            }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Print, contentDescription = null) },
                                text = { Text("Imprimir documento") },
                                onClick = {
                                    showMoreMenu = false
                                    runCatching { DocumentPrintHelper.printDocument(context, document, repository) }
                                        .onFailure { err -> scope.launch { snackbarHostState.showSnackbar(err.message ?: "No se pudo imprimir") } }
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                                text = { Text("Cédula a tamaño real") },
                                onClick = { showMoreMenu = false; showCardPrintDialog = true }
                            )
                            if (document.pages.size > 1) {
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.ContentCut, contentDescription = null) }, text = { Text("Extraer páginas a nuevo doc.") }, onClick = { showMoreMenu = false; showSplitDialog = true })
                            }
                            DropdownMenuItem(
                                leadingIcon = { Icon(if (document.isVaultLocked) Icons.Default.LockOpen else Icons.Default.Lock, contentDescription = null) },
                                text = { Text(if (document.isVaultLocked) "Sacar de Carpeta Segura" else "Mover a Carpeta Segura") },
                                onClick = { showMoreMenu = false; onToggleVaultLock(!document.isVaultLocked) }
                            )
                            DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) }, text = { Text("Renombrar y etiquetas") }, onClick = { showMoreMenu = false; showRenameDialog = true })
                            DropdownMenuItem(leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) }, text = { Text("PDF con peso máximo…") }, onClick = { showMoreMenu = false; onReducePdf(document) })
                            DropdownMenuItem(leadingIcon = { Icon(Icons.AutoMirrored.Filled.BrandingWatermark, contentDescription = null) }, text = { Text("Marca de agua global") }, onClick = { showMoreMenu = false; showWatermarkDialog = true })
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                text = { Text("Mover documento a papelera", color = MaterialTheme.colorScheme.error) },
                                onClick = { showMoreMenu = false; showTrashDocConfirm = true }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (justSavedBanner) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Guardado. ¿Compartir o guardar una copia?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                IconButton(onClick = onConsumeJustSavedBanner, modifier = Modifier.size(24.dp)) { Icon(Icons.Default.Close, contentDescription = "Cerrar") }
                            }
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip(onClick = { onConsumeJustSavedBanner(); shareDocumentInFormat(ExportFormat.PDF) }, leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("Compartir PDF") })
                                AssistChip(onClick = { onConsumeJustSavedBanner(); shareDocumentInFormat(ExportFormat.JPG) }, leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("Compartir JPG") })
                                if (!document.isVaultLocked) {
                                    AssistChip(onClick = { onConsumeJustSavedBanner(); saveCopyToDeviceFolder(ExportFormat.JPG) }, leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("Guardar Imagen") })
                                    AssistChip(onClick = { onConsumeJustSavedBanner(); saveCopyToDeviceFolder(ExportFormat.PDF) }, leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("Guardar Documento") })
                                }
                                AssistChip(onClick = { onConsumeJustSavedBanner(); showShareSheet = true }, leadingIcon = { Icon(Icons.Default.MoreHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("Más opciones") })
                            }
                        }
                    }
                }

                val hasCurrentOcr = currentPage?.effectiveOcrText?.isNotBlank() == true
                if (document.isVaultLocked || document.tags.isNotEmpty() || document.watermark != null || hasCurrentOcr) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (document.isVaultLocked) AssistChip(onClick = { onToggleVaultLock(false) }, leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("Carpeta Segura AES-256") })
                        if (hasCurrentOcr) AssistChip(onClick = { onOpenOcr(currentPage) }, leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("OCR listo") })
                        document.watermark?.let { wm -> AssistChip(onClick = { showWatermarkDialog = true }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.BrandingWatermark, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text("Marca: ${wm.text}") }) }
                        document.tags.forEach { tag -> AssistChip(onClick = { showRenameDialog = true }, label = { Text("#$tag") }) }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
                    if (document.pages.isNotEmpty()) {
                        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { index ->
                            PagePreviewCard(document.pages[index], document.updatedAt, document.isVaultLocked, repository, Modifier.fillMaxSize().padding(10.dp))
                        }
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), tonalElevation = 3.dp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)) {
                            Text("Página ${currentPageIndex + 1} de ${document.pages.size}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                    }
                }

                if (document.pages.size > 1) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column {
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Páginas (${document.pages.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(enabled = currentPageIndex > 0, onClick = { val t = currentPageIndex - 1; repository.movePage(document.id, currentPageIndex, t); scope.launch { pagerState.animateScrollToPage(t) } }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Izquierda")
                                    }
                                    IconButton(enabled = currentPageIndex < document.pages.lastIndex, onClick = { val t = currentPageIndex + 1; repository.movePage(document.id, currentPageIndex, t); scope.launch { pagerState.animateScrollToPage(t) } }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Derecha")
                                    }
                                }
                            }
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(document.pages, key = { _, p -> p.id }) { idx, pg ->
                                    PageThumbnailTile(idx, pg, document.updatedAt, document.isVaultLocked, repository, idx == currentPageIndex) { scope.launch { pagerState.animateScrollToPage(idx) } }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        DetailBottomAction(Icons.Default.Tune, "Editar", currentPage != null && !isBusy && !document.isVaultLocked) { currentPage?.let(onEditPage) }
                        DetailBottomAction(Icons.Default.Draw, "Anotar", currentPage != null && !isBusy && !document.isVaultLocked) { currentPage?.let(onAnnotatePage) }
                        DetailBottomAction(Icons.Default.DocumentScanner, "OCR", currentPage != null && !isBusy, if (hasCurrentOcr) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) { onOpenOcr(currentPage) }
                        DetailBottomAction(Icons.Default.Add, "Agregar", !isBusy && !document.isVaultLocked, onClick = onAddPages)
                        DetailBottomAction(Icons.Default.Share, "Compartir", document.pages.isNotEmpty() && !isBusy, MaterialTheme.colorScheme.primary) { showShareSheet = true }
                        DetailBottomAction(Icons.Default.Delete, "Borrar", currentPage != null && !isBusy, MaterialTheme.colorScheme.error) { showDeletePageConfirm = true }
                    }
                }
            }

            if (isBusy) {
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Card(shape = RoundedCornerShape(16.dp)) {
                        Row(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text(busyLabel.ifBlank { "Procesando..." }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }

    aiSuggestion?.let { suggestion ->
        AlertDialog(
            onDismissRequest = { aiSuggestion = null },
            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
            title = { Text("Sugerencia IA (${suggestion.category.displayName})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Título: ${suggestion.suggestedTitle}", fontWeight = FontWeight.SemiBold)
                    Text("Carpeta: ${suggestion.suggestedFolder}")
                    Text("Etiquetas: ${suggestion.suggestedTags.joinToString(" ") { "#$it" }}")
                }
            },
            confirmButton = {
                Button(onClick = {
                    repository.renameAndTag(document.id, suggestion.suggestedTitle, suggestion.suggestedFolder, suggestion.suggestedTags)
                    aiSuggestion = null; scope.launch { snackbarHostState.showSnackbar("Metadatos aplicados con IA") }
                }) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { aiSuggestion = null }) { Text("Cancelar") } }
        )
    }

    if (showSplitDialog) {
        SplitPagesFullScreenDialog(
            document = document,
            onDismiss = { showSplitDialog = false },
            onConfirm = { selectedPageIds, newTitle ->
                showSplitDialog = false
                scope.launch {
                    isBusy = true; busyLabel = "Extrayendo ${selectedPageIds.size} página(s)..."
                    val created = repository.splitPagesToNewDocument(document.id, selectedPageIds, newTitle)
                    isBusy = false
                    if (created != null) { snackbarHostState.showSnackbar("Creado «${created.title}»"); onOpenDocument(created.id) }
                    else snackbarHostState.showSnackbar("No se pudieron extraer las páginas")
                }
            }
        )
    }

    if (showRenameDialog) {
        RenameAndTagFullScreenDialog(
            initialTitle = document.title, initialFolder = document.folder, initialTags = document.tags,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newTitle, newFolder, newTags -> repository.renameAndTag(document.id, newTitle, newFolder, newTags); showRenameDialog = false }
        )
    }

    if (showWatermarkDialog) {
        GlobalWatermarkFullScreenDialog(
            initial = document.watermark ?: WatermarkConfig(text = "CONFIDENCIAL"),
            hasExisting = document.watermark != null,
            onApply = { cfg ->
                showWatermarkDialog = false
                scope.launch {
                    isBusy = true; busyLabel = "Aplicando marca de agua..."
                    repository.setDocumentWatermark(document.id, cfg)
                    isBusy = false; snackbarHostState.showSnackbar("Marca de agua actualizada")
                }
            },
            onRemove = {
                showWatermarkDialog = false
                scope.launch {
                    isBusy = true; busyLabel = "Quitando marca de agua..."
                    repository.setDocumentWatermark(document.id, null)
                    isBusy = false; snackbarHostState.showSnackbar("Marca de agua eliminada")
                }
            },
            onDismiss = { showWatermarkDialog = false }
        )
    }

    if (showExportSheet) {
        ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!document.isVaultLocked) {
                    Text("Guardar copia en el teléfono", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Imágenes → Galería (Pictures/PapiroScan)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP).forEach { imgFmt ->
                            AssistChip(onClick = { showExportSheet = false; saveCopyToDeviceFolder(imgFmt) }, leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text(".${imgFmt.extension.uppercase()}") })
                        }
                    }
                    Text("Documentos → Explorador (Documents/PapiroScan)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(ExportFormat.PDF, ExportFormat.COMPACT_PDF, ExportFormat.DOCX, ExportFormat.XLSX, ExportFormat.PPTX)) { docFmt ->
                            AssistChip(onClick = { showExportSheet = false; saveCopyToDeviceFolder(docFmt) }, leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) }, label = { Text(".${docFmt.extension.uppercase()}") })
                        }
                    }
                } else {
                    Text("Los documentos de la Carpeta Segura no se guardan fuera de la app. Usa Compartir.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (showShareSheet) {
        ModalBottomSheet(onDismissRequest = { showShareSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Compartir", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("WhatsApp, Gmail, Outlook, Bluetooth, Drive, Quick Share… aparecen en el siguiente paso.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                ShareOptionRow(Icons.Default.PictureAsPdf, "PDF", "Calidad original · ${document.pages.size} página(s)") { showShareSheet = false; shareDocumentInFormat(ExportFormat.PDF) }
                ShareOptionRow(Icons.Default.PictureAsPdf, "PDF ligero", "Pesa mucho menos: ideal para WhatsApp y correo") { showShareSheet = false; shareDocumentInFormat(ExportFormat.COMPACT_PDF) }
                ShareOptionRow(Icons.Default.Image, "Imágenes JPG", "Una imagen por página") { showShareSheet = false; shareDocumentInFormat(ExportFormat.JPG) }
                ShareOptionRow(Icons.AutoMirrored.Filled.ShortText, "Solo el texto", "El texto reconocido, para pegarlo en un chat o correo") { showShareSheet = false; shareRecognizedText() }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text("Otros formatos", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(
                    ExportFormat.SEARCHABLE_PDF, ExportFormat.ENCRYPTED_PDF, ExportFormat.PDFA, ExportFormat.DOCX, ExportFormat.XLSX,
                    ExportFormat.PPTX, ExportFormat.TXT, ExportFormat.RTF, ExportFormat.CSV, ExportFormat.PNG, ExportFormat.WEBP
                ).forEach { format ->
                    val supportingText = when (format) {
                        ExportFormat.SEARCHABLE_PDF -> "PDF con texto seleccionable y buscable (OCR)"
                        ExportFormat.PDFA -> "Estándar PDF/A-2b para archivo a largo plazo"
                        ExportFormat.ENCRYPTED_PDF -> "PDF con contraseña y permisos"
                        ExportFormat.PNG, ExportFormat.WEBP -> "${document.pages.size} imagen(es) .${format.extension}"
                        ExportFormat.TXT, ExportFormat.RTF, ExportFormat.DOCX -> "Documento de texto editable .${format.extension}"
                        ExportFormat.PPTX -> "Presentación (1 diapositiva por página) .pptx"
                        else -> "Tablas y texto reconocido .${format.extension}"
                    }
                    val iconVector = when (format) {
                        ExportFormat.SEARCHABLE_PDF, ExportFormat.PDFA -> Icons.Default.PictureAsPdf
                        ExportFormat.ENCRYPTED_PDF -> Icons.Default.Lock
                        ExportFormat.PNG, ExportFormat.WEBP -> Icons.Default.Image
                        ExportFormat.PPTX -> Icons.Default.Slideshow
                        ExportFormat.CSV, ExportFormat.XLSX -> Icons.Default.TableChart
                        else -> Icons.Default.Description
                    }
                    ShareOptionRow(iconVector, format.label, supportingText, emphasized = false) {
                        showShareSheet = false
                        if (format == ExportFormat.ENCRYPTED_PDF) showPdfPasswordDialog = true else shareDocumentInFormat(format)
                    }
                }
            }
        }
    }

    if (showPdfPasswordDialog) {
        PdfPasswordFullScreenDialog(
            onDismiss = { showPdfPasswordDialog = false },
            onConfirm = { options ->
                showPdfPasswordDialog = false
                scope.launch {
                    isBusy = true; busyLabel = "Cifrando PDF..."
                    val uris = runCatching { repository.exportEncryptedPdf(document, options) }.getOrElse { emptyList() }
                    isBusy = false
                    if (uris.isEmpty()) snackbarHostState.showSnackbar("No se pudo generar el PDF cifrado")
                    else {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = ExportFormat.ENCRYPTED_PDF.mimeType; putExtra(Intent.EXTRA_STREAM, uris.first()); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Compartir PDF protegido"))
                    }
                }
            }
        )
    }

    if (showDeletePageConfirm && currentPage != null) {
        AlertDialog(
            onDismissRequest = { showDeletePageConfirm = false },
            title = { Text(if (document.pages.size <= 1) "Mover a la Papelera" else "Mover página ${currentPageIndex + 1} a la Papelera") },
            text = {
                Text(
                    if (document.pages.size <= 1) "\"${document.title}\" irá a la Papelera. Podrás restaurarlo desde allí."
                    else "La página irá a la Papelera como un documento aparte. Podrás restaurarla desde allí."
                )
            },
            confirmButton = {
                TextButton(onClick = { showDeletePageConfirm = false; val wasLast = document.pages.size <= 1; repository.trashPage(document.id, currentPage.id); if (wasLast) safeBack() }) {
                    Text("Mover", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeletePageConfirm = false }) { Text("Cancelar") } }
        )
    }

    if (showCardPrintDialog) {
        AlertDialog(
            onDismissRequest = { showCardPrintDialog = false },
            icon = { Icon(Icons.Default.Badge, contentDescription = null) },
            title = { Text("Cédula / tarjeta para imprimir") },
            text = {
                Text("Se imprime a la medida exacta de la tarjeta (85,6 × 54 mm) en la parte de arriba de la hoja. " +
                    "Si escaneaste frente y reverso, salen los dos en la misma hoja. En la impresora elige \"Tamaño real\" o escala 100 %; " +
                    "también puedes elegir \"Guardar como PDF\".")
            },
            confirmButton = {
                TextButton(onClick = {
                    showCardPrintDialog = false
                    runCatching { DocumentPrintHelper.printDocument(context, document, repository, cardScale = 1f) }
                        .onFailure { err -> scope.launch { snackbarHostState.showSnackbar(err.message ?: "No se pudo imprimir") } }
                }) { Text("Tamaño real") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCardPrintDialog = false
                    runCatching { DocumentPrintHelper.printDocument(context, document, repository, cardScale = 1.5f) }
                        .onFailure { err -> scope.launch { snackbarHostState.showSnackbar(err.message ?: "No se pudo imprimir") } }
                }) { Text("Ampliada 150 %") }
            }
        )
    }

    if (showTrashDocConfirm) {
        AlertDialog(
            onDismissRequest = { showTrashDocConfirm = false },
            title = { Text("Mover a papelera") },
            text = { Text("Podrás restaurar \"${document.title}\" desde la pestaña Papelera.") },
            confirmButton = {
                TextButton(onClick = { showTrashDocConfirm = false; repository.moveToTrash(document.id); safeBack() }) {
                    Text("Mover", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showTrashDocConfirm = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun FullScreenFormDialog(
    title: String,
    confirmLabel: String,
    confirmEnabled: Boolean = true,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cerrar") }
                }
                HorizontalDivider()
                Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    content()
                }
                HorizontalDivider()
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (extraActionLabel != null && onExtraAction != null) {
                            TextButton(onClick = onExtraAction, modifier = Modifier.height(50.dp)) { Text(extraActionLabel, color = MaterialTheme.colorScheme.error) }
                        }
                        OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(50.dp)) { Text("Cancelar") }
                        Button(enabled = confirmEnabled, onClick = onConfirm, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1.3f).height(50.dp)) { Text(confirmLabel, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SplitPagesFullScreenDialog(document: ScannedDocument, onDismiss: () -> Unit, onConfirm: (Set<String>, String) -> Unit) {
    var selectedIds by remember { mutableStateOf(setOfNotNull(document.pages.firstOrNull()?.id)) }
    var newTitle by remember { mutableStateOf("${document.title} (Selección)") }
    FullScreenFormDialog(title = "Extraer páginas", confirmLabel = "Crear (${selectedIds.size})", confirmEnabled = selectedIds.isNotEmpty(), onDismiss = onDismiss, onConfirm = { onConfirm(selectedIds, newTitle) }) {
        OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, label = { Text("Nombre del nuevo documento") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        document.pages.forEachIndexed { idx, page ->
            val checked = page.id in selectedIds
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { selectedIds = if (checked) selectedIds - page.id else selectedIds + page.id }.padding(vertical = 6.dp)) {
                Checkbox(checked = checked, onCheckedChange = { isChecked -> selectedIds = if (isChecked) selectedIds + page.id else selectedIds - page.id })
                Text("Página ${idx + 1}", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun PdfPasswordFullScreenDialog(onDismiss: () -> Unit, onConfirm: (PdfProtectionOptions) -> Unit) {
    var password by remember { mutableStateOf("") }; var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }; var allowPrint by remember { mutableStateOf(true) }; var allowCopyText by remember { mutableStateOf(false) }
    val mismatch = confirmPassword.isNotEmpty() && password != confirmPassword
    val isValid = password.length >= 4 && password == confirmPassword

    FullScreenFormDialog(title = "PDF protegido con contraseña", confirmLabel = "Generar PDF", confirmEnabled = isValid, onDismiss = onDismiss, onConfirm = { onConfirm(PdfProtectionOptions(password, password, allowPrint, allowCopyText)) }) {
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text("Contraseña (mín. 4 caracteres)") }, singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { IconButton(onClick = { showPassword = !showPassword }) { Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "Mostrar") } },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = confirmPassword, onValueChange = { confirmPassword = it }, label = { Text("Confirmar contraseña") }, singleLine = true, isError = mismatch,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()
        )
        if (mismatch) Text("Las contraseñas no coinciden", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { allowPrint = !allowPrint }) { Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it }); Text("Permitir impresión") }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { allowCopyText = !allowCopyText }) { Checkbox(checked = allowCopyText, onCheckedChange = { allowCopyText = it }); Text("Permitir copiar texto") }
    }
}

@Composable
private fun RenameAndTagFullScreenDialog(initialTitle: String, initialFolder: String, initialTags: List<String>, onDismiss: () -> Unit, onConfirm: (String, String, List<String>) -> Unit) {
    var title by remember { mutableStateOf(initialTitle) }; var folder by remember { mutableStateOf(initialFolder) }; var tagsText by remember { mutableStateOf(initialTags.joinToString(", ")) }
    FullScreenFormDialog(title = "Detalles del documento", confirmLabel = "Guardar", onDismiss = onDismiss, onConfirm = { onConfirm(title.trim(), folder.trim(), tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()) }) {
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("Carpeta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = tagsText, onValueChange = { tagsText = it }, label = { Text("Etiquetas (separadas por coma)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun GlobalWatermarkFullScreenDialog(initial: WatermarkConfig, hasExisting: Boolean, onApply: (WatermarkConfig) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial.text) }; var opacity by remember { mutableFloatStateOf(initial.opacity) }
    var angle by remember { mutableFloatStateOf(initial.angleDeg) }; var colorArgb by remember { mutableLongStateOf(initial.colorArgb) }
    FullScreenFormDialog(
        title = "Marca de agua global", confirmLabel = "Aplicar a todo", confirmEnabled = text.isNotBlank(),
        extraActionLabel = if (hasExisting) "Quitar" else null, onExtraAction = if (hasExisting) onRemove else null,
        onDismiss = onDismiss, onConfirm = { onApply(WatermarkConfig(text.trim(), opacity, colorArgb, angle)) }
    ) {
        OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Texto en todas las páginas") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(listOf("CONFIDENCIAL", "BORRADOR", "COPIA FIEL", "PRIVADO")) { p -> FilterChip(selected = text == p, onClick = { text = p }, label = { Text(p) }) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(0xFF334155L, 0xFFDC2626L, 0xFF1D4ED8L).forEach { c ->
                val selected = colorArgb == c
                Box(
                    modifier = Modifier.size(32.dp).clip(CircleShape).background(Color(c)).border(if (selected) 2.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape).clickable { colorArgb = c },
                    contentAlignment = Alignment.Center
                ) { if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
        }
        Text("Opacidad: ${(opacity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.08f..0.60f)
        Text("Ángulo: ${angle.toInt()}°", style = MaterialTheme.typography.labelLarge)
        Slider(value = angle, onValueChange = { angle = it }, valueRange = -60f..60f)
    }
}

@Composable
private fun PagePreviewCard(page: ScannedPage, updatedAt: Long, isVaultLocked: Boolean, repository: DocumentRepository, modifier: Modifier = Modifier) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = page.processedImagePath, key2 = updatedAt, key3 = isVaultLocked) {
        value = repository.loadPageBitmap(page, maxDimension = 2400)?.asImageBitmap()
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val img = bmp
        if (img != null) ZoomableImage(bitmap = img, contentDescription = "Página escaneada", resetKey = "${page.id}_${updatedAt}_${isVaultLocked}", modifier = Modifier.fillMaxSize())
        else CircularProgressIndicator()
    }
}

@Composable
private fun PageThumbnailTile(index: Int, page: ScannedPage, updatedAt: Long, isVaultLocked: Boolean, repository: DocumentRepository, selected: Boolean, onClick: () -> Unit) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, key1 = page.processedImagePath, key2 = updatedAt, key3 = isVaultLocked) {
        value = repository.loadPageBitmap(page, maxDimension = 260)?.asImageBitmap()
    }
    Box(
        modifier = Modifier.size(width = 58.dp, height = 74.dp).clip(RoundedCornerShape(8.dp))
            .border(if (selected) 2.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        thumb?.let { Image(bitmap = it, contentDescription = "Página ${index + 1}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.68f)).padding(horizontal = 4.dp, vertical = 1.dp)) {
            Text("${index + 1}", style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun DetailBottomAction(icon: ImageVector, label: String, enabled: Boolean, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    Column(modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(icon, contentDescription = label, tint = if (enabled) tint else tint.copy(alpha = 0.38f), modifier = Modifier.size(21.dp))
        Text(label, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

@Composable
private fun ShareOptionRow(icon: ImageVector, title: String, subtitle: String, emphasized: Boolean = true, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null, tint = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
    )
}
