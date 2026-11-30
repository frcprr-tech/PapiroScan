package com.papiroscan.app.core.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/** Calidad de las imágenes en los PDF que genera la app (~300 ppp en A4, JPEG casi sin pérdida visible). */
object PdfQuality {
    const val MAX_SIDE = 3508
    const val JPEG_QUALITY = 0.92f
}

/**
 * Reduce el peso de cualquier PDF (de la app o externo) recomprimiendo solo sus imágenes.
 *
 * - El texto, las fuentes y los dibujos vectoriales no se tocan: siguen nítidos y se pueden buscar.
 * - Las imágenes se reducen a la resolución del nivel elegido y se guardan en JPEG con su calidad.
 *   Si una imagen ya ocupa menos que su versión recomprimida, se deja la original.
 * - No se tocan imágenes con transparencia, máscaras o de 1 bit (ya son mínimas y podrían dañarse).
 * - Con un peso objetivo se prueban los niveles (búsqueda binaria) y se elige el de MEJOR calidad que
 *   quepa en ese peso.
 */
object PdfCompressor {

    data class Level(val maxSide: Int, val quality: Float, val label: String)

    /** De mejor calidad a menor peso. */
    val LEVELS = listOf(
        Level(3508, 0.92f, "Máxima calidad · 300 ppp"),
        Level(3000, 0.88f, "Excelente · 250 ppp"),
        Level(2480, 0.85f, "Muy buena · 210 ppp"),
        Level(2200, 0.80f, "Buena · 190 ppp"),
        Level(1900, 0.76f, "Alta legibilidad · 160 ppp"),
        Level(1650, 0.72f, "Legible · 140 ppp"),
        Level(1450, 0.66f, "Compacta · 125 ppp"),
        Level(1250, 0.60f, "Muy compacta · 105 ppp"),
        Level(1050, 0.55f, "Ligera · 90 ppp"),
        Level(900, 0.50f, "Mínima · 75 ppp")
    )

    data class Result(
        val file: File,
        val originalBytes: Long,
        val bytes: Long,
        val levelIndex: Int,
        val metTarget: Boolean,
        val imagesRecompressed: Int
    )

    class ProtectedPdfException : Exception("El PDF tiene contraseña de apertura")

