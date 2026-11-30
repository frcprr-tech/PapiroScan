package com.papiroscan.app.core.ai

import android.graphics.Bitmap
import android.graphics.Color
import com.papiroscan.app.core.data.ScannedDocument
import com.papiroscan.app.core.ocr.StructuredFieldType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class DocumentCategory(val displayName: String, val defaultFolder: String) {
    INVOICE("Factura / Cuenta", "Facturas"),
    RECEIPT("Recibo / Ticket", "Facturas"),
    ID_DOCUMENT("Cédula / Identificación", "Identidad"),
    LEGAL("Contrato / Legal", "Legal"),
    FINANCE("Bancario / Finanzas", "Finanzas"),
    HEALTH("Salud / Médico", "Salud"),
    STUDY("Estudios / Apuntes", "Estudios"),
    GENERAL("Documento General", "General")
}

data class SmartMetadataSuggestion(
    val category: DocumentCategory,
    val suggestedTitle: String,
    val suggestedFolder: String,
    val suggestedTags: List<String>,
    val confidence: Float,
    /** Tipo corto para nombres ("Factura", "Recibo"…). */
    val typeLabel: String = "",
    /** Quien emite el documento, si se encontró. */
    val entity: String = ""
)

data class DocumentSummaryResult(
    val keyPoints: List<String>,
    val keywords: List<String>,
    val wordCount: Int,
    val estimatedReadMinutes: Int
)

data class DuplicatePair(
    val docAId: String,
    val docBId: String,
    val docATitle: String,
    val docBTitle: String,
    val similarityPercent: Int,
    val reason: String
)

data class VaultAnalytics(
    val totalDocs: Int,
    val totalPages: Int,
    val ocrIndexedDocs: Int,
    val vaultLockedDocs: Int,
    val favoriteDocs: Int,
    val trashedDocs: Int,
    val storageBytes: Long,
    val duplicates: List<DuplicatePair>
)

object LocalDocumentIntelligence {

    private val stopWords = setOf(
        "de", "la", "que", "el", "en", "y", "a", "los", "del", "se", "las", "por", "un",
        "para", "con", "no", "una", "su", "al", "lo", "como", "más", "pero", "sus", "le",
        "ya", "o", "este", "sí", "porque", "esta", "entre", "cuando", "muy", "sin", "sobre",
        "también", "me", "hasta", "hay", "donde", "quien", "desde", "todo", "nos", "durante",
        "uno", "ni", "contra", "ese", "eso", "mí", "qué", "otro", "él", "son", "fue", "es",
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have",
        "has", "not", "but", "you", "your", "all", "can", "will", "one", "out", "into"
    )

    private val categoryKeywords: Map<DocumentCategory, List<String>> = mapOf(
        DocumentCategory.INVOICE to listOf(
            "factura", "invoice", "subtotal", "iva", "impuesto", "nit", "rfc", "rut",
            "total a pagar", "valor total", "cuenta de cobro", "orden de compra", "vencimiento", "dian"
        ),
        DocumentCategory.RECEIPT to listOf(
            "recibo", "ticket", "tirilla", "cambio", "efectivo", "caja", "cajero", "pos",
            "propina", "consumo", "comprobante de venta", "gracias por su compra"
        ),
        DocumentCategory.ID_DOCUMENT to listOf(
            "cédula", "cedula", "ciudadanía", "ciudadania", "identificación", "identificacion",
            "pasaporte", "licencia", "nacionalidad", "fecha de nacimiento", "estatura", "rh",
            "lugar de expedición", "registraduría", "registraduria", "nuip", "apellidos", "nombres"
        ),
        DocumentCategory.LEGAL to listOf(
            "contrato", "cláusula", "clausula", "arrendamiento", "otorgante", "compareciente",
            "notaría", "notaria", "testigo", "acuerdo", "parágrafo", "obligaciones", "vigencia",
            "terminación", "firma", "representante legal", "poder"
        ),
        DocumentCategory.FINANCE to listOf(
            "banco", "extracto", "cuenta bancaria", "iban", "ahorros", "corriente",
            "transferencia", "consignación", "saldo", "movimiento", "tarjeta", "crédito", "cuota"
        ),
        DocumentCategory.HEALTH to listOf(
            "fórmula", "formula", "paciente", "diagnóstico", "diagnostico", "eps", "ips",
            "historia clínica", "laboratorio", "examen", "dosis", "medicamento", "médico",
            "consulta", "receta médica", "salud"
        ),
        DocumentCategory.STUDY to listOf(
            "universidad", "colegio", "curso", "capítulo", "capitulo", "resumen", "parcial",
            "taller", "ejercicio", "bibliografía", "profesor", "estudiante", "materia", "clase"
        )
    )

