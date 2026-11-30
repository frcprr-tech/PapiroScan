package com.papiroscan.app.core.ai

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Nombres automáticos por plantilla. Etiquetas:
 *  {tipo}    Factura, Recibo, Contrato, Cédula… (lo deduce leyendo el texto; si no, el modo de escaneo)
 *  {empresa} quien emite el documento (primera línea relevante del texto), si se encuentra
 *  {fecha}   2026-11-29   {mes} 2026-11   {año} 2026   {hora} 14.05
 */
object NameTemplate {
    const val DEFAULT = "{tipo} {empresa} {fecha}"
    val PRESETS = listOf(
        "{tipo} {empresa} {fecha}",
        "{tipo} {mes}",
        "{empresa} {fecha}",
        "Escaneo {fecha} {hora}"
    )
    val TOKENS = listOf("{tipo}", "{empresa}", "{fecha}", "{mes}", "{año}", "{hora}")

    /** Nombre legible de cada etiqueta, para los botones (sin llaves). */
    val TOKEN_LABELS = linkedMapOf(
        "{tipo}" to "Tipo", "{empresa}" to "Empresa", "{fecha}" to "Fecha",
        "{mes}" to "Mes", "{año}" to "Año", "{hora}" to "Hora"
    )

    /** La plantilla en palabras: "{tipo} {empresa} {fecha}" → "Tipo · Empresa · Fecha". */
    fun describe(template: String): String {
        var out = template
        TOKEN_LABELS.forEach { (tk, label) -> out = out.replace(tk, "‹$label›") }
        return out.trim()
    }

    fun usesText(template: String) = template.contains("{tipo}") || template.contains("{empresa}")

    fun expand(template: String, tipo: String?, empresa: String?, now: Date = Date()): String {
        val t = template.ifBlank { DEFAULT }
        var out = t
            .replace("{tipo}", tipo?.trim().orEmpty().ifBlank { "Escaneo" })
            .replace("{empresa}", empresa?.trim()?.take(30).orEmpty())
            .replace("{fecha}", SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now))
            .replace("{mes}", SimpleDateFormat("yyyy-MM", Locale.US).format(now))
            .replace("{año}", SimpleDateFormat("yyyy", Locale.US).format(now))
            .replace("{hora}", SimpleDateFormat("HH.mm", Locale.US).format(now))
        // limpiar separadores sobrantes cuando una etiqueta quedó vacía
        out = out.replace(Regex("\\s{2,}"), " ").replace(Regex("[_\\-]{2,}"), "_")
            .replace(Regex("^[\\s_\\-]+|[\\s_\\-]+$"), "")
        // caracteres no válidos en nombres de archivo
        out = out.replace(Regex("[\\\\/:*?\"<>|]"), "-")
        return out.ifBlank { "Escaneo " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(now) }
    }
}
