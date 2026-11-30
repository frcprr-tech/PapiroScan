package com.papiroscan.app.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.papiroscan.app.core.ai.LocalDocumentIntelligence
import com.papiroscan.app.core.ai.VaultAnalytics
import com.papiroscan.app.core.cv.BookDewarper
import com.papiroscan.app.core.cv.DocumentCornerDetector
import com.papiroscan.app.core.cv.DocumentProcessor
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.cv.NormalizedQuad
import com.papiroscan.app.core.export.DocumentFormatsExporter
import com.papiroscan.app.core.export.PdfCompressor
import com.papiroscan.app.core.export.PdfProtectionOptions
import com.papiroscan.app.core.export.PdfQuality
import com.papiroscan.app.core.export.PdfSecurityAndArchiveExporter
import com.papiroscan.app.core.ocr.OcrEngineMode
import com.papiroscan.app.core.ocr.OcrPageResult
import com.papiroscan.app.core.ocr.PaddleOnnxOcrEngine
import com.papiroscan.app.core.security.VaultCryptoManager
import com.papiroscan.app.widget.PapiroScanWidgetProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class DocumentRepository(private val context: Context) {

    private val vaultDir = File(context.filesDir, "vault").apply { mkdirs() }
    private val signaturesDir = File(context.filesDir, "signatures").apply { mkdirs() }
    private val tempDir = File(context.cacheDir, "drafts").apply { mkdirs() }
    private val vaultSessionDir = File(context.cacheDir, "vault_session").apply { mkdirs() }
    private val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }
    private val indexFile = File(vaultDir, "index.json")

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val _documents = MutableStateFlow<List<ScannedDocument>>(emptyList())
    val documents: StateFlow<List<ScannedDocument>> = _documents.asStateFlow()

    private val _signatures = MutableStateFlow<List<SavedSignature>>(emptyList())
    val signatures: StateFlow<List<SavedSignature>> = _signatures.asStateFlow()


    private val backupIndexFile = File(vaultDir, "index.json.bak")

    /** true si el índice y su respaldo están dañados: entonces NO se escribe encima (se conservan para rescatarlos). */
    @Volatile
    private var indexLoadFailed = false

    private fun loadIndex() = synchronized(indexLock) {
        indexLoadFailed = false
        val tmp = File(vaultDir, "index.json.tmp")
        if (!indexFile.exists() && !backupIndexFile.exists() && !tmp.exists()) {
            _documents.value = emptyList()
            _signatures.value = emptyList()
            return@synchronized
        }
        fun tryRead(f: File): VaultIndex? =
            if (f.exists() && f.length() > 0) runCatching { json.decodeFromString<VaultIndex>(f.readText()) }.getOrNull() else null
        val index = tryRead(indexFile)
            ?: tryRead(backupIndexFile)?.also { android.util.Log.w("PapiroScan", "Índice recuperado desde el respaldo") }
            ?: tryRead(tmp)?.also { android.util.Log.w("PapiroScan", "Índice recuperado desde el temporal") }
        if (index == null) {
            // Se guarda una copia del archivo dañado y se bloquea la escritura: nunca se reemplaza por un índice vacío
            runCatching { indexFile.copyTo(File(vaultDir, "index.corrupt.${System.currentTimeMillis()}.json"), overwrite = false) }
            indexLoadFailed = true
            _documents.value = emptyList()
            _signatures.value = emptyList()
            return@synchronized
        }
        _documents.value = index.documents.sortedByDescending { it.updatedAt }
        _signatures.value = index.signatures.sortedByDescending { it.createdAt }
    }

    fun reloadFromDisk() {
        clearDecryptedVaultCache()
        loadIndex()
        PapiroScanWidgetProvider.refreshAllWidgets(context)
    }

    private val indexLock = Any()

    /**
     * Único punto de escritura del índice. La transformación recibe el estado ACTUAL dentro del candado,
     * así dos guardados simultáneos (p. ej. OCR por lotes + guardar un escaneo) nunca se pisan.
     * Escritura atómica (archivo temporal + fsync + renombrar) y copia de respaldo rotativa.
     */
    private fun persistIndex(transform: (List<ScannedDocument>, List<SavedSignature>) -> Pair<List<ScannedDocument>, List<SavedSignature>>) = synchronized(indexLock) {
        if (indexLoadFailed) {
            android.util.Log.e("PapiroScan", "Índice ilegible: no se sobrescribe para no perder datos")
            return@synchronized
        }
        val (docs, sigs) = transform(_documents.value, _signatures.value)
        val sortedDocs = docs.distinctBy { it.id }.sortedByDescending { it.updatedAt }
        val sortedSigs = sigs.distinctBy { it.id }.sortedByDescending { it.createdAt }
        val tmp = File(vaultDir, "index.json.tmp")
        java.io.FileOutputStream(tmp).use { fos ->
            fos.write(json.encodeToString(VaultIndex(sortedDocs, sortedSigs)).toByteArray(Charsets.UTF_8))
            fos.fd.sync()
        }
        if (indexFile.exists() && indexFile.length() > 0) {
            runCatching { indexFile.copyTo(backupIndexFile, overwrite = true) }
        }
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true)
            tmp.delete()
        }
        _documents.value = sortedDocs
        _signatures.value = sortedSigs
        // El widget solo muestra cuántos documentos hay: se actualiza solo cuando ese número cambia
        val activeCount = sortedDocs.count { !it.isTrashed }
        if (activeCount != lastWidgetCount) {
            lastWidgetCount = activeCount
            ioScope.launch {
                runCatching { PapiroScanWidgetProvider.refreshAllWidgets(context) }
            }
        }
    }

    @Volatile
    private var lastWidgetCount = -1

    // IMPORTANTE: debe ir DESPUÉS de declarar indexLock, backupIndexFile e indexLoadFailed.
    // En Kotlin los bloques init corren en el orden en que aparecen; antes estaba arriba y la app
    // se cerraba al abrir (candado todavía nulo).
    init {
        loadIndex()
    }

    fun getDocument(docId: String): ScannedDocument? =
        _documents.value.firstOrNull { it.id == docId }

    fun searchDocuments(query: String, includeVault: Boolean = false): List<ScannedDocument> {
        val q = query.trim()
        val pool = if (includeVault) _documents.value else _documents.value.filterNot { it.isVaultLocked }
        if (q.isEmpty()) return pool
        return pool.filter { doc ->
            doc.title.contains(q, ignoreCase = true) ||
                doc.folder.contains(q, ignoreCase = true) ||
                doc.tags.any { it.contains(q, ignoreCase = true) } ||
                doc.pages.any { it.effectiveOcrText.contains(q, ignoreCase = true) }
        }
    }

    fun getReadableImageFileSync(path: String): File {
        val src = File(path)
        if (!src.exists() || !VaultCryptoManager.isEncryptedFile(src)) {
            return src
        }
        val parentTag = src.parentFile?.name ?: "doc"
        val cached = File(vaultSessionDir, "${parentTag}_${src.name}")
        if (!cached.exists() || cached.length() == 0L) {
            VaultCryptoManager.decryptFileToTemp(src, cached)
        }
        return cached
    }

    suspend fun loadPageBitmap(page: ScannedPage, maxDimension: Int = 2200): Bitmap? =
        withContext(Dispatchers.IO) {
            val readable = getReadableImageFileSync(page.processedImagePath)
            ImageUtils.loadUprightBitmap(readable, maxDimension = maxDimension)
        }

    fun clearDecryptedVaultCache() {
        if (!vaultSessionDir.exists()) return
        val files = vaultSessionDir.listFiles()?.toList().orEmpty()
        if (files.isEmpty()) return
        ioScope.launch {
            files.forEach { VaultCryptoManager.secureWipeFile(it) }
        }
    }

    private fun invalidateCachedPageCopies(page: ScannedPage) {
        listOf(page.rawImagePath, page.processedImagePath).forEach { p ->
            val src = File(p)
            val parentTag = src.parentFile?.name ?: "doc"
            val cached = File(vaultSessionDir, "${parentTag}_${src.name}")
            if (cached.exists()) {
                ioScope.launch { VaultCryptoManager.secureWipeFile(cached) }
            }
        }
    }

    suspend fun setDocumentVaultLocked(docId: String, locked: Boolean) =
        withContext(Dispatchers.IO) {
            val doc = getDocument(docId) ?: return@withContext
            if (doc.isVaultLocked == locked) return@withContext

            for (page in doc.pages) {
                invalidateCachedPageCopies(page)
                val rawFile = File(page.rawImagePath)
                val procFile = File(page.processedImagePath)
                if (locked) {
                    VaultCryptoManager.encryptFileInPlace(rawFile)
                    VaultCryptoManager.encryptFileInPlace(procFile)
                } else {
                    VaultCryptoManager.decryptFileInPlace(rawFile)
                    VaultCryptoManager.decryptFileInPlace(procFile)
                }
            }

            replaceDocument(
                doc.copy(
                    isVaultLocked = locked,
                    isTrashed = if (locked) false else doc.isTrashed,
                    trashedAt = if (locked) null else doc.trashedAt,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    /**
     * Crea un borrador a partir de una foto.
     * - [overrideQuad]: se usa tal cual (selección manual del usuario o página completa de un PDF).
     * - Si no, se detectan los bordes sobre la foto en alta resolución; [fallbackQuad] (p. ej. el de la
     *   vista previa de la cámara) solo se usa si esa detección falla, porque la vista previa es de baja
     *   resolución y en algunos teléfonos (Samsung) su encuadre no coincide exactamente con la foto.
     */
    suspend fun createDraftFromFile(
        rawFile: File,
        defaultFilter: FilterPreset,
        preferCardAspect: Boolean = false,
        overrideQuad: NormalizedQuad? = null,
        fallbackQuad: NormalizedQuad? = null
    ): DraftPage = withContext(Dispatchers.Default) {
        val quad = overrideQuad ?: run {
            val bmp = ImageUtils.loadUprightBitmap(rawFile, maxDimension = 1600)
            val detected = bmp?.let { DocumentCornerDetector.detectFromBitmap(it, preferCardAspect = preferCardAspect) }
            bmp?.recycle()
            detected ?: fallbackQuad ?: if (preferCardAspect) NormalizedQuad.cardGuideFrame() else NormalizedQuad.fullFrame()
        }
        DraftPage(
            id = UUID.randomUUID().toString(),
            rawFilePath = rawFile.absolutePath,
            quad = quad,
            filterPreset = defaultFilter,
            adjustments = ImageAdjustments(cleanFingersAndShadows = false)
        )
    }

    suspend fun composeIdCardFilesToTempJpeg(
        frontFile: File,
        frontQuad: NormalizedQuad?,
        backFile: File,
        backQuad: NormalizedQuad?
    ): File? = withContext(Dispatchers.Default) {
        val frontRaw = ImageUtils.loadUprightBitmap(frontFile, maxDimension = 2200) ?: return@withContext null
        val backRaw = ImageUtils.loadUprightBitmap(backFile, maxDimension = 2200) ?: run {
            frontRaw.recycle()
            return@withContext null
        }

        val resolvedFrontQuad = frontQuad
            ?: DocumentCornerDetector.detectFromBitmap(frontRaw, preferCardAspect = true)
            ?: NormalizedQuad.cardGuideFrame()
        val resolvedBackQuad = backQuad
            ?: DocumentCornerDetector.detectFromBitmap(backRaw, preferCardAspect = true)
            ?: NormalizedQuad.cardGuideFrame()

        val warpedFront = DocumentProcessor.warpDocument(frontRaw, resolvedFrontQuad)
        val warpedBack = DocumentProcessor.warpDocument(backRaw, resolvedBackQuad)
        frontRaw.recycle()
        backRaw.recycle()

        val combined = BookDewarper.composeIdCardFrontBack(warpedFront, warpedBack)
        warpedFront.recycle()
        warpedBack.recycle()

        val outFile = File(tempDir, "idcard_${System.currentTimeMillis()}.jpg")
        ImageUtils.saveBitmapJpeg(combined, outFile, 95)
        combined.recycle()
        outFile
    }

    suspend fun saveTempPngFromBitmap(bitmap: Bitmap, prefix: String = "obj"): File =
        withContext(Dispatchers.IO) {
            val out = File(tempDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID()}.png")
            ImageUtils.saveBitmapPng(bitmap, out)
            out
        }

    suspend fun saveTempJpegFromBitmap(bitmap: Bitmap, prefix: String = "edit"): File =
        withContext(Dispatchers.IO) {
            val out = File(tempDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID()}.jpg")
            ImageUtils.saveBitmapJpeg(bitmap, out, 95)
            out
        }

    /** Archivo importado; [isPdfPage] = página renderizada de un PDF (ya es una hoja completa). */
    data class ImportedFile(val file: File, val isPdfPage: Boolean)

    suspend fun importUrisToTempFiles(uris: List<Uri>): List<File> = importUris(uris).map { it.file }

    suspend fun importUris(uris: List<Uri>): List<ImportedFile> = withContext(Dispatchers.IO) {
        val out = mutableListOf<ImportedFile>()
        for (uri in uris) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            if (mime.contains("pdf") || uri.toString().endsWith(".pdf", ignoreCase = true)) {
                out += renderPdfToTempJpegs(uri).map { ImportedFile(it, isPdfPage = true) }
            } else {
                val dest = File(tempDir, "import_${System.currentTimeMillis()}_${out.size}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                if (dest.exists() && dest.length() > 0) {
                    out += ImportedFile(dest, isPdfPage = false)
                }
            }
        }
        out
    }

    /** Borradores para archivos importados: las páginas de PDF se toman completas, sin detectar bordes. */
    suspend fun createDraftsFromImports(
        imports: List<ImportedFile>,
        defaultFilter: FilterPreset,
        preferCardAspect: Boolean = false
    ): List<DraftPage> = imports.map { imp ->
        if (imp.isPdfPage) {
            createDraftFromFile(imp.file, FilterPreset.ORIGINAL, overrideQuad = NormalizedQuad.entirePage())
        } else {
            createDraftFromFile(imp.file, defaultFilter, preferCardAspect = preferCardAspect)
        }
    }

    private fun renderPdfToTempJpegs(uri: Uri): List<File> {
        val result = mutableListOf<File>()
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return result
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = renderer.pageCount.coerceAtMost(50)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val scale = 2.2f
                        val bmp = Bitmap.createBitmap(
                            (page.width * scale).toInt().coerceAtLeast(500),
                            (page.height * scale).toInt().coerceAtLeast(500),
                            Bitmap.Config.ARGB_8888
                        )
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val outFile = File(tempDir, "pdf_p${i}_${System.currentTimeMillis()}.jpg")
                        ImageUtils.saveBitmapJpeg(bmp, outFile, 94)
                        bmp.recycle()
                        result += outFile
                    }
                }
            }
        }
        return result
    }

    suspend fun renderProcessedPage(
        rawFilePath: String,
        quad: NormalizedQuad,
        preset: FilterPreset,
        adjustments: ImageAdjustments,
        bookTopBow: Float = 0f,
        bookBottomBow: Float = 0f,
        autoDeskew: Boolean = false,
        annotations: List<AnnotationElement> = emptyList(),
        watermark: WatermarkConfig? = null,
        maxDimension: Int = 3000
    ): Bitmap? = withContext(Dispatchers.Default) {
        val readableRaw = getReadableImageFileSync(rawFilePath)
        // Guardado y anotar (≥ 3000 px): se lee solo la zona del documento a resolución completa.
        // Vista previa del editor (2000 px): la foto completa reducida, más rápido.
        val region = if (maxDimension >= 3000) ImageUtils.loadDocumentRegion(readableRaw, quad, budgetSide = maxDimension) else null
        val rawBmp = region?.bitmap ?: ImageUtils.loadUprightBitmap(readableRaw, maxDimension) ?: return@withContext null
        val pipelineBmp = DocumentProcessor.renderFullPipeline(
            rawSource = rawBmp,
            quad = region?.quad ?: quad,
            bookTopBow = bookTopBow,
            bookBottomBow = bookBottomBow,
            autoDeskew = autoDeskew,
            preset = preset,
            adjustments = adjustments,
            frame = region?.frame
        )
        rawBmp.recycle()

        if (annotations.isEmpty() && (watermark == null || watermark.text.isBlank())) {
            pipelineBmp
        } else {
            val annotated = AnnotationRenderer.renderOntoBitmap(pipelineBmp, annotations, watermark)
            if (annotated !== pipelineBmp) pipelineBmp.recycle()
            annotated
        }
    }

    suspend fun saveDocumentFromDrafts(
        title: String,
        folder: String,
        tags: List<String>,
        drafts: List<DraftPage>,
        watermark: WatermarkConfig? = null
    ): ScannedDocument = withContext(Dispatchers.IO) {
        val docId = UUID.randomUUID().toString()
        val docDir = File(vaultDir, docId).apply { mkdirs() }
        val now = System.currentTimeMillis()
        val finalTitle = title.ifBlank {
            val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
            "Escaneo ${fmt.format(Date(now))}"
        }

        val pages = mutableListOf<ScannedPage>()
        for ((index, draft) in drafts.withIndex()) {
            val pageId = draft.id
            val rawDest = File(docDir, "raw_${index}_$pageId.jpg")
            val procDest = File(docDir, "proc_${index}_$pageId.jpg")

            val srcRaw = File(draft.rawFilePath)
            if (srcRaw.exists()) {
                srcRaw.copyTo(rawDest, overwrite = true)
            }

            val processed = renderProcessedPage(
                rawFilePath = rawDest.absolutePath,
                quad = draft.quad,
                preset = draft.filterPreset,
                adjustments = draft.adjustments,
                bookTopBow = draft.bookTopBow,
                bookBottomBow = draft.bookBottomBow,
                autoDeskew = draft.autoDeskew,
                annotations = draft.annotations,
                watermark = watermark,
                maxDimension = 4096
            )
            var dhash = ""
            if (processed != null) {
                dhash = LocalDocumentIntelligence.computePerceptualDHash(processed)
                ImageUtils.saveBitmapJpeg(processed, procDest, 95)
                processed.recycle()
            } else if (rawDest.exists()) {
                rawDest.copyTo(procDest, overwrite = true)
            }

            pages += ScannedPage(
                id = pageId,
                rawImagePath = rawDest.absolutePath,
                processedImagePath = procDest.absolutePath,
                quad = draft.quad,
                filterPreset = draft.filterPreset,
                adjustments = draft.adjustments,
                bookTopBow = draft.bookTopBow,
                bookBottomBow = draft.bookBottomBow,
                autoDeskew = draft.autoDeskew,
                annotations = draft.annotations,
                perceptualHash = dhash
            )
        }

        val doc = ScannedDocument(
            id = docId,
            title = finalTitle,
            folder = folder.ifBlank { "General" },
            tags = tags,
            createdAt = now,
            updatedAt = now,
            watermark = watermark,
            pages = pages
        )
        persistIndex { docs, sigs -> (docs + doc) to (sigs) }
        doc
    }

    suspend fun updatePageEdits(
        docId: String,
        pageId: String,
        quad: NormalizedQuad,
        preset: FilterPreset,
        adjustments: ImageAdjustments,
        bookTopBow: Float = 0f,
        bookBottomBow: Float = 0f,
        autoDeskew: Boolean = false,
        annotations: List<AnnotationElement>? = null,
        newRawBitmapOverride: Bitmap? = null
    ) = withContext(Dispatchers.IO) {
        val doc = getDocument(docId) ?: return@withContext
        val updatedPages = doc.pages.map { page ->
            if (page.id != pageId) page
            else {
                invalidateCachedPageCopies(page)
                if (newRawBitmapOverride != null) {
                    val rawFile = File(page.rawImagePath)
                    ImageUtils.saveBitmapJpeg(newRawBitmapOverride, rawFile, 95)
                    if (doc.isVaultLocked) {
                        VaultCryptoManager.encryptFileInPlace(rawFile)
                    }
                }
                val finalAnnotations = annotations ?: page.annotations
                val rendered = renderProcessedPage(
                    rawFilePath = page.rawImagePath,
                    quad = quad,
                    preset = preset,
                    adjustments = adjustments,
                    bookTopBow = bookTopBow,
                    bookBottomBow = bookBottomBow,
                    autoDeskew = autoDeskew,
                    annotations = finalAnnotations,
                    watermark = doc.watermark,
                    maxDimension = 4096
                )
                var dhash = page.perceptualHash
                if (rendered != null) {
                    dhash = LocalDocumentIntelligence.computePerceptualDHash(rendered)
                    val outFile = File(page.processedImagePath)
                    ImageUtils.saveBitmapJpeg(rendered, outFile, 95)
                    rendered.recycle()
                    if (doc.isVaultLocked) {
                        VaultCryptoManager.encryptFileInPlace(outFile)
                    }
                }
                // Datos ocultos: si cambió lo tapado, el texto OCR viejo se descarta (lo tenía debajo).
                // Se vuelve a leer de la imagen ya tapada cuando haga falta, así nada oculto sale al exportar.
                fun redactions(list: List<AnnotationElement>) = list.filterIsInstance<AnnotationElement.ShapeAnnotation>()
                    .filter { it.shapeType == AnnotationShapeType.REDACT }.map { listOf(it.left, it.top, it.right, it.bottom) }.toSet()
                val redactionChanged = redactions(finalAnnotations) != redactions(page.annotations) && redactions(finalAnnotations).isNotEmpty()
                // Si cambió la geometría (recorte, giro, curva), las cajas del OCR ya no coinciden con la imagen
                val geometryChanged = quad != page.quad || adjustments.rotationDegrees != page.adjustments.rotationDegrees ||
                    adjustments.flipHorizontal != page.adjustments.flipHorizontal || adjustments.flipVertical != page.adjustments.flipVertical ||
                    bookTopBow != page.bookTopBow || bookBottomBow != page.bookBottomBow || autoDeskew != page.autoDeskew
                val keptOcr = when {
                    redactionChanged -> null
                    geometryChanged -> page.ocrResult?.copy(lines = emptyList())
                    else -> page.ocrResult
                }
                page.copy(
                    quad = quad,
                    filterPreset = preset,
                    adjustments = adjustments,
                    bookTopBow = bookTopBow,
                    bookBottomBow = bookBottomBow,
                    autoDeskew = autoDeskew,
                    annotations = finalAnnotations,
                    perceptualHash = dhash,
                    ocrResult = keptOcr,
                    ocrText = if (redactionChanged) "" else page.ocrText
                )
            }
        }
        replaceDocument(doc.copy(pages = updatedPages, updatedAt = System.currentTimeMillis()))
    }

    suspend fun updatePageOcrResult(docId: String, pageId: String, ocrResult: OcrPageResult) =
        withContext(Dispatchers.IO) {
            val doc = getDocument(docId) ?: return@withContext
            val updatedPages = doc.pages.map { page ->
                if (page.id == pageId) page.copy(ocrText = ocrResult.fullText, ocrResult = ocrResult)
                else page
            }
            replaceDocument(doc.copy(pages = updatedPages, updatedAt = System.currentTimeMillis()))
        }

    suspend fun updatePageOcrText(docId: String, pageId: String, editedText: String) =
        withContext(Dispatchers.IO) {
            val doc = getDocument(docId) ?: return@withContext
            val updatedPages = doc.pages.map { page ->
                if (page.id == pageId) {
                    val updatedResult = page.ocrResult?.copy(fullText = editedText)
                        ?: OcrPageResult(
                            fullText = editedText,
                            engineUsed = "Edición manual",
                            processedAt = System.currentTimeMillis()
                        )
                    page.copy(ocrText = editedText, ocrResult = updatedResult)
                } else page
            }
            replaceDocument(doc.copy(pages = updatedPages, updatedAt = System.currentTimeMillis()))
        }

    suspend fun runOcrOnPage(
        docId: String,
        pageId: String,
        engine: PaddleOnnxOcrEngine,
        mode: OcrEngineMode = OcrEngineMode.AUTO
    ): OcrPageResult? = withContext(Dispatchers.IO) {
        val doc = getDocument(docId) ?: return@withContext null
        val page = doc.pages.firstOrNull { it.id == pageId } ?: return@withContext null
        val readable = getReadableImageFileSync(page.processedImagePath)
        val result = engine.recognizeFile(readable, mode)
        updatePageOcrResult(docId, pageId, result)
        result
    }

    suspend fun runOcrOnDocument(
        docId: String,
        engine: PaddleOnnxOcrEngine,
        mode: OcrEngineMode = OcrEngineMode.AUTO,
        onlyMissingPages: Boolean = false
    ): ScannedDocument? = withContext(Dispatchers.IO) {
        val doc = getDocument(docId) ?: return@withContext null
        val updatedPages = doc.pages.map { page ->
            val alreadyProcessed = page.ocrResult != null && page.ocrText.isNotBlank()
            if (onlyMissingPages && alreadyProcessed) page
            else {
                val readable = getReadableImageFileSync(page.processedImagePath)
                val res = engine.recognizeFile(readable, mode)
                page.copy(ocrText = res.fullText, ocrResult = res)
            }
        }
        val updatedDoc = doc.copy(pages = updatedPages, updatedAt = System.currentTimeMillis())
        replaceDocument(updatedDoc)
        updatedDoc
    }

    suspend fun ensureOcrForDocument(
        docId: String,
        engine: PaddleOnnxOcrEngine,
        mode: OcrEngineMode = OcrEngineMode.AUTO
    ): ScannedDocument? = runOcrOnDocument(docId = docId, engine = engine, mode = mode, onlyMissingPages = true)

    suspend fun setDocumentWatermark(docId: String, watermark: WatermarkConfig?) =
        withContext(Dispatchers.IO) {
            val doc = getDocument(docId) ?: return@withContext
            val cleanWatermark = watermark?.takeIf { it.text.isNotBlank() }
            for (page in doc.pages) {
                invalidateCachedPageCopies(page)
                val rendered = renderProcessedPage(
                    rawFilePath = page.rawImagePath,
                    quad = page.quad,
                    preset = page.filterPreset,
                    adjustments = page.adjustments,
                    bookTopBow = page.bookTopBow,
                    bookBottomBow = page.bookBottomBow,
                    autoDeskew = page.autoDeskew,
                    annotations = page.annotations,
                    watermark = cleanWatermark,
                    maxDimension = 4096
                )
                if (rendered != null) {
                    val outFile = File(page.processedImagePath)
                    ImageUtils.saveBitmapJpeg(rendered, outFile, 95)
                    rendered.recycle()
                    if (doc.isVaultLocked) {
                        VaultCryptoManager.encryptFileInPlace(outFile)
                    }
                }
            }
            replaceDocument(doc.copy(watermark = cleanWatermark, updatedAt = System.currentTimeMillis()))
        }

    suspend fun appendDraftsToDocument(docId: String, drafts: List<DraftPage>) = withContext(Dispatchers.IO) {
        val doc = getDocument(docId) ?: return@withContext
        val docDir = File(vaultDir, docId).apply { mkdirs() }
        val newPages = mutableListOf<ScannedPage>()
        for ((idx, draft) in drafts.withIndex()) {
            val rawDest = File(docDir, "raw_add_${System.currentTimeMillis()}_$idx.jpg")
            val procDest = File(docDir, "proc_add_${System.currentTimeMillis()}_$idx.jpg")
            File(draft.rawFilePath).copyTo(rawDest, overwrite = true)
            val processed = renderProcessedPage(
                rawFilePath = rawDest.absolutePath,
                quad = draft.quad,
                preset = draft.filterPreset,
                adjustments = draft.adjustments,
                bookTopBow = draft.bookTopBow,
                bookBottomBow = draft.bookBottomBow,
                autoDeskew = draft.autoDeskew,
                annotations = draft.annotations,
                watermark = doc.watermark,
                maxDimension = 4096
            )
            var dhash = ""
            if (processed != null) {
                dhash = LocalDocumentIntelligence.computePerceptualDHash(processed)
                ImageUtils.saveBitmapJpeg(processed, procDest, 95)
                processed.recycle()
            } else {
                rawDest.copyTo(procDest, overwrite = true)
            }
            if (doc.isVaultLocked) {
                VaultCryptoManager.encryptFileInPlace(rawDest)
                VaultCryptoManager.encryptFileInPlace(procDest)
            }
            newPages += ScannedPage(
                id = draft.id,
                rawImagePath = rawDest.absolutePath,
                processedImagePath = procDest.absolutePath,
                quad = draft.quad,
                filterPreset = draft.filterPreset,
                adjustments = draft.adjustments,
                bookTopBow = draft.bookTopBow,
                bookBottomBow = draft.bookBottomBow,
                autoDeskew = draft.autoDeskew,
                annotations = draft.annotations,
                perceptualHash = dhash
            )
        }
        replaceDocument(doc.copy(pages = doc.pages + newPages, updatedAt = System.currentTimeMillis()))
    }

    suspend fun mergeDocuments(docIds: List<String>, newTitle: String, folder: String = "General"): ScannedDocument? =
        withContext(Dispatchers.IO) {
            val sources = docIds.mapNotNull { getDocument(it) }.filter { !it.isTrashed }
            if (sources.size < 2) return@withContext null

            val newDocId = UUID.randomUUID().toString()
            val newDocDir = File(vaultDir, newDocId).apply { mkdirs() }
            val now = System.currentTimeMillis()
            val mergedPages = mutableListOf<ScannedPage>()
            val mergedTags = linkedSetOf<String>()

            var pageOrder = 0
            for (srcDoc in sources) {
                mergedTags += srcDoc.tags
                for (srcPage in srcDoc.pages) {
                    val newPageId = UUID.randomUUID().toString()
                    val rawDest = File(newDocDir, "raw_${pageOrder}_$newPageId.jpg")
                    val procDest = File(newDocDir, "proc_${pageOrder}_$newPageId.jpg")
                    pageOrder++

                    val readableRaw = getReadableImageFileSync(srcPage.rawImagePath)
                    val readableProc = getReadableImageFileSync(srcPage.processedImagePath)
                    if (readableRaw.exists()) readableRaw.copyTo(rawDest, overwrite = true)
                    if (readableProc.exists()) readableProc.copyTo(procDest, overwrite = true)

                    mergedPages += srcPage.copy(
                        id = newPageId,
                        rawImagePath = rawDest.absolutePath,
                        processedImagePath = procDest.absolutePath
                    )
                }
            }

            if (mergedPages.isEmpty()) return@withContext null

            val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
            val finalTitle = newTitle.trim().ifBlank { "Combinado ${fmt.format(Date(now))}" }
            val mergedDoc = ScannedDocument(
                id = newDocId,
                title = finalTitle,
                folder = folder.trim().ifBlank { "General" },
                tags = mergedTags.take(6),
                createdAt = now,
                updatedAt = now,
                pages = mergedPages
            )
            persistIndex { docs, sigs -> (docs + mergedDoc) to (sigs) }
            mergedDoc
        }

    suspend fun splitPagesToNewDocument(sourceDocId: String, pageIds: Set<String>, newTitle: String): ScannedDocument? =
        withContext(Dispatchers.IO) {
            val srcDoc = getDocument(sourceDocId) ?: return@withContext null
            val selectedPages = srcDoc.pages.filter { it.id in pageIds }
            if (selectedPages.isEmpty()) return@withContext null

            val newDocId = UUID.randomUUID().toString()
            val newDocDir = File(vaultDir, newDocId).apply { mkdirs() }
            val now = System.currentTimeMillis()

            val copiedPages = selectedPages.mapIndexed { idx, srcPage ->
                val newPageId = UUID.randomUUID().toString()
                val rawDest = File(newDocDir, "raw_${idx}_$newPageId.jpg")
                val procDest = File(newDocDir, "proc_${idx}_$newPageId.jpg")

                val readableRaw = getReadableImageFileSync(srcPage.rawImagePath)
                val readableProc = getReadableImageFileSync(srcPage.processedImagePath)
                if (readableRaw.exists()) readableRaw.copyTo(rawDest, overwrite = true)
                if (readableProc.exists()) readableProc.copyTo(procDest, overwrite = true)
                if (srcDoc.isVaultLocked) {
                    VaultCryptoManager.encryptFileInPlace(rawDest)
                    VaultCryptoManager.encryptFileInPlace(procDest)
                }

                srcPage.copy(id = newPageId, rawImagePath = rawDest.absolutePath, processedImagePath = procDest.absolutePath)
            }

            val finalTitle = newTitle.trim().ifBlank { "${srcDoc.title} (Selección)" }
            val newDoc = ScannedDocument(
                id = newDocId,
                title = finalTitle,
                folder = srcDoc.folder,
                tags = srcDoc.tags,
                createdAt = now,
                updatedAt = now,
                isVaultLocked = srcDoc.isVaultLocked,
                watermark = srcDoc.watermark,
                pages = copiedPages
            )
            persistIndex { docs, sigs -> (docs + newDoc) to (sigs) }
            newDoc
        }

    suspend fun computeVaultAnalytics(includeVault: Boolean): VaultAnalytics =
        withContext(Dispatchers.IO) {
            val docs = _documents.value
            val active = docs.filter { !it.isTrashed }

            val updatedDocs = ArrayList<ScannedDocument>(docs.size)
            var changed = false
            for (doc in docs) {
                if (doc.isTrashed || (doc.isVaultLocked && !includeVault)) {
                    updatedDocs += doc
                    continue
                }
                val firstPage = doc.pages.firstOrNull()
                if (firstPage != null && firstPage.perceptualHash.isBlank()) {
                    val bmp = loadPageBitmap(firstPage, maxDimension = 200)
                    if (bmp != null) {
                        val hash = LocalDocumentIntelligence.computePerceptualDHash(bmp)
                        bmp.recycle()
                        val newPages = doc.pages.mapIndexed { idx, p -> if (idx == 0) p.copy(perceptualHash = hash) else p }
                        updatedDocs += doc.copy(pages = newPages)
                        changed = true
                    } else updatedDocs += doc
                } else updatedDocs += doc
            }
            if (changed) {
                // Solo se fusionan los hashes nuevos sobre el índice ACTUAL (no sobre la foto vieja),
                // para no pisar documentos guardados mientras se calculaban.
                val hashes = updatedDocs.mapNotNull { d -> d.pages.firstOrNull()?.let { d.id to it.perceptualHash } }.toMap()
                persistIndex { cur, sigs ->
                    cur.map { d ->
                        val h = hashes[d.id]
                        val first = d.pages.firstOrNull()
                        if (h != null && h.isNotBlank() && first != null && first.perceptualHash.isBlank())
                            d.copy(pages = d.pages.mapIndexed { i, pg -> if (i == 0) pg.copy(perceptualHash = h) else pg })
                        else d
                    } to sigs
                }
            }

            val duplicatePool = updatedDocs.filter { !it.isTrashed && (!it.isVaultLocked || includeVault) }
            val duplicates = LocalDocumentIntelligence.findPotentialDuplicates(duplicatePool)
            val vaultBytes = folderBytes(vaultDir) + folderBytes(signaturesDir)
            VaultAnalytics(
                totalDocs = active.size,
                totalPages = active.sumOf { it.pages.size },
                ocrIndexedDocs = active.count { it.hasOcrContent },
                vaultLockedDocs = active.count { it.isVaultLocked },
                favoriteDocs = active.count { it.isFavorite },
                trashedDocs = docs.count { it.isTrashed },
                storageBytes = vaultBytes,
                duplicates = duplicates
            )
        }

    private fun folderBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /**
     * "Unir grande" SIN límite de capturas. Se procesan por tandas (nunca se cargan todas a la vez) y el
     * resultado se corta en páginas: cada página junta capturas enteras (nunca parte una captura, así no
     * se cortan renglones) hasta un alto máximo que el teléfono maneja con holgura. Así 1000 capturas
     * dan un PDF continuo de muchas páginas en vez de una imagen imposible de abrir.
     */
    suspend fun stitchFilesToPages(
        files: List<File>,
        verticalOrder: Boolean,
        marginPx: Int = 28,
        gridColumns: Int = 1,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<File> = withContext(Dispatchers.Default) {
        val out = ArrayList<File>()
        val total = files.size
        var done = 0
        fun flush(chunk: MutableList<Bitmap>) {
            if (chunk.isEmpty()) return
            val bmp = if (chunk.size == 1) chunk[0].copy(Bitmap.Config.ARGB_8888, false)
            else BookDewarper.stitchLargeDocument(chunk, verticalOrder, marginPx, gridColumns)
            chunk.forEach { it.recycle() }
            chunk.clear()
            if (bmp != null) {
                val f = File(tempDir, "stitched_${System.currentTimeMillis()}_${out.size}.jpg")
                ImageUtils.saveBitmapJpeg(bmp, f, 93)
                bmp.recycle()
                out += f
            }
        }
        if (gridColumns > 1) {
            val cols = gridColumns.coerceIn(2, 6)
            val rowsPerPage = kotlin.math.max(1, kotlin.math.round(cols * 1.35).toInt())
            val perPage = cols * rowsPerPage
            val perImageMax = (2400 / cols).coerceIn(400, 1200)
            for (group in files.chunked(perPage)) {
                val chunk = ArrayList<Bitmap>()
                for (f in group) {
                    ImageUtils.loadUprightBitmap(f, maxDimension = perImageMax, preserveElongatedDetail = false)?.let { chunk += it }
                    done++; onProgress(done, total)
                }
                flush(chunk)
            }
        } else {
            // Tira vertical u horizontal: se acumula hasta ~6000 px de largo por página
            val maxLen = 6000
            val side = 1400
            val chunk = ArrayList<Bitmap>()
            var len = 0
            for (f in files) {
                val b = ImageUtils.loadUprightBitmap(f, maxDimension = 2600, preserveElongatedDetail = true)
                done++; onProgress(done, total)
                if (b == null) continue
                // largo de esta captura una vez ajustada al ancho (o alto) común
                val l = if (verticalOrder) (side.toDouble() * b.height / b.width.coerceAtLeast(1)).toInt()
                else (side.toDouble() * b.width / b.height.coerceAtLeast(1)).toInt()
                if (chunk.isNotEmpty() && len + l > maxLen) { flush(chunk); len = 0 }
                chunk += b; len += l + marginPx
            }
            flush(chunk)
        }
        out
    }

    suspend fun stitchFilesToTempJpeg(
        files: List<File>,
        verticalOrder: Boolean,
        marginPx: Int = 28,
        gridColumns: Int = 1
    ): File? = withContext(Dispatchers.Default) {
        val limited = files.take(100)
        val perImageMax = when {
            limited.size <= 6 -> 1600
            limited.size <= 20 -> 1100
            limited.size <= 50 -> 780
            else -> 580
        }
        val bitmaps = limited.mapNotNull {
            ImageUtils.loadUprightBitmap(it, maxDimension = perImageMax, preserveElongatedDetail = false)
        }
        if (bitmaps.isEmpty()) return@withContext null
        val stitched = BookDewarper.stitchLargeDocument(bitmaps, verticalOrder, marginPx, gridColumns)
        bitmaps.forEach { it.recycle() }
        if (stitched == null) return@withContext null
        val outFile = File(tempDir, "stitched_${System.currentTimeMillis()}.jpg")
        ImageUtils.saveBitmapJpeg(stitched, outFile, 95)
        stitched.recycle()
        outFile
    }

    suspend fun saveDrawnSignature(
        name: String,
        transparentPngBitmap: Bitmap,
        vectorStrokes: List<SignatureVectorStroke> = emptyList()
    ): SavedSignature = withContext(Dispatchers.IO) {
        val sigId = UUID.randomUUID().toString()
        val outFile = File(signaturesDir, "sig_$sigId.png")
        FileOutputStream(outFile).use { fos ->
            transparentPngBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        val sig = SavedSignature(
            id = sigId,
            name = name.ifBlank { "Firma ${_signatures.value.size + 1}" },
            imagePath = outFile.absolutePath,
            createdAt = System.currentTimeMillis(),
            vectorStrokes = vectorStrokes
        )
        persistIndex { docs, sigs -> (docs) to (sigs + sig) }
        sig
    }

    suspend fun updateSavedSignature(
        sigId: String,
        newName: String,
        newBitmap: Bitmap?,
        newVectorStrokes: List<SignatureVectorStroke>? = null
    ): SavedSignature? = withContext(Dispatchers.IO) {
        val existing = _signatures.value.firstOrNull { it.id == sigId } ?: return@withContext null
        // La imagen nueva va a un archivo NUEVO: los documentos ya firmados conservan la firma con la que se firmaron
        var newPath = existing.imagePath
        if (newBitmap != null) {
            val outFile = File(signaturesDir, "sig_${UUID.randomUUID()}.png")
            FileOutputStream(outFile).use { fos -> newBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos) }
            newPath = outFile.absolutePath
        }
        val updated = existing.copy(
            name = newName.trim().ifBlank { existing.name },
            imagePath = newPath,
            vectorStrokes = newVectorStrokes ?: existing.vectorStrokes
        )
        persistIndex { docs, sigs -> (docs) to (sigs.map { if (it.id == sigId) updated else it }) }
        if (newPath != existing.imagePath) deleteSignatureFileIfUnused(existing.imagePath)
        updated
    }

    suspend fun recolorSavedSignature(sigId: String, newColorArgb: Int): SavedSignature? =
        withContext(Dispatchers.IO) {
            val existing = _signatures.value.firstOrNull { it.id == sigId } ?: return@withContext null
            val file = File(existing.imagePath)
            if (!file.exists()) return@withContext null
            val orig = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext null
            val recolored = Bitmap.createBitmap(orig.width, orig.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(recolored)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = PorterDuffColorFilter(newColorArgb, PorterDuff.Mode.SRC_IN)
            }
            canvas.drawBitmap(orig, 0f, 0f, paint)
            orig.recycle()

            val updatedStrokes = existing.vectorStrokes.map { st -> st.copy(colorArgb = newColorArgb) }
            val updated = updateSavedSignature(sigId, existing.name, recolored, updatedStrokes)
            recolored.recycle()
            updated
        }

    suspend fun importSignatureFromUri(uri: Uri, name: String): SavedSignature? =
        withContext(Dispatchers.IO) {
            val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: return@withContext null
            val maxSide = 900
            val scale = (maxSide.toFloat() / maxOf(raw.width, raw.height)).coerceAtMost(1f)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
                    .also { raw.recycle() }
            } else raw

            val w = scaled.width; val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val c = pixels[i]; val a = Color.alpha(c)
                if (a < 30) { pixels[i] = Color.TRANSPARENT; continue }
                val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                val luma = (0.299 * r + 0.587 * g + 0.114 * b)
                if (luma > 205) pixels[i] = Color.TRANSPARENT
                else if (luma > 165) pixels[i] = Color.argb(((205.0 - luma) / 40.0 * 255.0).toInt().coerceIn(0, 255), r, g, b)
            }
            val clean = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            clean.setPixels(pixels, 0, w, 0, 0, w, h)
            scaled.recycle()

            val saved = saveDrawnSignature(name, clean)
            clean.recycle()
            saved
        }

    fun deleteSignature(sigId: String) {
        val target = _signatures.value.firstOrNull { it.id == sigId }
        persistIndex { docs, sigs -> (docs) to (sigs.filterNot { it.id == sigId }) }
        if (target != null) ioScope.launch { deleteSignatureFileIfUnused(target.imagePath) }
    }

    /** Borra la imagen de una firma solo si ningún documento (ni en la papelera) la tiene puesta. */
    private fun deleteSignatureFileIfUnused(path: String) {
        val used = _documents.value.any { d ->
            d.pages.any { pg -> pg.annotations.any { it is AnnotationElement.SignatureAnnotation && it.imagePath == path } }
        } || _signatures.value.any { it.imagePath == path }
        if (!used) File(path).delete()
    }

    fun movePage(docId: String, fromIndex: Int, toIndex: Int) {
        val doc = getDocument(docId) ?: return
        if (fromIndex !in doc.pages.indices || toIndex !in doc.pages.indices) return
        val mutable = doc.pages.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        replaceDocument(doc.copy(pages = mutable, updatedAt = System.currentTimeMillis()))
    }

    /**
     * Envía una página a la Papelera. Si es la única, va el documento completo; si no, la página se
     * mueve a un documento propio en la Papelera ("Título · pág. N") para poder restaurarla.
     */
    fun trashPage(docId: String, pageId: String) {
        val doc = getDocument(docId) ?: return
        val index = doc.pages.indexOfFirst { it.id == pageId }
        if (index < 0) return
        if (doc.pages.size <= 1) {
            moveToTrash(docId)
            return
        }
        val page = doc.pages[index]
        val now = System.currentTimeMillis()
        val newDocId = UUID.randomUUID().toString()
        val newDir = File(vaultDir, newDocId).apply { mkdirs() }
        invalidateCachedPageCopies(page)
        fun moveInto(path: String): String {
            val src = File(path)
            if (!src.exists()) return path
            val dest = File(newDir, src.name)
            if (!src.renameTo(dest)) {
                src.copyTo(dest, overwrite = true)
                src.delete()
            }
            return dest.absolutePath
        }
        val movedPage = page.copy(
            rawImagePath = moveInto(page.rawImagePath),
            processedImagePath = moveInto(page.processedImagePath)
        )
        val trashedDoc = ScannedDocument(
            id = newDocId,
            title = "${doc.title} · pág. ${index + 1}",
            folder = doc.folder,
            tags = doc.tags,
            createdAt = now,
            updatedAt = now,
            watermark = doc.watermark,
            isVaultLocked = doc.isVaultLocked,
            isTrashed = true,
            trashedAt = now,
            pages = listOf(movedPage)
        )
        val updatedSource = doc.copy(pages = doc.pages.filterNot { it.id == pageId }, updatedAt = now)
        persistIndex { docs, sigs -> (docs.map { if (it.id == docId) updatedSource else it } + trashedDoc) to (sigs) }
    }

    /**
     * Limpieza al arrancar la app: capturas y archivos temporales que ya no usa ningún borrador,
     * copias descifradas de la Carpeta Segura y exportaciones de más de un día.
     */
    fun purgeStaleTempFiles(keepPaths: Set<String>) {
        val keep = keepPaths.map { File(it).absolutePath }.toSet()
        listOf(
            File(context.filesDir, "captures"),
            File(context.cacheDir, "captures"),
            tempDir
        ).forEach { dir ->
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.absolutePath !in keep) f.delete()
            }
        }
        vaultSessionDir.listFiles()?.forEach { VaultCryptoManager.secureWipeFile(it) }
        val dayAgo = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        exportsDir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < dayAgo) f.delete()
        }
    }

    fun deletePage(docId: String, pageId: String) {
        val doc = getDocument(docId) ?: return
        val target = doc.pages.firstOrNull { it.id == pageId }
        val remaining = doc.pages.filterNot { it.id == pageId }
        if (remaining.isEmpty()) {
            moveToTrash(docId)
            return
        }
        replaceDocument(doc.copy(pages = remaining, updatedAt = System.currentTimeMillis()))
        if (target != null) {
            invalidateCachedPageCopies(target)
            ioScope.launch {
                deleteFileFastOrWipe(File(target.rawImagePath), doc.isVaultLocked)
                deleteFileFastOrWipe(File(target.processedImagePath), doc.isVaultLocked)
            }
        }
    }

    fun toggleFavorite(docId: String) {
        val doc = getDocument(docId) ?: return
        replaceDocument(doc.copy(isFavorite = !doc.isFavorite, updatedAt = System.currentTimeMillis()))
    }

    fun renameAndTag(docId: String, newTitle: String, folder: String, tags: List<String>) {
        val doc = getDocument(docId) ?: return
        replaceDocument(
            doc.copy(
                title = newTitle.ifBlank { doc.title },
                folder = folder.ifBlank { "General" },
                tags = tags,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    fun moveToTrash(docId: String) {
        val doc = getDocument(docId) ?: return
        val now = System.currentTimeMillis()
        replaceDocument(doc.copy(isTrashed = true, trashedAt = now, updatedAt = now))
    }

    fun restoreFromTrash(docId: String) {
        val doc = getDocument(docId) ?: return
        replaceDocument(doc.copy(isTrashed = false, trashedAt = null, updatedAt = System.currentTimeMillis()))
    }

    fun permanentlyDelete(docId: String) {
        val doc = getDocument(docId)
        persistIndex { docs, sigs -> (docs.filterNot { it.id == docId }) to (sigs) }
        ioScope.launch {
            doc?.pages?.forEach { invalidateCachedPageCopies(it) }
            val docDir = File(vaultDir, docId)
            if (docDir.exists()) {
                val shouldWipe = doc?.isVaultLocked == true
                docDir.listFiles()?.forEach { f -> deleteFileFastOrWipe(f, shouldWipe) }
                docDir.deleteRecursively()
            }
        }
    }

    private fun deleteFileFastOrWipe(file: File, secureWipe: Boolean) {
        if (!file.exists()) return
        if (secureWipe || VaultCryptoManager.isEncryptedFile(file)) VaultCryptoManager.secureWipeFile(file)
        else file.delete()
    }

    private fun replaceDocument(updated: ScannedDocument) {
        persistIndex { docs, sigs -> (docs.map { if (it.id == updated.id) updated else it }) to (sigs) }
    }

    private fun resolveExportableDoc(doc: ScannedDocument): ScannedDocument {
        if (!doc.isVaultLocked) return doc
        return doc.copy(pages = doc.pages.map { it.copy(processedImagePath = getReadableImageFileSync(it.processedImagePath).absolutePath) })
    }

    suspend fun saveDocumentToPublicFolder(doc: ScannedDocument, format: ExportFormat = ExportFormat.JPG): Int =
        withContext(Dispatchers.IO) {
            if (doc.isVaultLocked) return@withContext 0
            val safeTitle = doc.title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(80).ifBlank { "PapiroScan" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val isImage = format in setOf(ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP)

            var savedCount = 0
            if (isImage) {
                val compressFormat = when (format) {
                    ExportFormat.PNG -> Bitmap.CompressFormat.PNG
                    ExportFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                    else -> Bitmap.CompressFormat.JPEG
                }
                doc.pages.forEachIndexed { idx, page ->
                    val readable = getReadableImageFileSync(page.processedImagePath)
                    val bmp = ImageUtils.loadUprightBitmap(readable, maxDimension = 2800) ?: return@forEachIndexed
                    val tmp = File(tempDir, "${safeTitle}_p${idx + 1}_$stamp.${format.extension}")
                    FileOutputStream(tmp).use { fos -> bmp.compress(compressFormat, 95, fos) }
                    bmp.recycle()
                    val suffix = if (doc.pages.size > 1) "_p${idx + 1}" else ""
                    val uri = ImageUtils.saveFileToPublicPapiroScanFolder(context, tmp, "${safeTitle}${suffix}_$stamp.${format.extension}", format.mimeType, true)
                    tmp.delete()
                    if (uri != null) savedCount++
                }
            } else {
                val exportedFiles = exportDocumentToFiles(doc, format)
                exportedFiles.forEachIndexed { idx, file ->
                    val suffix = if (exportedFiles.size > 1) "_${idx + 1}" else ""
                    val uri = ImageUtils.saveFileToPublicPapiroScanFolder(context, file, "${safeTitle}${suffix}_$stamp.${format.extension}", format.mimeType, false)
                    if (uri != null) savedCount++
                }
            }
            savedCount
        }

    private suspend fun exportDocumentToFiles(doc: ScannedDocument, format: ExportFormat): List<File> {
        val uris = exportDocument(doc, format)
        return uris.mapNotNull { uri ->
            val name = uri.lastPathSegment ?: return@mapNotNull null
            File(exportsDir, name).takeIf { it.exists() }
        }
    }

    /**
     * PDF de alta calidad: cada página a ~300 ppp (A4) en JPEG 92 con PDFBox. El PdfDocument de Android
     * guardaba las imágenes sin compresión (archivos enormes) y además las reducía a 2400 px.
     */
    private fun writeHighQualityPdf(doc: ScannedDocument): File {
        val safeName = doc.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "PapiroScan" }
        val outPdf = File(exportsDir, "${safeName}_${System.currentTimeMillis()}.pdf")
        val pdDoc = PDDocument()
        try {
            pdDoc.documentInformation.apply { title = doc.title; creator = "PapiroScan"; producer = "PapiroScan" }
            for (page in doc.pages) {
                val readable = getReadableImageFileSync(page.processedImagePath)
                val bmp = ImageUtils.loadUprightBitmap(readable, maxDimension = PdfQuality.MAX_SIDE) ?: continue
                try {
                    val pageW = 595.28f
                    val pageH = (pageW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()).coerceIn(200f, 2400f)
                    val pdPage = PDPage(PDRectangle(pageW, pageH))
                    pdDoc.addPage(pdPage)
                    val pdImage = JPEGFactory.createFromImage(pdDoc, bmp, PdfQuality.JPEG_QUALITY)
                    PDPageContentStream(pdDoc, pdPage).use { cs -> cs.drawImage(pdImage, 0f, 0f, pageW, pageH) }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            FileOutputStream(outPdf).use { fos -> pdDoc.save(fos) }
        } finally {
            runCatching { pdDoc.close() }
        }
        return outPdf
    }

    private val _batchOcrProgress = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** Progreso del OCR por lotes; null = no está corriendo. Sigue aunque se cierre la pantalla. */
    val batchOcrProgress: kotlinx.coroutines.flow.StateFlow<String?> = _batchOcrProgress

    fun startBatchOcr(docIds: List<String>, engine: com.papiroscan.app.core.ocr.PaddleOnnxOcrEngine) {
        if (_batchOcrProgress.value != null || docIds.isEmpty()) return
        _batchOcrProgress.value = "Preparando…"
        ioScope.launch {
            var done = 0
            for ((idx, id) in docIds.withIndex()) {
                val title = getDocument(id)?.title ?: continue
                _batchOcrProgress.value = "Procesando ${idx + 1}/${docIds.size}: $title"
                runCatching { ensureOcrForDocument(docId = id, engine = engine, mode = com.papiroscan.app.core.ocr.OcrEngineMode.AUTO) }
                done++
            }
            _batchOcrProgress.value = null
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(context, "OCR completado en $done documento(s)", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Guarda la máscara de un borrado del Lazo IA (persistente; la usa el procesado de la página). */
    suspend fun saveEraseMask(mask: android.graphics.Bitmap): String = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "erase_masks").apply { mkdirs() }
        val f = File(dir, "mask_${UUID.randomUUID()}.png")
        FileOutputStream(f).use { mask.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        f.absolutePath
    }

    /** Genera el PDF de un documento (para reducirle el peso a continuación). */
    suspend fun exportPdfFile(doc: ScannedDocument): File = withContext(Dispatchers.IO) {
        writeHighQualityPdf(doc)
    }

    /** Copia un PDF externo (de Archivos, correo, etc.) a la carpeta temporal de la app. */
    suspend fun copyExternalPdf(uri: Uri): File? = withContext(Dispatchers.IO) {
        val name = queryDisplayName(uri)?.takeIf { it.endsWith(".pdf", ignoreCase = true) } ?: "documento.pdf"
        val dest = File(tempDir, "ext_${System.currentTimeMillis()}_${name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
        }
        dest.takeIf { it.exists() && it.length() > 0 }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    suspend fun compressPdf(
        input: File,
        outName: String,
        targetBytes: Long?,
        levelIndex: Int,
        onProgress: (String) -> Unit
    ): PdfCompressor.Result = withContext(Dispatchers.IO) {
        PdfCompressor.compress(input, File(exportsDir, "reducidos"), outName, targetBytes, levelIndex, onProgress)
    }

    fun displayNameFor(uri: Uri): String? = queryDisplayName(uri)

    fun shareUriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    suspend fun savePdfToDownloads(file: File, displayName: String): Boolean = withContext(Dispatchers.IO) {
        ImageUtils.saveFileToPublicPapiroScanFolder(context, file, displayName, "application/pdf", false) != null
    }

    suspend fun exportEncryptedPdf(doc: ScannedDocument, options: PdfProtectionOptions): List<Uri> =
        withContext(Dispatchers.IO) {
            PdfSecurityAndArchiveExporter.exportEncryptedPdf(context, exportsDir, doc, options) { page ->
                getReadableImageFileSync(page.processedImagePath)
            }
        }

    suspend fun exportDocument(doc: ScannedDocument, format: ExportFormat): List<Uri> =
        withContext(Dispatchers.IO) {
            when (format) {
                ExportFormat.COMPACT_PDF -> {
                    val safeName = doc.title.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val authority = "${context.packageName}.fileprovider"
                    val outPdf = File(exportsDir, "${safeName}_Compacto_${System.currentTimeMillis()}.pdf")
                    val pdDoc = PDDocument()
                    try {
                        for (page in doc.pages) {
                            val readable = getReadableImageFileSync(page.processedImagePath)
                            val bmp = ImageUtils.loadUprightBitmap(readable, maxDimension = 1650) ?: continue
                            try {
                                val pageW = 595f
                                val pageH = (pageW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()).coerceIn(260f, 1250f)
                                val pdPage = PDPage(PDRectangle(pageW, pageH))
                                pdDoc.addPage(pdPage)
                                val pdImage = JPEGFactory.createFromImage(pdDoc, bmp, 0.70f)
                                PDPageContentStream(pdDoc, pdPage).use { cs -> cs.drawImage(pdImage, 0f, 0f, pageW, pageH) }
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                        FileOutputStream(outPdf).use { fos -> pdDoc.save(fos) }
                    } finally { runCatching { pdDoc.close() } }
                    return@withContext listOf(FileProvider.getUriForFile(context, authority, outPdf))
                }

                ExportFormat.PDFA -> {
                    return@withContext PdfSecurityAndArchiveExporter.exportPdfA(context, exportsDir, doc) { page ->
                        getReadableImageFileSync(page.processedImagePath)
                    }
                }

                ExportFormat.ENCRYPTED_PDF -> error("Usa exportEncryptedPdf con contraseña para ExportFormat.ENCRYPTED_PDF")

                ExportFormat.SEARCHABLE_PDF, ExportFormat.TXT, ExportFormat.RTF,
                ExportFormat.DOCX, ExportFormat.PPTX, ExportFormat.CSV, ExportFormat.XLSX -> {
                    return@withContext DocumentFormatsExporter.export(context, exportsDir, resolveExportableDoc(doc), format)
                }

                ExportFormat.PDF -> {
                    val authority = "${context.packageName}.fileprovider"
                    val outPdf = writeHighQualityPdf(doc)
                    return@withContext listOf(FileProvider.getUriForFile(context, authority, outPdf))
                }

                ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP -> {
                    val safeName = doc.title.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val authority = "${context.packageName}.fileprovider"
                    val compressFormat = when (format) {
                        ExportFormat.JPG -> Bitmap.CompressFormat.JPEG
                        ExportFormat.PNG -> Bitmap.CompressFormat.PNG
                        ExportFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                    }
                    val uris = mutableListOf<Uri>()
                    doc.pages.forEachIndexed { idx, page ->
                        val readable = getReadableImageFileSync(page.processedImagePath)
                        val bmp = ImageUtils.loadUprightBitmap(readable, maxDimension = 2600) ?: return@forEachIndexed
                        val outImg = File(exportsDir, "${safeName}_p${idx + 1}_${System.currentTimeMillis()}.${format.extension}")
                        FileOutputStream(outImg).use { fos -> bmp.compress(compressFormat, 94, fos) }
                        bmp.recycle()
                        uris += FileProvider.getUriForFile(context, authority, outImg)
                    }
                    return@withContext uris
                }
            }
        }
}
