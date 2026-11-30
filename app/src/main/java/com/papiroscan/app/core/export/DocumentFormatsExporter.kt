package com.papiroscan.app.core.export

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.data.ExportFormat
import com.papiroscan.app.core.data.ScannedDocument
import com.papiroscan.app.core.data.ScannedPage
import com.papiroscan.app.core.ocr.OcrTable
import com.papiroscan.app.core.ocr.StructuredField
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min
import kotlin.math.roundToLong

object DocumentFormatsExporter {

    fun export(
        context: Context,
        exportsDir: File,
        doc: ScannedDocument,
        format: ExportFormat
    ): List<Uri> {
        if (!exportsDir.exists()) exportsDir.mkdirs()
        val safeName = doc.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "documento" }
        val stamp = System.currentTimeMillis()
        val authority = "${context.packageName}.fileprovider"

        val outFile = when (format) {
            ExportFormat.SEARCHABLE_PDF -> {
                File(exportsDir, "${safeName}_OCR_$stamp.pdf").also {
                    writeSearchablePdf(doc, it)
                }
            }
            ExportFormat.TXT -> {
                File(exportsDir, "${safeName}_$stamp.txt").also {
                    writeTxt(doc, it)
                }
            }
            ExportFormat.RTF -> {
                File(exportsDir, "${safeName}_$stamp.rtf").also {
                    writeRtf(doc, it)
                }
            }
            ExportFormat.DOCX -> {
                File(exportsDir, "${safeName}_$stamp.docx").also {
                    writeDocx(doc, it)
                }
            }
            ExportFormat.CSV -> {
                File(exportsDir, "${safeName}_$stamp.csv").also {
                    writeCsv(doc, it)
                }
            }
            ExportFormat.XLSX -> {
                File(exportsDir, "${safeName}_$stamp.xlsx").also {
                    writeXlsx(doc, it)
                }
            }
            ExportFormat.PPTX -> {
                File(exportsDir, "${safeName}_$stamp.pptx").also {
                    writePptx(doc, it)
                }
            }
            else -> error("Formato no manejado por DocumentFormatsExporter: $format")
        }

