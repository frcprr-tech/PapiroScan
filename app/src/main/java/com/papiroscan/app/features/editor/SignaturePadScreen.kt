package com.papiroscan.app.features.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.SavedSignature
import com.papiroscan.app.core.data.SignatureVectorPoint
import com.papiroscan.app.core.data.SignatureVectorStroke
import com.papiroscan.app.core.ui.components.ColorPickerDialog
import com.papiroscan.app.core.ui.components.isLightColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private val QuickSignatureColors = listOf(
    "Negro" to 0xFF0F172AL,
    "Azul" to 0xFF1D4ED8L,
    "Azul marino" to 0xFF1E3A8AL,
    "Rojo" to 0xFFB91C1CL,
    "Verde" to 0xFF15803DL,
    "Blanco" to 0xFFFFFFFFL
)

private val SignatureWidthNormOptions = listOf(
    "Fino" to 0.0045f,
    "Medio" to 0.0085f,
    "Grueso" to 0.014f,
    "Extra" to 0.022f
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignaturePadScreen(
    repository: DocumentRepository,
    onSignatureSelected: (SavedSignature) -> Unit,
    onBack: () -> Unit
) {
    val signatures by repository.signatures.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()

    var serializedStrokesJson by rememberSaveable { mutableStateOf("[]") }
    val redoStrokes = remember { mutableStateListOf<SignatureVectorStroke>() }
    val strokes = remember {
        mutableStateListOf<SignatureVectorStroke>().apply {
            val initial = runCatching {
                Json.decodeFromString<List<SignatureVectorStroke>>(serializedStrokesJson)
            }.getOrDefault(emptyList())
            addAll(initial)
        }
    }

    fun syncStrokesToSavedState() {
        serializedStrokesJson = Json.encodeToString(strokes.toList())
    }

    val activePointsNorm = remember { mutableStateListOf<SignatureVectorPoint>() }
    var isDrawing by remember { mutableStateOf(false) }

    var selectedInkArgb by rememberSaveable { mutableLongStateOf(QuickSignatureColors[0].second) }
    var selectedWidthNorm by rememberSaveable { mutableFloatStateOf(SignatureWidthNormOptions[1].second) }
    var signatureName by rememberSaveable { mutableStateOf("") }
    var editingSignatureId by rememberSaveable { mutableStateOf<String?>(null) }

    var isBusy by remember { mutableStateOf(false) }
    var showColorPickerForPad by remember { mutableStateOf(false) }
    var pendingDeleteSignature by remember { mutableStateOf<SavedSignature?>(null) }
    var editingSavedSignature by remember { mutableStateOf<SavedSignature?>(null) }
    var recoloringSignature by remember { mutableStateOf<SavedSignature?>(null) }
    var signatureRefreshTick by remember { mutableIntStateOf(0) }

    val latestInkArgb by rememberUpdatedState(selectedInkArgb)
    val latestWidthNorm by rememberUpdatedState(selectedWidthNorm)
    val latestIsBusy by rememberUpdatedState(isBusy)

    val galleryImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBusy = true
                val label = signatureName.trim().ifBlank { "Firma importada ${signatures.size + 1}" }
                val imported = repository.importSignatureFromUri(uri, label)
                isBusy = false
                if (imported != null) {
                    signatureName = ""
                    val result = snackbarHostState.showSnackbar(
                        message = "Firma importada sin fondo",
                        actionLabel = "Usar",
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        onSignatureSelected(imported)
                    }
                } else {
                    snackbarHostState.showSnackbar("No se pudo leer la imagen seleccionada")
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (editingSignatureId != null) "Editando firma" else "Firmas",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Desliza abajo para ver tus firmas guardadas",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                },
                actions = {
                    if (editingSignatureId != null) {
                        TextButton(
                            onClick = {
                                editingSignatureId = null
                                signatureName = ""
                                strokes.clear()
                                activePointsNorm.clear()
                                syncStrokesToSavedState()
                            }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Nueva firma")
                        }
                    }
                    TextButton(
                        enabled = !isBusy,
                        onClick = { galleryImportLauncher.launch("image/*") }
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Importar firma desde la galería")
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val gridCols = if (maxWidth >= 700.dp) 3 else 2

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState, enabled = !isDrawing)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val lightInk = isLightColor(selectedInkArgb)
                val padBackground = if (lightInk) Color(0xFF1E293B) else Color(0xFFFFFFFF)
                val guideColor = if (lightInk) Color(0xFF64748B) else Color(0xFFCBD5E1)
                val hintTextColor = if (lightInk) Color(0xFFCBD5E1) else Color(0xFF64748B)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2.15f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(padBackground)
                                .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(12.dp))
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        if (latestIsBusy) return@awaitEachGesture
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        isDrawing = true

                                        val w = size.width.coerceAtLeast(1).toFloat()
                                        val h = size.height.coerceAtLeast(1).toFloat()
                                        val strokeInk = latestInkArgb
                                        val strokeWidth = latestWidthNorm

                                        activePointsNorm.clear()
                                        activePointsNorm.add(
                                            SignatureVectorPoint(
                                                x = (down.position.x / w).coerceIn(0f, 1f),
                                                y = (down.position.y / h).coerceIn(0f, 1f)
                                            )
                                        )

                                        try {
                                            drag(down.id) { change ->
                                                change.consume()
                                                for (hist in change.historical) {
                                                    val hx = (hist.position.x / w).coerceIn(0f, 1f)
                                                    val hy = (hist.position.y / h).coerceIn(0f, 1f)
                                                    val last = activePointsNorm.lastOrNull()
                                                    if (last == null || hypot(hx - last.x, hy - last.y) >= 0.002f) {
                                                        activePointsNorm.add(SignatureVectorPoint(hx, hy))
                                                    }
                                                }
                                                val cx = (change.position.x / w).coerceIn(0f, 1f)
                                                val cy = (change.position.y / h).coerceIn(0f, 1f)
                                                val last = activePointsNorm.lastOrNull()
                                                if (last == null || hypot(cx - last.x, cy - last.y) >= 0.002f) {
                                                    activePointsNorm.add(SignatureVectorPoint(cx, cy))
                                                }
                                            }
                                        } finally {
                                            if (activePointsNorm.isNotEmpty()) {
                                                redoStrokes.clear()
                                                strokes.add(
                                                    SignatureVectorStroke(
                                                        points = activePointsNorm.toList(),
                                                        colorArgb = strokeInk.toInt(),
                                                        widthNorm = strokeWidth
                                                    )
                                                )
                                                activePointsNorm.clear()
                                                syncStrokesToSavedState()
                                            }
                                            isDrawing = false
                                        }
                                    }
                                }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val guideY = size.height * 0.78f
                                drawLine(
                                    color = guideColor,
                                    start = Offset(28f, guideY),
                                    end = Offset(size.width - 28f, guideY),
                                    strokeWidth = 2f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                                )

                                val refDim = max(size.width, size.height)
                                for (stroke in strokes) {
                                    val pts = stroke.points.map { Offset(it.x * size.width, it.y * size.height) }
                                    drawSmoothStroke(
                                        points = pts,
                                        color = Color(stroke.colorArgb),
                                        strokeWidthPx = (stroke.widthNorm * refDim).coerceAtLeast(2.5f)
                                    )
                                }
                                if (activePointsNorm.isNotEmpty()) {
                                    val pts = activePointsNorm.map { Offset(it.x * size.width, it.y * size.height) }
                                    drawSmoothStroke(
                                        points = pts,
                                        color = Color(selectedInkArgb.toInt()),
                                        strokeWidthPx = (selectedWidthNorm * refDim).coerceAtLeast(2.5f)
                                    )
                                }
                            }

                            if (strokes.isEmpty() && activePointsNorm.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(bottom = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Draw,
                                        contentDescription = null,
                                        tint = hintTextColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Firme aquí con el dedo o stylus",
                                        color = hintTextColor,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                QuickSignatureColors.forEach { (label, argb) ->
                                    val selected = (selectedInkArgb and 0xFFFFFFL) == (argb and 0xFFFFFFL)
                                    val light = isLightColor(argb)
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                shape = CircleShape
                                            )
                                            .clickable { selectedInkArgb = argb },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = label,
                                                tint = if (light) Color.Black else Color.White,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = { showColorPickerForPad = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Palette, contentDescription = "Más colores", tint = MaterialTheme.colorScheme.primary)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    enabled = strokes.isNotEmpty() && !isBusy,
                                    onClick = {
                                        if (strokes.isNotEmpty()) {
                                            redoStrokes.add(strokes.removeAt(strokes.lastIndex))
                                            syncStrokesToSavedState()
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Deshacer trazo")
                                }
                                IconButton(
                                    enabled = redoStrokes.isNotEmpty() && !isBusy,
                                    onClick = {
                                        if (redoStrokes.isNotEmpty()) {
                                            strokes.add(redoStrokes.removeAt(redoStrokes.lastIndex))
                                            syncStrokesToSavedState()
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Rehacer trazo")
                                }
                                IconButton(
                                    enabled = strokes.isNotEmpty() && !isBusy,
                                    onClick = {
                                        strokes.clear()
                                        activePointsNorm.clear()
                                        syncStrokesToSavedState()
                                    }
                                ) {
                                    Icon(Icons.Default.DeleteSweep, contentDescription = "Limpiar firma")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SignatureWidthNormOptions.forEach { (label, widthNorm) ->
                                FilterChip(
                                    selected = abs(selectedWidthNorm - widthNorm) < 0.001f,
                                    onClick = { selectedWidthNorm = widthNorm },
                                    label = { Text(label) }
                                )
                            }
                            if (strokes.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        val recolored = strokes.map { it.copy(colorArgb = selectedInkArgb.toInt()) }
                                        strokes.clear()
                                        strokes.addAll(recolored)
                                        syncStrokesToSavedState()
                                    }
                                ) {
                                    Text("Aplicar color a todo")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = signatureName,
                                onValueChange = { signatureName = it },
                                placeholder = { Text("Nombre (opcional)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                enabled = strokes.isNotEmpty() && !isBusy,
                                onClick = {
                                    scope.launch {
                                        isBusy = true
                                        val currentStrokes = strokes.toList()
                                        val bitmap = withContext(Dispatchers.Default) {
                                            renderNormalizedStrokesToTransparentBitmap(currentStrokes)
                                        }
                                        if (bitmap != null) {
                                            val targetEditId = editingSignatureId
                                            val saved = if (targetEditId != null) {
                                                repository.updateSavedSignature(
                                                    sigId = targetEditId,
                                                    newName = signatureName.trim(),
                                                    newBitmap = bitmap,
                                                    newVectorStrokes = currentStrokes
                                                )
                                            } else {
                                                repository.saveDrawnSignature(
                                                    name = signatureName.trim(),
                                                    transparentPngBitmap = bitmap,
                                                    vectorStrokes = currentStrokes
                                                )
                                            }
                                            bitmap.recycle()
                                            signatureRefreshTick++
                                            strokes.clear()
                                            activePointsNorm.clear()
                                            syncStrokesToSavedState()
                                            signatureName = ""
                                            editingSignatureId = null
                                            isBusy = false
                                            if (saved != null) onSignatureSelected(saved)
                                        } else {
                                            isBusy = false
                                            snackbarHostState.showSnackbar("Dibuja una firma válida antes de guardar")
                                        }
                                    }
                                }
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                } else {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (editingSignatureId != null) "Actualizar" else "Guardar")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Firmas guardadas (${signatures.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (signatures.isNotEmpty()) {
                        Text("Toca una para usar", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (signatures.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Aún no tienes firmas guardadas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(6.dp))
                            Text("Dibuja arriba o importa una foto desde galería.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(onClick = { galleryImportLauncher.launch("image/*") }) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Importar firma")
                            }
                        }
                    }
                } else {
                    signatures.chunked(gridCols).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { sig ->
                                Box(modifier = Modifier.weight(1f)) {
                                    SavedSignatureCard(
                                        signature = sig,
                                        refreshTick = signatureRefreshTick,
                                        onUse = { onSignatureSelected(sig) },
                                        onEdit = { editingSavedSignature = sig },
                                        onDeleteRequest = { pendingDeleteSignature = sig }
                                    )
                                }
                            }
                            repeat(gridCols - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showColorPickerForPad) {
        ColorPickerDialog(
            initialColorArgb = selectedInkArgb,
            title = "Color de firma",
            onDismiss = { showColorPickerForPad = false },
            onConfirm = { newColor ->
                selectedInkArgb = newColor
                showColorPickerForPad = false
            }
        )
    }

    editingSavedSignature?.let { target ->
        var draftName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { editingSavedSignature = null },
            title = { Text("Editar firma") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        label = { Text("Nombre de la firma") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            editingSavedSignature = null
                            recoloringSignature = target
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Cambiar color (ej. Blanco, Azul, Negro)")
                    }
                    if (target.vectorStrokes.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                editingSavedSignature = null
                                editingSignatureId = target.id
                                signatureName = target.name
                                target.vectorStrokes.firstOrNull()?.colorArgb?.let {
                                    selectedInkArgb = it.toLong() and 0xFFFFFFFFL
                                }
                                strokes.clear()
                                strokes.addAll(target.vectorStrokes)
                                syncStrokesToSavedState()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Draw, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Editar trazos en el lienzo")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = draftName.isNotBlank(),
                    onClick = {
                        editingSavedSignature = null
                        scope.launch {
                            repository.updateSavedSignature(target.id, draftName.trim(), null)
                            signatureRefreshTick++
                        }
                    }
                ) {
                    Text("Guardar nombre")
                }
            },
            dismissButton = { TextButton(onClick = { editingSavedSignature = null }) { Text("Cancelar") } }
        )
    }

    recoloringSignature?.let { target ->
        val initColor = target.vectorStrokes.firstOrNull()?.colorArgb?.let { it.toLong() and 0xFFFFFFFFL } ?: 0xFF0F172AL
        ColorPickerDialog(
            initialColorArgb = initColor,
            title = "Nuevo color para \"${target.name}\"",
            onDismiss = { recoloringSignature = null },
            onConfirm = { newColorArgb ->
                recoloringSignature = null
                scope.launch {
                    isBusy = true
                    repository.recolorSavedSignature(target.id, newColorArgb.toInt())
                    signatureRefreshTick++
                    isBusy = false
                    snackbarHostState.showSnackbar("Color de firma actualizado")
                }
            }
        )
    }

    pendingDeleteSignature?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSignature = null },
            title = { Text("Eliminar firma") },
            text = { Text("¿Deseas borrar permanentemente \"${target.name}\" de tu bóveda de firmas?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        repository.deleteSignature(target.id)
                        pendingDeleteSignature = null
                    }
                ) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteSignature = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun SavedSignatureCard(
    signature: SavedSignature,
    refreshTick: Int,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val previewBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = signature.imagePath,
        key2 = refreshTick
    ) {
        value = withContext(Dispatchers.IO) {
            val file = File(signature.imagePath)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
        }
    }
    val dateLabel = remember(signature.createdAt) {
        SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(signature.createdAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onUse),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(78.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF94A3B8).copy(alpha = 0.25f))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = previewBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = signature.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(signature.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(dateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Editar firma", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onDeleteRequest, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Eliminar firma", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSmoothStroke(
    points: List<Offset>,
    color: Color,
    strokeWidthPx: Float
) {
    if (points.isEmpty()) return
    if (points.size == 1) {
        drawCircle(color = color, radius = strokeWidthPx / 2f, center = points.first())
        return
    }
    val path = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val midX = (prev.x + curr.x) / 2f
            val midY = (prev.y + curr.y) / 2f
            quadraticTo(prev.x, prev.y, midX, midY)
        }
        lineTo(points.last().x, points.last().y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun renderNormalizedStrokesToTransparentBitmap(
    strokes: List<SignatureVectorStroke>
): Bitmap? {
    if (strokes.isEmpty()) return null
    val virtW = 2150f
    val virtH = 1000f

    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    var maxStrokePx = 8f

    for (stroke in strokes) {
        maxStrokePx = max(maxStrokePx, stroke.widthNorm * virtW)
        for (pt in stroke.points) {
            val px = pt.x * virtW
            val py = pt.y * virtH
            minX = min(minX, px)
            minY = min(minY, py)
            maxX = max(maxX, px)
            maxY = max(maxY, py)
        }
    }
    if (!minX.isFinite() || !minY.isFinite()) return null

    val margin = maxStrokePx * 1.6f + 24f
    val srcLeft = (minX - margin).coerceAtLeast(0f)
    val srcTop = (minY - margin).coerceAtLeast(0f)
    val srcRight = (maxX + margin).coerceAtMost(virtW)
    val srcBottom = (maxY + margin).coerceAtMost(virtH)

    val srcW = (srcRight - srcLeft).coerceAtLeast(48f)
    val srcH = (srcBottom - srcTop).coerceAtLeast(48f)

    val targetScale = (1200f / max(srcW, srcH)).coerceIn(0.6f, 2.2f)
    val outW = (srcW * targetScale).toInt().coerceIn(80, 1400)
    val outH = (srcH * targetScale).toInt().coerceIn(80, 1400)

    val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(AndroidColor.TRANSPARENT)
    val androidCanvas = AndroidCanvas(bitmap)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    val dotPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.FILL
    }

    for (stroke in strokes) {
        val pts = stroke.points
        if (pts.isEmpty()) continue
        val strokeWidthPx = (stroke.widthNorm * virtW * targetScale).coerceAtLeast(3f)
        if (pts.size == 1) {
            dotPaint.color = stroke.colorArgb
            androidCanvas.drawCircle(
                (pts[0].x * virtW - srcLeft) * targetScale,
                (pts[0].y * virtH - srcTop) * targetScale,
                strokeWidthPx / 2f,
                dotPaint
            )
            continue
        }
        paint.color = stroke.colorArgb
        paint.strokeWidth = strokeWidthPx
        val path = AndroidPath().apply {
            moveTo((pts[0].x * virtW - srcLeft) * targetScale, (pts[0].y * virtH - srcTop) * targetScale)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val curr = pts[i]
                val px = (prev.x * virtW - srcLeft) * targetScale
                val py = (prev.y * virtH - srcTop) * targetScale
                val mx = (((prev.x + curr.x) * 0.5f) * virtW - srcLeft) * targetScale
                val my = (((prev.y + curr.y) * 0.5f) * virtH - srcTop) * targetScale
                quadTo(px, py, mx, my)
            }
            lineTo((pts.last().x * virtW - srcLeft) * targetScale, (pts.last().y * virtH - srcTop) * targetScale)
        }
        androidCanvas.drawPath(path, paint)
    }

    return bitmap
}
