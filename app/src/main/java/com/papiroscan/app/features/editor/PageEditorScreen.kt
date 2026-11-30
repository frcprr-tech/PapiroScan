package com.papiroscan.app.features.editor

import androidx.compose.material3.FilledIconButton
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WbAuto
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.papiroscan.app.core.cv.BookDewarper
import com.papiroscan.app.core.cv.DocumentProcessor
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.data.AnnotationRenderer
import com.papiroscan.app.core.data.DraftPage
import com.papiroscan.app.core.data.ExportFormat
import com.papiroscan.app.core.ui.components.ZoomableImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class EditorPanelTab(val label: String) {
    FILTERS("Filtros"),
    ADJUST("Ajustes")
}

private enum class PublicCopyCategory(val label: String) {
    IMAGE("Imagen (Galería)"),
    DOCUMENT("Documento (PDF / Office)")
}

private val PublicImageFormats = listOf(ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP)
private val PublicDocumentFormats = listOf(
    ExportFormat.PDF,
    ExportFormat.COMPACT_PDF,
    ExportFormat.DOCX,
    ExportFormat.XLSX,
    ExportFormat.PPTX
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PageEditorScreen(
    pages: List<DraftPage>,
    isEditingExistingDoc: Boolean,
    defaultSaveToPublic: Boolean = false,
    onUpdatePage: (index: Int, updated: DraftPage) -> Unit,
    onApplyPresetToAll: ((FilterPreset) -> Unit)? = null,
    onApplyAdjustmentsToAll: ((ImageAdjustments) -> Unit)? = null,
    onRemovePage: (index: Int) -> Unit = {},
    onDiscardAll: (() -> Unit)? = null,
    onSaveAsDraft: (() -> Unit)? = null,
    onRequestRecrop: (index: Int) -> Unit,
    onRequestBookCurve: (index: Int) -> Unit,
    onRequestAnnotate: (index: Int) -> Unit,
    onAddAnotherPage: () -> Unit,
    /** onFailed: el guardado falló; el editor se desbloquea y el escaneo sigue abierto, sin perder nada. */
    onSaveDocument: (title: String, folder: String, tags: List<String>, publicFormat: ExportFormat?, onFailed: () -> Unit) -> Unit,
    history: PageEditHistory? = null,
    /** Lee el texto de la primera página y propone nombre, carpeta y etiquetas (solo cuando el usuario lo pide). */
    onSuggestMetadata: (suspend () -> com.papiroscan.app.core.ai.SmartMetadataSuggestion?)? = null,
    nameTemplate: String = com.papiroscan.app.core.ai.NameTemplate.DEFAULT,
    autoNameFromText: Boolean = true,
    modeLabel: String? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(pages) { history?.observe(pages) }
    com.papiroscan.app.core.ui.components.FirstTimeTip("editor", "Revisa y mejora la página", "Elige el filtro que prefieras (ninguno se aplica solo). Abajo tienes Quitar dedos, Quitar sombras y Borrar a mano. Arriba están Deshacer y Rehacer: funcionan con todo lo que cambies, incluso al volver de Recortar o Anotar.")

    if (pages.isEmpty()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Editor") },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                    }
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("No hay páginas en edición")
            }
        }
        return
    }

    // rememberSaveable: al volver de Recortar/Anotar/Curva se mantiene la página en la que estabas
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    fun applyRestored(restored: Map<String, DraftPage>) {
        var firstIdx = -1
        for ((id, page) in restored) {
            val idx = pages.indexOfFirst { it.id == id }
            if (idx >= 0) { onUpdatePage(idx, page); if (firstIdx < 0 || idx == currentIndex) firstIdx = idx }
        }
        if (firstIdx >= 0 && restored.size == 1) currentIndex = firstIdx
    }
    val safeIndex = currentIndex.coerceIn(0, pages.lastIndex)
    val page = pages[safeIndex]

    var activeTab by rememberSaveable { mutableStateOf(EditorPanelTab.FILTERS) }
    var previewImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var showEraser by remember { mutableStateOf(false) }
    var isRendering by remember { mutableStateOf(false) }
    var filterThumbnails by remember { mutableStateOf<Map<FilterPreset, ImageBitmap>>(emptyMap()) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showExitUnsavedDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    fun handleBackAction() {
        if (!isEditingExistingDoc && onSaveAsDraft != null) showExitUnsavedDialog = true
        else onBack()
    }

    BackHandler(enabled = !isEditingExistingDoc && onSaveAsDraft != null) { handleBackAction() }

    LaunchedEffect(
        page.id, page.rawFilePath, page.quad, page.filterPreset, page.adjustments,
        page.bookTopBow, page.bookBottomBow, page.autoDeskew, page.annotations
    ) {
        isRendering = true
        delay(55)
        val rendered = withContext(Dispatchers.Default) {
            val raw = ImageUtils.loadUprightBitmap(File(page.rawFilePath), maxDimension = 2000) ?: return@withContext null
            val processed = DocumentProcessor.renderFullPipeline(
                raw, page.quad, page.bookTopBow, page.bookBottomBow, page.autoDeskew, page.filterPreset, page.adjustments
            )
            raw.recycle()
            val withAnnotations = if (page.annotations.isEmpty()) processed else {
                AnnotationRenderer.renderOntoBitmap(processed, page.annotations, null).also { if (it !== processed) processed.recycle() }
            }
            withAnnotations.asImageBitmap()
        }
        previewImage = rendered
        isRendering = false
    }

    LaunchedEffect(
        page.id, page.rawFilePath, page.quad, page.bookTopBow, page.bookBottomBow,
        page.autoDeskew, page.adjustments.rotationDegrees, page.adjustments.flipHorizontal, page.adjustments.cleanFingersAndShadows,
        page.adjustments.removeShadows, page.adjustments.eraseStrokes
    ) {
        val thumbs = withContext(Dispatchers.Default) {
            val raw = ImageUtils.loadUprightBitmap(File(page.rawFilePath), maxDimension = 280) ?: return@withContext emptyMap()
            var stage = DocumentProcessor.warpDocument(raw, page.quad)
            raw.recycle()
            if (abs(page.bookTopBow) >= 0.004f || abs(page.bookBottomBow) >= 0.004f) {
                val dewarped = BookDewarper.applyBookDewarp(stage, page.bookTopBow, page.bookBottomBow)
                stage.recycle(); stage = dewarped
            }
            if (page.autoDeskew) {
                val deskewed = BookDewarper.autoDeskew(stage); stage.recycle(); stage = deskewed
            }
            val baseAdj = ImageAdjustments(
                rotationDegrees = page.adjustments.rotationDegrees,
                flipHorizontal = page.adjustments.flipHorizontal,
                flipVertical = page.adjustments.flipVertical,
                cleanFingersAndShadows = page.adjustments.cleanFingersAndShadows,
                removeShadows = page.adjustments.removeShadows,
                eraseStrokes = page.adjustments.eraseStrokes
            )
            val map = linkedMapOf<FilterPreset, ImageBitmap>()
            for (preset in FilterPreset.entries) {
                map[preset] = DocumentProcessor.applyEdits(stage, preset, baseAdj).asImageBitmap()
            }
            stage.recycle()
            map
        }
        filterThumbnails = thumbs
    }

    if (showEraser) {
        previewImage?.let { img ->
            EraseDialog(
                image = img,
                initialStrokes = page.adjustments.eraseStrokes,
                onDismiss = { showEraser = false },
                onApply = { strokes ->
                    showEraser = false
                    onUpdatePage(safeIndex, page.copy(adjustments = page.adjustments.copy(eraseStrokes = strokes)))
                }
            )
        }
    }

    val editorActions: @Composable () -> Unit = {
                    if (history != null) {
                        val v = history.version // recompone los botones cuando cambia el historial
                        IconButton(enabled = v >= 0 && history.canUndo, onClick = {
                            history.undo()?.let { restored -> applyRestored(restored) }
                        }) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Deshacer") }
                        IconButton(enabled = v >= 0 && history.canRedo, onClick = {
                            history.redo()?.let { restored -> applyRestored(restored) }
                        }) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Rehacer") }
                    }
                    if (!isEditingExistingDoc) {
                        IconButton(onClick = onAddAnotherPage) { Icon(Icons.Default.Add, contentDescription = "Agregar otra página") }
                        IconButton(onClick = { showDiscardDialog = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Descartar captura", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    FilledIconButton(
                        enabled = !isSaving,
                        onClick = {
                            if (isEditingExistingDoc) { isSaving = true; onSaveDocument("", "", emptyList(), null) { isSaving = false } }
                            else showSaveDialog = true
                        }
                    ) {
                        if (isSaving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Icon(Icons.Default.Save, contentDescription = "Guardar")
                    }
                    Spacer(Modifier.width(6.dp))
    }
    val previewArea: @Composable (Modifier) -> Unit = { areaMod ->
        Box(
            modifier = areaMod.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)).padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
                val img = previewImage
                if (img != null) {
                    ZoomableImage(bitmap = img, contentDescription = "Vista previa", resetKey = page.id, modifier = Modifier.fillMaxSize())
                } else CircularProgressIndicator()

                if (isRendering && img != null) {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), modifier = Modifier.align(Alignment.TopEnd)) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Text("Procesando", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                if (pages.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), tonalElevation = 4.dp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(enabled = safeIndex > 0, onClick = { currentIndex = (safeIndex - 1).coerceAtLeast(0) }) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Anterior")
                            }
                            Text("${safeIndex + 1} / ${pages.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            IconButton(enabled = safeIndex < pages.lastIndex, onClick = { currentIndex = (safeIndex + 1).coerceAtMost(pages.lastIndex) }) {
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Siguiente")
                            }
                        }
                    }
                }
        }
    }
    val quickActions: @Composable () -> Unit = {
                    QuickActionButton(Icons.Default.Crop, "Recortar", false) { onRequestRecrop(safeIndex) }
                    QuickActionButton(Icons.Default.AutoFixHigh, "Quitar dedos", page.adjustments.cleanFingersAndShadows) {
                        onUpdatePage(safeIndex, page.copy(adjustments = page.adjustments.copy(cleanFingersAndShadows = !page.adjustments.cleanFingersAndShadows)))
                    }
                    QuickActionButton(Icons.Default.WbAuto, "Blanco real", page.adjustments.trueWhite) {
                        if (page.filterPreset != FilterPreset.ORIGINAL) {
                            Toast.makeText(context, "Blanco real es para «Original»; los filtros de color ya quitan el tinte", Toast.LENGTH_SHORT).show()
                        }
                        onUpdatePage(safeIndex, page.copy(filterPreset = FilterPreset.ORIGINAL, adjustments = page.adjustments.copy(trueWhite = !page.adjustments.trueWhite)))
                    }
                    QuickActionButton(Icons.Default.WbSunny, "Quitar sombras", page.adjustments.removeShadows) {
                        onUpdatePage(safeIndex, page.copy(adjustments = page.adjustments.copy(removeShadows = !page.adjustments.removeShadows)))
                    }
                    QuickActionButton(Icons.Default.Brush, "Borrar a mano", page.adjustments.eraseStrokes.isNotEmpty()) {
                        if (previewImage != null) showEraser = true
                    }
                    QuickActionButton(Icons.Default.Draw, "Anotar / Borrar", page.annotations.isNotEmpty()) {
                        onRequestAnnotate(safeIndex)
                    }
                    QuickActionButton(Icons.AutoMirrored.Filled.RotateRight, "Rotar", false) {
                        val nextRot = (page.adjustments.rotationDegrees + 90) % 360
                        onUpdatePage(safeIndex, page.copy(adjustments = page.adjustments.copy(rotationDegrees = nextRot)))
                    }
                    QuickActionButton(Icons.AutoMirrored.Filled.MenuBook, "Curva libro", abs(page.bookTopBow) >= 0.004f || abs(page.bookBottomBow) >= 0.004f) {
                        onRequestBookCurve(safeIndex)
                    }
                    QuickActionButton(Icons.Default.Straighten, "Enderezar", page.autoDeskew) {
                        onUpdatePage(safeIndex, page.copy(autoDeskew = !page.autoDeskew))
                    }
                    QuickActionButton(Icons.Default.Flip, "Espejo", page.adjustments.flipHorizontal) {
                        onUpdatePage(safeIndex, page.copy(adjustments = page.adjustments.copy(flipHorizontal = !page.adjustments.flipHorizontal)))
                    }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    if (maxWidth > maxHeight && maxWidth >= 560.dp) {
        // ===== Horizontal: página al centro; acciones a la izquierda y panel de filtros a la derecha =====
        Surface(color = MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                Modifier.width(64.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = { handleBackAction() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                editorActions()
            }
            previewArea(Modifier.weight(1f).fillMaxHeight())
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.width(300.dp).fillMaxHeight()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                    FlowRow(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        quickActions()
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = activeTab == EditorPanelTab.FILTERS, onClick = { activeTab = EditorPanelTab.FILTERS },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Filtros (${FilterPreset.entries.size})") }
                        )
                        FilterChip(
                            selected = activeTab == EditorPanelTab.ADJUST, onClick = { activeTab = EditorPanelTab.ADJUST },
                            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Ajustes") }
                        )
                        if (pages.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    if (activeTab == EditorPanelTab.FILTERS) {
                                        onApplyPresetToAll?.invoke(page.filterPreset)
                                        Toast.makeText(context, "Filtro «${page.filterPreset.displayName}» aplicado a las ${pages.size} páginas", Toast.LENGTH_SHORT).show()
                                    } else {
                                        onApplyAdjustmentsToAll?.invoke(page.adjustments)
                                        Toast.makeText(context, "Ajustes aplicados a las ${pages.size} páginas", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Aplicar a todas", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (activeTab == EditorPanelTab.ADJUST) {
                            TextButton(
                                onClick = {
                                    onUpdatePage(safeIndex, page.copy(adjustments = page.adjustments.copy(brightness = 0f, contrast = 1f, saturation = 1f, sharpness = 0.15f)))
                                }
                            ) { Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Restablecer") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    when (activeTab) {
                        EditorPanelTab.FILTERS -> {
                            FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterPreset.entries.forEach { preset ->
                                    FilterPresetThumbCard(preset, page.filterPreset == preset, filterThumbnails[preset]) {
                                        onUpdatePage(safeIndex, page.copy(filterPreset = preset))
                                    }
                                }
                            }
                        }
                        EditorPanelTab.ADJUST -> AdjustmentsPanel(page.adjustments) { updatedAdj ->
                            onUpdatePage(safeIndex, page.copy(adjustments = updatedAdj))
                        }
                    }
                }
            }
        }
        }
    } else {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isEditingExistingDoc) "Editar" else "Revisar",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (pages.size > 1) {
                            Text("Página ${safeIndex + 1} de ${pages.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { handleBackAction() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                },
                actions = { editorActions() }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            previewArea(Modifier.weight(1f).fillMaxWidth())

            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) { quickActions() }
            }

            HorizontalDivider()

            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = activeTab == EditorPanelTab.FILTERS, onClick = { activeTab = EditorPanelTab.FILTERS },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Filtros (${FilterPreset.entries.size})") }
                        )
                        FilterChip(
                            selected = activeTab == EditorPanelTab.ADJUST, onClick = { activeTab = EditorPanelTab.ADJUST },
                            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Ajustes") }
                        )
                        if (pages.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    if (activeTab == EditorPanelTab.FILTERS) {
                                        onApplyPresetToAll?.invoke(page.filterPreset)
                                        Toast.makeText(context, "Filtro «${page.filterPreset.displayName}» aplicado a las ${pages.size} páginas", Toast.LENGTH_SHORT).show()
                                    } else {
                                        onApplyAdjustmentsToAll?.invoke(page.adjustments)
                                        Toast.makeText(context, "Ajustes aplicados a las ${pages.size} páginas", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Aplicar a todas", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (activeTab == EditorPanelTab.ADJUST) {
                            TextButton(
                                onClick = {
                                    onUpdatePage(safeIndex, page.copy(adjustments = page.adjustments.copy(brightness = 0f, contrast = 1f, saturation = 1f, sharpness = 0.15f)))
                                }
                            ) { Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Restablecer") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    when (activeTab) {
                        EditorPanelTab.FILTERS -> {
                            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(FilterPreset.entries) { preset ->
                                    FilterPresetThumbCard(preset, page.filterPreset == preset, filterThumbnails[preset]) {
                                        onUpdatePage(safeIndex, page.copy(filterPreset = preset))
                                    }
                                }
                            }
                        }
                        EditorPanelTab.ADJUST -> AdjustmentsPanel(page.adjustments) { updatedAdj ->
                            onUpdatePage(safeIndex, page.copy(adjustments = updatedAdj))
                        }
                    }
                }
            }
        }
    }


    }
    }

    if (showExitUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showExitUnsavedDialog = false },
            title = { Text("¿Salir sin guardar?") },
            text = { Text("Puedes guardar este escaneo en la pestaña «Borradores» para terminarlo más tarde o descartarlo.") },
            confirmButton = {
                Button(onClick = { showExitUnsavedDialog = false; onSaveAsDraft?.invoke() }) { Text("Guardar en Borradores") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showExitUnsavedDialog = false; onDiscardAll?.invoke() ?: onBack() }) {
                        Text("Descartar", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { showExitUnsavedDialog = false }) { Text("Seguir") }
                }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(if (pages.size > 1) "Descartar página o lote" else "Descartar escaneo") },
            text = { Text(if (pages.size > 1) "¿Deseas quitar solo la página ${safeIndex + 1} o descartar todo el escaneo actual?" else "Esta captura se eliminará sin guardarse.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        if (pages.size > 1) {
                            onRemovePage(safeIndex)
                            if (safeIndex >= pages.lastIndex && safeIndex > 0) currentIndex = safeIndex - 1
                        } else {
                            onDiscardAll?.invoke() ?: onBack()
                        }
                    }
                ) { Text(if (pages.size > 1) "Quitar página" else "Descartar") }
            },
            dismissButton = {
                Row {
                    if (pages.size > 1 && onDiscardAll != null) {
                        TextButton(onClick = { showDiscardDialog = false; onDiscardAll() }) {
                            Text("Descartar todo", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { showDiscardDialog = false }) { Text("Cancelar") }
                }
            }
        )
    }

    if (showSaveDialog) {
        SaveDocumentFullScreenDialog(
            pageCount = pages.size,
            defaultSaveToPublic = defaultSaveToPublic,
            onSuggestMetadata = onSuggestMetadata,
            nameTemplate = nameTemplate,
            autoNameFromText = autoNameFromText,
            modeLabel = modeLabel,
            onDismiss = { showSaveDialog = false },
            onConfirm = { title, folder, tags, publicFormat ->
                showSaveDialog = false
                isSaving = true
                onSaveDocument(title, folder, tags, publicFormat) { isSaving = false }
            }
        )
    }
}

