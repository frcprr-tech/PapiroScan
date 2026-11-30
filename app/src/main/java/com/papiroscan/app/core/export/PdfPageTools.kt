package com.papiroscan.app.core.export

import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import java.io.File

/**
 * Herramientas para PDF de cualquier origen, sin convertirlos en imagen (el texto sigue siendo texto):
 * unir, extraer páginas (dividir) y girar.
 */
object PdfPageTools {

    private fun open(f: File): PDDocument = try {
        PDDocument.load(f, MemoryUsageSetting.setupMixed(64L * 1024 * 1024))
    } catch (e: InvalidPasswordException) {
        throw IllegalStateException("«${f.name}» tiene contraseña; quítasela antes")
    }

    fun pageCount(f: File): Int = open(f).use { it.numberOfPages }

    /** Une los PDF en el orden dado. Usa disco temporal para no llenar la memoria con archivos grandes. */
    fun merge(files: List<File>, out: File) {
        require(files.size >= 2) { "Elige al menos 2 PDF" }
        files.forEach { open(it).close() } // valida contraseña antes de empezar
        val m = PDFMergerUtility()
        files.forEach { m.addSource(it) }
        m.destinationFileName = out.absolutePath
        m.mergeDocuments(MemoryUsageSetting.setupMixed(64L * 1024 * 1024))
    }

    /**
     * Interpreta "1-3, 5, 8-" (páginas desde 1). Devuelve índices desde 0, en el orden escrito,
     * sin repetir. Lanza un error claro si algo no tiene sentido.
     */
    fun parseRanges(spec: String, pageCount: Int): List<Int> {
        val out = LinkedHashSet<Int>()
        for (raw in spec.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }) {
            val parts = raw.split('-')
            when (parts.size) {
                1 -> out += (parts[0].toIntOrNull() ?: error("«$raw» no es un número de página")) - 1
                2 -> {
                    val a = if (parts[0].isBlank()) 1 else parts[0].toIntOrNull() ?: error("«$raw» no es un rango válido")
                    val b = if (parts[1].isBlank()) pageCount else parts[1].toIntOrNull() ?: error("«$raw» no es un rango válido")
                    val range = if (a <= b) a..b else a downTo b
                    range.forEach { out += it - 1 }
                }
                else -> error("«$raw» no es un rango válido")
            }
        }
        val bad = out.firstOrNull { it !in 0 until pageCount }
        require(bad == null) { "El PDF tiene $pageCount páginas; la página ${bad!! + 1} no existe" }
        require(out.isNotEmpty()) { "Escribe qué páginas quieres, por ejemplo 1-3, 5" }
        return out.toList()
    }

    /** Crea un PDF nuevo con solo esas páginas (en ese orden). Sirve para dividir y para reordenar. */
    fun extract(src: File, pages: List<Int>, out: File) {
        open(src).use { doc ->
            PDDocument().use { dst ->
                for (i in pages) {
                    val imported = dst.importPage(doc.getPage(i))
                    imported.rotation = doc.getPage(i).rotation
                }
                dst.save(out)
            }
        }
    }

    /** Gira las páginas indicadas (o todas si la lista está vacía) en múltiplos de 90°. */
    fun rotate(src: File, pages: List<Int>, degrees: Int, out: File) {
        open(src).use { doc ->
            val targets = if (pages.isEmpty()) (0 until doc.numberOfPages).toList() else pages
            for (i in targets) {
                val p = doc.getPage(i)
                p.rotation = (((p.rotation + degrees) % 360) + 360) % 360
            }
            if (doc.isEncrypted) doc.setAllSecurityToBeRemoved(true)
            doc.save(out)
        }
    }
}
