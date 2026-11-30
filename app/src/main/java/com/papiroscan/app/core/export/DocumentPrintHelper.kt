package com.papiroscan.app.core.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.data.DocumentRepository
import com.papiroscan.app.core.data.ScannedDocument
import java.io.FileOutputStream
import kotlin.math.min

object DocumentPrintHelper {

    /**
     * @param cardScale null = ajustar cada página a la hoja. 1.0 = cédula/tarjeta a tamaño real
     *  (85,6 × 54 mm, norma ISO/IEC 7810 ID-1); 1.5 = "ampliada al 150 %", como piden muchos trámites.
     */
    fun printDocument(
        context: Context,
        document: ScannedDocument,
        repository: DocumentRepository,
        cardScale: Float? = null
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: error("El servicio de impresión no está disponible en este dispositivo")

        val jobName = document.title.ifBlank { "PapiroScan" }
        val adapter = PapiroPrintDocumentAdapter(
            appContext = context.applicationContext,
            document = document,
            repository = repository,
            cardScale = cardScale
        )
        printManager.print(
            jobName,
            adapter,
            PrintAttributes.Builder()
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()
        )
    }

    private class PapiroPrintDocumentAdapter(
        private val appContext: Context,
        private val document: ScannedDocument,
        private val repository: DocumentRepository,
        private val cardScale: Float?
    ) : PrintDocumentAdapter() {

        private var currentAttributes: PrintAttributes? = null

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            currentAttributes = newAttributes
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val safeName = document.title.ifBlank { "Documento PapiroScan" }
            val info = PrintDocumentInfo.Builder("$safeName.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(document.pages.size.coerceAtLeast(1))
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            val attrs = currentAttributes ?: PrintAttributes.Builder().build()
            val pdfDoc = PrintedPdfDocument(appContext, attrs)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            try {
                for (index in document.pages.indices) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        return
                    }
                    if (!isPageInRange(pages, index)) continue

                    val scannedPage = document.pages[index]
                    val readableFile = repository.getReadableImageFileSync(scannedPage.processedImagePath)
                    val bmp = ImageUtils.loadUprightBitmap(readableFile, maxDimension = 2200)
                        ?: continue

                    val pdfPage = pdfDoc.startPage(index)
                    try {
                        val canvas = pdfPage.canvas
                        canvas.drawColor(Color.WHITE)

                        val margin = 18f
                        val availW = (canvas.width - margin * 2f).coerceAtLeast(1f)
                        val availH = (canvas.height - margin * 2f).coerceAtLeast(1f)
                        val fitScale = min(
                            availW / bmp.width.coerceAtLeast(1),
                            availH / bmp.height.coerceAtLeast(1)
                        )
                        // Tamaño real: los puntos de la hoja son 1/72 de pulgada
                        val physical = cardScale?.let { cs -> cardPixelsToPoints(bmp.width, bmp.height)?.times(cs) }
                        val scale = physical?.let { min(it, fitScale) } ?: fitScale
                        val drawnW = bmp.width * scale
                        val drawnH = bmp.height * scale
                        val left = (canvas.width - drawnW) * 0.5f
                        // A tamaño real se pone arriba (deja el resto de la hoja libre, como una fotocopia)
                        val top = if (physical != null) margin * 2f else (canvas.height - drawnH) * 0.5f
                        canvas.drawBitmap(
                            bmp,
                            null,
                            RectF(left, top, left + drawnW, top + drawnH),
                            paint
                        )
                    } finally {
                        pdfDoc.finishPage(pdfPage)
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }

                FileOutputStream(destination.fileDescriptor).use { out ->
                    pdfDoc.writeTo(out)
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (ex: Throwable) {
                callback.onWriteFailed(ex.message ?: "Error al preparar impresión")
            } finally {
                pdfDoc.close()
            }
        }

        /**
         * Puntos de impresión por píxel para que la tarjeta mida 85,6 mm de ancho.
         * Reconoce una tarjeta sola (proporción ~1,59) o la hoja de frente+reverso que arma PapiroScan.
         */
        private fun cardPixelsToPoints(w: Int, h: Int): Float? {
            val cardWidthPt = 85.6f / 25.4f * 72f
            val aspect = w.toFloat() / h.coerceAtLeast(1)
            return when {
                aspect in 1.40f..1.80f -> cardWidthPt / w                 // tarjeta horizontal
                aspect in 0.55f..0.71f -> cardWidthPt / h                 // tarjeta vertical (girada)
                aspect in 0.72f..0.86f -> cardWidthPt / (w / 1.16f)       // frente + reverso de PapiroScan
                else -> null
            }
        }

        private fun isPageInRange(ranges: Array<out PageRange>, pageIndex: Int): Boolean {
            if (ranges.isEmpty()) return true
            return ranges.any { r ->
                r == PageRange.ALL_PAGES || pageIndex in r.start..r.end
            }
        }
    }
}
