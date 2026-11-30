package com.papiroscan.app.core.cv

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class LightingHealth {
    OK,
    LOW_LIGHT,
    GLARE_DETECTED
}

object ImageUtils {

    fun loadUprightBitmap(
        file: File,
        maxDimension: Int = 2400,
        preserveElongatedDetail: Boolean = true
    ): Bitmap? {
        if (!file.exists()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val minSide = min(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        val maxSide = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        val isElongated = preserveElongatedDetail && (maxSide.toFloat() / minSide.toFloat() >= 2.6f)

        val maxSideCap = if (isElongated) (maxDimension * 3).coerceAtMost(7600) else maxDimension

        var inSampleSize = 1
        if (isElongated) {
            val maxPixels = maxDimension.toLong() * maxDimension.toLong() * 2L
            while (
                ((bounds.outWidth / inSampleSize).toLong() * (bounds.outHeight / inSampleSize).toLong()) > maxPixels * 2L ||
                (maxSide / inSampleSize) > maxSideCap * 2
            ) {
                inSampleSize *= 2
            }
        } else {
            // Máximo 1,5× lo pedido: una foto de 50 MP ya no se abre entera (200 MB) para luego reducirla
            while (maxSide / inSampleSize > maxDimension * 3 / 2) {
                inSampleSize *= 2
            }
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            // Algunos teléfonos (p. ej. Samsung con cámara frontal o fotos reeditadas) usan estos dos
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(-90f); matrix.postScale(-1f, 1f) }
        }

        val oriented = if (!matrix.isIdentity) {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it != raw) raw.recycle()
            }
        } else {
            raw
        }

        val currentMax = max(oriented.width, oriented.height)
        val currentPixels = oriented.width.toLong() * oriented.height.toLong()
        val maxAllowedPixels = maxDimension.toLong() * maxDimension.toLong() * (if (isElongated) 2L else 1L)

        val scale = if (isElongated) {
            val bySide = if (currentMax > maxSideCap) maxSideCap.toFloat() / currentMax.toFloat() else 1f
            val byArea = if (currentPixels > maxAllowedPixels) {
                sqrt(maxAllowedPixels.toDouble() / currentPixels.toDouble()).toFloat()
            } else {
                1f
            }
            min(bySide, byArea)
        } else {
            if (currentMax > maxDimension) maxDimension.toFloat() / currentMax.toFloat() else 1f
        }

        return if (scale < 0.995f) {
            val w = (oriented.width * scale).roundToInt().coerceAtLeast(1)
            val h = (oriented.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(oriented, w, h, true).also {
                if (it != oriented) oriented.recycle()
            }
        } else {
            oriented
        }
    }

    /** Geometría de la foto completa, en px del recorte en memoria (para la proporción real de la hoja). */
    data class FrameGeometry(val offsetX: Double, val offsetY: Double, val width: Double, val height: Double)

    class DocumentRegion(val bitmap: Bitmap, val quad: com.papiroscan.app.core.cv.NormalizedQuad, val frame: FrameGeometry)

    /**
     * Lee de la foto SOLO la zona del documento, a resolución completa (o reducida lo justo para no
     * pasar de [budgetSide]² píxeles). Se lee por franjas para no tener nunca la foto entera en memoria.
     * Devuelve null si no aplica (orientación EXIF con espejo, formato no soportado…): entonces se usa
     * el método de siempre. Los cálculos están en [RegionMath] (probados aparte).
     */
    fun loadDocumentRegion(file: File, quad: com.papiroscan.app.core.cv.NormalizedQuad, budgetSide: Int): DocumentRegion? {
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val rawW = bounds.outWidth; val rawH = bounds.outHeight
            if (rawW <= 0 || rawH <= 0) return null
            val orientation = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
                ?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                ?: ExifInterface.ORIENTATION_NORMAL
            val rot = when (orientation) {
                ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_UNDEFINED -> 0
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> return null // espejos: poco comunes, se usa el método de siempre
            }
            val q = doubleArrayOf(
                quad.topLeft.x.toDouble(), quad.topLeft.y.toDouble(), quad.topRight.x.toDouble(), quad.topRight.y.toDouble(),
                quad.bottomRight.x.toDouble(), quad.bottomRight.y.toDouble(), quad.bottomLeft.x.toDouble(), quad.bottomLeft.y.toDouble()
            )
            val plan = com.papiroscan.app.core.cv.RegionMath.plan(q, rawW, rawH, rot, budgetSide) ?: return null

            @Suppress("DEPRECATION")
            val decoder = (if (Build.VERSION.SDK_INT >= 31) android.graphics.BitmapRegionDecoder.newInstance(file.absolutePath)
                else android.graphics.BitmapRegionDecoder.newInstance(file.absolutePath, false)) ?: return null
            try {
                val swap = rot == 90 || rot == 270
                // Tamaño del recorte crudo ya escalado (antes de enderezarlo)
                val rsW = (if (swap) plan.outH else plan.outW).toFloat()
                val rsH = (if (swap) plan.outW else plan.outH).toFloat()
                val scaleY = rsH / (plan.rawY1 - plan.rawY0)
                var sample = 1
                while (sample * 2 <= (1.0 / plan.scale)) sample *= 2

                val out = Bitmap.createBitmap(plan.outW, plan.outH, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(out)
                val m = com.papiroscan.app.core.cv.RegionMath.rawToUprightAffine(rot, rsW.toDouble(), rsH.toDouble())
                canvas.concat(Matrix().apply {
                    setValues(floatArrayOf(m[0].toFloat(), m[1].toFloat(), m[4].toFloat(), m[2].toFloat(), m[3].toFloat(), m[5].toFloat(), 0f, 0f, 1f))
                })
                val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                val stripRows = 512 * sample
                val overlap = 4 * sample
                var y = plan.rawY0
                while (y < plan.rawY1) {
                    val yEnd = min(y + stripRows, plan.rawY1)
                    val decTop = max(plan.rawY0, y - overlap)
                    val decBottom = min(plan.rawY1, yEnd + overlap)
                    val piece = decoder.decodeRegion(android.graphics.Rect(plan.rawX0, decTop, plan.rawX1, decBottom), opts)
                        ?: throw IllegalStateException("decodeRegion devolvió null")
                    try {
                        val srcTop = ((y - decTop).toDouble() / sample).roundToInt().coerceIn(0, piece.height - 1)
                        val srcBottom = ((yEnd - decTop).toDouble() / sample).roundToInt().coerceIn(srcTop + 1, piece.height)
                        canvas.drawBitmap(
                            piece,
                            android.graphics.Rect(0, srcTop, piece.width, srcBottom),
                            android.graphics.RectF(0f, (y - plan.rawY0) * scaleY, rsW, (yEnd - plan.rawY0) * scaleY),
                            paint
                        )
                    } finally { piece.recycle() }
                    y = yEnd
                }
                val nq = com.papiroscan.app.core.cv.NormalizedQuad(
                    topLeft = com.papiroscan.app.core.cv.SerializablePoint(plan.quadInCrop[0].toFloat(), plan.quadInCrop[1].toFloat()),
                    topRight = com.papiroscan.app.core.cv.SerializablePoint(plan.quadInCrop[2].toFloat(), plan.quadInCrop[3].toFloat()),
                    bottomRight = com.papiroscan.app.core.cv.SerializablePoint(plan.quadInCrop[4].toFloat(), plan.quadInCrop[5].toFloat()),
                    bottomLeft = com.papiroscan.app.core.cv.SerializablePoint(plan.quadInCrop[6].toFloat(), plan.quadInCrop[7].toFloat()),
                    confidence = quad.confidence,
                    stageName = quad.stageName
                )
                DocumentRegion(out, nq, FrameGeometry(plan.frameOffsetX, plan.frameOffsetY, plan.frameW, plan.frameH))
            } finally {
                decoder.recycle()
            }
        }.onFailure { android.util.Log.w("PapiroScan", "Lectura por zona no disponible, se usa la foto completa", it) }
            .getOrNull()
    }