@Composable
private fun QuickActionButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = label, tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun FilterPresetThumbCard(preset: FilterPreset, selected: Boolean, thumbnail: ImageBitmap?, onClick: () -> Unit) {
    Card(
        modifier = Modifier.width(92.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                modifier = Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE2E8F0)).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) Image(bitmap = thumbnail, contentDescription = preset.displayName, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(2.dp))
                else CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
            Text(preset.displayName, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AdjustmentsPanel(adjustments: ImageAdjustments, onChange: (ImageAdjustments) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AdjustmentSliderRow("Brillo", "${adjustments.brightness.roundToInt()}", adjustments.brightness, -60f..60f) { onChange(adjustments.copy(brightness = it)) }
        AdjustmentSliderRow("Contraste", "${(adjustments.contrast * 100).roundToInt()}%", adjustments.contrast, 0.5f..1.8f) { onChange(adjustments.copy(contrast = it)) }
        AdjustmentSliderRow("Saturación", "${(adjustments.saturation * 100).roundToInt()}%", adjustments.saturation, 0f..2f) { onChange(adjustments.copy(saturation = it)) }
        AdjustmentSliderRow("Nitidez", "${(adjustments.sharpness * 100).roundToInt()}%", adjustments.sharpness, 0f..1.5f) { onChange(adjustments.copy(sharpness = it)) }
    }
}

