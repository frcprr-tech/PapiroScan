package com.papiroscan.app.features.editor

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.papiroscan.app.core.data.DraftPage

/**
 * Historial único de deshacer/rehacer para las páginas en edición.
 *
 * Observa la lista de páginas: cualquier cambio en una página (filtro, ajustes, rotar, espejo,
 * quitar dedos/sombras, borrar a mano, recorte, curva de libro, anotaciones…) queda registrado,
 * venga del editor o de otra pantalla. Los cambios seguidos de un deslizador sobre la misma página
 * se agrupan en un solo paso. Vive fuera de la pantalla del editor para no perderse al navegar.
 */
class PageEditHistory {
    /** Un paso puede cambiar varias páginas a la vez ("Aplicar a todas"): se deshace junto. */
    private data class Change(val pageId: String, val before: DraftPage, val after: DraftPage)
    private data class Entry(val changes: List<Change>, val at: Long)

    private val undoStack = ArrayDeque<Entry>()
    private val redoStack = ArrayDeque<Entry>()
    private var snapshot: Map<String, DraftPage> = emptyMap()
    private var expected: Map<String, DraftPage> = emptyMap()

    /** Cambia cada vez que cambia el historial (para recomponer los botones). */
    var version by mutableIntStateOf(0)
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun observe(pages: List<DraftPage>) {
        val now = SystemClock.uptimeMillis()
        val next = pages.associateBy { it.id }
        val changes = ArrayList<Change>()
        for ((id, page) in next) {
            val old = snapshot[id] ?: continue
            if (old == page) continue
            if (expected[id] == page) continue // lo produjo deshacer/rehacer
            changes += Change(id, old, page)
        }
        expected = emptyMap()
        snapshot = next
        if (changes.isEmpty()) return
        val last = undoStack.lastOrNull()
        val sameSingle = changes.size == 1 && last != null && last.changes.size == 1 &&
            last.changes[0].pageId == changes[0].pageId && now - last.at < COALESCE_MS && redoStack.isEmpty()
        if (sameSingle) {
            undoStack[undoStack.lastIndex] = Entry(listOf(last!!.changes[0].copy(after = changes[0].after)), now)
        } else {
            undoStack.addLast(Entry(changes, now))
            if (undoStack.size > MAX_STEPS) undoStack.removeFirst()
        }
        redoStack.clear()
        version++
    }

    /** Devuelve las páginas a restaurar (id → página) o null. */
    fun undo(): Map<String, DraftPage>? {
        val e = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(e)
        val r = e.changes.associate { it.pageId to it.before }
        expected = r
        version++
        return r
    }

    fun redo(): Map<String, DraftPage>? {
        val e = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(e)
        val r = e.changes.associate { it.pageId to it.after }
        expected = r
        version++
        return r
    }

    fun clear() {
        undoStack.clear(); redoStack.clear(); snapshot = emptyMap(); expected = emptyMap(); version++
    }

    private companion object {
        const val COALESCE_MS = 700L
        const val MAX_STEPS = 100
    }
}
