package com.papiroscan.app.core.data

import android.content.Context
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.cv.NormalizedQuad
import com.papiroscan.app.features.camera.ScanMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Serializable
data class SerializableDraftPage(
    val id: String,
    val rawFilePath: String,
    val quad: NormalizedQuad,
    val filterPreset: FilterPreset,
    val adjustments: ImageAdjustments = ImageAdjustments(),
    val bookTopBow: Float = 0f,
    val bookBottomBow: Float = 0f,
    val autoDeskew: Boolean = false,
    val annotations: List<AnnotationElement> = emptyList(),
    val processedPreviewPath: String? = null
) {
    fun toDraftPage(): DraftPage = DraftPage(
        id = id,
        rawFilePath = rawFilePath,
        quad = quad,
        filterPreset = filterPreset,
        adjustments = adjustments,
        bookTopBow = bookTopBow,
        bookBottomBow = bookBottomBow,
        autoDeskew = autoDeskew,
        annotations = annotations,
        processedPreviewPath = processedPreviewPath
    )

    companion object {
        fun fromDraftPage(page: DraftPage): SerializableDraftPage = SerializableDraftPage(
            id = page.id,
            rawFilePath = page.rawFilePath,
            quad = page.quad,
            filterPreset = page.filterPreset,
            adjustments = page.adjustments,
            bookTopBow = page.bookTopBow,
            bookBottomBow = page.bookBottomBow,
            autoDeskew = page.autoDeskew,
            annotations = page.annotations,
            processedPreviewPath = page.processedPreviewPath
        )
    }
}

@Serializable
data class PersistedDraftSession(
    val pendingScanModeName: String = ScanMode.DOCUMENT.name,
    val drafts: List<SerializableDraftPage> = emptyList(),
    val cropTargetIndex: Int = 0,
    val bookCurveTargetIndex: Int = 0,
    val annotateTargetIndex: Int = 0,
    val activeDocId: String? = null,
    val ocrInitialPageId: String? = null,
    val editingExistingPageId: String? = null,
    val annotatingExistingPageId: String? = null,
    val addingPagesToDocId: String? = null,
    val stitchFilePaths: List<String> = emptyList(),
    val capturingForStitch: Boolean = false,
    val idCardFrontPath: String? = null,
    val activeSavedDraftId: String? = null
) {
    val scanMode: ScanMode
        get() = runCatching { ScanMode.valueOf(pendingScanModeName) }.getOrDefault(ScanMode.DOCUMENT)
}

@Serializable
data class SavedDraftRecord(
    val id: String,
    val title: String,
    val scanModeName: String = ScanMode.DOCUMENT.name,
    val updatedAt: Long,
    val pages: List<SerializableDraftPage>
) {
    val scanMode: ScanMode
        get() = runCatching { ScanMode.valueOf(scanModeName) }.getOrDefault(ScanMode.DOCUMENT)
}

class DraftSessionStore(context: Context) {

    // En filesDir (no en caché): Android puede vaciar la caché y se perdería el escaneo en curso
    private val sessionFile = File(context.filesDir, "active_draft_session.json")
    private val legacySessionFile = File(context.cacheDir, "active_draft_session.json")
    private val savedDraftsDir = File(context.filesDir, "saved_drafts").apply { mkdirs() }
    private val savedMediaDir = File(savedDraftsDir, "media").apply { mkdirs() }
    private val savedDraftsIndexFile = File(savedDraftsDir, "drafts_index.json")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _savedDrafts = MutableStateFlow<List<SavedDraftRecord>>(emptyList())
    val savedDrafts: StateFlow<List<SavedDraftRecord>> = _savedDrafts.asStateFlow()

    init {
        loadSavedDrafts()
    }

    @Synchronized
    private fun loadSavedDrafts() {
        if (!savedDraftsIndexFile.exists()) {
            _savedDrafts.value = emptyList()
            return
        }
        val list = runCatching {
            json.decodeFromString<List<SavedDraftRecord>>(savedDraftsIndexFile.readText())
        }.getOrElse { emptyList() }
        val valid = list.mapNotNull { rec ->
            val validPages = rec.pages.filter { File(it.rawFilePath).exists() }
            if (validPages.isEmpty()) null else rec.copy(pages = validPages)
        }.sortedByDescending { it.updatedAt }
        _savedDrafts.value = valid
    }

    /** Cuándo se guardó por última vez la sesión en curso (0 si no hay). */
    fun sessionSavedAtMs(): Long = if (sessionFile.exists()) sessionFile.lastModified() else 0L