    fun classifyAndSuggestMetadata(doc: ScannedDocument): SmartMetadataSuggestion {
        val fullText = doc.pages.joinToString("\n") { it.effectiveOcrText }.trim()
        val lower = fullText.lowercase(Locale.getDefault())
        val fields = doc.pages.flatMap { it.ocrResult?.structuredFields.orEmpty() }

        val scores = HashMap<DocumentCategory, Int>()
        for ((cat, terms) in categoryKeywords) {
            var score = 0
            for (term in terms) {
                if (lower.contains(term)) {
                    score += if (term.contains(' ')) 3 else 2
                }
            }
            scores[cat] = score
        }

        if (fields.any { it.type == StructuredFieldType.INVOICE_NUMBER }) {
            scores[DocumentCategory.INVOICE] = (scores[DocumentCategory.INVOICE] ?: 0) + 4
        }
        if (fields.any { it.type == StructuredFieldType.IBAN_ACCOUNT }) {
            scores[DocumentCategory.FINANCE] = (scores[DocumentCategory.FINANCE] ?: 0) + 4
        }
        if (fields.any { it.type == StructuredFieldType.AMOUNT }) {
            scores[DocumentCategory.INVOICE] = (scores[DocumentCategory.INVOICE] ?: 0) + 1
            scores[DocumentCategory.RECEIPT] = (scores[DocumentCategory.RECEIPT] ?: 0) + 1
        }

        val bestEntry = scores.maxByOrNull { it.value }
        val bestCategory = if (bestEntry != null && bestEntry.value >= 2) {
            bestEntry.key
        } else {
            DocumentCategory.GENERAL
        }
        val confidence = if (bestEntry == null || bestEntry.value == 0) {
            0.35f
        } else {
            (bestEntry.value / 10f).coerceIn(0.45f, 0.98f)
        }

        val datePart = fields.firstOrNull { it.type == StructuredFieldType.DATE }?.value
            ?: SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(doc.createdAt))

        val entityLine = fullText.lines()
            .map { it.trim() }
            .firstOrNull { line ->
                line.length in 4..36 &&
                    line.any { it.isLetter() } &&
                    !line.lowercase(Locale.getDefault()).startsWith("pág")
            }
            ?.replace(Regex("\\s+"), " ")

        val prefix = when (bestCategory) {
            DocumentCategory.INVOICE -> "Factura"
            DocumentCategory.RECEIPT -> "Recibo"
            DocumentCategory.ID_DOCUMENT -> "Cédula / ID"
            DocumentCategory.LEGAL -> "Contrato"
            DocumentCategory.FINANCE -> "Extracto"
            DocumentCategory.HEALTH -> "Salud"
            DocumentCategory.STUDY -> "Apuntes"
            DocumentCategory.GENERAL -> "Documento"
        }

        val suggestedTitle = buildString {
            append(prefix)
            if (!entityLine.isNullOrBlank() && !entityLine.equals(prefix, ignoreCase = true)) {
                append(" - ")
                append(entityLine.take(26))
            }
            append(" (")
            append(datePart.take(12))
            append(")")
        }

        val tags = linkedSetOf<String>()
        tags += bestCategory.defaultFolder.lowercase(Locale.getDefault())
        when (bestCategory) {
            DocumentCategory.INVOICE -> tags += listOf("factura", "gasto")
            DocumentCategory.RECEIPT -> tags += listOf("recibo", "compra")
            DocumentCategory.ID_DOCUMENT -> tags += listOf("identidad", "documento")
            DocumentCategory.LEGAL -> tags += listOf("legal", "contrato")
            DocumentCategory.FINANCE -> tags += listOf("finanzas", "banco")
            DocumentCategory.HEALTH -> tags += listOf("salud", "medico")
            DocumentCategory.STUDY -> tags += listOf("estudios")
            DocumentCategory.GENERAL -> tags += listOf("escaneo")
        }
        val yearMatch = Regex("""20\d{2}""").find(datePart)
        if (yearMatch != null) tags += yearMatch.value

