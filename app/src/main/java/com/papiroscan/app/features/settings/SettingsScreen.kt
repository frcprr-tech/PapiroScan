package com.papiroscan.app.features.settings

import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Check
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Upload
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.papiroscan.app.PapiroScanApplication
import com.papiroscan.app.core.security.BiometricAuthHelper
import com.papiroscan.app.core.security.BiometricAvailability
import com.papiroscan.app.core.settings.AppSettings
import com.papiroscan.app.core.settings.IconPreviewShape
import com.papiroscan.app.core.settings.ThemeMode
import com.papiroscan.app.core.sync.CloudAndBackupSyncManager
import com.papiroscan.app.core.ui.components.PapiroBrandLogo
import com.papiroscan.app.core.ui.components.UserManualDialog
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class BackupPasswordAction {
    EXPORT_FILE,
    RESTORE_FILE,
    SYNC_SAF,
    RESTORE_SAF,
    UPLOAD_WEBDAV,
    DOWNLOAD_WEBDAV
}

private val SuggestedSecurityQuestions = listOf(
    "¿Cuál es el nombre de tu primera mascota?",
    "¿En qué ciudad naciste?",
    "¿Cómo se llamaba tu primer colegio?",
    "¿Cuál es tu comida favorita?",
    "¿Cuál es el segundo nombre de tu madre?",
    "¿Cuál fue tu primer trabajo?"
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isDarkTheme: Boolean,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectIconShape: (IconPreviewShape) -> Unit,
    onToggleOfflineOnly: (Boolean) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onToggleVaultBiometric: (Boolean) -> Unit,
    onToggleAutoLockOnBackground: (Boolean) -> Unit,
    onToggleAutoSaveToPublic: (Boolean) -> Unit,
    onSaveVaultPinWithRecovery: suspend (pin: String, question: String?, answer: String?) -> String,
    onRegenerateRecoveryCode: suspend () -> String,
    onClearVaultPin: () -> Unit,
    onSaveWebdavConfig: (url: String, user: String, password: String) -> Unit,
    onClearWebdavConfig: () -> Unit,
    onSetSafSyncTreeUri: (String) -> Unit,
    onToggleSyncWifiOnly: (Boolean) -> Unit,
    onSyncCompleted: (Long) -> Unit,
    onVaultRestored: () -> Unit,
    onToggleHighContrast: (Boolean) -> Unit,
    onToggleLargeTouchTargets: (Boolean) -> Unit,
    onSelectDefaultFilter: (String) -> Unit = {},
    /** Pide PIN/huella antes de acciones sensibles (cambiar o quitar PIN, sacar respaldos con la Carpeta Segura). */
    requireVaultAuth: (() -> Unit) -> Unit = { it() },
    documentCount: Int = 0,
    onSetNameTemplate: (String) -> Unit = {},
    onSetAutoNameFromText: (Boolean) -> Unit = {},
    onSetAutoBackup: (enabled: Boolean, password: String?) -> Unit = { _, _ -> },
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncManager = remember(context) { CloudAndBackupSyncManager(context) }

    val biometricStatus = remember(context) {
        BiometricAuthHelper.checkAvailability(context, includeDeviceCredential = true)
    }

    var showPinDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showAutoBackupPass by remember { mutableStateOf(false) }
    var reportText by remember { mutableStateOf("") }
    var generatedRecoveryCode by remember { mutableStateOf<String?>(null) }
    var showWebdavDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var pendingPasswordAction by remember { mutableStateOf<BackupPasswordAction?>(null) }
    var pendingTargetUri by remember { mutableStateOf<Uri?>(null) }
    var isSyncBusy by remember { mutableStateOf(false) }
    var syncStatusMsg by remember { mutableStateOf<String?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> if (uri != null) { pendingTargetUri = uri; pendingPasswordAction = BackupPasswordAction.EXPORT_FILE } }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) { pendingTargetUri = uri; pendingPasswordAction = BackupPasswordAction.RESTORE_FILE } }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onSetSafSyncTreeUri(uri.toString())
            syncStatusMsg = "Carpeta SAF vinculada correctamente"
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver") } },
                title = { Text("Ajustes y Manual", fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { showManualDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Abrir Manual de Uso de PapiroScan")
                    }
                    var showAbout by remember { mutableStateOf(false) }
                    var foundUpdate by remember { mutableStateOf<com.papiroscan.app.core.update.UpdateChecker.Release?>(null) }
                    OutlinedButton(onClick = { showAbout = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Info, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Acerca de · versión ${com.papiroscan.app.BuildConfig.VERSION_NAME}")
                    }
                    if (showAbout) com.papiroscan.app.features.about.AboutDialog(
                        offlineOnly = settings.offlineOnlyMode,
                        onDismiss = { showAbout = false },
                        onUpdateFound = { showAbout = false; foundUpdate = it }
                    )
                    foundUpdate?.let { r -> com.papiroscan.app.features.about.UpdateDialog(r) { foundUpdate = null } }
                    OutlinedButton(onClick = { showReportDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Informar un problema")
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Guardar copia por defecto en Galería / PapiroScan", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Activa automáticamente «Guardar copia» al finalizar un escaneo (Pictures/ o Documents/PapiroScan).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.autoSaveToPublicFolder, onCheckedChange = onToggleAutoSaveToPublic)
                    }
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    val camPrefs = remember { ctx.getSharedPreferences("camera_prefs", android.content.Context.MODE_PRIVATE) }
                    var maxQuality by remember { mutableStateOf(camPrefs.getBoolean(com.papiroscan.app.features.camera.CAMERA_MAX_QUALITY_KEY, true)) }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Fotos en máxima resolución", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                if (maxQuality) "La cámara usa toda la resolución del sensor: más nitidez en letra pequeña y planos. Fotos más pesadas y disparo algo más lento."
                                else "Fotos de ~12 MP: más rápidas y livianas, un poco menos de detalle fino.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = maxQuality, onCheckedChange = { maxQuality = it; camPrefs.edit().putBoolean(com.papiroscan.app.features.camera.CAMERA_MAX_QUALITY_KEY, it).apply() })
                    }
                    if (maxQuality) {
                        var fullSensor by remember { mutableStateOf(camPrefs.getBoolean(com.papiroscan.app.features.camera.CAMERA_SENSOR_FULL_RES_KEY, true)) }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Resolución completa del sensor", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    if (fullSensor) "Usa todos los megapíxeles reales (50 MP o más en los teléfonos que los tienen). Con poca luz puede salir con algo más de grano: si pasa, apágalo."
                                    else "Usa la resolución normal de la cámara (en muchos teléfonos, 12 MP): mejor con poca luz y más rápida.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = fullSensor, onCheckedChange = { fullSensor = it; camPrefs.edit().putBoolean(com.papiroscan.app.features.camera.CAMERA_SENSOR_FULL_RES_KEY, it).apply() })
                        }
                    }
                    val lastSize = remember { camPrefs.getString(com.papiroscan.app.features.camera.CAMERA_LAST_SIZE_KEY, null) }
                    val lastMp = remember { camPrefs.getFloat(com.papiroscan.app.features.camera.CAMERA_LAST_MP_KEY, 0f) }
                    if (lastSize != null && lastMp > 0f) {
                        Text("Última cámara usada: $lastSize (${kotlin.math.round(lastMp).toInt()} MP)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Filtro al escanear", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Se aplica automáticamente en modo Documento y Cédula. Siempre puedes cambiarlo en el editor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.papiroscan.app.core.cv.FilterPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.defaultFilter == preset.name,
                                onClick = { onSelectDefaultFilter(preset.name) },
                                label = { Text(preset.displayName) }
                            )
                        }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nombre automático", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Cada escaneo se nombra solo con esta plantilla. Puedes cambiar el nombre al guardar.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    var templateDraft by remember(settings.nameTemplate) { mutableStateOf(settings.nameTemplate) }
                    var showCustom by remember { mutableStateOf(settings.nameTemplate !in com.papiroscan.app.core.ai.NameTemplate.PRESETS) }
                    val nt = com.papiroscan.app.core.ai.NameTemplate
                    // Cada opción se muestra como quedaría el nombre, no con etiquetas entre llaves
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        nt.PRESETS.forEach { pre ->
                            val selected = settings.nameTemplate == pre && !showCustom
                            FilterChip(
                                selected = selected,
                                onClick = { templateDraft = pre; showCustom = false; onSetNameTemplate(pre) },
                                leadingIcon = if (selected) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
                                label = {
                                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                        Text(nt.expand(pre, "Factura", "EPM"), fontWeight = FontWeight.SemiBold)
                                        Text(nt.describe(pre), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        FilterChip(
                            selected = showCustom,
                            onClick = { showCustom = true },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            label = { Text("Personalizado…") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (showCustom) {
                        Text("Toca para agregar partes al nombre:", style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            nt.TOKEN_LABELS.forEach { (tk, label) ->
                                AssistChip(
                                    onClick = { templateDraft = (templateDraft + " " + tk).trim(); onSetNameTemplate(templateDraft) },
                                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(label) }
                                )
                            }
                            AssistChip(
                                onClick = { templateDraft = ""; onSetNameTemplate(nt.DEFAULT) },
                                leadingIcon = { Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Borrar") }
                            )
                        }
                        OutlinedTextField(
                            value = templateDraft,
                            onValueChange = { templateDraft = it; onSetNameTemplate(it.ifBlank { nt.DEFAULT }) },
                            label = { Text("Texto fijo y partes (opcional)") },
                            supportingText = { Text(nt.describe(templateDraft).ifBlank { "Vacío: se usa Tipo · Empresa · Fecha" }) },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        "Ejemplo: " + com.papiroscan.app.core.ai.NameTemplate.expand(templateDraft, "Factura", "EPM"),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Leer el texto para nombrar", style = MaterialTheme.typography.bodyLarge)
                            Text("Completa {tipo} y {empresa} leyendo la primera página (sin internet).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.autoNameFromText, onCheckedChange = onSetAutoNameFromText)
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Respaldo automático semanal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Una vez por semana, solo mientras el teléfono carga (y con wifi si es WebDAV). Va cifrado con tu contraseña a la carpeta o al WebDAV de abajo.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoBackupEnabled,
                            onCheckedChange = { on ->
                                if (!on) onSetAutoBackup(false, null)
                                else if (settings.safSyncTreeUri.isBlank() && settings.webdavUrl.isBlank())
                                    Toast.makeText(context, "Primero elige una carpeta de respaldo o configura WebDAV (más abajo)", Toast.LENGTH_LONG).show()
                                else requireVaultAuth { showAutoBackupPass = true }
                            }
                        )
                    }
                    if (settings.autoBackupEnabled && settings.lastSyncAt > 0) {
                        Text(
                            "Último respaldo: " + java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(settings.lastSyncAt)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Apariencia de la interfaz", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = settings.themeMode == ThemeMode.SYSTEM, onClick = { onSelectTheme(ThemeMode.SYSTEM) }, label = { Text("Sistema") })
                        FilterChip(selected = settings.themeMode == ThemeMode.LIGHT, onClick = { onSelectTheme(ThemeMode.LIGHT) }, label = { Text("Claro") })
                        FilterChip(selected = settings.themeMode == ThemeMode.DARK, onClick = { onSelectTheme(ThemeMode.DARK) }, label = { Text("Oscuro") })
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))
                    Text("Vista previa del ícono adaptativo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("El launcher adapta automáticamente nuestro ícono en modo claro/oscuro.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ShapePreviewOption("Redondo", IconPreviewShape.CIRCLE, settings.previewShape == IconPreviewShape.CIRCLE, isDarkTheme) { onSelectIconShape(IconPreviewShape.CIRCLE) }
                        ShapePreviewOption("Cuadrado", IconPreviewShape.ROUNDED_SQUARE, settings.previewShape == IconPreviewShape.ROUNDED_SQUARE, isDarkTheme) { onSelectIconShape(IconPreviewShape.ROUNDED_SQUARE) }
                        ShapePreviewOption("En gota", IconPreviewShape.TEARDROP, settings.previewShape == IconPreviewShape.TEARDROP, isDarkTheme) { onSelectIconShape(IconPreviewShape.TEARDROP) }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Seguridad y Carpeta Segura", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when (biometricStatus) {
                            BiometricAvailability.READY -> "Biometría o credencial del dispositivo lista."
                            BiometricAvailability.NOT_ENROLLED -> "Sin biometría configurada en el sistema; usa un PIN local."
                            BiometricAvailability.NO_HARDWARE -> "Este equipo no tiene sensor biométrico; usa un PIN local."
                            BiometricAvailability.UNAVAILABLE -> "Biometría no disponible temporalmente; usa un PIN local."
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    val canEnableLock = biometricStatus == BiometricAvailability.READY || settings.hasVaultPin
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Bloquear PapiroScan al abrir", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Exige huella, rostro o PIN para entrar a la app.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.appLockEnabled, enabled = canEnableLock || settings.appLockEnabled, onCheckedChange = onToggleAppLock)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Biometría en Carpeta Segura", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                            Text("Documentos cifrados con AES-256-GCM en reposo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.vaultBiometricEnabled, onCheckedChange = onToggleVaultBiometric)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Bloquear al salir a segundo plano", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Limpia la caché descifrada y vuelve a exigir acceso.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.autoLockOnBackground, onCheckedChange = onToggleAutoLockOnBackground)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { requireVaultAuth { showPinDialog = true } }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Pin, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (settings.hasVaultPin) "Cambiar PIN" else "Configurar PIN")
                        }
                        if (settings.hasVaultPin && !settings.appLockEnabled) {
                            TextButton(onClick = { requireVaultAuth(onClearVaultPin) }) { Text("Quitar PIN", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    if (settings.hasVaultPin) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { requireVaultAuth { scope.launch { generatedRecoveryCode = onRegenerateRecoveryCode() } } }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generar nuevo código de recuperación de PIN")
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = buildString {
                                append("Si olvidas tu PIN podrás restablecerlo con: biometría del sistema")
                                if (settings.hasRecoveryCode) append(", tu Código de Recuperación")
                                if (settings.hasSecurityQuestion) append(" o tu Pregunta de Seguridad")
                                append(".")
                            },
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Sincronización y Respaldo Cifrado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Todos los respaldos (.pscanbackup) se cifran con AES-256-GCM y tu contraseña antes de salir del teléfono.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (settings.lastSyncAt > 0L) {
                        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                        Text("Última sincronización: ${fmt.format(Date(settings.lastSyncAt))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (isSyncBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Procesando respaldo...", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    syncStatusMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !isSyncBusy, onClick = { val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date()); exportBackupLauncher.launch("PapiroScan_$stamp.pscanbackup") }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Exportar")
                        }
                        OutlinedButton(enabled = !isSyncBusy, onClick = { importBackupLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Restaurar")
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Text("Carpeta compartida (Drive / Syncthing / SD)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(if (settings.safSyncTreeUri.isNotBlank()) "Carpeta SAF vinculada y lista para respaldo local." else "Elige una carpeta del sistema para guardar/restaurar copias sin usar red directa.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !isSyncBusy, onClick = { safFolderLauncher.launch(null) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(if (settings.safSyncTreeUri.isNotBlank()) "Cambiar" else "Elegir carpeta")
                        }
                        if (settings.safSyncTreeUri.isNotBlank()) {
                            Button(enabled = !isSyncBusy, onClick = { pendingPasswordAction = BackupPasswordAction.SYNC_SAF }, modifier = Modifier.weight(1f)) { Text("Guardar ahí") }
                            TextButton(enabled = !isSyncBusy, onClick = { pendingPasswordAction = BackupPasswordAction.RESTORE_SAF }) { Text("Cargar") }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Text("Nube privada WebDAV (Nextcloud / OwnCloud)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = when {
                            settings.offlineOnlyMode -> "Desactiva «Procesamiento 100% en el dispositivo» abajo para habilitar la red WebDAV."
                            settings.hasWebdavConfig -> "Servidor: ${settings.webdavUrl} (${settings.webdavUsername})"
                            else -> "Conecta tu propio servidor Nextcloud, OwnCloud o WebDAV HTTPS."
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Sincronizar solo por Wi-Fi", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = settings.syncWifiOnly, onCheckedChange = onToggleSyncWifiOnly)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !isSyncBusy, onClick = { showWebdavDialog = true }, modifier = Modifier.weight(1f)) { Text(if (settings.hasWebdavConfig) "Editar WebDAV" else "Configurar WebDAV") }
                        if (settings.hasWebdavConfig && !settings.offlineOnlyMode) {
                            Button(enabled = !isSyncBusy, onClick = { pendingPasswordAction = BackupPasswordAction.UPLOAD_WEBDAV }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Subir")
                            }
                            OutlinedButton(enabled = !isSyncBusy, onClick = { pendingPasswordAction = BackupPasswordAction.DOWNLOAD_WEBDAV }) { Text("Bajar") }
                        }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Accesibilidad", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Modo de alto contraste", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Refuerza bordes y contraste en controles y tarjetas.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.highContrastMode, onCheckedChange = onToggleHighContrast)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Controles y botones amplios", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Aumenta el espaciado y tamaño táctil en la biblioteca.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.largeTouchTargets, onCheckedChange = onToggleLargeTouchTargets)
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Procesamiento 100% en el dispositivo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Bloquea sincronización WebDAV y descargas de traducción.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.offlineOnlyMode, onCheckedChange = onToggleOfflineOnly)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    Text("Diagnóstico del motor", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("OpenCV 4.14.0 nativo: ${if (PapiroScanApplication.isOpenCvReady) "Inicializado correctamente" else "No disponible"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text("PDFBox-Android 2.0.27: ${if (PapiroScanApplication.isPdfBoxReady) "Inicializado correctamente" else "No disponible"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    if (showManualDialog) UserManualDialog(onDismiss = { showManualDialog = false })

    if (showAutoBackupPass) {
        var p1 by remember { mutableStateOf("") }
        var p2 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAutoBackupPass = false },
            title = { Text("Contraseña del respaldo automático") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Con ella se cifra cada respaldo. Guárdala en un lugar seguro: sin ella no se puede restaurar.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(p1, { p1 = it }, label = { Text("Contraseña (mín. 6)") }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(p2, { p2 = it }, label = { Text("Repítela") }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = p1.length >= 6 && p1 == p2, onClick = {
                    showAutoBackupPass = false
                    onSetAutoBackup(true, p1)
                    Toast.makeText(context, "Respaldo automático activado", Toast.LENGTH_SHORT).show()
                }) { Text("Activar") }
            },
            dismissButton = { TextButton(onClick = { showAutoBackupPass = false }) { Text("Cancelar") } }
        )
    }

    if (showReportDialog) {
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            icon = { Icon(Icons.Rounded.BugReport, contentDescription = null) },
            title = { Text("Informar un problema") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cuenta qué hacías y qué pasó. Se adjunta un reporte técnico del teléfono y de la app (sin tus documentos, textos, PIN ni contraseñas).", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = reportText, onValueChange = { reportText = it }, minLines = 3, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Ej.: al quitar dedos en una foto con poca luz, la página quedó gris") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showReportDialog = false
                    runCatching { com.papiroscan.app.core.ui.ProblemReport.share(context, reportText, documentCount) }
                        .onFailure { Toast.makeText(context, "No se pudo preparar el reporte", Toast.LENGTH_SHORT).show() }
                    reportText = ""
                }) { Text("Enviar") }
            },
            dismissButton = { TextButton(onClick = { showReportDialog = false }) { Text("Cancelar") } }
        )
    }

    if (showPinDialog) {
        SetupPinFullScreenDialog(
            isReplacing = settings.hasVaultPin,
            initialQuestion = settings.securityQuestion,
            onDismiss = { showPinDialog = false },
            onConfirm = { newPin, question, answer ->
                showPinDialog = false
                scope.launch { generatedRecoveryCode = onSaveVaultPinWithRecovery(newPin, question, answer) }
            }
        )
    }

    generatedRecoveryCode?.let { code ->
        AlertDialog(
            onDismissRequest = { generatedRecoveryCode = null },
            icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
            title = { Text("Guarda tu Código de Recuperación") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Si alguna vez olvidas tu PIN, este código te permitirá desbloquear la app y crear un PIN nuevo:", style = MaterialTheme.typography.bodySmall)
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(code, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(16.dp))
                    }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("PapiroScan Recovery", code))
                            Toast.makeText(context, "Código copiado al portapapeles", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copiar código")
                    }
                }
            },
            confirmButton = { Button(onClick = { generatedRecoveryCode = null }) { Text("Ya lo guardé") } }
        )
    }

    if (showWebdavDialog) {
        WebdavConfigDialog(
            initialUrl = settings.webdavUrl, initialUser = settings.webdavUsername, initialPassword = settings.webdavPassword,
            hasExisting = settings.hasWebdavConfig, offlineOnlyMode = settings.offlineOnlyMode,
            onTest = { url, user, pass ->
                scope.launch {
                    isSyncBusy = true
                    val res = syncManager.testWebdavConnection(url, user, pass, settings.offlineOnlyMode)
                    isSyncBusy = false
                    res.onSuccess { msg -> syncStatusMsg = msg; Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                        .onFailure { err -> syncStatusMsg = err.message; Toast.makeText(context, err.message ?: "Error", Toast.LENGTH_LONG).show() }
                }
            },
            onSave = { url, user, pass -> showWebdavDialog = false; onSaveWebdavConfig(url, user, pass); syncStatusMsg = "Configuración WebDAV guardada" },
            onClear = { showWebdavDialog = false; onClearWebdavConfig(); syncStatusMsg = "Configuración WebDAV eliminada" },
            onDismiss = { showWebdavDialog = false }
        )
    }

    pendingPasswordAction?.let { action ->
        BackupPasswordDialog(
            isRestore = action in setOf(BackupPasswordAction.RESTORE_FILE, BackupPasswordAction.RESTORE_SAF, BackupPasswordAction.DOWNLOAD_WEBDAV),
            onDismiss = { pendingPasswordAction = null; pendingTargetUri = null },
            onConfirm = { password ->
                val targetUri = pendingTargetUri; pendingPasswordAction = null; pendingTargetUri = null
                // Un respaldo lleva dentro la Carpeta Segura: hay que demostrar que eres tú antes de sacarlo
                requireVaultAuth {
                isSyncBusy = true
                scope.launch {
                    val result = when (action) {
                        BackupPasswordAction.EXPORT_FILE -> syncManager.exportEncryptedBackup(targetUri!!, password)
                        BackupPasswordAction.RESTORE_FILE -> syncManager.restoreEncryptedBackup(targetUri!!, password)
                        BackupPasswordAction.SYNC_SAF -> syncManager.syncToSafFolder(settings.safSyncTreeUri, password)
                        BackupPasswordAction.RESTORE_SAF -> syncManager.restoreFromSafFolder(settings.safSyncTreeUri, password)
                        BackupPasswordAction.UPLOAD_WEBDAV -> syncManager.uploadBackupToWebdav(settings.webdavUrl, settings.webdavUsername, settings.webdavPassword, password, settings.offlineOnlyMode, settings.syncWifiOnly)
                        BackupPasswordAction.DOWNLOAD_WEBDAV -> syncManager.downloadBackupFromWebdav(settings.webdavUrl, settings.webdavUsername, settings.webdavPassword, password, settings.offlineOnlyMode, settings.syncWifiOnly)
                    }
                    isSyncBusy = false
                    result.onSuccess { summary ->
                        onSyncCompleted(System.currentTimeMillis())
                        if (action in setOf(BackupPasswordAction.RESTORE_FILE, BackupPasswordAction.RESTORE_SAF, BackupPasswordAction.DOWNLOAD_WEBDAV)) onVaultRestored()
                        val kb = (summary.byteSize / 1024L).coerceAtLeast(1L)
                        val text = "${summary.destinationLabel}: ${summary.documentCount} doc(s), ${summary.signatureCount} firma(s) (${kb} KB)"
                        syncStatusMsg = text; Toast.makeText(context, text, Toast.LENGTH_LONG).show()
                    }.onFailure { err -> syncStatusMsg = err.message; Toast.makeText(context, err.message ?: "Error en respaldo", Toast.LENGTH_LONG).show() }
                }
                }
            }
        )
    }
}

@Composable
private fun ShapePreviewOption(label: String, shape: IconPreviewShape, selected: Boolean, darkTheme: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PapiroBrandLogo(darkTheme = darkTheme, shape = shape, size = 64.dp)
        FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
    }
}

@Composable
private fun SetupPinFullScreenDialog(
    isReplacing: Boolean,
    initialQuestion: String,
    onDismiss: () -> Unit,
    onConfirm: (pin: String, question: String?, answer: String?) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var question by remember { mutableStateOf(initialQuestion.ifBlank { SuggestedSecurityQuestions.first() }) }
    var answer by remember { mutableStateOf("") }

    val mismatch = confirmPin.isNotEmpty() && pin != confirmPin
    val isValid = pin.length in 4..12 && pin == confirmPin

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Pin, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isReplacing) "Cambiar PIN y recuperación" else "Configurar PIN y recuperación",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                    }
                }

                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "1. Código PIN de acceso",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                        label = { Text("PIN numérico (4 a 12 dígitos)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) confirmPin = it },
                        label = { Text("Confirmar PIN") },
                        singleLine = true,
                        isError = mismatch,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mismatch) {
                        Text("Los códigos PIN no coinciden", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Text(
                        text = "2. Pregunta de seguridad opcional",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Elige una pregunta de la lista o escribe tu propia pregunta personalizada. Sirve para recuperar tu acceso si olvidas el PIN.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    SuggestedSecurityQuestions.forEach { preset ->
                        val selected = question == preset
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { question = preset }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Campo multilínea completo sin singleLine para leerse perfecto en Samsung, Motorola y cualquier dispositivo
                    OutlinedTextField(
                        value = question,
                        onValueChange = { question = it },
                        label = { Text("Pregunta seleccionada o personalizada") },
                        placeholder = { Text("Escribe tu propia pregunta...") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = answer,
                        onValueChange = { answer = it },
                        label = { Text("Tu respuesta (opcional)") },
                        placeholder = { Text("Déjalo vacío si solo usarás el Código de Recuperación") },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider()

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) {
                            Text("Cancelar")
                        }
                        Button(
                            enabled = isValid,
                            onClick = {
                                onConfirm(
                                    pin,
                                    question.trim().takeIf { it.isNotBlank() && answer.isNotBlank() },
                                    answer.trim().takeIf { it.isNotBlank() && question.isNotBlank() }
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.4f).height(50.dp)
                        ) {
                            Text("Guardar PIN", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebdavConfigDialog(
    initialUrl: String, initialUser: String, initialPassword: String,
    hasExisting: Boolean, offlineOnlyMode: Boolean,
    onTest: (String, String, String) -> Unit, onSave: (String, String, String) -> Unit,
    onClear: () -> Unit, onDismiss: () -> Unit
) {
    var url by remember { mutableStateOf(initialUrl) }; var user by remember { mutableStateOf(initialUser) }; var password by remember { mutableStateOf(initialPassword) }
    val valid = url.trim().startsWith("http") && user.isNotBlank() && password.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Servidor WebDAV / Nextcloud") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL base WebDAV") }, placeholder = { Text("https://nube.tu-dominio.com/remote.php/dav/files/usuario") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Usuario") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Contraseña / Token de app") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                if (!offlineOnlyMode && valid) TextButton(onClick = { onTest(url, user, password) }) { Text("Probar conexión ahora") }
            }
        },
        confirmButton = { Button(enabled = valid, onClick = { onSave(url, user, password) }) { Text("Guardar") } },
        dismissButton = { Row { if (hasExisting) TextButton(onClick = onClear) { Text("Borrar", color = MaterialTheme.colorScheme.error) }; TextButton(onClick = onDismiss) { Text("Cancelar") } } }
    )
}

@Composable
private fun BackupPasswordDialog(isRestore: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (isRestore) "Descifrar respaldo" else "Contraseña de respaldo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (isRestore) "Ingresa la contraseña con la que se cifró este archivo .pscanbackup." else "Esta contraseña cifra tus documentos, firmas y OCR con AES-256-GCM para poder restaurarlos en cualquier dispositivo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Contraseña (mín. 4 caracteres)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(enabled = password.length >= 4, onClick = { onConfirm(password) }) { Text(if (isRestore) "Restaurar" else "Continuar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
