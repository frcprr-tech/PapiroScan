package com.papiroscan.app.core.data

import com.papiroscan.app.core.cv.FilterPreset
import com.papiroscan.app.core.cv.ImageAdjustments
import com.papiroscan.app.core.cv.NormalizedQuad
import com.papiroscan.app.core.ocr.OcrPageResult
import kotlinx.serialization.Serializable

@Serializable
data class ScannedPage(
    val id: String,
    val rawImagePath: String,
    val processedImagePath: String,
    val quad: NormalizedQuad,
    val filterPreset: FilterPreset = FilterPreset.ORIGINAL,
    val adjustments: ImageAdjustments = ImageAdjustments(),
    val bookTopBow: Float = 0f,
    val bookBottomBow: Float = 0f,
    val autoDeskew: Boolean = false,
    val annotations: List<AnnotationElement> = emptyList(),
    val ocrText: String = "",
    val ocrResult: OcrPageResult? = null,
    val perceptualHash: String = ""
) {
    val effectiveOcrText: String
        get() = ocrResult?.fullText?.takeIf { it.isNotBlank() } ?: ocrText
}

@Serializable
data class ScannedDocument(
    val id: String,
    val title: String,
    val folder: String = "General",
    val tags: List<String> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long,
    val isFavorite: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val isVaultLocked: Boolean = false,
    val watermark: WatermarkConfig? = null,
    val pages: List<ScannedPage> = emptyList()
) {
    val hasOcrContent: Boolean
        get() = pages.any { it.effectiveOcrText.isNotBlank() || it.ocrResult != null }
}

@Serializable
data class SignatureVectorPoint(
    val x: Float,
    val y: Float
)

@Serializable
data class SignatureVectorStroke(
    val points: List<SignatureVectorPoint>,
    val colorArgb: Int,
    val widthNorm: Float
)

@Serializable
data class SavedSignature(
    val id: String,
    val name: String,
    val imagePath: String,
    val createdAt: Long,
    val vectorStrokes: List<SignatureVectorStroke> = emptyList(),
    val tintColorArgb: Long? = null
)

@Serializable
data class VaultIndex(
    val documents: List<ScannedDocument> = emptyList(),
    val signatures: List<SavedSignature> = emptyList()
)

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF Multipágina"),
    COMPACT_PDF("pdf", "application/pdf", "PDF Compacto (Ligero)"),
    SEARCHABLE_PDF("pdf", "application/pdf", "PDF Buscable (OCR)"),
    PDFA("pdf", "application/pdf", "PDF/A Archivo Largo Plazo"),
    ENCRYPTED_PDF("pdf", "application/pdf", "PDF Protegido (Contraseña)"),
    JPG("jpg", "image/jpeg", "Imágenes JPG"),
    PNG("png", "image/png", "Imágenes PNG"),
    WEBP("webp", "image/webp", "Imágenes WEBP"),
    TXT("txt", "text/plain", "Texto plano (.txt)"),
    RTF("rtf", "application/rtf", "Documento RTF (.rtf)"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word (.docx)"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel (.xlsx)"),
    PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "PowerPoint (.pptx)"),
    CSV("csv", "text/csv", "Tabla CSV (.csv)")
}

enum class LibraryTab(val label: String) {
    ALL("Todos"),
    FAVORITES("Favoritos"),
    DRAFTS("Borradores"),
    VAULT("Segura"),
    TRASH("Papelera")
}

data class DraftPage(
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
)