        return listOf(FileProvider.getUriForFile(context, authority, outFile))
    }

    // -------------------------------------------------------------------------
    // PDF Buscable con capa de texto invisible (PDFBox-Android)
    // -------------------------------------------------------------------------

    private fun writeSearchablePdf(doc: ScannedDocument, outFile: File) {
        val pdDoc = PDDocument()
        val font: PDFont = PDType1Font.HELVETICA
        try {
            pdDoc.documentInformation.apply {
                title = doc.title
                creator = "PapiroScan"
                producer = "PapiroScan + PDFBox"
            }

            for (page in doc.pages) {
                val bmp = ImageUtils.loadUprightBitmap(File(page.processedImagePath), maxDimension = PdfQuality.MAX_SIDE)
                    ?: continue
                try {
                    val pageW = 595f
                    val pageH = (pageW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat())
                        .coerceIn(260f, 1250f)

                    val pdPage = PDPage(PDRectangle(pageW, pageH))
                    pdDoc.addPage(pdPage)

                    val pdImage = JPEGFactory.createFromImage(pdDoc, bmp, PdfQuality.JPEG_QUALITY)
                    PDPageContentStream(pdDoc, pdPage).use { cs ->
                        cs.drawImage(pdImage, 0f, 0f, pageW, pageH)
                        drawInvisibleOcrLayer(cs, font, page, pageW, pageH)
                    }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            FileOutputStream(outFile).use { fos ->
                pdDoc.save(fos)
            }
        } finally {
            runCatching { pdDoc.close() }
        }
    }

    private fun drawInvisibleOcrLayer(
        cs: PDPageContentStream,
        font: PDFont,
        page: ScannedPage,
        pageW: Float,
        pageH: Float
    ) {
        val boxes = page.ocrResult?.lines.orEmpty()
        if (boxes.isNotEmpty()) {
            cs.beginText()
            cs.setRenderingMode(RenderingMode.NEITHER)
            for (box in boxes) {
                val safeText = sanitizePdfText(font, box.text)
                if (safeText.isBlank()) continue

                val x = (box.left * pageW).coerceIn(0f, pageW - 4f)
                val boxW = ((box.right - box.left) * pageW).coerceAtLeast(4f)
                val boxH = ((box.bottom - box.top) * pageH).coerceAtLeast(6f)
                val fontSize = (boxH * 0.85f).coerceIn(5f, 72f)
                val y = ((1f - box.bottom) * pageH + boxH * 0.14f).coerceIn(2f, pageH - 2f)

                val unscaledW = runCatching { font.getStringWidth(safeText) / 1000f * fontSize }
                    .getOrDefault(0f)
                val hScale = if (unscaledW > 0.5f) {
                    (boxW / unscaledW * 100f).coerceIn(30f, 280f)
                } else {
                    100f
                }

                cs.setFont(font, fontSize)
                cs.setHorizontalScaling(hScale)
                cs.setTextMatrix(Matrix.getTranslateInstance(x, y))
                runCatching { cs.showText(safeText) }
            }
            cs.endText()
            return
        }

        val fallbackText = effectiveText(page)
        if (fallbackText.isBlank()) return

        val rawLines = fallbackText.lines().filter { it.isNotBlank() }.take(120)
        if (rawLines.isEmpty()) return

        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        cs.setFont(font, 10f)
        cs.setHorizontalScaling(100f)
        val step = (pageH - 48f) / rawLines.size.coerceAtLeast(1)
        rawLines.forEachIndexed { idx, line ->
            val safe = sanitizePdfText(font, line)
            if (safe.isNotBlank()) {
                val y = (pageH - 28f - idx * step).coerceAtLeast(16f)
                cs.setTextMatrix(Matrix.getTranslateInstance(24f, y))
                runCatching { cs.showText(safe) }
            }
        }
        cs.endText()
    }

    private fun sanitizePdfText(font: PDFont, raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch.code < 0x20) {
                if (ch == '\t') sb.append(' ')
                continue
            }
            val single = ch.toString()
            val encodable = runCatching {
                font.encode(single)
                true
            }.getOrDefault(false)
            if (encodable) {
                sb.append(ch)
            } else {
                sb.append(' ')
            }
        }
        return sb.toString().trim()
    }

    // -------------------------------------------------------------------------
    // TXT
    // -------------------------------------------------------------------------

    private fun writeTxt(doc: ScannedDocument, outFile: File) {
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val sb = StringBuilder()
        sb.appendLine(doc.title)
        sb.appendLine("=".repeat(doc.title.length.coerceIn(12, 60)))
        sb.appendLine("Carpeta: ${doc.folder} | Páginas: ${doc.pages.size} | Fecha: ${dateFmt.format(Date(doc.updatedAt))}")
        sb.appendLine()

        doc.pages.forEachIndexed { index, page ->
            sb.appendLine("--- Página ${index + 1} ---")
            val text = effectiveText(page)
            sb.appendLine(text.ifBlank { "(Sin texto OCR extraído en esta página)" })

            val fields = page.ocrResult?.structuredFields.orEmpty()
            if (fields.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("[Datos estructurados]")
                fields.forEach { sb.appendLine("• ${it.label}: ${it.value}") }
            }

            val tables = page.ocrResult?.tables.orEmpty()
            tables.forEachIndexed { tIdx, table ->
                sb.appendLine()
                sb.appendLine("[Tabla ${tIdx + 1}]")
                table.rows.forEach { row ->
                    sb.appendLine(row.joinToString(" | "))
                }
            }
            sb.appendLine()
        }

        outFile.writeText(sb.toString(), Charsets.UTF_8)
    }

    // -------------------------------------------------------------------------
    // RTF
    // -------------------------------------------------------------------------

    private fun writeRtf(doc: ScannedDocument, outFile: File) {
        val sb = StringBuilder()
        sb.append("{\\rtf1\\ansi\\ansicpg1252\\deff0{\\fonttbl{\\f0\\fnil\\fcharset0 Arial;}}\n")
        sb.append("\\viewkind4\\uc1\\pard\\f0\\fs28\\b ")
        sb.append(escapeRtf(doc.title))
        sb.append("\\b0\\fs20\\par\n")
        sb.append("Carpeta: ").append(escapeRtf(doc.folder))
        sb.append(" | Páginas: ").append(doc.pages.size).append("\\par\\par\n")

        doc.pages.forEachIndexed { idx, page ->
            if (idx > 0) sb.append("\\page\n")
            sb.append("\\b\\fs22 Página ").append(idx + 1).append("\\b0\\fs20\\par\n")

            val text = effectiveText(page)
            if (text.isBlank()) {
                sb.append("\\i (Sin texto OCR extraído)\\i0\\par\n")
            } else {
                text.split('\n').forEach { line ->
                    sb.append(escapeRtf(line)).append("\\par\n")
                }
            }

            val tables = page.ocrResult?.tables.orEmpty()
            for (table in tables) {
                sb.append("\\par\n")
                val cols = table.colCount.coerceAtLeast(1)
                val colWidthTwips = (9000 / cols).coerceAtLeast(1000)
                for (row in table.rows) {
                    sb.append("\\trowd\\trgaph108\\trleft0")
                    for (c in 0 until cols) {
                        sb.append("\\cellx").append((c + 1) * colWidthTwips)
                    }
                    sb.append('\n')
                    for (c in 0 until cols) {
                        val cellText = row.getOrElse(c) { "" }
                        sb.append("\\intbl ").append(escapeRtf(cellText)).append("\\cell ")
                    }
                    sb.append("\\row\n")
                }
                sb.append("\\pard\\par\n")
            }
        }

        sb.append("}")
        outFile.writeText(sb.toString(), Charsets.US_ASCII)
    }

    private fun escapeRtf(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch == '\\' -> sb.append("\\\\")
                ch == '{' -> sb.append("\\{")
                ch == '}' -> sb.append("\\}")
                ch.code in 0x20..0x7E -> sb.append(ch)
                ch == '\t' -> sb.append("\\tab ")
                ch.code >= 0x80 -> {
                    val signed = ch.code.toShort().toInt()
                    sb.append("\\u").append(signed).append('?')
                }
            }
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // DOCX (OOXML nativo)
    // -------------------------------------------------------------------------

    private fun writeDocx(doc: ScannedDocument, outFile: File) {
        val contentTypes = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            </Types>
        """.trimIndent()

        val rootRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
            </Relationships>
        """.trimIndent()

        val docRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>
        """.trimIndent()

        val body = StringBuilder()
        body.append(docxParagraph(doc.title, bold = true, fontSizeHalfPts = 32))
        body.append(docxParagraph("Carpeta: ${doc.folder} • Páginas: ${doc.pages.size}", bold = false, fontSizeHalfPts = 20))
        body.append(docxParagraph("", bold = false, fontSizeHalfPts = 20))

        doc.pages.forEachIndexed { idx, page ->
            if (idx > 0) {
                body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n")
            }
            body.append(docxParagraph("Página ${idx + 1}", bold = true, fontSizeHalfPts = 24))
            val text = effectiveText(page)
            if (text.isBlank()) {
                body.append(docxParagraph("(Sin texto OCR extraído)", bold = false, fontSizeHalfPts = 22))
            } else {
                text.split('\n').forEach { line ->
                    body.append(docxParagraph(line, bold = false, fontSizeHalfPts = 22))
                }
            }

            val fields = page.ocrResult?.structuredFields.orEmpty()
            if (fields.isNotEmpty()) {
                body.append(docxParagraph("Datos detectados:", bold = true, fontSizeHalfPts = 22))
                fields.forEach { f ->
                    body.append(docxParagraph("• ${f.label}: ${f.value}", bold = false, fontSizeHalfPts = 20))
                }
            }

            val tables = page.ocrResult?.tables.orEmpty()
            for (table in tables) {
                body.append(docxTable(table))
                body.append(docxParagraph("", bold = false, fontSizeHalfPts = 20))
            }
        }

        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                $body
                <w:sectPr/>
              </w:body>
            </w:document>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            putZipText(zip, "[Content_Types].xml", contentTypes)
            putZipText(zip, "_rels/.rels", rootRels)
            putZipText(zip, "word/_rels/document.xml.rels", docRels)
            putZipText(zip, "word/document.xml", documentXml)
        }
    }

    private fun docxParagraph(text: String, bold: Boolean, fontSizeHalfPts: Int): String {
        val escaped = escapeXml(text)
        val bTag = if (bold) "<w:b/>" else ""
        return "<w:p><w:r><w:rPr>$bTag<w:sz w:val=\"$fontSizeHalfPts\"/></w:rPr>" +
            "<w:t xml:space=\"preserve\">$escaped</w:t></w:r></w:p>\n"
    }

    private fun docxTable(table: OcrTable): String {
        val cols = table.colCount.coerceAtLeast(1)
        val sb = StringBuilder()
        sb.append(
            "<w:tbl><w:tblPr><w:tblBorders>" +
                "<w:top w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>" +
                "<w:left w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>" +
                "<w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>" +
                "<w:right w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>" +
                "<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>" +
                "<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>" +
                "</w:tblBorders></w:tblPr>"
        )
        for (row in table.rows) {
            sb.append("<w:tr>")
            for (c in 0 until cols) {
                val cellVal = row.getOrElse(c) { "" }
                sb.append("<w:tc>")
                sb.append(docxParagraph(cellVal, bold = false, fontSizeHalfPts = 20))
                sb.append("</w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>\n")
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // PPTX (OOXML nativo: 1 diapositiva por página escaneada con imagen + notas)
    // -------------------------------------------------------------------------

    private fun writePptx(doc: ScannedDocument, outFile: File) {
        val slideW = 12192000L // 13.333 in (16:9 widescreen)
        val slideH = 6858000L  // 7.5 in
        val pad = 342900L

        val contentTypes = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n")
            append("  <Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>\n")
            append("  <Default Extension=\"xml\" ContentType=\"application/xml\"/>\n")
            append("  <Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>\n")
            append("  <Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>\n")
            append("  <Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>\n")
            append("  <Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>\n")
            append("  <Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>\n")
            doc.pages.indices.forEach { idx ->
                append("  <Override PartName=\"/ppt/slides/slide${idx + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>\n")
            }
            append("</Types>")
        }

        val rootRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
            </Relationships>
        """.trimIndent()

        val presRels = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
            append("  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>\n")
            doc.pages.indices.forEach { idx ->
                append("  <Relationship Id=\"rId${idx + 2}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide${idx + 1}.xml\"/>\n")
            }
            append("</Relationships>")
        }

        val presXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">\n")
            append("  <p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>\n")
            append("  <p:sldIdLst>\n")
            doc.pages.indices.forEach { idx ->
                append("    <p:sldId id=\"${256 + idx}\" r:id=\"rId${idx + 2}\"/>\n")
            }
            append("  </p:sldIdLst>\n")
            append("  <p:sldSz cx=\"$slideW\" cy=\"$slideH\"/>\n")
            append("  <p:notesSz cx=\"6858000\" cy=\"9144000\"/>\n")
            append("</p:presentation>")
        }

        val slideMasterXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
              <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
              <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
              <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
            </p:sldMaster>
        """.trimIndent()

        val slideMasterRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
            </Relationships>
        """.trimIndent()

        val slideLayoutXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank" preserve="1">
              <p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
            </p:sldLayout>
        """.trimIndent()

        val slideLayoutRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
            </Relationships>
        """.trimIndent()

        val themeXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="PapiroTheme">
              <a:themeElements>
                <a:clrScheme name="Office">
                  <a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1>
                  <a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>
                  <a:dk2><a:srgbClr val="1F497D"/></a:dk2>
                  <a:lt2><a:srgbClr val="EEECE1"/></a:lt2>
                  <a:accent1><a:srgbClr val="0284C7"/></a:accent1>
                  <a:accent2><a:srgbClr val="0EA5E9"/></a:accent2>
                  <a:accent3><a:srgbClr val="10B981"/></a:accent3>
                  <a:accent4><a:srgbClr val="F59E0B"/></a:accent4>
                  <a:accent5><a:srgbClr val="6366F1"/></a:accent5>
                  <a:accent6><a:srgbClr val="EC4899"/></a:accent6>
                  <a:hlink><a:srgbClr val="0000FF"/></a:hlink>
                  <a:folHlink><a:srgbClr val="800080"/></a:folHlink>
                </a:clrScheme>
                <a:fontScheme name="Office"><a:majorFont><a:latin typeface="Calibri"/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/></a:minorFont></a:fontScheme>
                <a:fmtScheme name="Office"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>
              </a:themeElements>
            </a:theme>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            putZipText(zip, "[Content_Types].xml", contentTypes)
            putZipText(zip, "_rels/.rels", rootRels)
            putZipText(zip, "ppt/_rels/presentation.xml.rels", presRels)
            putZipText(zip, "ppt/presentation.xml", presXml)
            putZipText(zip, "ppt/slideMasters/slideMaster1.xml", slideMasterXml)
            putZipText(zip, "ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRels)
            putZipText(zip, "ppt/slideLayouts/slideLayout1.xml", slideLayoutXml)
            putZipText(zip, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRels)
            putZipText(zip, "ppt/theme/theme1.xml", themeXml)

            doc.pages.forEachIndexed { idx, page ->
                val slideNum = idx + 1
                val imgName = "image$slideNum.jpg"
                val bmp = ImageUtils.loadUprightBitmap(File(page.processedImagePath), maxDimension = 1800)
                val imgW = bmp?.width ?: 1200
                val imgH = bmp?.height ?: 1600
                val jpegBytes = if (bmp != null) {
                    ByteArrayOutputStream().use { bos ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 88, bos)
                        bmp.recycle()
                        bos.toByteArray()
                    }
                } else {
                    ByteArray(0)
                }

                if (jpegBytes.isNotEmpty()) {
                    zip.putNextEntry(ZipEntry("ppt/media/$imgName"))
                    zip.write(jpegBytes)
                    zip.closeEntry()
                }

                val hasText = effectiveText(page).isNotBlank()
                val availW = if (hasText) (slideW * 0.62).roundToLong() else (slideW - pad * 2)
                val availH = slideH - pad * 2
                val scale = min(availW.toDouble() / imgW.coerceAtLeast(1), availH.toDouble() / imgH.coerceAtLeast(1))
                val drawW = (imgW * scale).roundToLong().coerceAtLeast(100000L)
                val drawH = (imgH * scale).roundToLong().coerceAtLeast(100000L)
                val picX = if (hasText) pad else (slideW - drawW) / 2L
                val picY = (slideH - drawH) / 2L

                val slideRels = buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                    append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
                    append("  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>\n")
                    if (jpegBytes.isNotEmpty()) {
                        append("  <Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/$imgName\"/>\n")
                    }
                    append("</Relationships>")
                }

                val ocrParagraphs = if (hasText) {
                    effectiveText(page).lines().take(28).joinToString("\n") { line ->
                        "<a:p><a:r><a:rPr lang=\"es-ES\" sz=\"1200\"/><a:t>${escapeXml(line)}</a:t></a:r></a:p>"
                    }
                } else {
                    ""
                }

                val textBoxXml = if (hasText) {
                    val txX = pad + availW + 220000L
                    val txW = slideW - txX - pad
                    """
                      <p:sp>
                        <p:nvSpPr><p:cNvPr id="3" name="OCRText"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
                        <p:spPr><a:xfrm><a:off x="$txX" y="$pad"/><a:ext cx="$txW" cy="${slideH - pad * 2}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
                        <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/>$ocrParagraphs</p:txBody>
                      </p:sp>
                    """.trimIndent()
                } else {
                    ""
                }

                val picXml = if (jpegBytes.isNotEmpty()) {
                    """
                      <p:pic>
                        <p:nvPicPr><p:cNvPr id="2" name="Scan$slideNum"/><p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>
                        <p:blipFill><a:blip r:embed="rId2"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>
                        <p:spPr><a:xfrm><a:off x="$picX" y="$picY"/><a:ext cx="$drawW" cy="$drawH"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
                      </p:pic>
                    """.trimIndent()
                } else {
                    ""
                }

                val slideXml = """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                      <p:cSld>
                        <p:spTree>
                          <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                          <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
                          $picXml
                          $textBoxXml
                        </p:spTree>
                      </p:cSld>
                    </p:sld>
                """.trimIndent()

                putZipText(zip, "ppt/slides/_rels/slide$slideNum.xml.rels", slideRels)
                putZipText(zip, "ppt/slides/slide$slideNum.xml", slideXml)
            }
        }
    }

    // -------------------------------------------------------------------------
    // CSV (RFC 4180 + BOM UTF-8)
    // -------------------------------------------------------------------------

    private fun writeCsv(doc: ScannedDocument, outFile: File) {
        val sb = StringBuilder()
        sb.append('\uFEFF')

        val allTables = doc.pages.flatMapIndexed { pIdx, p ->
            p.ocrResult?.tables.orEmpty().map { pIdx + 1 to it }
        }
        val allFields = doc.pages.flatMapIndexed { pIdx, p ->
            p.ocrResult?.structuredFields.orEmpty().map { pIdx + 1 to it }
        }

        if (allTables.isNotEmpty()) {
            allTables.forEachIndexed { tIdx, (pageNum, table) ->
                if (allTables.size > 1) {
                    sb.appendLine(csvRow(listOf("Tabla ${tIdx + 1} (Página $pageNum)")))
                }
                table.rows.forEach { row ->
                    sb.appendLine(csvRow(row))
                }
                if (tIdx < allTables.lastIndex) sb.appendLine()
            }
            if (allFields.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine(csvRow(listOf("Página", "Campo", "Valor")))
                allFields.forEach { (pageNum, f) ->
                    sb.appendLine(csvRow(listOf(pageNum.toString(), f.label, f.value)))
                }
            }
        } else if (allFields.isNotEmpty()) {
            sb.appendLine(csvRow(listOf("Página", "Tipo", "Campo", "Valor")))
            allFields.forEach { (pageNum, f) ->
                sb.appendLine(csvRow(listOf(pageNum.toString(), f.type.name, f.label, f.value)))
            }
        } else {
            sb.appendLine(csvRow(listOf("Página", "Línea", "Texto OCR")))
            doc.pages.forEachIndexed { pIdx, page ->
                val lines = effectiveText(page).lines().filter { it.isNotBlank() }
                if (lines.isEmpty()) {
                    sb.appendLine(csvRow(listOf((pIdx + 1).toString(), "1", "")))
                } else {
                    lines.forEachIndexed { lIdx, line ->
                        sb.appendLine(csvRow(listOf((pIdx + 1).toString(), (lIdx + 1).toString(), line)))
                    }
                }
            }
        }

        outFile.writeText(sb.toString(), Charsets.UTF_8)
    }

    private fun csvRow(cells: List<String>): String =
        cells.joinToString(",") { cell ->
            val escaped = cell.replace("\"", "\"\"")
            "\"$escaped\""
        }

    // -------------------------------------------------------------------------
    // XLSX (OOXML nativo con hojas Tablas / Datos / Texto OCR)
    // -------------------------------------------------------------------------

    private fun writeXlsx(doc: ScannedDocument, outFile: File) {
        val sheets = buildXlsxSheets(doc)

        val contentTypes = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n")
            append("  <Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>\n")
            append("  <Default Extension=\"xml\" ContentType=\"application/xml\"/>\n")
            append("  <Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>\n")
            append("  <Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>\n")
            sheets.indices.forEach { idx ->
                append("  <Override PartName=\"/xl/worksheets/sheet${idx + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>\n")
            }
            append("</Types>")
        }

        val rootRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            </Relationships>
        """.trimIndent()

        val wbRels = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
            sheets.indices.forEach { idx ->
                append("  <Relationship Id=\"rId${idx + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${idx + 1}.xml\"/>\n")
            }
            append("  <Relationship Id=\"rId${sheets.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>\n")
            append("</Relationships>")
        }

        val workbookXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">\n")
            append("  <sheets>\n")
            sheets.forEachIndexed { idx, sheet ->
                append("    <sheet name=\"${escapeXml(sheet.name)}\" sheetId=\"${idx + 1}\" r:id=\"rId${idx + 1}\"/>\n")
            }
            append("  </sheets>\n")
            append("</workbook>")
        }

        val stylesXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
              <fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
              <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
              <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
              <cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs>
            </styleSheet>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            putZipText(zip, "[Content_Types].xml", contentTypes)
            putZipText(zip, "_rels/.rels", rootRels)
            putZipText(zip, "xl/_rels/workbook.xml.rels", wbRels)
            putZipText(zip, "xl/workbook.xml", workbookXml)
            putZipText(zip, "xl/styles.xml", stylesXml)
            sheets.forEachIndexed { idx, sheet ->
                putZipText(zip, "xl/worksheets/sheet${idx + 1}.xml", buildWorksheetXml(sheet.rows))
            }
        }
    }

    private data class XlsxSheet(val name: String, val rows: List<List<String>>)

    private fun buildXlsxSheets(doc: ScannedDocument): List<XlsxSheet> {
        val sheets = mutableListOf<XlsxSheet>()

        val tableRows = mutableListOf<List<String>>()
        doc.pages.forEachIndexed { pIdx, page ->
            val tables = page.ocrResult?.tables.orEmpty()
            tables.forEachIndexed { tIdx, table ->
                tableRows += listOf("Página ${pIdx + 1} - Tabla ${tIdx + 1}")
                tableRows.addAll(table.rows)
                tableRows.add(emptyList())
            }
        }
        if (tableRows.isNotEmpty()) {
            sheets += XlsxSheet("Tablas", tableRows)
        }

        val fieldRows = mutableListOf<List<String>>()
        val fields: List<Pair<Int, StructuredField>> = doc.pages.flatMapIndexed { pIdx, p ->
            p.ocrResult?.structuredFields.orEmpty().map { pIdx + 1 to it }
        }
        if (fields.isNotEmpty()) {
            fieldRows += listOf("Página", "Tipo", "Campo", "Valor")
            fields.forEach { (pNum, f) ->
                fieldRows += listOf(pNum.toString(), f.type.label, f.label, f.value)
            }
            sheets += XlsxSheet("Datos", fieldRows)
        }

        val textRows = mutableListOf<List<String>>()
        textRows += listOf("Página", "Línea", "Texto OCR")
        doc.pages.forEachIndexed { pIdx, page ->
            val lines = effectiveText(page).lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) {
                textRows += listOf((pIdx + 1).toString(), "1", "")
            } else {
                lines.forEachIndexed { lIdx, line ->
                    textRows += listOf((pIdx + 1).toString(), (lIdx + 1).toString(), line)
                }
            }
        }
        sheets += XlsxSheet("Texto_OCR", textRows)

        return sheets
    }

    private fun buildWorksheetXml(rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">\n")
        sb.append("  <sheetData>\n")
        rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            sb.append("    <row r=\"$rowNum\">")
            row.forEachIndexed { cIdx, rawVal ->
                val ref = "${xlsxColName(cIdx)}$rowNum"
                val clean = escapeXml(rawVal)
                sb.append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$clean</t></is></c>")
            }
            sb.append("</row>\n")
        }
        sb.append("  </sheetData>\n")
        sb.append("</worksheet>")
        return sb.toString()
    }

    private fun xlsxColName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A' + (n % 26)))
            n = (n / 26) - 1
        }
        return sb.reverse().toString()
    }

    // -------------------------------------------------------------------------
    // Helpers comunes
    // -------------------------------------------------------------------------

    private fun effectiveText(page: ScannedPage): String =
        page.ocrResult?.fullText?.takeIf { it.isNotBlank() } ?: page.ocrText

    private fun putZipText(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val code = ch.code
            val validXmlChar = code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (!validXmlChar) continue
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