    @Synchronized
    private fun persistSavedDrafts(list: List<SavedDraftRecord>): Boolean {
        val sorted = list.sortedByDescending { it.updatedAt }
        val ok = runCatching {
            val tmp = File(savedDraftsDir, "drafts_index.json.tmp")
            tmp.writeText(json.encodeToString(sorted))
            if (!tmp.renameTo(savedDraftsIndexFile)) {
                tmp.copyTo(savedDraftsIndexFile, overwrite = true)
                tmp.delete()
            }
        }.isSuccess
        // Solo se muestra como guardado si de verdad quedó escrito en el teléfono
        if (ok) _savedDrafts.value = sorted
        return ok
    }

    @Synchronized
    fun archivePagesAsDraft(
        pages: List<DraftPage>,
        scanMode: ScanMode,
        customTitle: String = "",
        existingDraftId: String? = null
    ): SavedDraftRecord? {
        val existingFiles = pages.filter { File(it.rawFilePath).exists() }
        if (existingFiles.isEmpty()) return null

        val draftId = existingDraftId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val draftMediaFolder = File(savedMediaDir, draftId).apply { mkdirs() }

        val copiedPages = existingFiles.mapIndexed { idx, page ->
            val src = File(page.rawFilePath)
            val dest = File(draftMediaFolder, "draft_${idx}_${page.id}.jpg")
            if (src.absolutePath != dest.absolutePath) {
                // Si la foto no se pudo copiar (p. ej. sin espacio), NO se da por guardado el borrador:
                // la copia temporal original se borraría luego y el borrador quedaría vacío.
                val copied = runCatching { src.copyTo(dest, overwrite = true); dest.length() == src.length() }.getOrDefault(false)
                if (!copied) return null
            }
            SerializableDraftPage.fromDraftPage(page.copy(rawFilePath = dest.absolutePath))
        }

        val fmt = SimpleDateFormat("dd-MM HH:mm", Locale.getDefault())
        val finalTitle = customTitle.trim().ifBlank { "Borrador ${fmt.format(Date(now))}" }
        val record = SavedDraftRecord(
            id = draftId,
            title = finalTitle,
            scanModeName = scanMode.name,
            updatedAt = now,
            pages = copiedPages
        )
        val filtered = _savedDrafts.value.filterNot { it.id == draftId }
        if (!persistSavedDrafts(filtered + record)) return null
        return record
    }

    @Synchronized
    fun deleteSavedDraft(draftId: String) {
        val folder = File(savedMediaDir, draftId)
        if (folder.exists()) {
            folder.deleteRecursively()
        }
        persistSavedDrafts(_savedDrafts.value.filterNot { it.id == draftId })
    }

    @Synchronized
    fun load(): PersistedDraftSession {
        if (!sessionFile.exists() && legacySessionFile.exists()) {
            runCatching { legacySessionFile.copyTo(sessionFile, overwrite = true); legacySessionFile.delete() }
        }
        if (!sessionFile.exists()) return PersistedDraftSession()
        val parsed = runCatching {
            json.decodeFromString<PersistedDraftSession>(sessionFile.readText())
        }.getOrElse { return PersistedDraftSession() }

        val validDrafts = parsed.drafts.filter { File(it.rawFilePath).exists() }
        val validStitch = parsed.stitchFilePaths.filter { File(it).exists() }
        val validFront = parsed.idCardFrontPath?.takeIf { File(it).exists() }

        return parsed.copy(
            drafts = validDrafts,
            cropTargetIndex = parsed.cropTargetIndex.coerceIn(0, (validDrafts.size - 1).coerceAtLeast(0)),
            bookCurveTargetIndex = parsed.bookCurveTargetIndex.coerceIn(0, (validDrafts.size - 1).coerceAtLeast(0)),
            annotateTargetIndex = parsed.annotateTargetIndex.coerceIn(0, (validDrafts.size - 1).coerceAtLeast(0)),
            stitchFilePaths = validStitch,
            idCardFrontPath = validFront
        )
    }

    @Synchronized
    fun save(session: PersistedDraftSession) {
        runCatching {
            val tmp = File(sessionFile.parentFile, "active_draft_session.json.tmp")
            tmp.writeText(json.encodeToString(session))
            if (!tmp.renameTo(sessionFile)) {
                tmp.copyTo(sessionFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    @Synchronized
    fun clear() {
        runCatching {
            if (sessionFile.exists()) sessionFile.delete()
        }
    }
}