    fun saveBitmapJpeg(bitmap: Bitmap, outFile: File, quality: Int = 92) {
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
        }
    }

    fun saveBitmapPng(bitmap: Bitmap, outFile: File) {
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }

    /**
     * Guarda una copia visible en la Galería (Pictures/PapiroScan) o en Documentos (Documents/PapiroScan)
     * usando MediaStore en Android 10+ (sin permisos adicionales).
     */
    fun saveFileToPublicPapiroScanFolder(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isImage: Boolean
    ): Uri? {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

        val resolver = context.contentResolver
        val collection = if (isImage) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relativePath = if (isImage) {
            "${Environment.DIRECTORY_PICTURES}/PapiroScan"
        } else {
            "${Environment.DIRECTORY_DOCUMENTS}/PapiroScan"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        var destUri: Uri? = null
        return runCatching {
            val uri = resolver.insert(collection, values) ?: error("MediaStore no creó el archivo")
            destUri = uri
            val out = resolver.openOutputStream(uri) ?: error("no se pudo abrir para escribir")
            out.use { o -> FileInputStream(sourceFile).use { input -> input.copyTo(o) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        }.onFailure { e ->
            // Si falló a mitad, se quita la entrada a medio crear (si no, queda un archivo oculto y vacío)
            destUri?.let { u -> runCatching { resolver.delete(u, null, null) } }
            android.util.Log.e("PapiroScan", "Copia pública falló ($relativePath)", e)
            com.papiroscan.app.core.diagnostics.EventLog.record(context, "Copia pública falló en $relativePath: ${e.javaClass.simpleName}: ${e.message}")
        }.getOrNull()
    }

    fun rotateMatDegrees(src: Mat, degrees: Int): Mat {
        val norm = ((degrees % 360) + 360) % 360
        val dst = Mat()
        when (norm) {
            90 -> Core.rotate(src, dst, Core.ROTATE_90_CLOCKWISE)
            180 -> Core.rotate(src, dst, Core.ROTATE_180)
            270 -> Core.rotate(src, dst, Core.ROTATE_90_COUNTERCLOCKWISE)
            else -> src.copyTo(dst)
        }
        return dst
    }

    fun analyzeLighting(rgbaMat: Mat): LightingHealth {
        val gray = Mat()
        try {
            Imgproc.cvtColor(rgbaMat, gray, Imgproc.COLOR_RGBA2GRAY)
            val meanScalar = Core.mean(gray)
            val avgLuma = meanScalar.`val`[0]
            if (avgLuma < 52.0) return LightingHealth.LOW_LIGHT

            val glareMask = Mat()
            try {
                Imgproc.threshold(gray, glareMask, 248.0, 255.0, Imgproc.THRESH_BINARY)
                val whitePixels = Core.countNonZero(glareMask)
                val ratio = whitePixels.toDouble() / (gray.rows() * gray.cols()).coerceAtLeast(1)
                if (ratio > 0.28) return LightingHealth.GLARE_DETECTED
            } finally {
                glareMask.release()
            }
            return LightingHealth.OK
        } finally {
            gray.release()
        }
    }

    fun bitmapToRgbaMat(bitmap: Bitmap): Mat {
        val mat = Mat()
        Utils.bitmapToMat(bitmap, mat)
        return mat
    }

    fun rgbaMatToBitmap(mat: Mat): Bitmap {
        val bmp = Bitmap.createBitmap(mat.cols(), mat.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(mat, bmp)
        return bmp
    }
}