        return SmartMetadataSuggestion(
            category = bestCategory,
            suggestedTitle = suggestedTitle,
            suggestedFolder = bestCategory.defaultFolder,
            suggestedTags = tags.take(5),
            confidence = confidence,
            typeLabel = prefix,
            entity = entityLine.orEmpty().take(26)
        )
    }

    fun summarizeText(fullText: String, maxSentences: Int = 4): DocumentSummaryResult {
        val clean = fullText.trim()
        if (clean.isBlank()) {
            return DocumentSummaryResult(
                keyPoints = emptyList(),
                keywords = emptyList(),
                wordCount = 0,
                estimatedReadMinutes = 0
            )
        }

        val allTokens = tokenize(clean)
        val wordCount = allTokens.size
        val readMinutes = max(1, (wordCount / 180.0).roundToInt())

        val freq = HashMap<String, Int>()
        for (tok in allTokens) {
            if (tok.length >= 3 && tok !in stopWords) {
                freq[tok] = (freq[tok] ?: 0) + 1
            }
        }
        val maxFreq = (freq.values.maxOrNull() ?: 1).toFloat()
        val keywords = freq.entries
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key }

        val rawSegments = clean
            .split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length >= 18 && it.any { ch -> ch.isLetter() } }
            .distinct()

        if (rawSegments.isEmpty()) {
            return DocumentSummaryResult(
                keyPoints = listOf(clean.take(180)),
                keywords = keywords,
                wordCount = wordCount,
                estimatedReadMinutes = readMinutes
            )
        }

        val scored = rawSegments.mapIndexed { idx, sentence ->
            val tokens = tokenize(sentence)
            val tfScore = if (tokens.isEmpty()) 0f else {
                tokens.sumOf { ((freq[it] ?: 0) / maxFreq).toDouble() }.toFloat() /
                    max(4f, tokens.size.toFloat())
            }
            val posBonus = if (idx < 3) 0.18f else 0f
            val digitBonus = if (sentence.any { it.isDigit() }) 0.10f else 0f
            Triple(idx, sentence, tfScore + posBonus + digitBonus)
        }

        val selected = scored
            .sortedByDescending { it.third }
            .take(maxSentences.coerceIn(1, 6))
            .sortedBy { it.first }
            .map { it.second }

        return DocumentSummaryResult(
            keyPoints = selected,
            keywords = keywords,
            wordCount = wordCount,
            estimatedReadMinutes = readMinutes
        )
    }

    fun computePerceptualDHash(bitmap: Bitmap): String {
        val scaled = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        return try {
            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val left = luma(scaled.getPixel(x, y))
                    val right = luma(scaled.getPixel(x + 1, y))
                    if (left > right) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            hash.toULong().toString(16).padStart(16, '0')
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        }
    }

    fun hammingDistanceHex(hashA: String, hashB: String): Int {
        if (hashA.length != 16 || hashB.length != 16) return 64
        val a = hashA.toULongOrNull(16) ?: return 64
        val b = hashB.toULongOrNull(16) ?: return 64
        return (a xor b).countOneBits()
    }

    fun findPotentialDuplicates(docs: List<ScannedDocument>): List<DuplicatePair> {
        val active = docs.filter { !it.isTrashed }
        if (active.size < 2) return emptyList()

        val pairs = mutableListOf<DuplicatePair>()
        for (i in 0 until active.size) {
            val a = active[i]
            val hashA = a.pages.firstOrNull()?.perceptualHash.orEmpty()
            val tokensA = tokenize(a.pages.joinToString(" ") { it.effectiveOcrText }).toSet()

            for (j in i + 1 until active.size) {
                val b = active[j]
                val hashB = b.pages.firstOrNull()?.perceptualHash.orEmpty()

                var bestSim = 0
                var reason = ""

                if (hashA.length == 16 && hashB.length == 16) {
                    val dist = hammingDistanceHex(hashA, hashB)
                    if (dist <= 9) {
                        val visualSim = (((64 - dist) / 64f) * 100f).roundToInt().coerceIn(70, 100)
                        bestSim = visualSim
                        reason = "Similitud visual ($visualSim%)"
                    }
                }

                if (tokensA.size >= 8) {
                    val tokensB = tokenize(b.pages.joinToString(" ") { it.effectiveOcrText }).toSet()
                    if (tokensB.size >= 8) {
                        val intersection = tokensA.intersect(tokensB).size
                        val union = tokensA.union(tokensB).size.coerceAtLeast(1)
                        val jaccard = ((intersection.toFloat() / union.toFloat()) * 100f).roundToInt()
                        if (jaccard >= 72 && jaccard > bestSim) {
                            bestSim = jaccard
                            reason = "Contenido OCR coincidente ($jaccard%)"
                        }
                    }
                }

                if (bestSim == 0 &&
                    a.title.equals(b.title, ignoreCase = true) &&
                    a.pages.size == b.pages.size
                ) {
                    bestSim = 85
                    reason = "Mismo título y cantidad de páginas"
                }

                if (bestSim >= 72) {
                    pairs += DuplicatePair(
                        docAId = a.id,
                        docBId = b.id,
                        docATitle = a.title,
                        docBTitle = b.title,
                        similarityPercent = min(100, bestSim),
                        reason = reason
                    )
                }
            }
        }
        return pairs.sortedByDescending { it.similarityPercent }
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase(Locale.getDefault())
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }

    private fun luma(pixel: Int): Int {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        return (299 * r + 587 * g + 114 * b) / 1000
    }
}
