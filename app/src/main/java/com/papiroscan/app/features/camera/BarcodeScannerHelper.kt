package com.papiroscan.app.features.camera

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

data class DetectedBarcode(
    val rawValue: String,
    val formatLabel: String,
    val isUrl: Boolean
)

class BarcodeScannerHelper {
    // Se crea solo cuando de verdad se lee un código (modo QR), y si ML Kit falla no tumba la cámara.
    private var scanner: com.google.mlkit.vision.barcode.BarcodeScanner? = null
    private var unavailable = false

    private fun scannerOrNull(): com.google.mlkit.vision.barcode.BarcodeScanner? {
        if (scanner == null && !unavailable) {
            scanner = runCatching { BarcodeScanning.getClient() }
                .onFailure { unavailable = true; android.util.Log.e("Barcode", "Lector de códigos no disponible", it) }
                .getOrNull()
        }
        return scanner
    }

    fun scanBitmap(bitmap: Bitmap, onResult: (DetectedBarcode?) -> Unit) {
        val client = scannerOrNull() ?: run { onResult(null); return }
        val image = InputImage.fromBitmap(bitmap, 0)
        client.process(image)
            .addOnSuccessListener { barcodes ->
                val first = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                if (first != null) {
                    val value = first.rawValue.orEmpty()
                    onResult(
                        DetectedBarcode(
                            rawValue = value,
                            formatLabel = formatName(first.format),
                            isUrl = first.valueType == Barcode.TYPE_URL ||
                                value.startsWith("http://") ||
                                value.startsWith("https://")
                        )
                    )
                } else {
                    onResult(null)
                }
            }
            .addOnFailureListener { onResult(null) }
    }

    fun close() {
        runCatching { scanner?.close() }
        scanner = null
    }

    private fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_QR_CODE -> "QR"
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_EAN_8 -> "EAN-8"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_CODE_128 -> "Code 128"
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_DATA_MATRIX -> "DataMatrix"
        else -> "Código"
    }
}