@Composable
private fun AdjustmentSliderRow(label: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(74.dp))
        Slider(value = value, onValueChange = onValueChange, valueRange = range, modifier = Modifier.weight(1f).height(34.dp))
        Text(valueLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(42.dp))
    }
}

@Composable
private fun SaveDocumentFullScreenDialog(
    pageCount: Int,
    defaultSaveToPublic: Boolean,
    onSuggestMetadata: (suspend () -> com.papiroscan.app.core.ai.SmartMetadataSuggestion?)? = null,
    nameTemplate: String = com.papiroscan.app.core.ai.NameTemplate.DEFAULT,
    autoNameFromText: Boolean = true,
    modeLabel: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (title: String, folder: String, tags: List<String>, publicFormat: ExportFormat?) -> Unit
) {
    // Nombre automático según la plantilla de Ajustes; si usa {tipo}/{empresa} se lee la primera página
    val defaultTitle = remember { com.papiroscan.app.core.ai.NameTemplate.expand(nameTemplate, modeLabel, null) }
    var title by remember { mutableStateOf(defaultTitle) }
    var userEditedTitle by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf("General") }
    var tagsRaw by remember { mutableStateOf("") }
    var saveCopyToPublic by remember { mutableStateOf(defaultSaveToPublic) }
    var copyCategory by remember { mutableStateOf(PublicCopyCategory.DOCUMENT) }
    var selectedImageFormat by remember { mutableStateOf(ExportFormat.JPG) }
    var selectedDocFormat by remember { mutableStateOf(ExportFormat.PDF) }
    var suggesting by remember { mutableStateOf(false) }
    val suggestScope = rememberCoroutineScope()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        if (autoNameFromText && onSuggestMetadata != null && com.papiroscan.app.core.ai.NameTemplate.usesText(nameTemplate)) {
            suggesting = true
            val sug = runCatching { onSuggestMetadata() }.getOrNull()
            suggesting = false
            if (sug != null && !userEditedTitle) {
                title = com.papiroscan.app.core.ai.NameTemplate.expand(nameTemplate, sug.typeLabel.ifBlank { modeLabel }, sug.entity)
                if (sug.suggestedFolder.isNotBlank()) folder = sug.suggestedFolder
                if (tagsRaw.isBlank()) tagsRaw = sug.suggestedTags.joinToString(", ")
            }
        }
    }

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
                            Text("Guardar escaneo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("$pageCount página(s) lista(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cerrar") }
                }

                HorizontalDivider()

                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("1. Datos en tu biblioteca de PapiroScan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = title, onValueChange = { title = it; userEditedTitle = true }, label = { Text(if (suggesting) "Nombre (leyendo el texto…)" else "Nombre del archivo") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        trailingIcon = if (onSuggestMetadata != null) { {
                            if (suggesting) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            else IconButton(onClick = {
                                suggesting = true
                                suggestScope.launch {
                                    val sug = runCatching { onSuggestMetadata() }.getOrNull()
                                    suggesting = false
                                    if (sug == null) {
                                        android.widget.Toast.makeText(ctx, "No encontré texto suficiente para sugerir un nombre", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        title = com.papiroscan.app.core.ai.NameTemplate.expand(nameTemplate, sug.typeLabel.ifBlank { modeLabel }, sug.entity)
                                        folder = sug.suggestedFolder.ifBlank { folder }
                                        if (tagsRaw.isBlank()) tagsRaw = sug.suggestedTags.joinToString(", ")
                                    }
                                }
                            }) { Icon(Icons.Default.AutoAwesome, contentDescription = "Sugerir nombre a partir del texto") }
                        } } else null
                    )
                    OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("Carpeta en biblioteca") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("General", "Facturas", "Trabajo", "Estudios", "Personal").forEach { preset ->
                            FilterChip(selected = folder == preset, onClick = { folder = preset }, label = { Text(preset) })
                        }
                    }
                    OutlinedTextField(value = tagsRaw, onValueChange = { tagsRaw = it }, label = { Text("Etiquetas (separadas por coma)") }, placeholder = { Text("ej. contrato, 2026") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Text("2. Guardar copia visible en el dispositivo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Row(modifier = Modifier.fillMaxWidth().clickable { saveCopyToPublic = !saveCopyToPublic }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = saveCopyToPublic, onCheckedChange = { saveCopyToPublic = it })
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Guardar copia en el almacenamiento público", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("Elige si deseas guardarlo como Imagen (Galería) o como Documento (PDF / Office).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    if (saveCopyToPublic) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilterChip(
                                selected = copyCategory == PublicCopyCategory.IMAGE,
                                onClick = { copyCategory = PublicCopyCategory.IMAGE },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text("Como Imagen") },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = copyCategory == PublicCopyCategory.DOCUMENT,
                                onClick = { copyCategory = PublicCopyCategory.DOCUMENT },
                                leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text("Como Documento") },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (copyCategory == PublicCopyCategory.IMAGE) {
                                    Text("Se guardará en Galería → Pictures/PapiroScan", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(PublicImageFormats) { fmt ->
                                            FilterChip(selected = selectedImageFormat == fmt, onClick = { selectedImageFormat = fmt }, label = { Text(".${fmt.extension.uppercase()}") })
                                        }
                                    }
                                    Text(selectedImageFormat.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    Text("Se guardará en Explorador → Documents/PapiroScan", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(PublicDocumentFormats) { fmt ->
                                            FilterChip(selected = selectedDocFormat == fmt, onClick = { selectedDocFormat = fmt }, label = { Text(".${fmt.extension.uppercase()}") })
                                        }
                                    }
                                    Text(selectedDocFormat.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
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
                                val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                                val resolvedPublic = if (!saveCopyToPublic) null else if (copyCategory == PublicCopyCategory.IMAGE) selectedImageFormat else selectedDocFormat
                                onConfirm(title.trim(), folder.trim().ifBlank { "General" }, tags, resolvedPublic)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.4f).height(50.dp)
                        ) {
                            Text("Guardar", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