    /**
     * @param targetBytes peso máximo deseado; si es null se usa [levelIndex].
     * @param onProgress texto de progreso para mostrar al usuario.
     */
    fun compress(
        input: File,
        outDir: File,
        outName: String,
        targetBytes: Long?,
        levelIndex: Int,
        onProgress: (String) -> Unit = {}
    ): Result {
        outDir.mkdirs()
        val originalBytes = input.length()
        val finalFile = File(outDir, outName)

        if (targetBytes == null) {
            val idx = levelIndex.coerceIn(0, LEVELS.lastIndex)
            onProgress("Comprimiendo: ${LEVELS[idx].label}")
            val tmp = File(outDir, "cmp_${System.nanoTime()}.pdf")
            val n = applyLevel(input, tmp, LEVELS[idx]) { p -> onProgress("Página $p…") }
            return finish(tmp, finalFile, input, originalBytes, idx, metTarget = true, images = n)
        }

        if (originalBytes <= targetBytes) {
            // Ya cumple: se entrega una copia idéntica (sin ninguna pérdida)
            input.copyTo(finalFile, overwrite = true)
            return Result(finalFile, originalBytes, originalBytes, -1, true, 0)
        }

        // Búsqueda binaria: el nivel de MEJOR calidad que quepa en el peso pedido
        val attempts = HashMap<Int, Pair<File, Int>>() // nivel -> (archivo, imágenes)
        var lo = 0
        var hi = LEVELS.lastIndex
        var bestLevel = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            onProgress("Probando: ${LEVELS[mid].label}")
            val tmp = File(outDir, "cmp_${mid}_${System.nanoTime()}.pdf")
            val n = applyLevel(input, tmp, LEVELS[mid]) { p -> onProgress("${LEVELS[mid].label} · página $p") }
            attempts[mid] = tmp to n
            if (tmp.length() <= targetBytes) {
                bestLevel = mid
                hi = mid - 1
            } else {
                lo = mid + 1
            }
        }
        val chosenLevel = if (bestLevel >= 0) bestLevel else attempts.minByOrNull { it.value.first.length() }!!.key
        val chosen = attempts.getValue(chosenLevel)
        attempts.forEach { (lvl, pair) -> if (lvl != chosenLevel) pair.first.delete() }
        return finish(chosen.first, finalFile, input, originalBytes, chosenLevel, bestLevel >= 0, chosen.second)
    }

    private fun finish(tmp: File, finalFile: File, input: File, originalBytes: Long, level: Int, metTarget: Boolean, images: Int): Result {
        // Si recomprimir no ayudó (PDF de solo texto, por ejemplo), se entrega el original intacto
        if (tmp.length() >= originalBytes) {
            tmp.delete()
            input.copyTo(finalFile, overwrite = true)
            return Result(finalFile, originalBytes, originalBytes, level, metTarget = false, imagesRecompressed = 0)
        }
        if (finalFile.exists()) finalFile.delete()
        if (!tmp.renameTo(finalFile)) {
            tmp.copyTo(finalFile, overwrite = true)
            tmp.delete()
        }
        return Result(finalFile, originalBytes, finalFile.length(), level, metTarget, images)
    }

    /** Aplica un nivel; devuelve cuántas imágenes se recomprimieron. */
    private fun applyLevel(input: File, output: File, level: Level, onPage: (Int) -> Unit): Int {
        val doc = try {
            PDDocument.load(input, MemoryUsageSetting.setupMixed(48L * 1024 * 1024))
        } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
            throw ProtectedPdfException()
        }
        doc.use { pd ->
            if (pd.isEncrypted) pd.isAllSecurityToBeRemoved = true
            val done = IdentityHashMap<COSBase, PDImageXObject>() // imágenes compartidas: una sola vez
            val visitedForms = IdentityHashMap<COSBase, Boolean>()
            var count = 0
            var pageNo = 0
            for (page in pd.pages) {
                pageNo++
                onPage(pageNo)
                val res = page.resources ?: continue
                count += processResources(pd, res, level, done, visitedForms)
            }
            pd.save(output)
            return count
        }
    }

    private fun processResources(
        pd: PDDocument,
        res: PDResources,
        level: Level,
        done: IdentityHashMap<COSBase, PDImageXObject>,
        visitedForms: IdentityHashMap<COSBase, Boolean>
    ): Int {
        var count = 0
        val names: List<COSName> = res.xObjectNames.toList()
        for (name in names) {
            val xo = runCatching { res.getXObject(name) }.getOrNull() ?: continue
            when (xo) {
                is PDImageXObject -> {
                    val key = xo.cosObject
                    val cached = done[key]
                    if (cached != null) {
                        if (cached !== xo) res.put(name, cached)
                        continue
                    }
                    val replacement = recompress(pd, xo, level)
                    if (replacement != null) {
                        res.put(name, replacement)
                        done[key] = replacement
                        count++
                    } else {
                        done[key] = xo
                    }
                }
                is PDFormXObject -> {
                    val key = xo.cosObject
                    if (visitedForms.put(key, true) == null) {
                        xo.resources?.let { count += processResources(pd, it, level, done, visitedForms) }
                    }
                }
            }
        }
        return count
    }

    private fun recompress(pd: PDDocument, img: PDImageXObject, level: Level): PDImageXObject? {
        return runCatching {
            val w = img.width
            val h = img.height
            if (w <= 0 || h <= 0 || w * h < 160 * 160) return null
            if (img.isStencil || img.bitsPerComponent == 1) return null
            if (img.softMask != null) return null
            if (img.cosObject.getDictionaryObject(COSName.MASK) != null) return null
            val originalLen = img.cosObject.length

            // Decodificar con submuestreo si la imagen es mucho mayor que el objetivo (ahorra memoria)
            val longSide = max(w, h)
            val subsample = (longSide / level.maxSide).coerceAtLeast(1)
            val decoded: Bitmap = if (subsample > 1) img.getImage(Rect(0, 0, w, h), subsample) else img.image
            var bmp = decoded
            val curLong = max(bmp.width, bmp.height)
            if (curLong > level.maxSide) {
                val scale = level.maxSide.toFloat() / curLong
                val scaled = Bitmap.createScaledBitmap(
                    bmp, (bmp.width * scale).roundToInt().coerceAtLeast(1), (bmp.height * scale).roundToInt().coerceAtLeast(1), true
                )
                if (scaled !== bmp) bmp.recycle()
                bmp = scaled
            }
            if (bmp.hasAlpha()) {
                val opaque = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                Canvas(opaque).apply { drawColor(Color.WHITE); drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) }
                bmp.recycle()
                bmp = opaque
            }
            val out = try {
                JPEGFactory.createFromImage(pd, bmp, level.quality)
            } finally {
                bmp.recycle()
            }
            if (out.cosObject.length >= originalLen) null else out
        }.getOrNull()
    }
}
