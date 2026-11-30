package com.papiroscan.app.features.ocr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.ai.LocalDocumentIntelligence
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.ScannedDocument
import com.papiroscan.app.core.data.ScannedPage
import com.papiroscan.app.core.ocr.DocumentTranslator
import com.papiroscan.app.core.ocr.OcrEngineMode
import com.papiroscan.app.core.ocr.OcrLineBox
import com.papiroscan.app.core.ocr.OcrPageResult
import com.papiroscan.app.core.ocr.OcrTable
import com.papiroscan.app.core.ocr.PaddleModelFileType
import com.papiroscan.app.core.ocr.PaddleOnnxOcrEngine
import com.papiroscan.app.core.ocr.StructuredField
import com.papiroscan.app.core.ui.components.ZoomableBox
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrInspectorScreen(
    document: ScannedDocument,
    initialPageId: String? = null,
    repository: DocumentRepository,
    offlineOnlyMode: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val ocrEngine = remember(context) { PaddleOnnxOcrEngine(context) }
    val translator = remember(context) { DocumentTranslator(context) }

    DisposableEffect(ocrEngine) {
        onDispose { ocrEngine.close() }
    }

    var modelStatus by remember { mutableStateOf(ocrEngine.getModelStatus()) }
    var selectedMode by remember { mutableStateOf(OcrEngineMode.AUTO) }
    var selectedPageIndex by remember(document.pages.size) {
        val initialIdx = initialPageId?.let { id ->
            document.pages.indexOfFirst { it.id == id }
        } ?: 0
        mutableIntStateOf(initialIdx.coerceIn(0, (document.pages.size - 1).coerceAtLeast(0)))
    }

    val currentPage: ScannedPage? = document.pages.getOrNull(selectedPageIndex)
    val currentOcr: OcrPageResult? = currentPage?.ocrResult
    val effectiveText: String = currentPage?.effectiveOcrText.orEmpty()

    var activeTab by remember { mutableIntStateOf(0) }
    var isProcessingOcr by remember { mutableStateOf(false) }
    var ocrProgressText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var showOverlayPreview by remember { mutableStateOf(true) }
    var isEditingText by remember { mutableStateOf(false) }
    var editableText by remember(currentPage?.id, effectiveText) { mutableStateOf(effectiveText) }
    var showModelsDialog by remember { mutableStateOf(false) }

    var targetLang by remember { mutableStateOf("es") }
    var translatedText by remember(currentPage?.id) { mutableStateOf("") }
    var translationSourceUsed by remember(currentPage?.id) { mutableStateOf("") }
    var isTranslating by remember { mutableStateOf(false) }
    var translationError by remember { mutableStateOf<String?>(null) }
    var downloadedLangs by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(activeTab) {
        if (activeTab == 3) {
            downloadedLangs = translator.getDownloadedLanguageCodes()
        }
    }

    var pendingImportType by remember { mutableStateOf(PaddleModelFileType.DET) }
    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = ocrEngine.importModelFile(uri, pendingImportType)
                modelStatus = ocrEngine.getModelStatus()
                res.onSuccess {
                    Toast.makeText(context, "${pendingImportType.fileName} importado", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Error al importar modelo", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val pageBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = currentPage?.processedImagePath,
        key2 = document.updatedAt,
        key3 = document.isVaultLocked
    ) {
        value = currentPage?.let { page ->
            repository.loadPageBitmap(page, maxDimension = 1800)
        }
    }

    fun runCurrentPageOcr() {
        val page = currentPage ?: return
        isProcessingOcr = true
        ocrProgressText = "Analizando página ${selectedPageIndex + 1}..."
        scope.launch {
            runCatching {
                repository.runOcrOnPage(document.id, page.id, ocrEngine, selectedMode)
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Error al ejecutar OCR", Toast.LENGTH_LONG).show()
            }
            isProcessingOcr = false
            ocrProgressText = ""
        }
    }

    fun runAllPagesOcr() {
        isProcessingOcr = true
        ocrProgressText = "Analizando ${document.pages.size} página(s)..."
        scope.launch {
            runCatching {
                repository.runOcrOnDocument(
                    docId = document.id,
                    engine = ocrEngine,
                    mode = selectedMode,
                    onlyMissingPages = false
                )
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Error al ejecutar OCR", Toast.LENGTH_LONG).show()
            }
            isProcessingOcr = false
            ocrProgressText = ""
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Inspector OCR",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = document.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = { showModelsDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = "Modelos PaddleOCR ONNX",
                            tint = if (modelStatus.isReady) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(
                        enabled = !isProcessingOcr && currentPage != null,
                        onClick = { runCurrentPageOcr() }
                    ) {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = "Ejecutar OCR")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isProcessingOcr) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (ocrProgressText.isNotBlank()) {
                    Text(
                        text = ocrProgressText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

            if (document.pages.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(document.pages, key = { _, p -> p.id }) { idx, page ->
                        val matchCount = if (searchQuery.isBlank()) 0 else {
                            countOccurrences(page.effectiveOcrText, searchQuery)
                        }
                        val label = buildString {
                            append("Pág ${idx + 1}")
                            if (matchCount > 0) append(" ($matchCount)")
                        }
                        FilterChip(
                            selected = idx == selectedPageIndex,
                            onClick = {
                                selectedPageIndex = idx
                                isEditingText = false
                            },
                            label = { Text(label) }
                        )
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(OcrEngineMode.entries) { mode ->
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = { selectedMode = mode },
                        label = {
                            Text(
                                text = when (mode) {
                                    OcrEngineMode.AUTO -> "Auto"
                                    OcrEngineMode.PADDLE_ONNX -> if (modelStatus.isReady) "Paddle ONNX" else "Paddle (Faltan)"
                                    OcrEngineMode.MLKIT_OFFLINE -> "ML Kit Offline"
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
                item {
                    AssistChip(
                        onClick = { if (!isProcessingOcr) runAllPagesOcr() },
                        label = { Text("OCR Todas", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar texto en el documento...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )

            val tabTitles = listOf(
                "Texto",
                "Tablas (${currentOcr?.tables?.size ?: 0})",
                "Datos (${currentOcr?.structuredFields?.size ?: 0})",
                "Traducir",
                "IA"
            )
            PrimaryTabRow(selectedTabIndex = activeTab) {
                tabTitles.forEachIndexed { idx, title ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        text = {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        icon = {
                            Icon(
                                imageVector = when (idx) {
                                    0 -> Icons.Rounded.TextFields
                                    1 -> Icons.Rounded.TableChart
                                    2 -> Icons.Rounded.DataObject
                                    3 -> Icons.Rounded.Translate
                                    else -> Icons.Rounded.AutoAwesome
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }

            when (activeTab) {
                0 -> OcrTextTabContent(
                    pageId = currentPage?.id,
                    pageBitmap = pageBitmap,
                    ocrResult = currentOcr,
                    effectiveText = effectiveText,
                    searchQuery = searchQuery,
                    showOverlayPreview = showOverlayPreview,
                    isEditingText = isEditingText,
                    editableText = editableText,
                    isProcessing = isProcessingOcr,
                    onTogglePreview = { showOverlayPreview = !showOverlayPreview },
                    onRunOcr = { runCurrentPageOcr() },
                    onStartEdit = {
                        editableText = effectiveText
                        isEditingText = true
                    },
                    onCancelEdit = { isEditingText = false },
                    onEditableChange = { editableText = it },
                    onSaveEditedText = {
                        val page = currentPage ?: return@OcrTextTabContent
                        scope.launch {
                            repository.updatePageOcrText(document.id, page.id, editableText)
                            isEditingText = false
                            Toast.makeText(context, "Texto OCR guardado", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onCopyAll = {
                        copyToClipboard(context, "Texto OCR", effectiveText)
                    }
                )

                1 -> OcrTablesTabContent(
                    tables = currentOcr?.tables.orEmpty(),
                    hasOcrResult = currentOcr != null,
                    onRunOcr = { runCurrentPageOcr() },
                    onCopyCsv = { csv -> copyToClipboard(context, "Tabla CSV", csv) }
                )

                2 -> OcrStructuredFieldsTabContent(
                    fields = currentOcr?.structuredFields.orEmpty(),
                    hasOcrResult = currentOcr != null,
                    onRunOcr = { runCurrentPageOcr() },
                    onCopyField = { field ->
                        copyToClipboard(context, field.label, field.value)
                    }
                )

                3 -> OcrTranslateTabContent(
                    sourceText = effectiveText,
                    detectedLanguage = currentOcr?.detectedLanguage ?: "und",
                    targetLang = targetLang,
                    downloadedLangs = downloadedLangs,
                    offlineOnlyMode = offlineOnlyMode,
                    isTranslating = isTranslating,
                    translatedText = translatedText,
                    translationSourceUsed = translationSourceUsed,
                    translationError = translationError,
                    onSelectTargetLang = { targetLang = it },
                    onDownloadLang = { lang ->
                        isTranslating = true
                        translationError = null
                        scope.launch {
                            val res = translator.downloadLanguageModel(lang, offlineOnlyMode)
                            downloadedLangs = translator.getDownloadedLanguageCodes()
                            isTranslating = false
                            res.onSuccess {
                                Toast.makeText(
                                    context,
                                    "Paquete ${DocumentTranslator.languageDisplayName(lang)} descargado",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                translationError = err.message
                            }
                        }
                    },
                    onTranslate = {
                        if (effectiveText.isBlank()) {
                            translationError = "Primero extrae el texto OCR de esta página."
                            return@OcrTranslateTabContent
                        }
                        isTranslating = true
                        translationError = null
                        scope.launch {
                            runCatching {
                                translator.translateDocumentText(
                                    text = effectiveText,
                                    targetLanguage = targetLang,
                                    sourceLanguage = currentOcr?.detectedLanguage,
                                    offlineOnlyMode = offlineOnlyMode
                                )
                            }.onSuccess { result ->
                                translatedText = result.translatedText
                                translationSourceUsed = result.sourceLanguage
                                downloadedLangs = translator.getDownloadedLanguageCodes()
                            }.onFailure { err ->
                                translationError = err.message ?: "Error al traducir"
                            }
                            isTranslating = false
                        }
                    },
                    onCopyTranslation = {
                        copyToClipboard(context, "Traducción", translatedText)
                    }
                )

                4 -> OcrAiSummaryTabContent(
                    document = document,
                    isProcessing = isProcessingOcr,
                    onRunAllOcr = { runAllPagesOcr() },
                    onApplyMetadata = { title, folder, tags ->
                        repository.renameAndTag(document.id, title, folder, tags)
                        Toast.makeText(context, "Organizado en «$folder»", Toast.LENGTH_SHORT).show()
                    },
                    onCopySummary = { summaryText ->
                        copyToClipboard(context, "Resumen IA", summaryText)
                    }
                )
            }
        }
    }

    if (showModelsDialog) {
        AlertDialog(
            onDismissRequest = { showModelsDialog = false },
            title = { Text("Modelos PaddleOCR ONNX") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Puedes usar el motor offline integrado (ML Kit) o importar los 3 archivos de PaddleOCR (.onnx + diccionario) para máxima precisión local.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ModelStatusRow(
                        label = "Detección (det.onnx)",
                        ready = modelStatus.hasDetModel,
                        onImport = {
                            pendingImportType = PaddleModelFileType.DET
                            modelPickerLauncher.launch(arrayOf("*/*"))
                        }
                    )
                    ModelStatusRow(
                        label = "Reconocimiento (rec.onnx)",
                        ready = modelStatus.hasRecModel,
                        onImport = {
                            pendingImportType = PaddleModelFileType.REC
                            modelPickerLauncher.launch(arrayOf("*/*"))
                        }
                    )
                    ModelStatusRow(
                        label = "Diccionario (dict.txt)",
                        ready = modelStatus.hasDictFile,
                        onImport = {
                            pendingImportType = PaddleModelFileType.DICT
                            modelPickerLauncher.launch(arrayOf("text/plain", "*/*"))
                        }
                    )
                    if (modelStatus.hasDetModel || modelStatus.hasRecModel || modelStatus.hasDictFile) {
                        OutlinedButton(
                            onClick = {
                                ocrEngine.clearImportedModels()
                                modelStatus = ocrEngine.getModelStatus()
                                Toast.makeText(context, "Modelos importados eliminados", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Limpiar modelos importados")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelsDialog = false }) {
                    Text("Cerrar")
                }
            }
        )
    }
}

@Composable
private fun OcrAiSummaryTabContent(
    document: ScannedDocument,
    isProcessing: Boolean,
    onRunAllOcr: () -> Unit,
    onApplyMetadata: (title: String, folder: String, tags: List<String>) -> Unit,
    onCopySummary: (String) -> Unit
) {
    val allText = remember(document) {
        document.pages.joinToString("\n\n") { it.effectiveOcrText }.trim()
    }
    val summary = remember(allText) {
        LocalDocumentIntelligence.summarizeText(allText, maxSentences = 5)
    }
    val suggestion = remember(document, allText) {
        LocalDocumentIntelligence.classifyAndSuggestMetadata(document)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (allText.isBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Primero extrae el texto OCR del documento para generar un resumen y clasificación automática.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(enabled = !isProcessing, onClick = onRunAllOcr) {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Analizar documento completo")
                    }
                }
            }
            return
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Clasificación inteligente: ${suggestion.category.displayName}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Título sugerido: ${suggestion.suggestedTitle}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Carpeta: ${suggestion.suggestedFolder} • Etiquetas: ${suggestion.suggestedTags.joinToString(" ") { "#$it" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        onApplyMetadata(
                            suggestion.suggestedTitle,
                            suggestion.suggestedFolder,
                            suggestion.suggestedTags
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Aplicar título y etiquetas IA")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Puntos clave del documento",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${summary.wordCount} palabras • ~${summary.estimatedReadMinutes} min lectura",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (summary.keyPoints.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                onCopySummary(summary.keyPoints.joinToString("\n• ", prefix = "• "))
                            }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar resumen")
                        }
                    }
                }

                if (summary.keyPoints.isEmpty()) {
                    Text(
                        text = "Texto demasiado corto para resumir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            summary.keyPoints.forEach { point ->
                                Text(
                                    text = "• $point",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                if (summary.keywords.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Palabras clave",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(summary.keywords) { kw ->
                            AssistChip(onClick = {}, label = { Text(kw) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrTextTabContent(
    pageId: String?,
    pageBitmap: Bitmap?,
    ocrResult: OcrPageResult?,
    effectiveText: String,
    searchQuery: String,
    showOverlayPreview: Boolean,
    isEditingText: Boolean,
    editableText: String,
    isProcessing: Boolean,
    onTogglePreview: () -> Unit,
    onRunOcr: () -> Unit,
    onStartEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onEditableChange: (String) -> Unit,
    onSaveEditedText: () -> Unit,
    onCopyAll: () -> Unit
) {
    val lines = ocrResult?.lines.orEmpty()
    val matchCount = if (searchQuery.isBlank()) 0 else countOccurrences(effectiveText, searchQuery)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val engineLabel = ocrResult?.engineUsed?.takeIf { it.isNotBlank() } ?: "Sin analizar aún"
                Text(
                    text = "Motor: $engineLabel",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium
                )
                if (ocrResult != null) {
                    val lang = DocumentTranslator.languageDisplayName(ocrResult.detectedLanguage)
                    val hwNote = if (ocrResult.hasHandwritingDetected) " • Posible manuscrito" else ""
                    Text(
                        text = "${lines.size} líneas • Idioma: $lang$hwNote",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onTogglePreview) {
                    Icon(
                        imageVector = if (showOverlayPreview) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "Mostrar u ocultar vista previa"
                    )
                }
                if (effectiveText.isNotBlank()) {
                    IconButton(onClick = onCopyAll) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar todo")
                    }
                    if (!isEditingText) {
                        IconButton(onClick = onStartEdit) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Editar texto")
                        }
                    }
                }
            }
        }

        if (showOverlayPreview && pageBitmap != null) {
            val aspect = (pageBitmap.width.toFloat() / pageBitmap.height.coerceAtLeast(1)).coerceIn(0.45f, 1.8f)
            ZoomableBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                contentDescriptionText = "Vista previa OCR (pellizca o toca dos veces para zoom)",
                resetKey = pageId
            ) {
                Box(
                    modifier = Modifier.aspectRatio(aspect)
                ) {
                    Image(
                        bitmap = pageBitmap.asImageBitmap(),
                        contentDescription = "Vista previa OCR",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (lines.isNotEmpty()) {
                        OcrBoxesOverlay(
                            lines = lines,
                            searchQuery = searchQuery,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        if (searchQuery.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (matchCount > 0) {
                        "$matchCount coincidencia(s) en esta página"
                    } else {
                        "Sin coincidencias en esta página"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        if (effectiveText.isBlank() && !isEditingText) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Esta página aún no tiene texto OCR extraído.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        enabled = !isProcessing,
                        onClick = onRunOcr
                    ) {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Extraer texto ahora")
                    }
                }
            }
        } else if (isEditingText) {
            OutlinedTextField(
                value = editableText,
                onValueChange = onEditableChange,
                label = { Text("Editar texto reconocido") },
                minLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCancelEdit,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancelar")
                }
                Button(
                    onClick = onSaveEditedText,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Guardar")
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            ) {
                SelectionContainer {
                    Text(
                        text = buildHighlightedText(effectiveText, searchQuery),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OcrBoxesOverlay(
    lines: List<OcrLineBox>,
    searchQuery: String,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        for (line in lines) {
            val isMatch = searchQuery.isNotBlank() && line.text.contains(searchQuery, ignoreCase = true)
            val color = when {
                isMatch -> Color(0xFFFFB300)
                line.isHandwrittenSuspect -> Color(0xFFE65100)
                else -> primaryColor
            }
            val fillAlpha = when {
                isMatch -> 0.34f
                line.isHandwrittenSuspect -> 0.14f
                else -> 0.08f
            }
            val left = line.left * w
            val top = line.top * h
            val boxW = ((line.right - line.left) * w).coerceAtLeast(2f)
            val boxH = ((line.bottom - line.top) * h).coerceAtLeast(2f)

            drawRect(
                color = color.copy(alpha = fillAlpha),
                topLeft = Offset(left, top),
                size = Size(boxW, boxH)
            )
            drawRect(
                color = color.copy(alpha = if (isMatch) 0.95f else 0.55f),
                topLeft = Offset(left, top),
                size = Size(boxW, boxH),
                style = Stroke(width = if (isMatch) 3f else 1.5f)
            )
        }
    }
}

@Composable
private fun OcrTablesTabContent(
    tables: List<OcrTable>,
    hasOcrResult: Boolean,
    onRunOcr: () -> Unit,
    onCopyCsv: (String) -> Unit
) {
    if (tables.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (hasOcrResult) {
                        "No se detectaron tablas estructuradas en esta página."
                    } else {
                        "Ejecuta el análisis OCR para detectar tablas automáticamente."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!hasOcrResult) {
                    Button(onClick = onRunOcr) {
                        Text("Analizar página")
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(tables, key = { _, t -> t.id }) { idx, table ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tabla ${idx + 1} (${table.rowCount}×${table.colCount}) • ${if (table.hasGridLines) "Con bordes" else "Columnas"}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(
                            onClick = {
                                val csv = table.rows.joinToString("\n") { row ->
                                    row.joinToString(",") { cell -> "\"${cell.replace("\"", "\"\"")}\"" }
                                }
                                onCopyCsv(csv)
                            }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copiar CSV")
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Column(
                            modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            val cols = table.colCount.coerceAtLeast(1)
                            table.rows.forEachIndexed { rIdx, row ->
                                Row(
                                    modifier = Modifier.background(
                                        if (rIdx == 0) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                ) {
                                    for (c in 0 until cols) {
                                        Box(
                                            modifier = Modifier
                                                .width(120.dp)
                                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                                .padding(8.dp)
                                        ) {
                                            Text(
                                                text = row.getOrElse(c) { "" },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrStructuredFieldsTabContent(
    fields: List<StructuredField>,
    hasOcrResult: Boolean,
    onRunOcr: () -> Unit,
    onCopyField: (StructuredField) -> Unit
) {
    if (fields.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (hasOcrResult) {
                        "No se encontraron fechas, montos, facturas, correos o teléfonos en esta página."
                    } else {
                        "Ejecuta el análisis OCR para extraer datos estructurados."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!hasOcrResult) {
                    Button(onClick = onRunOcr) {
                        Text("Analizar página")
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(fields) { field ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCopyField(field) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${field.type.label} • ${field.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = field.value,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    IconButton(onClick = { onCopyField(field) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar valor")
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrTranslateTabContent(
    sourceText: String,
    detectedLanguage: String,
    targetLang: String,
    downloadedLangs: Set<String>,
    offlineOnlyMode: Boolean,
    isTranslating: Boolean,
    translatedText: String,
    translationSourceUsed: String,
    translationError: String?,
    onSelectTargetLang: (String) -> Unit,
    onDownloadLang: (String) -> Unit,
    onTranslate: () -> Unit,
    onCopyTranslation: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Idioma detectado: ${DocumentTranslator.languageDisplayName(detectedLanguage)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (offlineOnlyMode) {
                        "Modo 100% offline activo: solo usa paquetes ya descargados en este dispositivo."
                    } else {
                        "Modo híbrido: puede descargar paquetes de idioma la primera vez y luego traducir sin internet."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = "Idioma destino",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DocumentTranslator.supportedLanguages, key = { it.code }) { lang ->
                val isDownloaded = lang.code in downloadedLangs
                FilterChip(
                    selected = targetLang == lang.code,
                    onClick = { onSelectTargetLang(lang.code) },
                    label = {
                        Text(if (isDownloaded) "${lang.displayName} ✓" else lang.displayName)
                    }
                )
            }
        }

        val targetReady = targetLang in downloadedLangs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!targetReady && !offlineOnlyMode) {
                OutlinedButton(
                    enabled = !isTranslating,
                    onClick = { onDownloadLang(targetLang) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Descargar idioma")
                }
            }
            Button(
                enabled = !isTranslating && sourceText.isNotBlank(),
                onClick = onTranslate,
                modifier = Modifier.weight(1f)
            ) {
                if (isTranslating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Rounded.Translate, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                Text("Traducir página")
            }
        }

        if (!translationError.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = translationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        if (translatedText.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${DocumentTranslator.languageDisplayName(translationSourceUsed)} → ${DocumentTranslator.languageDisplayName(targetLang)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(onClick = onCopyTranslation) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar traducción")
                        }
                    }
                    SelectionContainer {
                        Text(
                            text = translatedText,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelStatusRow(
    label: String,
    ready: Boolean,
    onImport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.UploadFile,
                contentDescription = null,
                tint = if (ready) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall
            )
        }
        TextButton(onClick = onImport) {
            Text(if (ready) "Reemplazar" else "Importar")
        }
    }
}

private fun buildHighlightedText(text: String, query: String): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var startIndex = 0
        while (startIndex < text.length) {
            val found = text.indexOf(query, startIndex = startIndex, ignoreCase = true)
            if (found < 0) break
            addStyle(
                style = SpanStyle(
                    background = Color(0xFFFFD54F),
                    color = Color(0xFF111827),
                    fontWeight = FontWeight.SemiBold
                ),
                start = found,
                end = found + query.length
            )
            startIndex = found + query.length
        }
    }
}

private fun countOccurrences(text: String, query: String): Int {
    if (text.isBlank() || query.isBlank()) return 0
    var count = 0
    var idx = 0
    while (idx < text.length) {
        val found = text.indexOf(query, startIndex = idx, ignoreCase = true)
        if (found < 0) break
        count++
        idx = found + query.length
    }
    return count
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    if (text.isBlank()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copiado al portapapeles", Toast.LENGTH_SHORT).show()
}
