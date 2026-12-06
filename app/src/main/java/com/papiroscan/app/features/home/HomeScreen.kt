package com.papiroscan.app.features.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.mutableIntStateOf
import android.widget.Toast
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.TextButton
import com.papiroscan.app.core.data.ExportFormat
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.LibraryTab
import com.papiroscan.app.core.data.SavedDraftRecord
import com.papiroscan.app.core.data.ScannedDocument
import com.papiroscan.app.core.settings.IconPreviewShape
import com.papiroscan.app.core.ui.components.PapiroBrandLogo
import com.papiroscan.app.core.ui.components.UserManualDialog
import com.papiroscan.app.features.camera.ScanMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class QuickActionTarget {
    CAMERA,
    STITCH,
    SIGNATURES,
    TOOLS
}

private data class QuickActionItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val target: QuickActionTarget,
    val mode: ScanMode? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    isDarkTheme: Boolean,
    iconShape: IconPreviewShape,
    offlineOnly: Boolean,
    documents: List<ScannedDocument>,
    savedDrafts: List<SavedDraftRecord> = emptyList(),
    repository: DocumentRepository,
    isVaultUnlocked: Boolean,
    highContrastMode: Boolean = false,
    largeTouchTargets: Boolean = false,
    initialSelectedTab: LibraryTab? = null,
    onConsumeInitialTab: () -> Unit = {},
    onRequestUnlockVault: () -> Unit,
    onLockVault: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenCamera: (ScanMode) -> Unit,
    onOpenStitch: () -> Unit,
    onOpenSignatures: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onImportUris: (List<Uri>) -> Unit,
    onOpenDocument: (ScannedDocument) -> Unit,
    onResumeDraft: (SavedDraftRecord) -> Unit = {},
    onDeleteSavedDraft: (String) -> Unit = {},
    onRestoreDocument: (String) -> Unit,
    onPermanentDelete: (String) -> Unit,
    onOpenSettings: () -> Unit,
    /** Mostrar el manual al abrir (primera instalación, hasta que marquen «No volver a mostrar»). */
    autoShowManual: Boolean = false,
    onManualAutoClosed: (dontShowAgain: Boolean) -> Unit = {}
) {
    // Se conservan al volver de un documento
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedTab by rememberSaveable { mutableStateOf(LibraryTab.ALL) }
    var showManualDialog by remember { mutableStateOf(false) }
    var manualIsAuto by remember { mutableStateOf(false) }
    val manualContext = LocalContext.current
    LaunchedEffect(autoShowManual) {
        if (autoShowManual) { manualIsAuto = true; showManualDialog = true }
    }
    // Al cerrar el manual, el botón (?) late 3 veces para que se vea dónde quedó
    var helpPulse by remember { mutableIntStateOf(0) }
    val helpScale = remember { Animatable(1f) }
    LaunchedEffect(helpPulse) {
        if (helpPulse > 0) repeat(3) {
            helpScale.animateTo(1.4f, tween(280))
            helpScale.animateTo(1f, tween(280))
        }
    }

    LaunchedEffect(initialSelectedTab) {
        if (initialSelectedTab != null) {
            selectedTab = initialSelectedTab
            onConsumeInitialTab()
        }
    }

    val vaultCount = remember(documents) {
        documents.count { !it.isTrashed && it.isVaultLocked }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris)
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris)
    }

    val filteredDocs = remember(documents, searchQuery, selectedTab, isVaultUnlocked) {
        val base = when (selectedTab) {
            LibraryTab.ALL -> documents.filter { !it.isTrashed && !it.isVaultLocked }
            LibraryTab.FAVORITES -> documents.filter { !it.isTrashed && !it.isVaultLocked && it.isFavorite }
            LibraryTab.DRAFTS -> emptyList()
            LibraryTab.VAULT -> if (isVaultUnlocked) {
                documents.filter { !it.isTrashed && it.isVaultLocked }
            } else {
                emptyList()
            }
            // Los de la Carpeta Segura solo se muestran en la Papelera con la carpeta desbloqueada
            LibraryTab.TRASH -> documents.filter { it.isTrashed && (!it.isVaultLocked || isVaultUnlocked) }
        }
        if (searchQuery.isBlank()) base
        else {
            val q = searchQuery.trim().lowercase()
            base.filter { doc ->
                doc.title.lowercase().contains(q) ||
                    doc.folder.lowercase().contains(q) ||
                    doc.tags.any { it.lowercase().contains(q) } ||
                    doc.pages.any { it.effectiveOcrText.lowercase().contains(q) }
            }
        }
    }

    // --- Selección múltiple (toque largo) y compartir desde la biblioteca ---
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var sharingBusy by remember { mutableStateOf(false) }
    val homeScope = rememberCoroutineScope()
    LaunchedEffect(selectedTab) { selectedIds = emptySet() }
    androidx.activity.compose.BackHandler(enabled = selectedIds.isNotEmpty()) { selectedIds = emptySet() }

    fun shareDocuments(docs: List<ScannedDocument>, format: ExportFormat) {
        if (docs.isEmpty() || sharingBusy) return
        sharingBusy = true
        Toast.makeText(manualContext, if (docs.size == 1) "Preparando «${docs.first().title}»…" else "Preparando ${docs.size} documentos…", Toast.LENGTH_SHORT).show()
        homeScope.launch {
            val uris = ArrayList<Uri>()
            docs.forEach { d -> runCatching { repository.exportDocument(d, format) }.getOrNull()?.let { uris.addAll(it) } }
            sharingBusy = false
            if (uris.isEmpty()) { Toast.makeText(manualContext, "No se pudo preparar el archivo", Toast.LENGTH_LONG).show(); return@launch }
            val intent = if (uris.size == 1) android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = format.mimeType; putExtra(android.content.Intent.EXTRA_STREAM, uris.first())
                putExtra(android.content.Intent.EXTRA_SUBJECT, docs.first().title)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                type = format.mimeType; putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, uris)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            manualContext.startActivity(android.content.Intent.createChooser(intent, "Compartir").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            selectedIds = emptySet()
        }
    }

    val filteredDrafts = remember(savedDrafts, searchQuery) {
        if (searchQuery.isBlank()) savedDrafts
        else {
            val q = searchQuery.trim().lowercase()
            savedDrafts.filter { it.title.lowercase().contains(q) }
        }
    }

    val quickActions = remember {
        listOf(
            QuickActionItem("Documento", "Detección HD", Icons.Rounded.Description, QuickActionTarget.CAMERA, ScanMode.DOCUMENT),
            QuickActionItem("Cédula / ID", "2 caras en 1", Icons.Rounded.Badge, QuickActionTarget.CAMERA, ScanMode.ID_CARD),
            QuickActionItem("Libro", "Curva RANSAC", Icons.AutoMirrored.Rounded.MenuBook, QuickActionTarget.CAMERA, ScanMode.BOOK_CURVED),
            QuickActionItem("IA y Utilidades", "Duplicados / Unir", Icons.Rounded.AutoAwesome, QuickActionTarget.TOOLS),
            QuickActionItem("Unir grande", "Sin límite", Icons.Rounded.AutoAwesomeMosaic, QuickActionTarget.STITCH),
            QuickActionItem("Recibo", "Térmico HD", Icons.AutoMirrored.Rounded.ReceiptLong, QuickActionTarget.CAMERA, ScanMode.RECEIPT),
            QuickActionItem("QR / Barras", "Offline", Icons.Rounded.QrCodeScanner, QuickActionTarget.CAMERA, ScanMode.QR_BARCODE),
            QuickActionItem("Firmas", "Bóveda PNG", Icons.Rounded.Draw, QuickActionTarget.SIGNATURES)
        )
    }

    val cardBorder = if (highContrastMode) BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline) else null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PapiroBrandLogo(darkTheme = isDarkTheme, shape = iconShape, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("PapiroScan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (offlineOnly) "100% En el dispositivo" else "Modo Híbrido",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showManualDialog = true },
                        modifier = Modifier
                            .graphicsLayer { scaleX = helpScale.value; scaleY = helpScale.value }
                            .background(
                                if (helpScale.isRunning) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                CircleShape
                            )
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = "Manual de uso",
                            tint = if (helpScale.isRunning) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    IconButton(onClick = onToggleTheme) {
                        Icon(if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, contentDescription = "Cambiar tema")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Ajustes y sincronización")
                    }
                }
            )
        },
        bottomBar = {
            if (selectedIds.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 6.dp, shadowElevation = 8.dp) {
                    Row(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectedIds = emptySet() }) { Icon(Icons.Rounded.Close, contentDescription = "Cancelar selección") }
                        Text("${selectedIds.size} seleccionado(s)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        val chosen = documents.filter { it.id in selectedIds }
                        TextButton(enabled = !sharingBusy, onClick = { shareDocuments(chosen, ExportFormat.COMPACT_PDF) }) { Text("PDF ligero") }
                        Button(enabled = !sharingBusy, onClick = { shareDocuments(chosen, ExportFormat.PDF) }) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Compartir")
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (selectedIds.isEmpty()) ExtendedFloatingActionButton(
                onClick = { onOpenCamera(ScanMode.DOCUMENT) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                icon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                text = { Text("Escanear", fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val useTwoColumns = maxWidth >= 620.dp

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(if (largeTouchTargets) 18.dp else 14.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        placeholder = { Text("Buscar por nombre, carpeta, etiqueta u OCR...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp)
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Captura rápida y herramientas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }
                        )
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(quickActions) { item ->
                                QuickActionCard(item = item, largeTargets = largeTouchTargets, border = cardBorder) {
                                    when (item.target) {
                                        QuickActionTarget.CAMERA -> onOpenCamera(item.mode ?: ScanMode.DOCUMENT)
                                        QuickActionTarget.STITCH -> onOpenStitch()
                                        QuickActionTarget.SIGNATURES -> onOpenSignatures()
                                        QuickActionTarget.TOOLS -> onOpenTools()
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(LibraryTab.entries) { tab ->
                                val selected = selectedTab == tab
                                val badgeText = when (tab) {
                                    LibraryTab.VAULT -> if (vaultCount > 0) "${tab.label} ($vaultCount)" else tab.label
                                    LibraryTab.DRAFTS -> if (savedDrafts.isNotEmpty()) "${tab.label} (${savedDrafts.size})" else tab.label
                                    LibraryTab.ALL, LibraryTab.FAVORITES, LibraryTab.TRASH -> tab.label
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedTab = tab
                                        if (tab == LibraryTab.VAULT && !isVaultUnlocked) onRequestUnlockVault()
                                    },
                                    leadingIcon = when (tab) {
                                        LibraryTab.VAULT -> {
                                            { Icon(if (isVaultUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        }
                                        LibraryTab.DRAFTS -> {
                                            { Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        }
                                        else -> null
                                    },
                                    label = { Text(badgeText) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Importar desde Galería")
                            }
                            IconButton(onClick = { filePicker.launch(arrayOf("application/pdf")) }) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Importar PDF del teléfono")
                            }
                        }
                    }
                }

                if (selectedTab == LibraryTab.DRAFTS) {
                    if (filteredDrafts.isEmpty()) {
                        item {
                            EmptyLibraryCard(
                                border = cardBorder,
                                title = "Sin borradores pendientes",
                                subtitle = "Si escaneas y sales sin guardar (o cierras la app), tus avances aparecerán aquí para continuarlos cuando quieras."
                            )
                        }
                    } else {
                        items(filteredDrafts, key = { it.id }) { draft ->
                            DraftRecordListItem(
                                draft = draft,
                                largeTargets = largeTouchTargets,
                                border = cardBorder,
                                onResume = { onResumeDraft(draft) },
                                onDelete = { onDeleteSavedDraft(draft.id) }
                            )
                        }
                    }
                } else if (selectedTab == LibraryTab.VAULT && !isVaultUnlocked) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = cardBorder,
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(modifier = Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
                                }
                                Text("Carpeta Segura protegida", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (vaultCount > 0) "$vaultCount documento(s) cifrado(s) con AES-256-GCM en este dispositivo." else "Tus documentos confidenciales se cifran con AES-256 y requieren biometría o PIN.",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(onClick = onRequestUnlockVault) {
                                    Icon(Icons.Rounded.LockOpen, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Desbloquear Carpeta Segura")
                                }
                            }
                        }
                    }
                } else {
                    if (selectedTab == LibraryTab.VAULT && isVaultUnlocked) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Carpeta Segura desbloqueada (AES-256)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    OutlinedButton(onClick = onLockVault) {
                                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Bloquear")
                                    }
                                }
                            }
                        }
                    }

                    if (filteredDocs.isEmpty()) {
                        item {
                            EmptyLibraryCard(
                                border = cardBorder,
                                title = when (selectedTab) {
                                    LibraryTab.TRASH -> "La papelera está vacía"
                                    LibraryTab.FAVORITES -> "Sin documentos favoritos"
                                    LibraryTab.VAULT -> "Carpeta Segura vacía"
                                    LibraryTab.ALL, LibraryTab.DRAFTS -> "Sin documentos escaneados"
                                },
                                subtitle = when (selectedTab) {
                                    LibraryTab.VAULT -> "Abre cualquier documento y elige «Mover a Carpeta Segura» en el menú ⋮."
                                    else -> "Usa la cámara inteligente o importa fotos/PDFs. Toca el ícono (?) arriba para ver el Manual."
                                }
                            )
                        }
                    } else if (useTwoColumns) {
                        items(filteredDocs.chunked(2), key = { pair -> pair.joinToString("_") { it.id } }) { pair ->
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { doc ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        DocumentListItem(
                                            doc = doc, repository = repository, isTrashTab = selectedTab == LibraryTab.TRASH,
                                            largeTargets = largeTouchTargets, border = cardBorder, horizontalPadding = false,
                                            onClick = { if (selectedIds.isNotEmpty() && !doc.isTrashed) selectedIds = if (doc.id in selectedIds) selectedIds - doc.id else selectedIds + doc.id else if (!doc.isTrashed) onOpenDocument(doc) },
                                            selectionActive = selectedIds.isNotEmpty(), selected = doc.id in selectedIds,
                                            onLongClick = { if (!doc.isTrashed) selectedIds = selectedIds + doc.id },
                                            onShare = { shareDocuments(listOf(doc), ExportFormat.PDF) },
                                            onRestore = { onRestoreDocument(doc.id) },
                                            onPermanentDelete = { onPermanentDelete(doc.id) }
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(filteredDocs, key = { it.id }) { doc ->
                            DocumentListItem(
                                doc = doc, repository = repository, isTrashTab = selectedTab == LibraryTab.TRASH,
                                largeTargets = largeTouchTargets, border = cardBorder, horizontalPadding = true,
                                onClick = { if (selectedIds.isNotEmpty() && !doc.isTrashed) selectedIds = if (doc.id in selectedIds) selectedIds - doc.id else selectedIds + doc.id else if (!doc.isTrashed) onOpenDocument(doc) },
                                selectionActive = selectedIds.isNotEmpty(), selected = doc.id in selectedIds,
                                onLongClick = { if (!doc.isTrashed) selectedIds = selectedIds + doc.id },
                                onShare = { shareDocuments(listOf(doc), ExportFormat.PDF) },
                                onRestore = { onRestoreDocument(doc.id) },
                                onPermanentDelete = { onPermanentDelete(doc.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        UserManualDialog(
            onDismiss = {
                showManualDialog = false
                if (manualIsAuto) {
                    manualIsAuto = false
                    helpPulse++
                    Toast.makeText(manualContext, "El manual queda aquí arriba, en el ícono (?)", Toast.LENGTH_LONG).show()
                }
            },
            showDontShowAgainOption = manualIsAuto,
            onClosedWithChoice = onManualAutoClosed
        )
    }
}

@Composable
private fun EmptyLibraryCard(border: BorderStroke?, title: String, subtitle: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = border,
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(modifier = Modifier.size(60.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(30.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DraftRecordListItem(
    draft: SavedDraftRecord,
    largeTargets: Boolean,
    border: BorderStroke?,
    onResume: () -> Unit,
    onDelete: () -> Unit
) {
    val firstRaw = draft.pages.firstOrNull()?.rawFilePath
    val thumb by produceState<ImageBitmap?>(initialValue = null, key1 = firstRaw, key2 = draft.updatedAt) {
        value = if (firstRaw != null) {
            withContext(Dispatchers.IO) {
                ImageUtils.loadUprightBitmap(File(firstRaw), maxDimension = 260, preserveElongatedDetail = false)?.asImageBitmap()
            }
        } else null
    }
    val dateStr = remember(draft.updatedAt) { SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault()).format(Date(draft.updatedAt)) }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onResume),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = border,
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(if (largeTargets) 16.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(width = 58.dp, height = 74.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) Image(bitmap = bmp, contentDescription = draft.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.EditNote, contentDescription = null)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(draft.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text("${draft.pages.size} pág. • ${draft.scanMode.label} • $dateStr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("Toca para retomar y terminar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar borrador", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentListItem(
    doc: ScannedDocument, repository: DocumentRepository, isTrashTab: Boolean,
    largeTargets: Boolean, border: BorderStroke?, horizontalPadding: Boolean,
    onClick: () -> Unit, onRestore: () -> Unit, onPermanentDelete: () -> Unit,
    selectionActive: Boolean = false, selected: Boolean = false,
    onLongClick: () -> Unit = {}, onShare: () -> Unit = {}
) {
    val firstPage = doc.pages.firstOrNull()
    var thumb by remember(firstPage?.processedImagePath, doc.updatedAt, doc.isVaultLocked) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(firstPage?.processedImagePath, doc.updatedAt, doc.isVaultLocked) {
        if (firstPage != null) thumb = repository.loadPageBitmap(firstPage, maxDimension = 260)
    }
    val dateStr = remember(doc.updatedAt) { SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault()).format(Date(doc.updatedAt)) }

    Card(
        modifier = Modifier.fillMaxWidth().then(if (horizontalPadding) Modifier.padding(horizontal = 16.dp) else Modifier).clip(RoundedCornerShape(18.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else border,
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(if (largeTargets) 16.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(width = 58.dp, height = 74.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (thumb != null) Image(bitmap = thumb!!.asImageBitmap(), contentDescription = doc.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.Description, contentDescription = null)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(doc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (doc.isVaultLocked && !isTrashTab) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Lock, contentDescription = "Carpeta Segura", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp)) }
                    if (doc.isFavorite && !isTrashTab) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Star, contentDescription = "Favorito", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) }
                    if (doc.watermark != null && !isTrashTab) { Spacer(Modifier.width(6.dp)); Icon(Icons.AutoMirrored.Rounded.BrandingWatermark, contentDescription = "Marca de agua", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(15.dp)) }
                }
                Spacer(Modifier.height(3.dp))
                Text("${doc.pages.size} pág. • ${doc.folder} • $dateStr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (doc.tags.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(doc.tags.joinToString(" ") { "#$it" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!isTrashTab && selectionActive) {
                Icon(if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, contentDescription = if (selected) "Seleccionado" else "Sin seleccionar",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
            } else if (!isTrashTab && doc.pages.isNotEmpty()) {
                IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, contentDescription = "Compartir ${doc.title}", tint = MaterialTheme.colorScheme.primary) }
            }
            if (isTrashTab) {
                IconButton(onClick = onRestore) { Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restaurar") }
                IconButton(onClick = onPermanentDelete) { Icon(Icons.Rounded.DeleteForever, contentDescription = "Borrar", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun QuickActionCard(item: QuickActionItem, largeTargets: Boolean, border: BorderStroke?, onClick: () -> Unit) {
    Card(
        modifier = Modifier.width(if (largeTargets) 150.dp else 134.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = border,
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(if (largeTargets) 16.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.size(if (largeTargets) 46.dp else 40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(item.icon, contentDescription = item.title, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(item.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
