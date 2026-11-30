package com.papiroscan.app.core.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.papiroscan.app.core.cv.ImageUtils
import com.papiroscan.app.core.data.ScannedDocument
import com.papiroscan.app.core.data.ScannedPage
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class PdfProtectionOptions(
    val userPassword: String,
    val ownerPassword: String = userPassword,
    val allowPrint: Boolean = true,
    val allowCopyText: Boolean = false
)

object PdfSecurityAndArchiveExporter {

    fun exportPdfA(
        context: Context,
        exportsDir: File,
        doc: ScannedDocument,
        pageProvider: (ScannedPage) -> File = { File(it.processedImagePath) }
    ): List<Uri> {
        if (!exportsDir.exists()) exportsDir.mkdirs()
        val safeName = sanitizeFileName(doc.title)
        val outFile = File(exportsDir, "${safeName}_PDFA_${System.currentTimeMillis()}.pdf")

        val pdDoc = PDDocument()
        try {
            pdDoc.documentInformation.apply {
                title = doc.title
                creator = "PapiroScan"
                producer = "PapiroScan PDF/A-2b"
            }

            // PDF/A requiere fuentes incrustadas (sin fuentes estándar sin incrustar)
            val embeddedFont = loadSystemTtfFont(pdDoc)

            for (page in doc.pages) {
                val imgFile = pageProvider(page)
                val bmp = ImageUtils.loadUprightBitmap(imgFile, maxDimension = PdfQuality.MAX_SIDE) ?: continue
                try {
                    val pageW = 595f
                    val pageH = (pageW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat())
                        .coerceIn(260f, 1250f)

                    val pdPage = PDPage(PDRectangle(pageW, pageH))
                    pdDoc.addPage(pdPage)

                    val pdImage = JPEGFactory.createFromImage(pdDoc, bmp, PdfQuality.JPEG_QUALITY)
                    PDPageContentStream(pdDoc, pdPage).use { cs ->
                        cs.drawImage(pdImage, 0f, 0f, pageW, pageH)
                        if (embeddedFont != null) {
                            drawInvisibleOcrLayer(cs, embeddedFont, page, pageW, pageH)
                        }
                    }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            attachPdfA2bMetadataAndIntent(pdDoc, doc.title)

            FileOutputStream(outFile).use { fos ->
                pdDoc.save(fos)
            }
        } finally {
            runCatching { pdDoc.close() }
        }

        val authority = "${context.packageName}.fileprovider"
        return listOf(FileProvider.getUriForFile(context, authority, outFile))
    }

    fun exportEncryptedPdf(
        context: Context,
        exportsDir: File,
        doc: ScannedDocument,
        options: PdfProtectionOptions,
        pageProvider: (ScannedPage) -> File = { File(it.processedImagePath) }
    ): List<Uri> {
        require(options.userPassword.isNotBlank()) { "La contraseña del PDF no puede estar vacía" }
        if (!exportsDir.exists()) exportsDir.mkdirs()
        val safeName = sanitizeFileName(doc.title)
        val outFile = File(exportsDir, "${safeName}_Protegido_${System.currentTimeMillis()}.pdf")

        val pdDoc = PDDocument()
        try {
            pdDoc.documentInformation.apply {
                title = doc.title
                creator = "PapiroScan"
                producer = "PapiroScan Security"
            }

            val ocrFont: PDFont = loadSystemTtfFont(pdDoc) ?: PDType1Font.HELVETICA

            for (page in doc.pages) {
                val imgFile = pageProvider(page)
                val bmp = ImageUtils.loadUprightBitmap(imgFile, maxDimension = PdfQuality.MAX_SIDE) ?: continue
                try {
                    val pageW = 595f
                    val pageH = (pageW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat())
                        .coerceIn(260f, 1250f)

                    val pdPage = PDPage(PDRectangle(pageW, pageH))
                    pdDoc.addPage(pdPage)

                    val pdImage = JPEGFactory.createFromImage(pdDoc, bmp, PdfQuality.JPEG_QUALITY)
                    PDPageContentStream(pdDoc, pdPage).use { cs ->
                        cs.drawImage(pdImage, 0f, 0f, pageW, pageH)
                        drawInvisibleOcrLayer(cs, ocrFont, page, pageW, pageH)
                    }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            val permissions = AccessPermission().apply {
                setCanPrint(options.allowPrint)
                setCanExtractContent(options.allowCopyText)
                setCanExtractForAccessibility(true)
                setCanModify(false)
                setCanAssembleDocument(false)
                setCanFillInForm(false)
                setCanModifyAnnotations(false)
            }

            val ownerPwd = options.ownerPassword.ifBlank { options.userPassword }
            val policy = StandardProtectionPolicy(ownerPwd, options.userPassword, permissions)
            policy.setEncryptionKeyLength(128)
            policy.setPreferAES(true)
            pdDoc.protect(policy)

            FileOutputStream(outFile).use { fos ->
                pdDoc.save(fos)
            }
        } finally {
            runCatching { pdDoc.close() }
        }

        val authority = "${context.packageName}.fileprovider"
        return listOf(FileProvider.getUriForFile(context, authority, outFile))
    }

    private fun attachPdfA2bMetadataAndIntent(pdDoc: PDDocument, title: String) {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val nowIso = isoFmt.format(Date())
        val escapedTitle = escapeXml(title)

        val xmpPacket = """
            <?xpacket begin="" id="W5M0MpCehiHzreSzNTczkc9d"?>
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                    xmlns:pdfaid="http://www.aiim.org/pdfa/ns/id/"
                    xmlns:dc="http://purl.org/dc/elements/1.1/"
                    xmlns:pdf="http://ns.adobe.com/pdf/1.3/"
                    xmlns:xmp="http://ns.adobe.com/xap/1.0/">
                  <pdfaid:part>2</pdfaid:part>
                  <pdfaid:conformance>B</pdfaid:conformance>
                  <dc:title>
                    <rdf:Alt>
                      <rdf:li xml:lang="x-default">$escapedTitle</rdf:li>
                    </rdf:Alt>
                  </dc:title>
                  <pdf:Producer>PapiroScan PDF/A-2b</pdf:Producer>
                  <xmp:CreatorTool>PapiroScan</xmp:CreatorTool>
                  <xmp:CreateDate>$nowIso</xmp:CreateDate>
                  <xmp:ModifyDate>$nowIso</xmp:ModifyDate>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
            <?xpacket end="w"?>
        """.trimIndent()

        val metadata = PDMetadata(pdDoc)
        metadata.importXMPMetadata(xmpPacket.toByteArray(Charsets.UTF_8))

        val catalog = pdDoc.documentCatalog
        catalog.metadata = metadata
        catalog.language = "es"

        val markInfo = COSDictionary().apply {
            setBoolean(COSName.getPDFName("Marked"), true)
        }
        catalog.cosObject.setItem(COSName.MARK_INFO, markInfo)

        val outputIntent = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.OUTPUT_INTENT)
            setItem(COSName.S, COSName.GTS_PDFA1)
            setString(COSName.OUTPUT_CONDITION_IDENTIFIER, "sRGB IEC61966-2.1")
            setString(COSName.INFO, "sRGB IEC61966-2.1")
            setString(COSName.REGISTRY_NAME, "http://www.color.org")
        }
        val intents = COSArray().apply { add(outputIntent) }
        catalog.cosObject.setItem(COSName.OUTPUT_INTENTS, intents)
    }

    private fun loadSystemTtfFont(pdDoc: PDDocument): PDFont? {
        val candidates = listOf(
            "/system/fonts/Roboto-Regular.ttf",
            "/system/fonts/NotoSans-Regular.ttf",
            "/system/fonts/DroidSans.ttf"
        )
        val fontFile = candidates.map(::File).firstOrNull { it.exists() && it.canRead() }
            ?: return null
        return runCatching { PDType0Font.load(pdDoc, fontFile) }.getOrNull()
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

        val fallbackText = page.ocrResult?.fullText?.takeIf { it.isNotBlank() } ?: page.ocrText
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
            val encodable = runCatching {
                font.encode(ch.toString())
                true
            }.getOrDefault(false)
            sb.append(if (encodable) ch else ' ')
        }
        return sb.toString().trim()
    }

    private fun sanitizeFileName(title: String): String =
        title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "documento" }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
