package com.papiroscan.app

import android.graphics.Bitmap
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.cv.NormalizedQuad
import com.papiroscan.app.core.cv.SerializablePoint
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.DraftPage
import com.papiroscan.app.core.data.DraftSessionStore
import com.papiroscan.app.core.data.LibraryTab
import com.papiroscan.app.core.data.PersistedDraftSession
import com.papiroscan.app.core.data.SavedSignature
import com.papiroscan.app.core.data.SerializableDraftPage
import com.papiroscan.app.core.security.BiometricAuthHelper
import com.papiroscan.app.core.security.BiometricAvailability
import com.papiroscan.app.core.security.VaultCryptoManager
import com.papiroscan.app.core.settings.AppSettings
import com.papiroscan.app.core.settings.IconPreviewShape
import com.papiroscan.app.core.settings.SettingsRepository
import com.papiroscan.app.core.settings.ThemeMode
import com.papiroscan.app.core.ui.components.PapiroBrandLogo
import com.papiroscan.app.core.ui.theme.PapiroScanTheme
import com.papiroscan.app.core.ui.theme.isEffectiveDarkTheme
import com.papiroscan.app.features.camera.CameraScreen
import com.papiroscan.app.features.camera.ScanMode
import com.papiroscan.app.features.detail.DocumentDetailScreen
import com.papiroscan.app.features.editor.AnnotationEditorScreen
import com.papiroscan.app.features.editor.BookCurveScreen
import com.papiroscan.app.features.editor.CropScreen
import com.papiroscan.app.features.editor.PageEditorScreen
import com.papiroscan.app.features.editor.SignaturePadScreen
import com.papiroscan.app.features.editor.StitchScreen
import com.papiroscan.app.features.home.HomeScreen
import com.papiroscan.app.features.ocr.OcrInspectorScreen
import com.papiroscan.app.features.settings.SettingsScreen
import com.papiroscan.app.features.tools.PdfCompressScreen
import com.papiroscan.app.features.tools.VaultToolsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID

@Serializable private object HomeRoute
@Serializable private object CameraRoute
@Serializable private object CropRoute
@Serializable private object EditorRoute
@Serializable private object BookCurveRoute
@Serializable private object AnnotationRoute
@Serializable private object SignaturePadRoute
@Serializable private object StitchRoute
@Serializable private object DetailRoute
@Serializable private object OcrRoute
@Serializable private object ToolsRoute
@Serializable private object SettingsRoute
@Serializable private object PdfCompressRoute
@Serializable private object PdfSignRoute
@Serializable private object PdfPageToolsRoute

private enum class PinPromptTarget {
    APP_LOCK,
    VAULT
}

private enum class RecoveryMethod {
    BIOMETRIC,
    RECOVERY_CODE,
    SECURITY_QUESTION
}

