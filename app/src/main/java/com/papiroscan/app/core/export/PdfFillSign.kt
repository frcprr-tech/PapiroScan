package com.papiroscan.app.core.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.papiroscan.app.core.cv.DocumentProcessor
import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.data.AnnotationElement
import com.papiroscan.app.core.data.AnnotationRenderer
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Rellenar y firmar un PDF ajeno SIN convertirlo en foto: el texto original sigue siendo texto
 * (se puede seleccionar, buscar y pesa lo mismo). Solo lo que el usuario añade (firma, texto,
 * marcas, borrados) se estampa encima como una capa transparente en alta resolución.
 */
object PdfFillSign {

    data class PageEdits(
        val annotations: List<AnnotationElement> = emptyList(),
        val eraseMasks: List<String> = emptyList()
    ) {
        val isEmpty: Boolean get() = annotations.isEmpty() && eraseMasks.isEmpty()
    }

    class ProtectedPdfException : Exception("Este PDF tiene contraseña. Ábrelo y quítasela antes de firmarlo.")

    /** Dibuja cada página como imagen (para editar encima). Devuelve los archivos JPEG en orden. */
    fun renderPages(pdf: File, outDir: File, maxSide: Int = 2200): List<File> {
        outDir.mkdirs()
        val fd = try {
            ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (e: Exception) { throw IllegalStateException("No se pudo abrir el PDF") }
        val renderer = try { PdfRenderer(fd) } catch (e: SecurityException) {
            fd.close(); throw ProtectedPdfException()
        } catch (e: Exception) {
            fd.close(); throw IllegalStateException("El archivo no es un PDF válido o está dañado")
        }
        val out = ArrayList<File>()
        renderer.use { r ->
            for (i in 0 until r.pageCount) {
                r.openPage(i).use { page ->
                    val scale = maxSide.toFloat() / max(page.width, page.height)
                    val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                    val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val f = File(outDir, "page_${i + 1}.jpg")
                    FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 94, it) }
                    bmp.recycle()
                    out += f
                }
            }
        }
        return out
    }

    /**
     * Crea el PDF final: copia el original y, en cada página editada, superpone solo los píxeles que
     * cambiaron (recortados a su zona), con transparencia.
     */
    fun stamp(original: File, pageImages: List<File>, edits: Map<Int, PageEdits>, outFile: File) {
        val doc = try { PDDocument.load(original) } catch (e: InvalidPasswordException) { throw ProtectedPdfException() }
        doc.use { pd ->
            if (pd.isEncrypted) pd.setAllSecurityToBeRemoved(true)
            for ((index, e) in edits) {
                if (e.isEmpty || index !in 0 until pd.numberOfPages) continue
                val base = BitmapFactory.decodeFile(pageImages[index].absolutePath)?.copy(Bitmap.Config.ARGB_8888, false) ?: continue
                var edited = base
                if (e.eraseMasks.isNotEmpty()) {
                    edited = DocumentProcessor.applyEdits(base, FilterPreset.ORIGINAL, ImageAdjustments(sharpness = 0f, eraseMasks = e.eraseMasks))
                }
                val withAnn = AnnotationRenderer.renderOntoBitmap(edited, e.annotations)
                val overlay = diffOverlay(base, withAnn) ?: continue
                val (ov, bx, by) = overlay

                val page = pd.getPage(index)
                val box = page.cropBox
                val rotation = ((page.rotation % 360) + 360) % 360
                // La imagen está en la orientación en pantalla; se lleva al sistema de la página (sin girar)
                val fullW = base.width.toFloat(); val fullH = base.height.toFloat()
                val upright = if (rotation == 0) ov else Bitmap.createBitmap(ov, 0, 0, ov.width, ov.height, Matrix().apply { postRotate(-rotation.toFloat()) }, true)
                // Rectángulo de la zona cambiada en coordenadas normalizadas de pantalla
                val nl = bx / fullW; val nt = by / fullH; val nr = (bx + ov.width) / fullW; val nb = (by + ov.height) / fullH
                // Pasar a coordenadas normalizadas de la página sin girar (origen arriba-izquierda)
                val (ul, ut, ur, ub) = when (rotation) {
                    90 -> listOf(nt, 1f - nr, nb, 1f - nl)
                    180 -> listOf(1f - nr, 1f - nb, 1f - nl, 1f - nt)
                    270 -> listOf(1f - nb, nl, 1f - nt, nr)
                    else -> listOf(nl, nt, nr, nb)
                }
                val x = box.lowerLeftX + ul * box.width
                val y = box.lowerLeftY + (1f - ub) * box.height
                val w = (ur - ul) * box.width
                val h = (ub - ut) * box.height

                val img = LosslessFactory.createFromImage(pd, upright)
                PDPageContentStream(pd, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.drawImage(img, x, y, w, h)
                }
                if (upright !== ov) upright.recycle()
                ov.recycle()
                if (withAnn !== edited) withAnn.recycle()
                if (edited !== base) edited.recycle()
                base.recycle()
            }
            pd.save(outFile)
        }
    }

    /** Capa con solo los píxeles que cambiaron (opacos), recortada. Devuelve (capa, x, y) o null. */
    private fun diffOverlay(base: Bitmap, edited: Bitmap): Triple<Bitmap, Int, Int>? {
        val w = min(base.width, edited.width); val h = min(base.height, edited.height)
        val a = IntArray(w * h); val b = IntArray(w * h)
        base.getPixels(a, 0, w, 0, 0, w, h)
        val ed = if (edited.width == base.width && edited.height == base.height) edited
            else Bitmap.createScaledBitmap(edited, base.width, base.height, true)
        ed.getPixels(b, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (i in a.indices) {
            val p = a[i]; val q = b[i]
            val d = abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q))
            if (d > 18) {
                val x = i % w; val y = i / w
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                b[i] = q or (0xFF shl 24)
            } else b[i] = 0
        }
        if (ed !== edited) ed.recycle()
        if (maxX < 0) return null
        // Un píxel de margen para no cortar el suavizado de los bordes
        minX = max(0, minX - 1); minY = max(0, minY - 1); maxX = min(w - 1, maxX + 1); maxY = min(h - 1, maxY + 1)
        val ow = maxX - minX + 1; val oh = maxY - minY + 1
        val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        out.setPixels(b, minY * w + minX, w, 0, 0, ow, oh)
        return Triple(out, minX, minY)
    }
}
