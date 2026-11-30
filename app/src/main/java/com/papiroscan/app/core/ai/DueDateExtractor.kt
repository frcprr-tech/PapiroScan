package com.papiroscan.app.core.ai

import java.util.Calendar
import java.util.Locale

/**
 * Busca en el texto (OCR) de una factura o recibo la fecha límite de pago y el monto a pagar.
 * Prioriza las fechas que aparecen cerca de palabras como "vence", "pagar antes de", "fecha límite".
 */
object DueDateExtractor {

    data class DueInfo(
        val dueDateMillis: Long?,
        val amount: String?,
        val issuer: String?,
        val dateWasNearKeyword: Boolean
    )

    private val months = mapOf(
        "ene" to 1, "enero" to 1, "feb" to 2, "febrero" to 2, "mar" to 3, "marzo" to 3, "abr" to 4, "abril" to 4,
        "may" to 5, "mayo" to 5, "jun" to 6, "junio" to 6, "jul" to 7, "julio" to 7, "ago" to 8, "agosto" to 8,
        "sep" to 9, "sept" to 9, "set" to 9, "septiembre" to 9, "setiembre" to 9, "oct" to 10, "octubre" to 10,
        "nov" to 11, "noviembre" to 11, "dic" to 12, "diciembre" to 12,
        "jan" to 1, "january" to 1, "february" to 2, "march" to 3, "apr" to 4, "april" to 4, "june" to 6, "july" to 7,
        "aug" to 8, "august" to 8, "september" to 9, "october" to 10, "november" to 11, "dec" to 12, "december" to 12
    )

    private val dueKeywords = Regex(
        "(vence|vencimiento|venc\\.|fecha\\s+l[ií]mite|pagar?\\s+(antes|hasta)|pago\\s+oportuno|l[ií]mite\\s+de\\s+pago|pague\\s+antes|due\\s+date|pay\\s+by)",
        RegexOption.IGNORE_CASE
    )
    private val amountKeywords = Regex(
        "(total\\s+a\\s+pagar|valor\\s+a\\s+pagar|monto\\s+a\\s+pagar|importe\\s+a\\s+pagar|total\\s+factura|saldo\\s+a\\s+pagar|pago\\s+total|total|amount\\s+due)",
        RegexOption.IGNORE_CASE
    )

    private val numericDate = Regex("\\b(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2,4})\\b")
    private val isoDate = Regex("\\b(\\d{4})[/.\\-](\\d{1,2})[/.\\-](\\d{1,2})\\b")
    private val textDate = Regex("\\b(\\d{1,2})\\s*(?:de\\s+)?([A-Za-zé]{3,10})\\.?\\s*(?:de\\s+|del\\s+)?(\\d{4})\\b", RegexOption.IGNORE_CASE)
    private val money = Regex("(?:[$€£]|COP|USD|MXN|EUR|ARS|CLP|PEN|S/\\.?)\\s*([0-9]{1,3}(?:[.,\\s][0-9]{3})*(?:[.,][0-9]{1,2})?|[0-9]+(?:[.,][0-9]{1,2})?)")

    fun extract(text: String): DueInfo {
        if (text.isBlank()) return DueInfo(null, null, null, false)
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // 1) Fechas cerca de palabras de vencimiento (misma línea o la siguiente)
        var best: Long? = null
        var nearKeyword = false
        for ((i, line) in lines.withIndex()) {
            if (dueKeywords.containsMatchIn(line)) {
                val window = line + " " + (lines.getOrNull(i + 1) ?: "")
                val d = datesIn(window).firstOrNull()
                if (d != null) { best = d; nearKeyword = true; break }
            }
        }
        // 2) Si no hay palabra clave: la fecha futura más próxima del documento
        if (best == null) {
            val now = System.currentTimeMillis()
            best = datesIn(text).filter { it > now - 86_400_000L }.minOrNull()
        }

        // Monto: el que esté junto a "total a pagar"; si no, el mayor con símbolo de moneda
        var amount: String? = null
        for ((i, line) in lines.withIndex()) {
            if (amountKeywords.containsMatchIn(line)) {
                val m = money.find(line) ?: money.find(lines.getOrNull(i + 1) ?: "")
                if (m != null) { amount = m.value.trim(); if (!line.contains("total", true) || line.contains("pagar", true)) break }
            }
        }
        if (amount == null) {
            amount = money.findAll(text).maxByOrNull { parseAmount(it.groupValues[1]) }?.value?.trim()
        }

        // Emisor: primera línea con letras, corta, en las primeras 5 (suele ser el nombre de la empresa)
        val issuer = lines.take(5).firstOrNull { l -> l.count { it.isLetter() } >= 4 && l.length <= 40 && !numericDate.containsMatchIn(l) }

        return DueInfo(best, amount, issuer, nearKeyword)
    }

    private fun parseAmount(raw: String): Double {
        val digits = raw.replace(Regex("[^0-9.,]"), "")
        val lastSep = maxOf(digits.lastIndexOf('.'), digits.lastIndexOf(','))
        val normalized = if (lastSep >= 0 && digits.length - lastSep - 1 in 1..2) {
            digits.substring(0, lastSep).replace(Regex("[.,]"), "") + "." + digits.substring(lastSep + 1)
        } else digits.replace(Regex("[.,]"), "")
        return normalized.toDoubleOrNull() ?: 0.0
    }

    private fun datesIn(s: String): List<Long> {
        val out = ArrayList<Pair<Int, Long>>()
        isoDate.findAll(s).forEach { m ->
            toMillis(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())?.let { out += m.range.first to it }
        }
        numericDate.findAll(s).forEach { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            var y = m.groupValues[3].toInt(); if (y < 100) y += 2000
            // Formato latino día/mes; si el "mes" es > 12, se interpreta como mes/día
            val (d, mo) = if (b > 12 && a <= 12) b to a else a to b
            toMillis(d, mo, y)?.let { out += m.range.first to it }
        }
        textDate.findAll(s).forEach { m ->
            val mo = months[m.groupValues[2].lowercase(Locale.ROOT).trimEnd('.')] ?: return@forEach
            toMillis(m.groupValues[1].toInt(), mo, m.groupValues[3].toInt())?.let { out += m.range.first to it }
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    private fun toMillis(day: Int, month: Int, year: Int): Long? {
        if (month !in 1..12 || day !in 1..31 || year !in 2000..2100) return null
        val c = Calendar.getInstance()
        c.clear()
        c.set(year, month - 1, 1, 9, 0, 0)
        if (day > c.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
        c.set(Calendar.DAY_OF_MONTH, day)
        return c.timeInMillis
    }
}