@Composable
fun PapiroScanApp(
    settingsRepository: SettingsRepository,
    launchRequest: AppLaunchRequest? = null,
    onConsumeLaunchRequest: () -> Unit = {},
    onDarkThemeChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember { DocumentRepository(context.applicationContext) }
    val sessionStore = remember { DraftSessionStore(context.applicationContext) }
    val restoredSession = remember { sessionStore.load() }
    val savedDrafts by sessionStore.savedDrafts.collectAsStateWithLifecycle()

    val loadedSettings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
    val settings = loadedSettings ?: AppSettings()
    /** Filtro elegido por el usuario para escanear (Original si no eligió otro). */
    val userDefaultFilter = runCatching { FilterPreset.valueOf(settings.defaultFilter) }.getOrDefault(FilterPreset.ORIGINAL)
    /** Documento y Cédula usan el filtro del usuario; Libro, Recibo y Pizarra su filtro especializado. */
    fun filterFor(mode: ScanMode): FilterPreset =
        if (mode == ScanMode.DOCUMENT || mode == ScanMode.ID_CARD) userDefaultFilter else mode.defaultPreset
    val documents by repository.documents.collectAsStateWithLifecycle()

    val isDark = isEffectiveDarkTheme(settings.themeMode)
    LaunchedEffect(isDark) {
        onDarkThemeChanged(isDark)
    }

    val scope = rememberCoroutineScope()
    val navController = rememberNavController()

    var isAppUnlocked by remember { mutableStateOf(false) }
    var isVaultUnlocked by remember { mutableStateOf(false) }
    var pinPromptTarget by remember { mutableStateOf<PinPromptTarget?>(null) }
    var pinRecoveryTarget by remember { mutableStateOf<PinPromptTarget?>(null) }
    var requestedHomeTab by remember { mutableStateOf<LibraryTab?>(null) }
    var justSavedDocId by remember { mutableStateOf<String?>(null) }

    var pendingScanMode by remember { mutableStateOf(restoredSession.scanMode) }
    var draftPages by remember {
        mutableStateOf(restoredSession.drafts.map { it.toDraftPage() })
    }
    var cropTargetIndex by remember { mutableIntStateOf(restoredSession.cropTargetIndex) }
    var bookCurveTargetIndex by remember { mutableIntStateOf(restoredSession.bookCurveTargetIndex) }
    var annotateTargetIndex by remember { mutableIntStateOf(restoredSession.annotateTargetIndex) }
    var activeDocId by remember { mutableStateOf(restoredSession.activeDocId) }
    var ocrInitialPageId by remember { mutableStateOf(restoredSession.ocrInitialPageId) }
    var editingExistingPageId by remember { mutableStateOf(restoredSession.editingExistingPageId) }
    var annotatingExistingPageId by remember { mutableStateOf(restoredSession.annotatingExistingPageId) }
    var addingPagesToDocId by remember { mutableStateOf(restoredSession.addingPagesToDocId) }
    var pendingSignature by remember { mutableStateOf<SavedSignature?>(null) }
    var stitchFiles by remember {
        mutableStateOf(restoredSession.stitchFilePaths.map(::File))
    }
    var capturingForStitch by remember { mutableStateOf(restoredSession.capturingForStitch) }
    var idCardFrontPath by remember { mutableStateOf(restoredSession.idCardFrontPath) }
    /** PDF que se abrirá en "Reducir peso" (ruta, nombre); null = el usuario elige uno. */
    var manualAutoShownThisRun by remember { mutableStateOf(false) }
    var backgroundedAtMs by remember { mutableLongStateOf(0L) }
    var pdfCompressSource by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pdfSignSource by remember { mutableStateOf<Pair<String, String>?>(null) }
    /** Borrador guardado que se está continuando (para actualizarlo o borrarlo al terminar). */
    var activeSavedDraftId by remember { mutableStateOf(restoredSession.activeSavedDraftId) }
    /** Historial de deshacer/rehacer de las páginas en edición (sobrevive al ir a Recortar, Anotar…). */
    val pageHistory = remember { com.papiroscan.app.features.editor.PageEditHistory() }
    LaunchedEffect(draftPages.isEmpty()) {
        if (draftPages.isEmpty()) { activeSavedDraftId = null; pageHistory.clear() }
    }

    LaunchedEffect(
        pendingScanMode,
        draftPages,
        cropTargetIndex,
        bookCurveTargetIndex,
        annotateTargetIndex,
        activeDocId,
        ocrInitialPageId,
        editingExistingPageId,
        annotatingExistingPageId,
        addingPagesToDocId,
        stitchFiles,
        capturingForStitch,
        idCardFrontPath,
        activeSavedDraftId
    ) {
        sessionStore.save(
            PersistedDraftSession(
                pendingScanModeName = pendingScanMode.name,
                drafts = draftPages.map { SerializableDraftPage.fromDraftPage(it) },
                cropTargetIndex = cropTargetIndex,
                bookCurveTargetIndex = bookCurveTargetIndex,
                annotateTargetIndex = annotateTargetIndex,
                activeDocId = activeDocId,
                ocrInitialPageId = ocrInitialPageId,
                editingExistingPageId = editingExistingPageId,
                annotatingExistingPageId = annotatingExistingPageId,
                addingPagesToDocId = addingPagesToDocId,
                stitchFilePaths = stitchFiles.map { it.absolutePath },
                capturingForStitch = capturingForStitch,
                idCardFrontPath = idCardFrontPath,
                activeSavedDraftId = activeSavedDraftId
            )
        )
    }

    var checkedRecoveredDrafts by remember { mutableStateOf(false) }
    LaunchedEffect(loadedSettings, isAppUnlocked) {
        val current = loadedSettings ?: return@LaunchedEffect
        if (checkedRecoveredDrafts) return@LaunchedEffect
        if (current.appLockEnabled && !isAppUnlocked) return@LaunchedEffect
        checkedRecoveredDrafts = true
        val coldStart = PapiroScanApplication.consumeColdStart()
        val editingExistingDoc = editingExistingPageId != null || annotatingExistingPageId != null || addingPagesToDocId != null
        // ¿La app se cerró sola la última vez (memoria, fallo)? Entonces el escaneo se retoma tal cual,
        // en el editor, en vez de mandarlo a Borradores. Solo si pasó mucho tiempo se archiva.
        val abnormalExit = if (coldStart) withContext(Dispatchers.IO) {
            com.papiroscan.app.core.diagnostics.EventLog.checkPreviousAbnormalExit(context)
        } else null
        val sessionAgeMs = System.currentTimeMillis() - sessionStore.sessionSavedAtMs()
        val resumeAfterKill = coldStart && draftPages.isNotEmpty() && !editingExistingDoc &&
            (abnormalExit != null || sessionAgeMs < RESUME_SESSION_MS)
        if (resumeAfterKill) {
            val keep = (draftPages.map { it.rawFilePath } + stitchFiles.map { it.absolutePath } + listOfNotNull(idCardFrontPath)).toSet()
            scope.launch(Dispatchers.IO) { repository.purgeStaleTempFiles(keep) }
            if (launchRequest == null) navController.navigate(EditorRoute) { launchSingleTop = true }
            Toast.makeText(
                context,
                if (abnormalExit != null) "La app se cerró ($abnormalExit). Recuperamos tu escaneo." else "Recuperamos tu escaneo sin guardar.",
                Toast.LENGTH_LONG
            ).show()
        } else if (coldStart && draftPages.isNotEmpty() && !editingExistingDoc) {
            // La app se cerró (o el sistema la cerró) con un escaneo sin guardar: pasa a «Borradores».
            // Se lanza en el scope de la pantalla para que no se interrumpa si cambian los ajustes.
            val pagesToKeep = draftPages
            val mode = pendingScanMode
            val draftId = activeSavedDraftId
            scope.launch {
                val archived = withContext(Dispatchers.IO) {
                    sessionStore.archivePagesAsDraft(pagesToKeep, mode, existingDraftId = draftId)
                }
                if (archived != null) {
                    draftPages = emptyList()
                    stitchFiles = emptyList()
                    capturingForStitch = false
                    idCardFrontPath = null
                    requestedHomeTab = LibraryTab.DRAFTS
                    Toast.makeText(context, "Tu escaneo sin guardar está en Borradores", Toast.LENGTH_LONG).show()
                }
                // Las fotos ya se copiaron a Borradores; si algo falló, se conservan las originales
                val keep = if (archived != null) emptySet() else pagesToKeep.map { it.rawFilePath }.toSet()
                withContext(Dispatchers.IO) { repository.purgeStaleTempFiles(keep) }
            }
        } else {
            if (launchRequest == null && draftPages.isNotEmpty()) {
                navController.navigate(EditorRoute) {
                    launchSingleTop = true
                }
            }
            if (coldStart) {
                val keep = (draftPages.map { it.rawFilePath } + stitchFiles.map { it.absolutePath } + listOfNotNull(idCardFrontPath)).toSet()
                scope.launch(Dispatchers.IO) { repository.purgeStaleTempFiles(keep) }
            }
        }
    }

    fun authenticateAppLock() {
        val activity = BiometricAuthHelper.findFragmentActivity(context)
        if (activity == null) {
            if (settings.hasVaultPin) pinPromptTarget = PinPromptTarget.APP_LOCK
            else isAppUnlocked = true
            return
        }
        BiometricAuthHelper.authenticate(
            activity = activity,
            title = "Desbloquear PapiroScan",
            subtitle = "Confirma tu identidad para acceder a tus documentos",
            preferInAppPinButton = settings.hasVaultPin,
            negativeButtonText = "Usar PIN",
            onSuccess = { isAppUnlocked = true },
            onFallbackToPin = {
                if (settings.hasVaultPin) pinPromptTarget = PinPromptTarget.APP_LOCK
            },
            onCancelOrError = { msg ->
                if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    /** Acción pendiente que espera a que el usuario demuestre su identidad (PIN o huella). */
    // Respaldo automático: se (re)programa cuando cambian los ajustes que lo afectan
    LaunchedEffect(loadedSettings != null, settings.autoBackupEnabled, settings.safSyncTreeUri, settings.webdavUrl) {
        if (loadedSettings == null) return@LaunchedEffect // aún no se leen los ajustes: no tocar lo programado
        runCatching {
            com.papiroscan.app.core.sync.AutoBackupWorker.schedule(
                context, settings.autoBackupEnabled,
                usesNetwork = settings.safSyncTreeUri.isBlank() && settings.webdavUrl.isNotBlank()
            )
        }
    }
    var afterVaultAuth by remember { mutableStateOf<(() -> Unit)?>(null) }
    var afterVaultAuthAt by remember { mutableStateOf(0L) }
    LaunchedEffect(isVaultUnlocked) {
        // Solo se ejecuta si la identidad se confirmó enseguida (una acción olvidada nunca se dispara después)
        if (isVaultUnlocked && android.os.SystemClock.elapsedRealtime() - afterVaultAuthAt < 120_000L) afterVaultAuth?.invoke()
        afterVaultAuth = null
    }
    // Mientras la Carpeta Segura está abierta no se permiten capturas de pantalla ni vista previa en Recientes
    LaunchedEffect(isVaultUnlocked) {
        val window = BiometricAuthHelper.findFragmentActivity(context)?.window ?: return@LaunchedEffect
        if (isVaultUnlocked) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun authenticateVault() {
        if (!settings.vaultBiometricEnabled) {
            if (settings.hasVaultPin) pinPromptTarget = PinPromptTarget.VAULT
            else isVaultUnlocked = true
            return
        }
        val activity = BiometricAuthHelper.findFragmentActivity(context)
        if (activity == null) {
            if (settings.hasVaultPin) pinPromptTarget = PinPromptTarget.VAULT
            else isVaultUnlocked = true
            return
        }
        BiometricAuthHelper.authenticate(
            activity = activity,
            title = "Carpeta Segura",
            subtitle = "Desbloquea tus documentos cifrados con AES-256",
            preferInAppPinButton = settings.hasVaultPin,
            negativeButtonText = "Usar PIN",
            onSuccess = { isVaultUnlocked = true },
            onFallbackToPin = {
                if (settings.hasVaultPin) pinPromptTarget = PinPromptTarget.VAULT
            },
            onCancelOrError = { msg ->
                if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    fun requireVaultAuth(action: () -> Unit) {
        if (!settings.hasVaultPin || isVaultUnlocked) { action(); return }
        afterVaultAuth = action
        afterVaultAuthAt = android.os.SystemClock.elapsedRealtime()
        authenticateVault()
        Toast.makeText(context, "Confirma tu identidad para continuar", Toast.LENGTH_SHORT).show()
    }


    LaunchedEffect(loadedSettings?.appLockEnabled) {
        val current = loadedSettings ?: return@LaunchedEffect
        if (!current.appLockEnabled) {
            isAppUnlocked = true
        } else if (!isAppUnlocked) {
            authenticateAppLock()
        }
    }

    var sharedPdfChoice by remember { mutableStateOf<android.net.Uri?>(null) }

    fun importSharedUris(incoming: List<android.net.Uri>) {
            scope.launch {
                // Lo que estuviera a medias no se pierde: pasa a Borradores antes de abrir lo compartido
                if (draftPages.isNotEmpty() && editingExistingPageId == null && addingPagesToDocId == null) {
                    val pagesToKeep = draftPages
                    withContext(Dispatchers.IO) { sessionStore.archivePagesAsDraft(pagesToKeep, pendingScanMode, existingDraftId = activeSavedDraftId) }
                }
                val imports = runCatching { repository.importUris(incoming) }.getOrDefault(emptyList())
                if (imports.isEmpty()) {
                    Toast.makeText(context, "No se pudo abrir lo compartido (solo fotos o PDF)", Toast.LENGTH_LONG).show()
                    return@launch
                }
                val drafts = repository.createDraftsFromImports(imports, userDefaultFilter)
                activeSavedDraftId = null
                draftPages = drafts
                editingExistingPageId = null
                annotatingExistingPageId = null
                addingPagesToDocId = null
                cropTargetIndex = 0
                navController.popBackStack(HomeRoute, inclusive = false)
                if (drafts.size == 1 && !imports.first().isPdfPage) navController.navigate(CropRoute)
                else navController.navigate(EditorRoute)
            }
    }

    // Novedades tras actualizar, y aviso de versión nueva (una vez al día, nunca sin conexión)
    var showWhatsNew by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<com.papiroscan.app.core.update.UpdateChecker.Release?>(null) }
    LaunchedEffect(loadedSettings != null) {
        val cfg = loadedSettings ?: return@LaunchedEffect
        if (com.papiroscan.app.core.update.UpdateChecker.consumeJustUpdated(context)) showWhatsNew = true
        availableUpdate = com.papiroscan.app.core.update.UpdateChecker.checkIfDue(context, cfg.offlineOnlyMode)
    }
    if (showWhatsNew && isAppUnlocked) {
        com.papiroscan.app.features.about.WhatsNewDialog { showWhatsNew = false }
    } else if (availableUpdate != null && isAppUnlocked) {
        com.papiroscan.app.features.about.UpdateDialog(availableUpdate!!) { availableUpdate = null }
    }

    LaunchedEffect(launchRequest?.nonce, loadedSettings, isAppUnlocked) {
        val req = launchRequest ?: return@LaunchedEffect
        val currentSettings = loadedSettings ?: return@LaunchedEffect
        if (currentSettings.appLockEnabled && !isAppUnlocked) return@LaunchedEffect

        if (req.scanMode != null) {
            pendingScanMode = req.scanMode
            capturingForStitch = false
            draftPages = emptyList()
            editingExistingPageId = null
            annotatingExistingPageId = null
            addingPagesToDocId = null
            idCardFrontPath = null
            onConsumeLaunchRequest()
            navController.popBackStack(HomeRoute, inclusive = false)
            navController.navigate(CameraRoute)
        } else if (req.sharedUris.size == 1 && context.contentResolver.getType(req.sharedUris.first()) == "application/pdf" && sharedPdfChoice == null) {
            // Un PDF suelto: preguntar si se quiere firmar/rellenar (conserva el texto) o convertir en páginas
            onConsumeLaunchRequest()
            sharedPdfChoice = req.sharedUris.first()
        } else if (req.sharedUris.isNotEmpty()) {
            onConsumeLaunchRequest()
            importSharedUris(req.sharedUris)
        } else if (req.openVault) {
            requestedHomeTab = LibraryTab.VAULT
            onConsumeLaunchRequest()
            navController.popBackStack(HomeRoute, inclusive = false)
            if (!isVaultUnlocked) authenticateVault()
        } else {
            onConsumeLaunchRequest()
        }
    }

    DisposableEffect(lifecycleOwner, loadedSettings?.autoLockOnBackground, loadedSettings?.appLockEnabled) {
        // Se bloquea solo si la app estuvo en segundo plano más de 30 s. Así, elegir una foto de la
        // galería, compartir un archivo o contestar un mensaje rápido no obliga a poner el PIN otra vez.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> backgroundedAtMs = android.os.SystemClock.elapsedRealtime()
                Lifecycle.Event.ON_START -> {
                    val cfg = loadedSettings
                    val away = if (backgroundedAtMs > 0L) android.os.SystemClock.elapsedRealtime() - backgroundedAtMs else 0L
                    backgroundedAtMs = 0L
                    if (cfg?.autoLockOnBackground == true && away > LOCK_GRACE_MS) {
                        isVaultUnlocked = false
                        repository.clearDecryptedVaultCache()
                        if (cfg.appLockEnabled) isAppUnlocked = false
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            repository.clearDecryptedVaultCache()
        }
    }

    PapiroScanTheme(themeMode = settings.themeMode, highContrast = settings.highContrastMode) {
        if (loadedSettings == null) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                NavHost(navController = navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        HomeScreen(
                            isDarkTheme = isDark,
                            iconShape = settings.previewShape,
                            offlineOnly = settings.offlineOnlyMode,
                            documents = documents,
                            savedDrafts = savedDrafts,
                            autoShowManual = loadedSettings != null && !settings.manualDismissed &&
                                !manualAutoShownThisRun && checkedRecoveredDrafts,
                            onManualAutoClosed = { dontShow ->
                                manualAutoShownThisRun = true
                                if (dontShow) scope.launch { settingsRepository.setManualDismissed(true) }
                            },
                            repository = repository,
                            isVaultUnlocked = isVaultUnlocked,
                            highContrastMode = settings.highContrastMode,
                            largeTouchTargets = settings.largeTouchTargets,
                            initialSelectedTab = requestedHomeTab,
                            onConsumeInitialTab = { requestedHomeTab = null },
                            onRequestUnlockVault = { authenticateVault() },
                            onLockVault = {
                                isVaultUnlocked = false
                                repository.clearDecryptedVaultCache()
                            },
                            onToggleTheme = {
                                val next = if (isDark) ThemeMode.LIGHT else ThemeMode.DARK
                                scope.launch { settingsRepository.setThemeMode(next) }
                            },
                            onOpenCamera = { mode ->
                                pendingScanMode = mode
                                capturingForStitch = false
                                draftPages = emptyList()
                                editingExistingPageId = null
                                annotatingExistingPageId = null
                                addingPagesToDocId = null
                                idCardFrontPath = null
                                navController.navigate(CameraRoute)
                            },
                            onOpenStitch = {
                                stitchFiles = emptyList()
                                capturingForStitch = false
                                navController.navigate(StitchRoute)
                            },
                            onOpenSignatures = {
                                pendingSignature = null
                                navController.navigate(SignaturePadRoute)
                            },
                            onOpenTools = { navController.navigate(ToolsRoute) },
                            onImportUris = { uris ->
                                scope.launch {
                                    val imports = repository.importUris(uris)
                                    if (imports.isNotEmpty()) {
                                        val drafts = repository.createDraftsFromImports(imports, userDefaultFilter)
                                        activeSavedDraftId = null
                                        draftPages = drafts
                                        editingExistingPageId = null
                                        annotatingExistingPageId = null
                                        addingPagesToDocId = null
                                        cropTargetIndex = 0
                                        // Una foto suelta pasa por el recorte; las páginas de PDF ya son hojas completas
                                        if (drafts.size == 1 && !imports.first().isPdfPage) navController.navigate(CropRoute)
                                        else navController.navigate(EditorRoute)
                                    }
                                }
                            },
                            onOpenDocument = { doc ->
                                activeDocId = doc.id
                                justSavedDocId = null
                                navController.navigate(DetailRoute)
                            },
                            onResumeDraft = { draft ->
                                draftPages = draft.pages.map { it.toDraftPage() }
                                activeSavedDraftId = draft.id
                                pendingScanMode = draft.scanMode
                                editingExistingPageId = null
                                annotatingExistingPageId = null
                                addingPagesToDocId = null
                                navController.navigate(EditorRoute) { launchSingleTop = true }
                            },
                            onDeleteSavedDraft = { id ->
                                scope.launch(Dispatchers.IO) { sessionStore.deleteSavedDraft(id) }
                            },
                            onRestoreDocument = { id -> repository.restoreFromTrash(id) },
                            onPermanentDelete = { id -> repository.permanentlyDelete(id) },
                            onOpenSettings = { navController.navigate(SettingsRoute) }
                        )
                    }

                    composable<CameraRoute> {
                        CameraScreen(
                            initialMode = pendingScanMode,
                            existingBatchCount = if (capturingForStitch) stitchFiles.size else draftPages.size,
                            initialIdCardFrontPath = idCardFrontPath,
                            onIdCardFrontPathChanged = { idCardFrontPath = it },
                            onCaptureReady = { file, detectedQuad, mode ->
                                pendingScanMode = mode
                                if (capturingForStitch) {
                                    val updated = stitchFiles + file
                                    stitchFiles = updated
                                    if (updated.size >= 100) {
                                        capturingForStitch = false
                                        navController.popBackStack()
                                    }
                                } else {
                                    scope.launch {
                                        // Se vuelve a detectar sobre la foto real (alta resolución); el marco de la
                                        // vista previa solo se respeta si el usuario lo dibujó a mano.
                                        val finalDraft = repository.createDraftFromFile(
                                            rawFile = file,
                                            defaultFilter = filterFor(mode),
                                            preferCardAspect = (mode == ScanMode.ID_CARD),
                                            overrideQuad = detectedQuad?.takeIf { it.stageName == "Manual" },
                                            fallbackQuad = detectedQuad
                                        )
                                        val updated = draftPages + finalDraft
                                        draftPages = updated
                                        if (updated.size == 1 && addingPagesToDocId == null) {
                                            cropTargetIndex = 0
                                            navController.navigate(CropRoute)
                                        }
                                    }
                                }
                            },
                            onIdCardPairReady = { frontFile, frontQuad, backFile, backQuad ->
                                scope.launch {
                                    val composed = repository.composeIdCardFilesToTempJpeg(frontFile, frontQuad, backFile, backQuad)
                                    if (composed != null) {
                                        val fullCardQuad = NormalizedQuad(
                                            topLeft = SerializablePoint(0.01f, 0.01f),
                                            topRight = SerializablePoint(0.99f, 0.01f),
                                            bottomRight = SerializablePoint(0.99f, 0.99f),
                                            bottomLeft = SerializablePoint(0.01f, 0.99f),
                                            confidence = 1f,
                                            stageName = "Cédula 2 Caras"
                                        )
                                        val draft = DraftPage(
                                            id = UUID.randomUUID().toString(),
                                            rawFilePath = composed.absolutePath,
                                            quad = fullCardQuad,
                                            filterPreset = FilterPreset.ORIGINAL
                                        )
                                        draftPages = draftPages + draft
                                        if (addingPagesToDocId == null) {
                                            navController.navigate(EditorRoute)
                                        }
                                    } else {
                                        Toast.makeText(context, "No se pudo componer la cédula", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onImportUris = { uris, mode ->
                                pendingScanMode = mode
                                scope.launch {
                                    val imports = repository.importUris(uris)
                                    if (capturingForStitch) {
                                        if (imports.isNotEmpty()) {
                                            stitchFiles = stitchFiles + imports.map { it.file }
                                            capturingForStitch = false
                                            navController.popBackStack()
                                        }
                                    } else if (imports.isNotEmpty()) {
                                        val newDrafts = repository.createDraftsFromImports(
                                            imports, filterFor(mode), preferCardAspect = (mode == ScanMode.ID_CARD)
                                        )
                                        draftPages = draftPages + newDrafts
                                        cropTargetIndex = (draftPages.size - newDrafts.size).coerceAtLeast(0)
                                        val singlePhoto = draftPages.size == 1 && imports.none { it.isPdfPage }
                                        navController.navigate(if (singlePhoto) CropRoute else EditorRoute)
                                    }
                                }
                            },
                            onOpenBatchEditor = {
                                if (capturingForStitch) {
                                    capturingForStitch = false
                                    navController.popBackStack()
                                } else if (draftPages.isNotEmpty()) {
                                    navController.navigate(EditorRoute)
                                }
                            },
                            onBack = {
                                capturingForStitch = false
                                idCardFrontPath = null
                                navController.popBackStack()
                            }
                        )
                    }

                    composable<CropRoute> {
                        val target = draftPages.getOrNull(cropTargetIndex)
                        if (target != null) {
                            CropScreen(
                                rawFilePath = target.rawFilePath,
                                initialQuad = target.quad,
                                initialRotation = target.adjustments.rotationDegrees,
                                preferCardAspect = (pendingScanMode == ScanMode.ID_CARD),
                                onConfirm = { newQuad: NormalizedQuad, newRotation: Int ->
                                    draftPages = draftPages.mapIndexed { idx, p ->
                                        if (idx == cropTargetIndex) {
                                            p.copy(quad = newQuad, adjustments = p.adjustments.copy(rotationDegrees = newRotation))
                                        } else p
                                    }
                                    val prevRoute = navController.previousBackStackEntry?.destination?.route
                                    if (prevRoute?.contains("EditorRoute") == true) {
                                        navController.popBackStack()
                                    } else {
                                        navController.navigate(EditorRoute) {
                                            popUpTo<CropRoute> { inclusive = true }
                                        }
                                    }
                                },
                                onDiscard = {
                                    val remaining = draftPages.filterIndexed { idx, _ -> idx != cropTargetIndex }
                                    draftPages = remaining
                                    cropTargetIndex = 0
                                    idCardFrontPath = null
                                    Toast.makeText(context, "Captura descartada", Toast.LENGTH_SHORT).show()
                                    navController.popBackStack()
                                },
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            RouteRecoveryFallback { navController.popBackStack(HomeRoute, inclusive = false) }
                        }
                    }

                    composable<EditorRoute> {
                        if (draftPages.isNotEmpty()) {
                            PageEditorScreen(
                                history = pageHistory,
                                nameTemplate = settings.nameTemplate,
                                autoNameFromText = settings.autoNameFromText,
                                modeLabel = when (pendingScanMode) {
                                    ScanMode.RECEIPT -> "Recibo"
                                    ScanMode.ID_CARD -> "Cédula"
                                    ScanMode.BOOK_CURVED -> "Libro"
                                    ScanMode.WHITEBOARD -> "Pizarra"
                                    else -> null
                                },
                                onSuggestMetadata = {
                                    val first = draftPages.firstOrNull()
                                    if (first == null) null else {
                                        val bmp = repository.renderProcessedPage(first.rawFilePath, first.quad, first.filterPreset, first.adjustments,
                                            first.bookTopBow, first.bookBottomBow, first.autoDeskew, maxDimension = 2000)
                                        if (bmp == null) null else {
                                            val ocr = try {
                                                com.papiroscan.app.core.ocr.PaddleOnnxOcrEngine(context).use { it.recognizeBitmap(bmp, com.papiroscan.app.core.ocr.OcrEngineMode.AUTO) }
                                            } finally { bmp.recycle() }
                                            if (ocr.fullText.isBlank()) null else {
                                                val now = System.currentTimeMillis()
                                                val tmpDoc = com.papiroscan.app.core.data.ScannedDocument(
                                                    id = "tmp", title = "", createdAt = now, updatedAt = now,
                                                    pages = listOf(com.papiroscan.app.core.data.ScannedPage(id = "p", rawImagePath = "", processedImagePath = "", quad = first.quad, ocrText = ocr.fullText, ocrResult = ocr))
                                                )
                                                com.papiroscan.app.core.ai.LocalDocumentIntelligence.classifyAndSuggestMetadata(tmpDoc)
                                            }
                                        }
                                    }
                                },
                                pages = draftPages,
                                isEditingExistingDoc = editingExistingPageId != null,
                                defaultSaveToPublic = settings.autoSaveToPublicFolder,
                                onUpdatePage = { idx, updatedPage ->
                                    draftPages = draftPages.mapIndexed { i, p -> if (i == idx) updatedPage else p }
                                },
                                onApplyPresetToAll = { preset ->
                                    draftPages = draftPages.map { it.copy(filterPreset = preset) }
                                },
                                onApplyAdjustmentsToAll = { src ->
                                    // Solo las "mejoras" (luz, color, nitidez, dedos, sombras, blanco real). El giro,
                                    // espejo y los borrados son propios de cada página y no se copian.
                                    draftPages = draftPages.map { p ->
                                        p.copy(adjustments = p.adjustments.copy(
                                            brightness = src.brightness, contrast = src.contrast,
                                            saturation = src.saturation, sharpness = src.sharpness,
                                            cleanFingersAndShadows = src.cleanFingersAndShadows,
                                            removeShadows = src.removeShadows,
                                            trueWhite = src.trueWhite
                                        ))
                                    }
                                },
                                onRemovePage = { idx ->
                                    if (draftPages.size > 1) {
                                        draftPages = draftPages.filterIndexed { i, _ -> i != idx }
                                    }
                                },
                                onDiscardAll = {
                                    activeSavedDraftId?.let { id -> scope.launch(Dispatchers.IO) { sessionStore.deleteSavedDraft(id) } }
                                    draftPages = emptyList()
                                    idCardFrontPath = null
                                    addingPagesToDocId = null
                                    Toast.makeText(context, "Escaneo descartado", Toast.LENGTH_SHORT).show()
                                    navController.popBackStack(HomeRoute, inclusive = false)
                                },
                                onSaveAsDraft = if (editingExistingPageId == null && addingPagesToDocId == null) {
                                    {
                                        val pagesToKeep = draftPages
                                        val mode = pendingScanMode
                                        val draftId = activeSavedDraftId
                                        scope.launch {
                                            val archived = withContext(Dispatchers.IO) {
                                                sessionStore.archivePagesAsDraft(pagesToKeep, mode, existingDraftId = draftId)
                                            }
                                            if (archived != null) {
                                                draftPages = emptyList()
                                                idCardFrontPath = null
                                                requestedHomeTab = LibraryTab.DRAFTS
                                                Toast.makeText(context, "Guardado en Borradores", Toast.LENGTH_SHORT).show()
                                                navController.popBackStack(HomeRoute, inclusive = false)
                                            } else {
                                                // No se pierde nada: el escaneo sigue abierto en el editor
                                                Toast.makeText(context, "No se pudo guardar el borrador", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                } else null,
                                onRequestRecrop = { idx ->
                                    cropTargetIndex = idx
                                    navController.navigate(CropRoute)
                                },
                                onRequestBookCurve = { idx ->
                                    bookCurveTargetIndex = idx
                                    navController.navigate(BookCurveRoute)
                                },
                                onRequestAnnotate = { idx ->
                                    annotateTargetIndex = idx
                                    annotatingExistingPageId = null
                                    navController.navigate(AnnotationRoute)
                                },
                                onAddAnotherPage = {
                                    val cameFromCamera = navController.previousBackStackEntry?.destination?.route
                                        ?.contains("CameraRoute") == true
                                    if (cameFromCamera) navController.popBackStack()
                                    else navController.navigate(CameraRoute) { popUpTo<EditorRoute> { inclusive = true } }
                                },
                                onSaveDocument = { title, folder, tags, publicFormat, onFailed ->
                                    scope.launch {
                                      try {
                                        val existingPageId = editingExistingPageId
                                        val existingDocId = activeDocId
                                        val addTargetDocId = addingPagesToDocId

                                        if (existingPageId != null && existingDocId != null && draftPages.isNotEmpty()) {
                                            val edited = draftPages.first()
                                            repository.updatePageEdits(
                                                docId = existingDocId,
                                                pageId = existingPageId,
                                                quad = edited.quad,
                                                preset = edited.filterPreset,
                                                adjustments = edited.adjustments,
                                                bookTopBow = edited.bookTopBow,
                                                bookBottomBow = edited.bookBottomBow,
                                                autoDeskew = edited.autoDeskew,
                                                annotations = edited.annotations
                                            )
                                            editingExistingPageId = null
                                            draftPages = emptyList()
                                            navController.popBackStack()
                                        } else if (addTargetDocId != null && draftPages.isNotEmpty()) {
                                            repository.appendDraftsToDocument(addTargetDocId, draftPages)
                                            addingPagesToDocId = null
                                            draftPages = emptyList()
                                            navController.popBackStack(DetailRoute, inclusive = false)
                                        } else if (draftPages.isNotEmpty()) {
                                            val saved = repository.saveDocumentFromDrafts(title, folder, tags, draftPages)
                                            activeSavedDraftId?.let { id -> withContext(Dispatchers.IO) { sessionStore.deleteSavedDraft(id) } }
                                            if (publicFormat != null) {
                                                // El documento ya quedó guardado en la app; si la copia externa falla, se avisa
                                                val copied = runCatching { repository.saveDocumentToPublicFolder(saved, publicFormat) }
                                                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                                                    .getOrDefault(0)
                                                Toast.makeText(context, publicCopyMessage(copied, publicFormat), Toast.LENGTH_LONG).show()
                                            }
                                            activeDocId = saved.id
                                            justSavedDocId = saved.id
                                            draftPages = emptyList()
                                            idCardFrontPath = null
                                            navController.navigate(DetailRoute) {
                                                popUpTo<HomeRoute> { inclusive = false }
                                            }
                                        }
                                      } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                      } catch (e: Throwable) {
                                        // Antes un error aquí cerraba la app y se perdía el escaneo. Ahora el
                                        // escaneo sigue abierto en el editor y se puede reintentar.
                                        android.util.Log.e("PapiroScan", "Error al guardar", e)
                                        com.papiroscan.app.core.diagnostics.EventLog.record(context, "Error al guardar: ${e.javaClass.simpleName}: ${e.message}")
                                        val why = if (e is OutOfMemoryError) "falta memoria; cierra otras apps y reintenta" else (e.message ?: e.javaClass.simpleName)
                                        Toast.makeText(context, "No se pudo guardar ($why). Tu escaneo sigue abierto.", Toast.LENGTH_LONG).show()
                                        onFailed()
                                      }
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            RouteRecoveryFallback { navController.popBackStack(HomeRoute, inclusive = false) }
                        }
                    }

                    composable<BookCurveRoute> {
                        val target = draftPages.getOrNull(bookCurveTargetIndex)
                        if (target != null) {
                            BookCurveScreen(
                                rawFilePath = target.rawFilePath,
                                quad = target.quad,
                                initialTopBow = target.bookTopBow,
                                initialBottomBow = target.bookBottomBow,
                                onApply = { topBow, bottomBow ->
                                    draftPages = draftPages.mapIndexed { idx, p ->
                                        if (idx == bookCurveTargetIndex) p.copy(bookTopBow = topBow, bookBottomBow = bottomBow) else p
                                    }
                                    navController.popBackStack()
                                },
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            RouteRecoveryFallback { navController.popBackStack(HomeRoute, inclusive = false) }
                        }
                    }

                    composable<AnnotationRoute> {
                        val existingDocId = activeDocId
                        val existingPageId = annotatingExistingPageId
                        val existingDoc = existingDocId?.let { id -> documents.firstOrNull { it.id == id } }
                        val existingPage = existingPageId?.let { pid -> existingDoc?.pages?.firstOrNull { it.id == pid } }

                        var replacedBitmapForEdit by remember { mutableStateOf<Bitmap?>(null) }

                        if (existingDoc != null && existingPage != null) {
                            AnnotationEditorScreen(
                                repository = repository,
                                rawFilePath = existingPage.rawImagePath,
                                quad = existingPage.quad,
                                filterPreset = existingPage.filterPreset,
                                adjustments = existingPage.adjustments,
                                bookTopBow = existingPage.bookTopBow,
                                bookBottomBow = existingPage.bookBottomBow,
                                autoDeskew = existingPage.autoDeskew,
                                initialAnnotations = existingPage.annotations,
                                initialEraseMasks = existingPage.adjustments.eraseMasks,
                                initialWatermark = existingDoc.watermark,
                                showWatermarkTool = true,
                                pendingSignature = pendingSignature,
                                onConsumePendingSignature = { pendingSignature = null },
                                onOpenSignaturePad = { navController.navigate(SignaturePadRoute) },
                                onBaseBitmapReplaced = { bmp -> replacedBitmapForEdit = bmp },
                                onSave = { newAnnotations, newWatermark, newMasks ->
                                    scope.launch {
                                        // Lo borrado con el Lazo IA se guarda como máscaras: la foto original,
                                        // el recorte, el filtro y los ajustes se conservan y siguen editables
                                        repository.updatePageEdits(
                                            docId = existingDoc.id,
                                            pageId = existingPage.id,
                                            quad = existingPage.quad,
                                            preset = existingPage.filterPreset,
                                            adjustments = existingPage.adjustments.copy(eraseMasks = newMasks),
                                            bookTopBow = existingPage.bookTopBow,
                                            bookBottomBow = existingPage.bookBottomBow,
                                            autoDeskew = existingPage.autoDeskew,
                                            annotations = newAnnotations
                                        )
                                        if (newWatermark != existingDoc.watermark) {
                                            repository.setDocumentWatermark(existingDoc.id, newWatermark)
                                        }
                                        annotatingExistingPageId = null
                                        navController.popBackStack()
                                    }
                                },
                                onBack = {
                                    annotatingExistingPageId = null
                                    navController.popBackStack()
                                }
                            )
                        } else {
                            val target = draftPages.getOrNull(annotateTargetIndex)
                            if (target != null) {
                                AnnotationEditorScreen(
                                    repository = repository,
                                    rawFilePath = target.rawFilePath,
                                    quad = target.quad,
                                    filterPreset = target.filterPreset,
                                    adjustments = target.adjustments,
                                    bookTopBow = target.bookTopBow,
                                    bookBottomBow = target.bookBottomBow,
                                    autoDeskew = target.autoDeskew,
                                    initialAnnotations = target.annotations,
                                    initialEraseMasks = target.adjustments.eraseMasks,
                                    initialWatermark = null,
                                    showWatermarkTool = false,
                                    pendingSignature = pendingSignature,
                                    onConsumePendingSignature = { pendingSignature = null },
                                    onOpenSignaturePad = { navController.navigate(SignaturePadRoute) },
                                    onBaseBitmapReplaced = { bmp -> replacedBitmapForEdit = bmp },
                                    onSave = { newAnnotations, _, newMasks ->
                                        scope.launch {
                                            draftPages = draftPages.mapIndexed { idx, p ->
                                                if (idx == annotateTargetIndex) {
                                                    p.copy(annotations = newAnnotations, adjustments = p.adjustments.copy(eraseMasks = newMasks))
                                                } else p
                                            }
                                            navController.popBackStack()
                                        }
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            } else {
                                RouteRecoveryFallback { navController.popBackStack(HomeRoute, inclusive = false) }
                            }
                        }
                    }

                    composable<SignaturePadRoute> {
                        SignaturePadScreen(
                            repository = repository,
                            onSignatureSelected = { sig ->
                                val fromAnnotation = navController.previousBackStackEntry?.destination?.route
                                    ?.contains("AnnotationRoute") == true
                                if (fromAnnotation) pendingSignature = sig
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<StitchRoute> {
                        StitchScreen(
                            repository = repository,
                            files = stitchFiles,
                            onFilesChanged = { stitchFiles = it },
                            onOpenCameraForStitch = {
                                pendingScanMode = ScanMode.DOCUMENT
                                capturingForStitch = true
                                navController.navigate(CameraRoute)
                            },
                            onStitchedConfirmed = { stitchedPages ->
                                scope.launch {
                                    val fullQuad = NormalizedQuad(
                                        topLeft = SerializablePoint(0.004f, 0.004f),
                                        topRight = SerializablePoint(0.996f, 0.004f),
                                        bottomRight = SerializablePoint(0.996f, 0.996f),
                                        bottomLeft = SerializablePoint(0.004f, 0.996f),
                                        confidence = 1f,
                                        stageName = "Unión HD"
                                    )
                                    draftPages = stitchedPages.map { f ->
                                        DraftPage(
                                            id = UUID.randomUUID().toString(),
                                            rawFilePath = f.absolutePath,
                                            quad = fullQuad,
                                            filterPreset = FilterPreset.ORIGINAL
                                        )
                                    }
                                    editingExistingPageId = null
                                    annotatingExistingPageId = null
                                    addingPagesToDocId = null
                                    stitchFiles = emptyList()
                                    cropTargetIndex = 0
                                    navController.navigate(EditorRoute) {
                                        popUpTo<StitchRoute> { inclusive = true }
                                    }
                                }
                            },
                            onSaveWithFormat = { stitchedPages, title, format, saveToPublic ->
                                scope.launch {
                                    val fullQuad = NormalizedQuad(
                                        topLeft = SerializablePoint(0.004f, 0.004f),
                                        topRight = SerializablePoint(0.996f, 0.004f),
                                        bottomRight = SerializablePoint(0.996f, 0.996f),
                                        bottomLeft = SerializablePoint(0.004f, 0.996f),
                                        confidence = 1f,
                                        stageName = "Unión HD"
                                    )
                                    val drafts = stitchedPages.map { f ->
                                        DraftPage(
                                            id = UUID.randomUUID().toString(),
                                            rawFilePath = f.absolutePath,
                                            quad = fullQuad,
                                            filterPreset = FilterPreset.ORIGINAL
                                        )
                                    }
                                    val saved = repository.saveDocumentFromDrafts(
                                        title = title,
                                        folder = "General",
                                        tags = listOf("unido"),
                                        drafts = drafts
                                    )
                                    if (saveToPublic) {
                                        val count = runCatching { repository.saveDocumentToPublicFolder(saved, format) }
                                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                                            .getOrDefault(0)
                                        Toast.makeText(context, publicCopyMessage(count, format), Toast.LENGTH_LONG).show()
                                    }
                                    stitchFiles = emptyList()
                                    activeDocId = saved.id
                                    justSavedDocId = saved.id
                                    navController.navigate(DetailRoute) {
                                        popUpTo<HomeRoute> { inclusive = false }
                                    }
                                }
                            },
                            onBack = {
                                stitchFiles = emptyList()
                                navController.popBackStack()
                            }
                        )
                    }

                    composable<DetailRoute> {
                        val doc = documents.firstOrNull { it.id == activeDocId }
                        if (doc != null) {
                            DocumentDetailScreen(
                                onReducePdf = { d ->
                                    scope.launch {
                                        val file = repository.exportPdfFile(d)
                                        pdfCompressSource = file.absolutePath to "${d.title}.pdf"
                                        navController.navigate(PdfCompressRoute)
                                    }
                                },
                                document = doc,
                                repository = repository,
                                justSavedBanner = (justSavedDocId == doc.id),
                                onConsumeJustSavedBanner = { justSavedDocId = null },
                                onEditPage = { page ->
                                    editingExistingPageId = page.id
                                    draftPages = listOf(
                                        DraftPage(
                                            id = page.id,
                                            rawFilePath = page.rawImagePath,
                                            quad = page.quad,
                                            filterPreset = page.filterPreset,
                                            adjustments = page.adjustments,
                                            bookTopBow = page.bookTopBow,
                                            bookBottomBow = page.bookBottomBow,
                                            autoDeskew = page.autoDeskew,
                                            annotations = page.annotations
                                        )
                                    )
                                    navController.navigate(EditorRoute)
                                },
                                onAnnotatePage = { page ->
                                    annotatingExistingPageId = page.id
                                    pendingSignature = null
                                    navController.navigate(AnnotationRoute)
                                },
                                onOpenOcr = { page ->
                                    ocrInitialPageId = page?.id
                                    navController.navigate(OcrRoute)
                                },
                                onToggleVaultLock = { lock ->
                                    scope.launch {
                                        repository.setDocumentVaultLocked(doc.id, lock)
                                        val msg = if (lock) "Documento cifrado con AES-256 y movido a Carpeta Segura"
                                        else "Documento movido a la biblioteca general"
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        if (lock && !isVaultUnlocked) {
                                            navController.popBackStack(HomeRoute, inclusive = false)
                                        }
                                    }
                                },
                                onAddPages = {
                                    addingPagesToDocId = doc.id
                                    capturingForStitch = false
                                    draftPages = emptyList()
                                    navController.navigate(CameraRoute)
                                },
                                onOpenDocument = { newDocId ->
                                    activeDocId = newDocId
                                    justSavedDocId = null
                                },
                                onBack = { navController.popBackStack(HomeRoute, inclusive = false) }
                            )
                        } else {
                            RouteRecoveryFallback { navController.popBackStack(HomeRoute, inclusive = false) }
                        }
                    }

                    composable<OcrRoute> {
                        val doc = documents.firstOrNull { it.id == activeDocId }
                        if (doc != null) {
                            OcrInspectorScreen(
                                document = doc,
                                initialPageId = ocrInitialPageId,
                                repository = repository,
                                offlineOnlyMode = settings.offlineOnlyMode,
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            RouteRecoveryFallback { navController.popBackStack(HomeRoute, inclusive = false) }
                        }
                    }

                    composable<ToolsRoute> {
                        VaultToolsScreen(
                            documents = documents,
                            repository = repository,
                            isVaultUnlocked = isVaultUnlocked,
                            onOpenDocument = { docId ->
                                activeDocId = docId
                                justSavedDocId = null
                                navController.navigate(DetailRoute)
                            },
                            onOpenPdfCompressor = {
                                pdfCompressSource = null
                                navController.navigate(PdfCompressRoute)
                            },
                            onOpenPdfPageTools = { navController.navigate(PdfPageToolsRoute) },
                            onOpenPdfSign = {
                                pdfSignSource = null
                                navController.navigate(PdfSignRoute)
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<PdfPageToolsRoute> {
                        com.papiroscan.app.features.tools.PdfPageToolsScreen(repository = repository, onBack = { navController.popBackStack() })
                    }

                    composable<PdfSignRoute> {
                        val src = pdfSignSource
                        com.papiroscan.app.features.tools.PdfFillSignScreen(
                            repository = repository,
                            initialFile = src?.first?.let(::File),
                            initialName = src?.second,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<PdfCompressRoute> {
                        val src = pdfCompressSource
                        PdfCompressScreen(
                            repository = repository,
                            initialFile = src?.first?.let(::File),
                            initialName = src?.second,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            settings = settings,
                            isDarkTheme = isDark,
                            onSelectTheme = { mode -> scope.launch { settingsRepository.setThemeMode(mode) } },
                            onSelectDefaultFilter = { name -> scope.launch { settingsRepository.setDefaultFilter(name) } },
                            onSelectIconShape = { shape -> scope.launch { settingsRepository.setPreviewShape(shape) } },
                            onToggleOfflineOnly = { enabled -> scope.launch { settingsRepository.setOfflineOnly(enabled) } },
                            onToggleAppLock = { enabled ->
                                scope.launch {
                                    settingsRepository.setAppLockEnabled(enabled)
                                    if (enabled) isAppUnlocked = true
                                }
                            },
                            onToggleVaultBiometric = { enabled -> scope.launch { settingsRepository.setVaultBiometricEnabled(enabled) } },
                            onToggleAutoLockOnBackground = { enabled -> scope.launch { settingsRepository.setAutoLockOnBackground(enabled) } },
                            onToggleAutoSaveToPublic = { enabled -> scope.launch { settingsRepository.setAutoSaveToPublicFolder(enabled) } },
                            onSaveVaultPinWithRecovery = { pin, question, answer ->
                                settingsRepository.setVaultPinWithRecovery(pin, question, answer)
                            },
                            onRegenerateRecoveryCode = { settingsRepository.regenerateRecoveryCode() },
                            onClearVaultPin = {
                                scope.launch {
                                    settingsRepository.clearVaultPin()
                                    Toast.makeText(context, "PIN eliminado", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onSaveWebdavConfig = { url, user, pass -> scope.launch { settingsRepository.setWebdavConfig(url, user, pass) } },
                            onClearWebdavConfig = { scope.launch { settingsRepository.clearWebdavConfig() } },
                            onSetSafSyncTreeUri = { uri -> scope.launch { settingsRepository.setSafSyncTreeUri(uri) } },
                            onToggleSyncWifiOnly = { enabled -> scope.launch { settingsRepository.setSyncWifiOnly(enabled) } },
                            onSyncCompleted = { ts -> scope.launch { settingsRepository.setLastSyncAt(ts) } },
                            onVaultRestored = { repository.reloadFromDisk() },
                            requireVaultAuth = { action -> requireVaultAuth(action) },
                            documentCount = documents.size,
                            onSetNameTemplate = { t -> scope.launch { settingsRepository.setNameTemplate(t) } },
                            onSetAutoNameFromText = { v -> scope.launch { settingsRepository.setAutoNameFromText(v) } },
                            onSetAutoBackup = { on, pass -> scope.launch { settingsRepository.setAutoBackup(on, pass) } },
                            onToggleHighContrast = { enabled -> scope.launch { settingsRepository.setHighContrastMode(enabled) } },
                            onToggleLargeTouchTargets = { enabled -> scope.launch { settingsRepository.setLargeTouchTargets(enabled) } },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                if (settings.appLockEnabled && !isAppUnlocked) {
                    AppLockGateScreen(
                        isDarkTheme = isDark,
                        iconShape = settings.previewShape,
                        hasPin = settings.hasVaultPin,
                        canRecoverPin = settings.hasRecoveryCode || settings.hasSecurityQuestion ||
                            BiometricAuthHelper.checkAvailability(context, includeDeviceCredential = true) == BiometricAvailability.READY,
                        onAuthenticateBiometric = { authenticateAppLock() },
                        onUsePin = { pinPromptTarget = PinPromptTarget.APP_LOCK },
                        onForgotPin = { pinRecoveryTarget = PinPromptTarget.APP_LOCK }
                    )
                }
            }
        }

        sharedPdfChoice?.let { pdfUri ->
            AlertDialog(
                onDismissRequest = { sharedPdfChoice = null },
                title = { Text("¿Qué quieres hacer con este PDF?") },
                text = { Text("Firmar o rellenar conserva el texto original del PDF. Convertir en páginas lo trae a tu biblioteca para editarlo como un escaneo (filtros, OCR, recortar…).") },
                confirmButton = {
                    TextButton(onClick = {
                        sharedPdfChoice = null
                        scope.launch {
                            val f = repository.copyExternalPdf(pdfUri)
                            if (f == null) { Toast.makeText(context, "No se pudo leer el PDF", Toast.LENGTH_SHORT).show(); return@launch }
                            pdfSignSource = f.absolutePath to (repository.displayNameFor(pdfUri) ?: f.name)
                            navController.popBackStack(HomeRoute, inclusive = false)
                            navController.navigate(PdfSignRoute)
                        }
                    }) { Text("Firmar / rellenar") }
                },
                dismissButton = {
                    TextButton(onClick = { sharedPdfChoice = null; importSharedUris(listOf(pdfUri)) }) { Text("Convertir en páginas") }
                }
            )
        }

        val activePinTarget = pinPromptTarget
        if (activePinTarget != null) {
            PinVerifyDialog(
                title = if (activePinTarget == PinPromptTarget.APP_LOCK) "PIN de PapiroScan" else "PIN de Carpeta Segura",
                onVerify = { pin ->
                    val guarded = com.papiroscan.app.core.security.PinAttemptGuard.guarded(context) {
                        VaultCryptoManager.verifyPin(
                            pin = pin,
                            storedHashBase64 = settings.vaultPinHash,
                            storedSaltBase64 = settings.vaultPinSalt
                        )
                    }
                    if (guarded == null) Toast.makeText(context, com.papiroscan.app.core.security.PinAttemptGuard.lockMessage(context), Toast.LENGTH_LONG).show()
                    val ok = guarded == true
                    if (ok) {
                        if (activePinTarget == PinPromptTarget.APP_LOCK) isAppUnlocked = true
                        else isVaultUnlocked = true
                        pinPromptTarget = null
                    }
                    ok
                },
                onForgotPin = {
                    pinPromptTarget = null
                    pinRecoveryTarget = activePinTarget
                },
                onDismiss = { pinPromptTarget = null; afterVaultAuth = null }
            )
        }

        val activeRecoveryTarget = pinRecoveryTarget
        if (activeRecoveryTarget != null) {
            PinRecoveryDialog(
                settings = settings,
                canUseBiometric = BiometricAuthHelper.checkAvailability(context, includeDeviceCredential = true) == BiometricAvailability.READY,
                onRequestBiometricReset = { onBiometricVerified ->
                    val activity = BiometricAuthHelper.findFragmentActivity(context)
                    if (activity != null) {
                        BiometricAuthHelper.authenticate(
                            activity = activity,
                            title = "Recuperar acceso",
                            subtitle = "Verifica tu identidad para restablecer tu PIN",
                            preferInAppPinButton = false,
                            negativeButtonText = "Cancelar",
                            onSuccess = onBiometricVerified,
                            onFallbackToPin = {},
                            onCancelOrError = { msg ->
                                if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                },
                onVerifyCode = { code ->
                    com.papiroscan.app.core.security.PinAttemptGuard.guarded(context) { settingsRepository.verifyRecoveryCode(code, settings) }
                        ?: false.also { Toast.makeText(context, com.papiroscan.app.core.security.PinAttemptGuard.lockMessage(context), Toast.LENGTH_LONG).show() }
                },
                onVerifyAnswer = { ans ->
                    com.papiroscan.app.core.security.PinAttemptGuard.guarded(context) { settingsRepository.verifySecurityAnswer(ans, settings) }
                        ?: false.also { Toast.makeText(context, com.papiroscan.app.core.security.PinAttemptGuard.lockMessage(context), Toast.LENGTH_LONG).show() }
                },
                onSaveNewPin = { newPin ->
                    scope.launch {
                        val nextRecovery = settingsRepository.setVaultPinWithRecovery(
                            pin = newPin,
                            question = settings.securityQuestion.takeIf { it.isNotBlank() },
                            answer = null
                        )
                        if (activeRecoveryTarget == PinPromptTarget.APP_LOCK) isAppUnlocked = true
                        else isVaultUnlocked = true
                        pinRecoveryTarget = null
                        Toast.makeText(
                            context,
                            "PIN actualizado. Nuevo código: $nextRecovery",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                onDismiss = { pinRecoveryTarget = null }
            )
        }
    }
}

@Composable
private fun RouteRecoveryFallback(onRecover: () -> Unit) {
    var triggered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!triggered) {
            triggered = true
            onRecover()
        }
    }
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun AppLockGateScreen(
    isDarkTheme: Boolean,
    iconShape: IconPreviewShape,
    hasPin: Boolean,
    canRecoverPin: Boolean,
    onAuthenticateBiometric: () -> Unit,
    onUsePin: () -> Unit,
    onForgotPin: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PapiroBrandLogo(darkTheme = isDarkTheme, shape = iconShape, size = 84.dp)
            Spacer(Modifier.height(18.dp))
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text("PapiroScan bloqueado", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Verifica tu identidad para acceder a tu bóveda local.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onAuthenticateBiometric,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Desbloquear con biometría")
            }
            if (hasPin) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onUsePin,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Pin, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Usar PIN local")
                }
                if (canRecoverPin) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onForgotPin) {
                        Text("¿Olvidaste tu PIN?")
                    }
                }
            }
        }
    }
}

@Composable
private fun PinVerifyDialog(
    title: String,
    onVerify: (String) -> Boolean,
    onForgotPin: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var wrongPin by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it; wrongPin = false },
                    label = { Text("Ingresa tu PIN") },
                    singleLine = true,
                    isError = wrongPin,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                if (wrongPin) {
                    Text("PIN incorrecto", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onForgotPin) {
                    Text("¿Olvidaste tu PIN? Recuperar acceso")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = pin.length >= 4,
                onClick = { if (!onVerify(pin)) wrongPin = true }
            ) {
                Text("Desbloquear")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun PinRecoveryDialog(
    settings: AppSettings,
    canUseBiometric: Boolean,
    onRequestBiometricReset: (onVerified: () -> Unit) -> Unit,
    onVerifyCode: (String) -> Boolean,
    onVerifyAnswer: (String) -> Boolean,
    onSaveNewPin: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val availableMethods = remember(settings, canUseBiometric) {
        buildList {
            if (settings.hasRecoveryCode) add(RecoveryMethod.RECOVERY_CODE)
            if (settings.hasSecurityQuestion) add(RecoveryMethod.SECURITY_QUESTION)
            if (canUseBiometric) add(RecoveryMethod.BIOMETRIC)
        }
    }
    var selectedMethod by remember(availableMethods) {
        mutableStateOf(availableMethods.firstOrNull() ?: RecoveryMethod.RECOVERY_CODE)
    }
    var recoveryInput by remember { mutableStateOf("") }
    var securityAnswerInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isVerified by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
        title = { Text("Recuperar PIN olvidado") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isVerified) {
                    if (availableMethods.isEmpty()) {
                        Text(
                            text = "No tienes código de recuperación, pregunta de seguridad ni biometría configurada. " +
                                "Por seguridad AES-256, si no recuerdas el PIN deberás reinstalar la app o restaurar un respaldo .pscanbackup.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (RecoveryMethod.RECOVERY_CODE in availableMethods) {
                                FilterChip(
                                    selected = selectedMethod == RecoveryMethod.RECOVERY_CODE,
                                    onClick = { selectedMethod = RecoveryMethod.RECOVERY_CODE; errorMsg = null },
                                    label = { Text("Código") }
                                )
                            }
                            if (RecoveryMethod.SECURITY_QUESTION in availableMethods) {
                                FilterChip(
                                    selected = selectedMethod == RecoveryMethod.SECURITY_QUESTION,
                                    onClick = { selectedMethod = RecoveryMethod.SECURITY_QUESTION; errorMsg = null },
                                    label = { Text("Pregunta") }
                                )
                            }
                            if (RecoveryMethod.BIOMETRIC in availableMethods) {
                                FilterChip(
                                    selected = selectedMethod == RecoveryMethod.BIOMETRIC,
                                    onClick = { selectedMethod = RecoveryMethod.BIOMETRIC; errorMsg = null },
                                    label = { Text("Biometría") }
                                )
                            }
                        }

                        when (selectedMethod) {
                            RecoveryMethod.RECOVERY_CODE -> {
                                OutlinedTextField(
                                    value = recoveryInput,
                                    onValueChange = { recoveryInput = it.uppercase(); errorMsg = null },
                                    label = { Text("Código (ej. PAPIRO-XXXX-XXXX)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            RecoveryMethod.SECURITY_QUESTION -> {
                                Text(
                                    text = settings.securityQuestion,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                OutlinedTextField(
                                    value = securityAnswerInput,
                                    onValueChange = { securityAnswerInput = it; errorMsg = null },
                                    label = { Text("Tu respuesta") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            RecoveryMethod.BIOMETRIC -> {
                                Text(
                                    text = "Usa tu huella, rostro o bloqueo del teléfono para validar tu identidad y crear un nuevo PIN.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(
                                    onClick = { onRequestBiometricReset { isVerified = true } },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Verificar ahora")
                                }
                            }
                        }

                        errorMsg?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    Text("Identidad confirmada. Crea tu nuevo PIN:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("Nuevo PIN (4 a 12 dígitos)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) confirmPin = it },
                        label = { Text("Confirmar nuevo PIN") },
                        singleLine = true,
                        isError = confirmPin.isNotEmpty() && newPin != confirmPin,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (!isVerified) {
                if (selectedMethod != RecoveryMethod.BIOMETRIC && availableMethods.isNotEmpty()) {
                    Button(
                        onClick = {
                            val ok = when (selectedMethod) {
                                RecoveryMethod.RECOVERY_CODE -> onVerifyCode(recoveryInput)
                                RecoveryMethod.SECURITY_QUESTION -> onVerifyAnswer(securityAnswerInput)
                                RecoveryMethod.BIOMETRIC -> false
                            }
                            if (ok) isVerified = true
                            else errorMsg = "Código o respuesta incorrecta"
                        }
                    ) {
                        Text("Verificar")
                    }
                }
            } else {
                Button(
                    enabled = newPin.length in 4..12 && newPin == confirmPin,
                    onClick = { onSaveNewPin(newPin) }
                ) {
                    Text("Guardar nuevo PIN")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** Tiempo en segundo plano antes de bloquear la app y la Carpeta Segura. */
private const val LOCK_GRACE_MS = 30_000L

/** Dónde quedó la copia visible fuera de la app (o que falló), en palabras del usuario. */
/** Un escaneo sin guardar se retoma directamente si la app se cerró hace menos de esto. */
private const val RESUME_SESSION_MS = 6L * 60 * 60 * 1000

internal fun publicCopyMessage(copied: Int, format: com.papiroscan.app.core.data.ExportFormat): String {
    val isImage = format in setOf(
        com.papiroscan.app.core.data.ExportFormat.JPG,
        com.papiroscan.app.core.data.ExportFormat.PNG,
        com.papiroscan.app.core.data.ExportFormat.WEBP
    )
    val where = if (isImage) "Galería › álbum PapiroScan (carpeta Pictures/PapiroScan)"
    else "Archivos › Documentos › PapiroScan (carpeta Documents/PapiroScan)"
    return if (copied > 0) "Copia .${format.extension} guardada en $where"
    else "Se guardó en la app, pero no se pudo crear la copia .${format.extension} en $where. Puedes exportarla desde el documento."
}
