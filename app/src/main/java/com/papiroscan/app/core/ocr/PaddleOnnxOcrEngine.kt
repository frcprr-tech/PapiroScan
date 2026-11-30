package com.papiroscan.app.core.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.papiroscan.app.core.cv.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PaddleModelFileType(val fileName: String, val label: String) {
    DET("det.onnx", "Modelo de detección (DBNet .onnx)"),
    REC("rec.onnx", "Modelo de reconocimiento (CRNN .onnx)"),
    DICT("dict.txt", "Diccionario de caracteres (.txt)")
}

class PaddleOnnxOcrEngine(private val context: Context) : Closeable {

    private val modelsDir = File(context.filesDir, "ocr_models")
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    private var detSession: OrtSession? = null
    private var recSession: OrtSession? = null
    private var cachedDict: List<String>? = null

    fun getModelsDirectory(): File {
        if (!modelsDir.exists()) modelsDir.mkdirs()
        return modelsDir
    }

    fun getModelStatus(): PaddleModelStatus {
        val detExists = resolveModelFile("det") != null || resolveAssetPath("det") != null
        val recExists = resolveModelFile("rec") != null || resolveAssetPath("rec") != null
        val dictExists = resolveDictFile() != null || resolveDictAssetPath() != null
        return PaddleModelStatus(
            hasDetModel = detExists,
            hasRecModel = recExists,
            hasDictFile = dictExists
        )
    }

    suspend fun importModelFile(uri: Uri, type: PaddleModelFileType): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = getModelsDirectory()
                val outFile = File(dir, type.fileName)
                val tempFile = File(dir, "${type.fileName}.tmp")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: error("No se pudo abrir el archivo seleccionado")

