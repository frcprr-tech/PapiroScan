package com.papiroscan.app.core.ocr

import kotlinx.serialization.Serializable

@Serializable
enum class OcrEngineMode(val label: String) {
    AUTO("Auto (PaddleOCR / Offline)"),
    PADDLE_ONNX("PaddleOCR ONNX"),
    MLKIT_OFFLINE("Motor Offline Integrado")
}

@Serializable
data class OcrLineBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float = 0.90f,
    val isHandwrittenSuspect: Boolean = false
)

@Serializable
data class OcrTable(
    val id: String,
    val rows: List<List<String>>,
    val hasGridLines: Boolean = false
) {
    val rowCount: Int get() = rows.size
    val colCount: Int get() = rows.maxOfOrNull { it.size } ?: 0
}

@Serializable
enum class StructuredFieldType(val label: String) {
    DATE("Fecha"),
    AMOUNT("Monto / Total"),
    INVOICE_NUMBER("Factura / Ref."),
    IBAN_ACCOUNT("IBAN / Cuenta"),
    TAX_ID("NIT / RFC / NIF"),
    EMAIL("Correo"),
    PHONE("Teléfono"),
    URL("Enlace")
}

@Serializable
data class StructuredField(
    val type: StructuredFieldType,
    val label: String,
    val value: String
)

@Serializable
data class OcrPageResult(
    val fullText: String,
    val lines: List<OcrLineBox> = emptyList(),
    val tables: List<OcrTable> = emptyList(),
    val structuredFields: List<StructuredField> = emptyList(),
    val detectedLanguage: String = "und",
    val engineUsed: String = "",
    val hasHandwritingDetected: Boolean = false,
    val processedAt: Long = 0L
)

data class PaddleModelStatus(
    val hasDetModel: Boolean,
    val hasRecModel: Boolean,
    val hasDictFile: Boolean
) {
    val isReady: Boolean get() = hasDetModel && hasRecModel && hasDictFile
}
