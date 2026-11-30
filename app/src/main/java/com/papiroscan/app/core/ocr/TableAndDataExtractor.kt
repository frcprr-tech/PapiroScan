package com.papiroscan.app.core.ocr

import android.graphics.Bitmap
import com.papiroscan.app.core.cv.ImageUtils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object TableAndDataExtractor {

    fun extractTables(bitmap: Bitmap, lines: List<OcrLineBox>): List<OcrTable> {
        if (lines.isEmpty()) return emptyList()
        val gridTable = detectGridTableOpenCv(bitmap, lines)
        if (gridTable != null) {
            return listOf(gridTable)
        }
        return detectBorderlessTables(lines)
    }

    /**
     * Detecta tablas con bordes visibles usando morfología horizontal y vertical en OpenCV.
     */
    private fun detectGridTableOpenCv(bitmap: Bitmap, lines: List<OcrLineBox>): OcrTable? {
        val rgba = ImageUtils.bitmapToRgbaMat(bitmap)
        val gray = Mat()
        val bin = Mat()
        val horiz = Mat()
        val vert = Mat()
        val intersections = Mat()
        val hHierarchy = Mat()
        val vHierarchy = Mat()
        val hContours = ArrayList<MatOfPoint>()
        val vContours = ArrayList<MatOfPoint>()

        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.adaptiveThreshold(
                gray,
                bin,
                255.0,
                Imgproc.ADAPTIVE_THRESH_MEAN_C,
                Imgproc.THRESH_BINARY_INV,
                15,
                10.0
            )

            val w = bin.cols().coerceAtLeast(1)
            val h = bin.rows().coerceAtLeast(1)
            val hKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size((w / 18).coerceAtLeast(16).toDouble(), 1.0))
            val vKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(1.0, (h / 18).coerceAtLeast(16).toDouble()))
            try {
                Imgproc.morphologyEx(bin, horiz, Imgproc.MORPH_OPEN, hKernel)
                Imgproc.morphologyEx(bin, vert, Imgproc.MORPH_OPEN, vKernel)
            } finally {
                hKernel.release()
                vKernel.release()
            }

            Core.bitwise_and(horiz, vert, intersections)
            if (Core.countNonZero(intersections) < 4) return null

            Imgproc.findContours(horiz, hContours, hHierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            Imgproc.findContours(vert, vContours, vHierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

            val rawYs = hContours.mapNotNull { c ->
                val r = Imgproc.boundingRect(c)
                if (r.width >= w * 0.22) (r.y + r.height * 0.5f) / h else null
            }.sorted()

            val rawXs = vContours.mapNotNull { c ->
                val r = Imgproc.boundingRect(c)
                if (r.height >= h * 0.14) (r.x + r.width * 0.5f) / w else null
            }.sorted()

            val rowBounds = mergeCloseCoordinates(rawYs, minGap = 0.018f)
            val colBounds = mergeCloseCoordinates(rawXs, minGap = 0.025f)

            if (rowBounds.size < 3 || colBounds.size < 3) return null

            val rowCount = rowBounds.size - 1
            val colCount = colBounds.size - 1
            val grid = Array(rowCount) { Array(colCount) { mutableListOf<OcrLineBox>() } }
            var assignedCount = 0

            for (box in lines) {
                val cx = (box.left + box.right) * 0.5f
                val cy = (box.top + box.bottom) * 0.5f
                val rIdx = (0 until rowCount).firstOrNull { cy >= rowBounds[it] && cy <= rowBounds[it + 1] }
                val cIdx = (0 until colCount).firstOrNull { cx >= colBounds[it] && cx <= colBounds[it + 1] }
                if (rIdx != null && cIdx != null) {
                    grid[rIdx][cIdx].add(box)
                    assignedCount++
                }
            }

            if (assignedCount < 3) return null

            val rows = grid.map { rowCells ->
                rowCells.map { cellBoxes ->
                    cellBoxes.sortedBy { it.left }.joinToString(" ") { it.text.trim() }
                }
            }.filter { row -> row.any { it.isNotBlank() } }

            if (rows.size < 2 || (rows.maxOfOrNull { it.size } ?: 0) < 2) return null

            return OcrTable(
                id = UUID.randomUUID().toString(),
                rows = rows,
                hasGridLines = true
            )
        } finally {
            hContours.forEach { it.release() }
            vContours.forEach { it.release() }
            hHierarchy.release()
            vHierarchy.release()
            intersections.release()
            horiz.release()
            vert.release()
            bin.release()
            gray.release()
            rgba.release()
        }
    }

    /**
     * Detecta tablas sin bordes agrupando filas alineadas horizontalmente con múltiples columnas.
     */
    private fun detectBorderlessTables(lines: List<OcrLineBox>): List<OcrTable> {
        if (lines.size < 4) return emptyList()

        val sorted = lines.sortedBy { (it.top + it.bottom) * 0.5f }
        val avgHeight = sorted.map { (it.bottom - it.top).coerceAtLeast(0.01f) }.average().toFloat()
        val rowThreshold = max(0.014f, avgHeight * 0.58f)

        val visualRows = mutableListOf<MutableList<OcrLineBox>>()
        for (box in sorted) {
            val cy = (box.top + box.bottom) * 0.5f
            val targetRow = visualRows.lastOrNull()?.let { prevRow ->
                val prevCy = prevRow.map { (it.top + it.bottom) * 0.5f }.average().toFloat()
                if (abs(cy - prevCy) <= rowThreshold) prevRow else null
            }
            if (targetRow != null) {
                targetRow.add(box)
            } else {
                visualRows.add(mutableListOf(box))
            }
        }

        // Agrupar filas consecutivas que tengan >= 2 columnas separadas por espacio horizontal
        val tables = mutableListOf<OcrTable>()
        var currentBlock = mutableListOf<List<OcrLineBox>>()

        fun flushBlock() {
            if (currentBlock.size >= 3) {
                val xCenters = currentBlock.flatten().map { it.left }.sorted()
                val colAnchors = mergeCloseCoordinates(xCenters, minGap = 0.08f)
                if (colAnchors.size >= 2) {
                    val matrix = currentBlock.map { rowBoxes ->
                        val cells = Array(colAnchors.size) { mutableListOf<String>() }
                        for (b in rowBoxes.sortedBy { it.left }) {
                            val bestCol = colAnchors.indices.minByOrNull { abs(colAnchors[it] - b.left) } ?: 0
                            cells[bestCol].add(b.text.trim())
                        }
                        cells.map { it.joinToString(" ") }
                    }
                    tables += OcrTable(
                        id = UUID.randomUUID().toString(),
                        rows = matrix,
                        hasGridLines = false
                    )
                }
            }
            currentBlock = mutableListOf()
        }

        for (row in visualRows) {
            val ordered = row.sortedBy { it.left }
            val hasMultiCols = ordered.size >= 2 && ordered.zipWithNext().any { (a, b) ->
                (b.left - a.right) >= 0.025f
            }
            if (hasMultiCols) {
                currentBlock.add(ordered)
            } else {
                flushBlock()
            }
        }
        flushBlock()

        return tables
    }

    private fun mergeCloseCoordinates(sortedCoords: List<Float>, minGap: Float): List<Float> {
        if (sortedCoords.isEmpty()) return emptyList()
        val merged = mutableListOf<Float>()
        var groupSum = sortedCoords.first()
        var groupCount = 1
        var groupLast = sortedCoords.first()

        for (i in 1 until sortedCoords.size) {
            val v = sortedCoords[i]
            if (v - groupLast <= minGap) {
                groupSum += v
                groupCount++
                groupLast = v
            } else {
                merged += groupSum / groupCount
                groupSum = v
                groupCount = 1
                groupLast = v
            }
        }
        merged += groupSum / groupCount
        return merged
    }

    /**
     * Evalúa si una página contiene trazos probables de escritura manuscrita
     * combinando irregularidad morfológica y confianza OCR.
     */
    fun annotateHandwritingFlags(bitmap: Bitmap, lines: List<OcrLineBox>): Pair<List<OcrLineBox>, Boolean> {
        if (lines.isEmpty()) return lines to false
        val rgba = ImageUtils.bitmapToRgbaMat(bitmap)
        val gray = Mat()
        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val w = gray.cols()
            val h = gray.rows()
            var anyHandwritten = false

            val updated = lines.map { line ->
                val x1 = (line.left * w).toInt().coerceIn(0, (w - 2).coerceAtLeast(0))
                val y1 = (line.top * h).toInt().coerceIn(0, (h - 2).coerceAtLeast(0))
                val x2 = (line.right * w).toInt().coerceIn(x1 + 1, w)
                val y2 = (line.bottom * h).toInt().coerceIn(y1 + 1, h)
                val roiW = x2 - x1
                val roiH = y2 - y1

                var suspect = line.confidence < 0.68f
                if (!suspect && roiW >= 24 && roiH >= 14) {
                    val roi = gray.submat(y1, y2, x1, x2)
                    val edges = Mat()
                    try {
                        Imgproc.Canny(roi, edges, 60.0, 160.0)
                        val edgeDensity = Core.countNonZero(edges).toFloat() / (roiW * roiH).coerceAtLeast(1)
                        val aspectPerChar = roiW.toFloat() / max(1, line.text.length)
                        if (edgeDensity < 0.045f && aspectPerChar > roiH * 0.95f && line.confidence < 0.80f) {
                            suspect = true
                        }
                    } finally {
                        edges.release()
                        roi.release()
                    }
                }
                if (suspect) anyHandwritten = true
                line.copy(isHandwrittenSuspect = suspect)
            }
            return updated to anyHandwritten
        } finally {
            gray.release()
            rgba.release()
        }
    }

    fun extractStructuredFields(fullText: String): List<StructuredField> {
        if (fullText.isBlank()) return emptyList()
        val found = linkedSetOf<StructuredField>()

        // Correos
        val emailRegex = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
        emailRegex.findAll(fullText).forEach {
            found += StructuredField(StructuredFieldType.EMAIL, "Correo", it.value)
        }

        // URLs
        val urlRegex = Regex("""https?://[^\s]+|www\.[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}[^\s]*""")
        urlRegex.findAll(fullText).forEach {
            found += StructuredField(StructuredFieldType.URL, "Enlace", it.value.trimEnd('.', ',', ';', ')'))
        }

        // Fechas (dd/mm/yyyy, yyyy-mm-dd, dd de mes yyyy)
        val dateRegex = Regex(
            """\b(?:\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{4}[/-]\d{1,2}[/-]\d{1,2}|\d{1,2}\s+(?:ene|feb|mar|abr|may|jun|jul|ago|sep|oct|nov|dic|jan|apr|aug|dec)[a-z.]*\s+\d{2,4})\b""",
            RegexOption.IGNORE_CASE
        )
        dateRegex.findAll(fullText).forEach {
            found += StructuredField(StructuredFieldType.DATE, "Fecha", it.value)
        }

        // Montos con etiqueta o símbolo de moneda
        val labeledAmountRegex = Regex(
            """(?i)\b(total|subtotal|iva|impuesto|importe|valor|monto|saldo|neto)\s*[:#]?\s*([\$€£]?\s*\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{2})?\s*(?:COP|USD|EUR|MXN|ARS|PEN)?)"""
        )
        labeledAmountRegex.findAll(fullText).forEach { m ->
            val label = m.groupValues[1].replaceFirstChar { it.uppercase() }
            val value = m.groupValues[2].trim()
            if (value.any { it.isDigit() }) {
                found += StructuredField(StructuredFieldType.AMOUNT, label, value)
            }
        }

        val currencyRegex = Regex("""(?:[\$€£]\s*\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{2})?|\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{2})?\s*(?:COP|USD|EUR|MXN))""")
        currencyRegex.findAll(fullText).forEach {
            found += StructuredField(StructuredFieldType.AMOUNT, "Monto", it.value.trim())
        }

        // IBAN / Cuentas bancarias
        val ibanRegex = Regex("""\b[A-Z]{2}\d{2}(?:\s?[A-Z0-9]{4}){2,7}(?:\s?[A-Z0-9]{1,3})?\b""")
        ibanRegex.findAll(fullText).forEach {
            val normalized = it.value.replace(" ", "")
            if (normalized.length in 15..34) {
                found += StructuredField(StructuredFieldType.IBAN_ACCOUNT, "IBAN", it.value.trim())
            }
        }

        // Factura / Referencia
        val invoiceRegex = Regex("""(?i)\b(?:factura|fact\.?|invoice|recibo|orden|referencia|ref\.?)\s*(?:no\.?|nro\.?|n°|#|:)?\s*([A-Z0-9-]{3,22})""")
        invoiceRegex.findAll(fullText).forEach { m ->
            val code = m.groupValues[1].trim()
            if (code.any { it.isDigit() }) {
                found += StructuredField(StructuredFieldType.INVOICE_NUMBER, "Factura / Ref.", code)
            }
        }

        // ID Fiscal (NIT / RFC / NIF / RUT / CC)
        val taxIdRegex = Regex("""(?i)\b(NIT|RFC|NIF|RUT|CIF|C\.C\.|DNI)\s*[:#]?\s*([A-Z0-9.-]{6,18})""")
        taxIdRegex.findAll(fullText).forEach { m ->
            found += StructuredField(
                StructuredFieldType.TAX_ID,
                m.groupValues[1].uppercase(),
                m.groupValues[2].trim()
            )
        }

        // Teléfonos
        val phoneRegex = Regex("""(?<!\d)(?:\+\d{1,3}[\s-]?)?(?:\(?\d{2,4}\)?[\s-]?)?\d{3}[\s-]?\d{3,4}[\s-]?\d{2,4}(?!\d)""")
        phoneRegex.findAll(fullText).forEach { m ->
            val digits = m.value.count { it.isDigit() }
            if (digits in 7..14 && !m.value.contains("/") && !m.value.contains(".")) {
                found += StructuredField(StructuredFieldType.PHONE, "Teléfono", m.value.trim())
            }
        }

        return found.toList()
    }
}
