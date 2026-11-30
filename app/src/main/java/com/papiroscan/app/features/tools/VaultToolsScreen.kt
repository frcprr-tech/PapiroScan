package com.papiroscan.app.features.tools

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.ai.LocalDocumentIntelligence
import com.papiroscan.app.core.ai.VaultAnalytics
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.ScannedDocument
import com.papiroscan.app.core.ocr.OcrEngineMode
import com.papiroscan.app.core.ocr.PaddleOnnxOcrEngine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultToolsScreen(
    documents: List<ScannedDocument>,
    repository: DocumentRepository,
    isVaultUnlocked: Boolean,
    onOpenDocument: (String) -> Unit,
    onOpenPdfCompressor: () -> Unit = {},
    onOpenPdfSign: () -> Unit = {},
    onOpenPdfPageTools: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ocrEngine = remember(context) { PaddleOnnxOcrEngine(context) }

    DisposableEffect(ocrEngine) {
        onDispose { ocrEngine.close() }
    }

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var analytics by remember { mutableStateOf<VaultAnalytics?>(null) }
    var isLoadingAnalytics by remember { mutableStateOf(true) }
    val batchProgress by repository.batchOcrProgress.collectAsState()
    val isBatchOcrRunning = batchProgress != null
    val batchOcrProgress = batchProgress.orEmpty()

    var selectedForMerge by remember { mutableStateOf<List<String>>(emptyList()) }
    var mergeTitle by remember {
        val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
        mutableStateOf("Combinado ${fmt.format(Date())}")
    }
    var mergeFolder by remember { mutableStateOf("General") }
    var isMerging by remember { mutableStateOf(false) }

    LaunchedEffect(documents, isVaultUnlocked) {
        isLoadingAnalytics = true
        analytics = repository.computeVaultAnalytics(includeVault = isVaultUnlocked)
        isLoadingAnalytics = false
    }

    val eligibleDocs = remember(documents, isVaultUnlocked) {
        documents.filter { !it.isTrashed && (!it.isVaultLocked || isVaultUnlocked) }
    }

    val pendingOcrDocs = remember(eligibleDocs) {
        eligibleDocs.filter { !it.hasOcrContent }
    }

    val smartSuggestions = remember(eligibleDocs) {
        eligibleDocs
            .filter { it.hasOcrContent && (it.folder == "General" || it.tags.isEmpty()) }
            .take(5)
            .map { doc -> doc to LocalDocumentIntelligence.classifyAndSuggestMetadata(doc) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("IA y Utilidades", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Análisis 100% en tu dispositivo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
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
            PrimaryTabRow(selectedTabIndex = activeTab) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    text = { Text("IA y Duplicados") },
                    icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    text = { Text("Combinar Docs") },
                    icon = { Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }

            when (activeTab) {
                0 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Card(
                                onClick = onOpenPdfSign,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text("Firmar o rellenar un PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Contratos, formularios, permisos. El texto del PDF se conserva: no se vuelve foto.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Card(
                                onClick = onOpenPdfCompressor,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Compress, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text("Reducir peso de un PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Para plataformas que limitan el tamaño. Funciona con cualquier PDF del teléfono.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Card(
                                onClick = onOpenPdfPageTools,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Rounded.CallSplit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text("Unir, dividir y girar PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Une varios PDF, saca o reordena páginas, gira. El texto se conserva.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Storage,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Resumen de tu bóveda",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    val stats = analytics
                                    if (isLoadingAnalytics && stats == null) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    } else if (stats != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            StatTile("Documentos", "${stats.totalDocs}", Modifier.weight(1f))
                                            StatTile("Páginas", "${stats.totalPages}", Modifier.weight(1f))
                                            StatTile("Tamaño", formatBytes(stats.storageBytes), Modifier.weight(1f))
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            StatTile("Con OCR", "${stats.ocrIndexedDocs}/${stats.totalDocs}", Modifier.weight(1f))
                                            StatTile("Carpeta Segura", "${stats.vaultLockedDocs}", Modifier.weight(1f))
                                            StatTile("Papelera", "${stats.trashedDocs}", Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DocumentScanner,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Indexado OCR automático",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = if (pendingOcrDocs.isEmpty()) {
                                            "Todos tus documentos visibles ya tienen texto OCR indexado para búsqueda y clasificación."
                                        } else {
                                            "Hay ${pendingOcrDocs.size} documento(s) sin texto OCR extraído."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (isBatchOcrRunning) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        Text(
                                            text = batchOcrProgress,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else if (pendingOcrDocs.isNotEmpty()) {
                                        Button(
                                            onClick = {
                                                // Corre en segundo plano: puedes salir de esta pantalla y sigue
                                                repository.startBatchOcr(pendingOcrDocs.map { it.id }, ocrEngine)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Extraer OCR pendientes (${pendingOcrDocs.size})")
                                        }
                                    }
                                }
                            }
                        }

                        if (smartSuggestions.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Sugerencias inteligentes de organización",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            items(smartSuggestions, key = { it.first.id }) { (doc, suggestion) ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Actual: ${doc.title}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Sugerido: ${suggestion.suggestedTitle}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Carpeta: ${suggestion.suggestedFolder} • ${suggestion.suggestedTags.joinToString(" ") { "#$it" }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(onClick = { onOpenDocument(doc.id) }) {
                                                Text("Abrir")
                                            }
                                            Button(
                                                onClick = {
                                                    repository.renameAndTag(
                                                        docId = doc.id,
                                                        newTitle = suggestion.suggestedTitle,
                                                        folder = suggestion.suggestedFolder,
                                                        tags = suggestion.suggestedTags
                                                    )
                                                    Toast.makeText(
                                                        context,
                                                        "Organizado en ${suggestion.suggestedFolder}",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            ) {
                                                Text("Aplicar IA")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Text(
                                text = "Detección de duplicados",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        val dups = analytics?.duplicates.orEmpty()
                        if (dups.isEmpty()) {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "No se detectaron documentos duplicados en tu biblioteca.",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        } else {
                            items(dups, key = { "${it.docAId}_${it.docBId}" }) { pair ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = pair.reason,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Text(
                                            text = "A: ${pair.docATitle}\nB: ${pair.docBTitle}",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { onOpenDocument(pair.docAId) },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Ver A")
                                            }
                                            OutlinedButton(
                                                onClick = { onOpenDocument(pair.docBId) },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Ver B")
                                            }
                                            IconButton(
                                                onClick = {
                                                    repository.moveToTrash(pair.docBId)
                                                    Toast.makeText(
                                                        context,
                                                        "«${pair.docBTitle}» enviado a papelera",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Mover copia B a papelera",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Selecciona 2 o más documentos para fusionarlos en un nuevo documento multipágina.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = mergeTitle,
                            onValueChange = { mergeTitle = it },
                            label = { Text("Título del nuevo documento") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = mergeFolder,
                            onValueChange = { mergeFolder = it },
                            label = { Text("Carpeta destino") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (eligibleDocs.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("No hay documentos disponibles para combinar.")
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(eligibleDocs, key = { it.id }) { doc ->
                                    val orderIndex = selectedForMerge.indexOf(doc.id)
                                    val isSelected = orderIndex >= 0
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            }
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedForMerge = if (isSelected) {
                                                    selectedForMerge.filterNot { it == doc.id }
                                                } else {
                                                    selectedForMerge + doc.id
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = { checked ->
                                                    selectedForMerge = if (checked) {
                                                        selectedForMerge + doc.id
                                                    } else {
                                                        selectedForMerge.filterNot { it == doc.id }
                                                    }
                                                }
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = doc.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${doc.pages.size} pág. • ${doc.folder}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (isSelected) {
                                                Text(
                                                    text = "#${orderIndex + 1}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            enabled = selectedForMerge.size >= 2 && !isMerging,
                            onClick = {
                                isMerging = true
                                scope.launch {
                                    val merged = repository.mergeDocuments(
                                        docIds = selectedForMerge,
                                        newTitle = mergeTitle,
                                        folder = mergeFolder
                                    )
                                    isMerging = false
                                    if (merged != null) {
                                        selectedForMerge = emptyList()
                                        Toast.makeText(
                                            context,
                                            "Combinado en «${merged.title}» (${merged.pages.size} pág.)",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        onOpenDocument(merged.id)
                                    } else {
                                        Toast.makeText(context, "No se pudo combinar", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isMerging) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (selectedForMerge.size < 2) {
                                    "Selecciona al menos 2 documentos"
                                } else {
                                    "Combinar ${selectedForMerge.size} documentos"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(vertical = 4.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatBytes(bytes: Long): String {
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt().coerceAtLeast(1)} KB"
    val mb = kb / 1024.0
    return String.format(Locale.getDefault(), "%.1f MB", mb)
}