                if (outFile.exists()) outFile.delete()
                if (!tempFile.renameTo(outFile)) {
                    tempFile.copyTo(outFile, overwrite = true)
                    tempFile.delete()
                }
                resetCachedSessions()
                outFile
            }
        }

    fun clearImportedModels() {
        resetCachedSessions()
        if (modelsDir.exists()) {
            modelsDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun resetCachedSessions() {
        runCatching { detSession?.close() }
        runCatching { recSession?.close() }
        detSession = null
        recSession = null
        cachedDict = null
    }

    suspend fun recognizeFile(
        imageFile: File,
        mode: OcrEngineMode = OcrEngineMode.AUTO
    ): OcrPageResult = withContext(Dispatchers.IO) {
        val bitmap = ImageUtils.loadUprightBitmap(imageFile, maxDimension = 2200)
            ?: error("No se pudo decodificar la imagen para OCR: ${imageFile.name}")
        try {
            recognizeBitmap(bitmap, mode)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        mode: OcrEngineMode = OcrEngineMode.AUTO
    ): OcrPageResult = withContext(Dispatchers.IO) {
        val status = getModelStatus()
        var engineUsed = ""
        var rawLines: List<OcrLineBox> = emptyList()
        var detectedLang = "und"

        when (mode) {
            OcrEngineMode.PADDLE_ONNX -> {
                if (!status.isReady) {
                    error("Faltan archivos de PaddleOCR ONNX (det.onnx, rec.onnx y dict.txt)")
                }
                rawLines = runPaddleOnnx(bitmap)
                engineUsed = "PaddleOCR ONNX"
            }

            OcrEngineMode.MLKIT_OFFLINE -> {
                val (lines, lang) = runMlKitOffline(bitmap)
                rawLines = lines
                detectedLang = lang
                engineUsed = "ML Kit Offline"
            }

            OcrEngineMode.AUTO -> {
                if (status.isReady) {
                    val paddleAttempt = runCatching { runPaddleOnnx(bitmap) }
                    val paddleLines = paddleAttempt.getOrNull().orEmpty()
                    if (paddleLines.isNotEmpty()) {
                        rawLines = paddleLines
                        engineUsed = "PaddleOCR ONNX"
                    }
                }
                if (rawLines.isEmpty()) {
                    val (lines, lang) = runMlKitOffline(bitmap)
                    rawLines = lines
                    detectedLang = lang
                    engineUsed = if (status.isReady) {
                        "ML Kit Offline (Respaldo)"
                    } else {
                        "ML Kit Offline"
                    }
                }
            }
        }

        val sortedLines = sortLinesReadingOrder(rawLines)
        val (annotatedLines, hasHandwriting) = TableAndDataExtractor.annotateHandwritingFlags(
            bitmap = bitmap,
            lines = sortedLines
        )
        val fullText = buildFormattedFullText(annotatedLines)
        val tables = TableAndDataExtractor.extractTables(bitmap, annotatedLines)
        val structuredFields = TableAndDataExtractor.extractStructuredFields(fullText)

        OcrPageResult(
            fullText = fullText,
            lines = annotatedLines,
            tables = tables,
            structuredFields = structuredFields,
            detectedLanguage = detectedLang,
            engineUsed = engineUsed,
            hasHandwritingDetected = hasHandwriting,
            processedAt = System.currentTimeMillis()
        )
    }

    // -------------------------------------------------------------------------
    // PaddleOCR DBNet + CRNN (ONNX Runtime)
    // -------------------------------------------------------------------------

    private fun ensureDetSession(): OrtSession {
        detSession?.let { return it }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val file = resolveModelFile("det")
        val session = if (file != null) {
            env.createSession(file.absolutePath, opts)
        } else {
            val assetPath = resolveAssetPath("det")
                ?: error("No se encontró el modelo de detección det.onnx")
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            env.createSession(bytes, opts)
        }
        detSession = session
        return session
    }

    private fun ensureRecSession(): OrtSession {
        recSession?.let { return it }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val file = resolveModelFile("rec")
        val session = if (file != null) {
            env.createSession(file.absolutePath, opts)
        } else {
            val assetPath = resolveAssetPath("rec")
                ?: error("No se encontró el modelo de reconocimiento rec.onnx")
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            env.createSession(bytes, opts)
        }
        recSession = session
        return session
    }

    private fun ensureDictionary(): List<String> {
        cachedDict?.let { return it }
        val lines = resolveDictFile()?.readLines(Charsets.UTF_8)
            ?: resolveDictAssetPath()?.let { path ->
                context.assets.open(path).bufferedReader(Charsets.UTF_8).readLines()
            }
            ?: error("No se encontró el archivo de diccionario dict.txt")

        // Preserva líneas no vacías tal como vienen en ppocr_keys_v1 / dict.txt
        val dict = lines.map { it.trimEnd('\r', '\n') }.filter { it.isNotEmpty() }
        cachedDict = dict
        return dict
    }

    private fun runPaddleOnnx(bitmap: Bitmap): List<OcrLineBox> {
        val det = ensureDetSession()
        val rec = ensureRecSession()
        val dict = ensureDictionary()

        val boxes = detectTextBoxesDbNet(det, bitmap)
        if (boxes.isEmpty()) return emptyList()

        val results = ArrayList<OcrLineBox>(boxes.size)
        for (normBox in boxes) {
            val x1 = (normBox.left * bitmap.width).toInt().coerceIn(0, (bitmap.width - 2).coerceAtLeast(0))
            val y1 = (normBox.top * bitmap.height).toInt().coerceIn(0, (bitmap.height - 2).coerceAtLeast(0))
            val x2 = (normBox.right * bitmap.width).toInt().coerceIn(x1 + 1, bitmap.width)
            val y2 = (normBox.bottom * bitmap.height).toInt().coerceIn(y1 + 1, bitmap.height)
            val cropW = x2 - x1
            val cropH = y2 - y1
            if (cropW < 6 || cropH < 6) continue

            val crop = Bitmap.createBitmap(bitmap, x1, y1, cropW, cropH)
            try {
                val (text, confidence) = recognizeCropCrnn(rec, dict, crop)
                if (text.isNotBlank()) {
                    results += OcrLineBox(
                        text = text,
                        left = normBox.left,
                        top = normBox.top,
                        right = normBox.right,
                        bottom = normBox.bottom,
                        confidence = confidence.coerceIn(0.05f, 0.99f)
                    )
                }
            } finally {
                if (!crop.isRecycled) crop.recycle()
            }
        }
        return results
    }

    private fun detectTextBoxesDbNet(session: OrtSession, bitmap: Bitmap): List<RectF> {
        val maxSide = 960
        val scale = min(1f, maxSide.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1))
        val targetW = (((bitmap.width * scale) / 32f).roundToInt() * 32).coerceAtLeast(32)
        val targetH = (((bitmap.height * scale) / 32f).roundToInt() * 32).coerceAtLeast(32)

        val resized = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        val pixels = IntArray(targetW * targetH)
        resized.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (resized != bitmap && !resized.isRecycled) resized.recycle()

        val planeSize = targetW * targetH
        val floatBuffer = allocateDirectFloatBuffer(3 * planeSize)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)

        for (i in 0 until planeSize) {
            val px = pixels[i]
            val r = ((px ushr 16) and 0xFF) / 255f
            val g = ((px ushr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            floatBuffer.put(i, (r - mean[0]) / std[0])
            floatBuffer.put(planeSize + i, (g - mean[1]) / std[1])
            floatBuffer.put(2 * planeSize + i, (b - mean[2]) / std[2])
        }
        floatBuffer.rewind()

        val inputName = session.inputNames.first()
        val inputShape = longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
        val inputTensor = OnnxTensor.createTensor(env, floatBuffer, inputShape)

        val mask = Mat(targetH, targetW, CvType.CV_8UC1)
        val dilated = Mat()
        val hierarchy = Mat()
        val contours = ArrayList<MatOfPoint>()
        var kernel: Mat? = null

        try {
            session.run(mapOf(inputName to inputTensor)).use { result ->
                val outTensor = result[0] as? OnnxTensor ?: return emptyList()
                val outBuf = outTensor.floatBuffer
                val probData = FloatArray(min(outBuf.remaining(), planeSize))
                outBuf.get(probData)

                val binBytes = ByteArray(planeSize)
                for (i in probData.indices) {
                    binBytes[i] = if (probData[i] > 0.30f) 255.toByte() else 0.toByte()
                }
                mask.put(0, 0, binBytes)

                kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
                Imgproc.dilate(mask, dilated, kernel)
                Imgproc.findContours(
                    dilated,
                    contours,
                    hierarchy,
                    Imgproc.RETR_EXTERNAL,
                    Imgproc.CHAIN_APPROX_SIMPLE
                )

                val detected = ArrayList<RectF>(contours.size)
                for (contour in contours) {
                    val rect = Imgproc.boundingRect(contour)
                    if (rect.width < 8 || rect.height < 6) continue

                    // Unclip ligero para cubrir ascendentes/descendentes del texto
                    val padY = (rect.height * 0.14f)
                    val padX = (rect.height * 0.12f)
                    val left = ((rect.x - padX) / targetW.toFloat()).coerceIn(0f, 1f)
                    val top = ((rect.y - padY) / targetH.toFloat()).coerceIn(0f, 1f)
                    val right = ((rect.x + rect.width + padX) / targetW.toFloat()).coerceIn(left, 1f)
                    val bottom = ((rect.y + rect.height + padY) / targetH.toFloat()).coerceIn(top, 1f)
                    if (right > left && bottom > top) {
                        detected += RectF(left, top, right, bottom)
                    }
                }
                return detected
            }
        } finally {
            inputTensor.close()
            contours.forEach { it.release() }
            kernel?.release()
            hierarchy.release()
            dilated.release()
            mask.release()
        }
    }

    private fun recognizeCropCrnn(
        session: OrtSession,
        dict: List<String>,
        crop: Bitmap
    ): Pair<String, Float> {
        val inputName = session.inputNames.first()
        val inputInfo = session.inputInfo[inputName]?.info as? TensorInfo
        val shape = inputInfo?.shape
        val targetH = shape?.getOrNull(2)?.takeIf { it > 0L }?.toInt() ?: 48
        val fixedW = shape?.getOrNull(3)?.takeIf { it > 0L }?.toInt() ?: -1

        val aspect = crop.width.toFloat() / crop.height.coerceAtLeast(1).toFloat()
        val scaledW = (targetH * aspect).roundToInt().coerceAtLeast(8)
        val recW = if (fixedW > 0) fixedW else ((ceil(scaledW / 32.0) * 32.0).toInt()).coerceIn(32, 1024)
        val drawW = min(scaledW, recW)

        val padded = Bitmap.createBitmap(recW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(padded)
        canvas.drawColor(Color.WHITE)
        val resized = Bitmap.createScaledBitmap(crop, drawW, targetH, true)
        canvas.drawBitmap(resized, 0f, 0f, null)
        if (resized != crop && !resized.isRecycled) resized.recycle()

        val pixels = IntArray(recW * targetH)
        padded.getPixels(pixels, 0, recW, 0, 0, recW, targetH)
        if (!padded.isRecycled) padded.recycle()

        val planeSize = recW * targetH
        val floatBuffer = allocateDirectFloatBuffer(3 * planeSize)
        for (i in 0 until planeSize) {
            val px = pixels[i]
            val r = (((px ushr 16) and 0xFF) / 255f - 0.5f) / 0.5f
            val g = (((px ushr 8) and 0xFF) / 255f - 0.5f) / 0.5f
            val b = ((px and 0xFF) / 255f - 0.5f) / 0.5f
            floatBuffer.put(i, r)
            floatBuffer.put(planeSize + i, g)
            floatBuffer.put(2 * planeSize + i, b)
        }
        floatBuffer.rewind()

        val inputTensor = OnnxTensor.createTensor(
            env,
            floatBuffer,
            longArrayOf(1L, 3L, targetH.toLong(), recW.toLong())
        )
        try {
            session.run(mapOf(inputName to inputTensor)).use { result ->
                val outTensor = result[0] as? OnnxTensor ?: return "" to 0f
                val outShape = outTensor.info.shape
                if (outShape.size < 3) return "" to 0f

                val timeSteps = outShape[1].toInt()
                val numClasses = outShape[2].toInt()
                if (timeSteps <= 0 || numClasses <= 1) return "" to 0f

                val logits = FloatArray(timeSteps * numClasses)
                outTensor.floatBuffer.get(logits)

                val sb = StringBuilder()
                var prevIdx = -1
                var confSum = 0f
                var charCount = 0

                for (t in 0 until timeSteps) {
                    val base = t * numClasses
                    var bestIdx = 0
                    var bestVal = Float.NEGATIVE_INFINITY
                    for (c in 0 until numClasses) {
                        val v = logits[base + c]
                        if (v > bestVal) {
                            bestVal = v
                            bestIdx = c
                        }
                    }

                    if (bestIdx != 0 && bestIdx != prevIdx) {
                        val dictIdx = bestIdx - 1
                        val ch = when {
                            dictIdx in dict.indices -> dict[dictIdx]
                            dictIdx == dict.size -> " "
                            else -> ""
                        }
                        if (ch.isNotEmpty()) {
                            sb.append(ch)
                            confSum += approxSoftmaxProb(logits, base, numClasses, bestVal)
                            charCount++
                        }
                    }
                    prevIdx = bestIdx
                }

                val avgConf = if (charCount > 0) confSum / charCount else 0f
                return sb.toString().trim() to avgConf
            }
        } finally {
            inputTensor.close()
        }
    }

    private fun approxSoftmaxProb(
        logits: FloatArray,
        offset: Int,
        numClasses: Int,
        maxLogit: Float
    ): Float {
        // Si ya vienen probabilidades (0..1 y suma ~1), evita deformarlas con exp
        if (maxLogit in 0f..1f) {
            var sum = 0f
            for (c in 0 until numClasses) sum += logits[offset + c]
            if (abs(sum - 1f) < 0.08f) return maxLogit
        }
        var expSum = 0f
        for (c in 0 until numClasses) {
            expSum += exp((logits[offset + c] - maxLogit).coerceIn(-30f, 0f))
        }
        return if (expSum > 0f) (1f / expSum) else 0.85f
    }

    // -------------------------------------------------------------------------
    // ML Kit Text Recognition (100% Offline en dispositivo)
    // -------------------------------------------------------------------------

    private suspend fun runMlKitOffline(bitmap: Bitmap): Pair<List<OcrLineBox>, String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val visionText: Text = recognizer.process(image).awaitResult()
            val w = bitmap.width.coerceAtLeast(1).toFloat()
            val h = bitmap.height.coerceAtLeast(1).toFloat()

            val lines = mutableListOf<OcrLineBox>()
            val langCounts = HashMap<String, Int>()

            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val txt = line.text.trim()
                    if (txt.isEmpty()) continue
                    val rect = line.boundingBox
                    val left = ((rect?.left ?: 0) / w).coerceIn(0f, 1f)
                    val top = ((rect?.top ?: 0) / h).coerceIn(0f, 1f)
                    val right = ((rect?.right ?: bitmap.width) / w).coerceIn(left, 1f)
                    val bottom = ((rect?.bottom ?: bitmap.height) / h).coerceIn(top, 1f)
                    val conf = if (line.confidence > 0f) line.confidence else 0.90f

                    lines += OcrLineBox(
                        text = txt,
                        left = left,
                        top = top,
                        right = right,
                        bottom = bottom,
                        confidence = conf.coerceIn(0.05f, 0.99f)
                    )

                    val lang = line.recognizedLanguage.trim()
                    if (lang.isNotEmpty() && lang != "und") {
                        langCounts[lang] = (langCounts[lang] ?: 0) + 1
                    }
                }
            }

            val topLang = langCounts.maxByOrNull { it.value }?.key ?: "und"
            lines to topLang
        } finally {
            runCatching { recognizer.close() }
        }
    }

    // -------------------------------------------------------------------------
    // Utilidades de lectura, ordenamiento y resolución de modelos
    // -------------------------------------------------------------------------

    private fun sortLinesReadingOrder(lines: List<OcrLineBox>): List<OcrLineBox> {
        if (lines.size <= 1) return lines
        val byTop = lines.sortedBy { (it.top + it.bottom) * 0.5f }
        val avgH = byTop.map { (it.bottom - it.top).coerceAtLeast(0.01f) }.average().toFloat()
        val rowThreshold = max(0.012f, avgH * 0.52f)

        val rows = mutableListOf<MutableList<OcrLineBox>>()
        for (box in byTop) {
            val cy = (box.top + box.bottom) * 0.5f
            val row = rows.lastOrNull()?.let { prev ->
                val prevCy = prev.map { (it.top + it.bottom) * 0.5f }.average().toFloat()
                if (abs(cy - prevCy) <= rowThreshold) prev else null
            }
            if (row != null) row.add(box) else rows.add(mutableListOf(box))
        }
        return rows.flatMap { row -> row.sortedBy { it.left } }
    }

    private fun buildFormattedFullText(lines: List<OcrLineBox>): String {
        if (lines.isEmpty()) return ""
        val avgH = lines.map { (it.bottom - it.top).coerceAtLeast(0.01f) }.average().toFloat()
        val rowThreshold = max(0.012f, avgH * 0.52f)

        val sb = StringBuilder()
        var prevCy = (lines.first().top + lines.first().bottom) * 0.5f
        for ((index, box) in lines.withIndex()) {
            val cy = (box.top + box.bottom) * 0.5f
            if (index > 0) {
                if (abs(cy - prevCy) <= rowThreshold) {
                    sb.append("  ")
                } else {
                    sb.append('\n')
                }
            }
            sb.append(box.text.trim())
            prevCy = cy
        }
        return sb.toString()
    }

    private fun resolveModelFile(keyword: String): File? {
        if (!modelsDir.exists()) return null
        val files = modelsDir.listFiles()?.filter { it.isFile && it.length() > 0 } ?: return null
        val exact = files.firstOrNull { it.name.equals("$keyword.onnx", ignoreCase = true) }
        if (exact != null) return exact
        return files.firstOrNull {
            it.name.endsWith(".onnx", ignoreCase = true) &&
                it.name.contains(keyword, ignoreCase = true)
        }
    }

    private fun resolveDictFile(): File? {
        if (!modelsDir.exists()) return null
        val files = modelsDir.listFiles()?.filter { it.isFile && it.length() > 0 } ?: return null
        val exact = files.firstOrNull { it.name.equals("dict.txt", ignoreCase = true) }
        if (exact != null) return exact
        return files.firstOrNull {
            it.name.endsWith(".txt", ignoreCase = true) &&
                (it.name.contains("dict", ignoreCase = true) ||
                    it.name.contains("keys", ignoreCase = true) ||
                    it.name.contains("vocab", ignoreCase = true))
        } ?: files.firstOrNull { it.name.endsWith(".txt", ignoreCase = true) }
    }

    private fun resolveAssetPath(keyword: String): String? {
        val list = runCatching { context.assets.list("ocr")?.toList().orEmpty() }.getOrNull().orEmpty()
        val match = list.firstOrNull { it.equals("$keyword.onnx", ignoreCase = true) }
            ?: list.firstOrNull {
                it.endsWith(".onnx", ignoreCase = true) && it.contains(keyword, ignoreCase = true)
            }
        return match?.let { "ocr/$it" }
    }

    private fun resolveDictAssetPath(): String? {
        val list = runCatching { context.assets.list("ocr")?.toList().orEmpty() }.getOrNull().orEmpty()
        val match = list.firstOrNull { it.equals("dict.txt", ignoreCase = true) }
            ?: list.firstOrNull { it.endsWith(".txt", ignoreCase = true) }
        return match?.let { "ocr/$it" }
    }

    private fun allocateDirectFloatBuffer(floatCount: Int): FloatBuffer {
        return ByteBuffer.allocateDirect(floatCount * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
    }

    override fun close() {
        resetCachedSessions()
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { ex ->
        if (cont.isActive) cont.resumeWithException(ex)
    }
    addOnCanceledListener {
        if (cont.isActive) cont.cancel()
    }
}
