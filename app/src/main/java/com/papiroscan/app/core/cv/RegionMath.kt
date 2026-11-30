package com.papiroscan.app.core.cv

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Cálculos (sin Android) para leer de la foto SOLO la zona del documento a resolución completa.
 *
 * Antes se reducía la foto entera a 4096 px y luego se enderezaba la hoja: si la hoja ocupaba un
 * tercio de la foto, la página final tenía un tercio de los píxeles que el sensor sí capturó.
 * Ahora se recorta primero (en el archivo crudo, según la orientación EXIF) y solo se reduce lo
 * necesario para no pasar de [budgetSide]² píxeles en memoria.
 *
 * Coordenadas: "derecha" = la foto ya girada según EXIF (como la ve el usuario); "cruda" = el
 * archivo tal como está guardado. [rotCw] = grados horarios para enderezar la cruda (0/90/180/270).
 */
object RegionMath {

    data class Plan(
        /** Rectángulo a leer en la imagen cruda (px, [x0,x1) × [y0,y1)). */
        val rawX0: Int, val rawY0: Int, val rawX1: Int, val rawY1: Int,
        /** Rectángulo equivalente en la imagen derecha (px). */
        val upX0: Int, val upY0: Int, val upX1: Int, val upY1: Int,
        /** Tamaño de la imagen derecha completa (px). */
        val upW: Int, val upH: Int,
        /** Escala (≤ 1) con que se guarda el recorte en memoria. */
        val scale: Double,
        /** Tamaño final del recorte derecho en memoria (px). */
        val outW: Int, val outH: Int,
        /** Esquinas TL,TR,BR,BL normalizadas dentro del recorte (x0,y0,x1,y1,...). */
        val quadInCrop: DoubleArray
    ) {
        /** Geometría de la foto completa en px del recorte en memoria (para estimar la proporción real). */
        val frameOffsetX: Double get() = -upX0 * (outW.toDouble() / (upX1 - upX0))
        val frameOffsetY: Double get() = -upY0 * (outH.toDouble() / (upY1 - upY0))
        val frameW: Double get() = upW * (outW.toDouble() / (upX1 - upX0))
        val frameH: Double get() = upH * (outH.toDouble() / (upY1 - upY0))
    }

    /**
     * @param quad esquinas normalizadas en la imagen derecha: TL,TR,BR,BL como x0,y0,x1,y1,...
     * @param rawW ancho del archivo crudo, @param rawH alto del archivo crudo
     */
    fun plan(quad: DoubleArray, rawW: Int, rawH: Int, rotCw: Int, budgetSide: Int, margin: Double = 0.02): Plan? {
        require(quad.size == 8)
        if (rotCw !in setOf(0, 90, 180, 270) || rawW <= 0 || rawH <= 0) return null
        val swap = rotCw == 90 || rotCw == 270
        val upW = if (swap) rawH else rawW
        val upH = if (swap) rawW else rawH
        val xs = DoubleArray(4) { quad[2 * it].coerceIn(0.0, 1.0) * upW }
        val ys = DoubleArray(4) { quad[2 * it + 1].coerceIn(0.0, 1.0) * upH }
        val mx = margin * upW; val my = margin * upH
        val u0 = max(0, floor(xs.min() - mx).toInt()); val u1 = min(upW, ceil(xs.max() + mx).toInt())
        val v0 = max(0, floor(ys.min() - my).toInt()); val v1 = min(upH, ceil(ys.max() + my).toInt())
        if (u1 - u0 < 16 || v1 - v0 < 16) return null

        val (rx0, ry0, rx1, ry1) = uprightRectToRaw(u0, v0, u1, v1, rawW, rawH, rotCw)
        val area = (u1 - u0).toDouble() * (v1 - v0).toDouble()
        val budget = budgetSide.toDouble() * budgetSide.toDouble()
        val scale = min(1.0, sqrt(budget / area))
        val outW = ((u1 - u0) * scale).roundToInt().coerceAtLeast(1)
        val outH = ((v1 - v0) * scale).roundToInt().coerceAtLeast(1)
        val q = DoubleArray(8) { k -> if (k % 2 == 0) (xs[k / 2] - u0) / (u1 - u0) else (ys[k / 2] - v0) / (v1 - v0) }
        return Plan(rx0, ry0, rx1, ry1, u0, v0, u1, v1, upW, upH, scale, outW, outH, q)
    }

    /** Rectángulo de la imagen derecha → rectángulo del archivo crudo. */
    fun uprightRectToRaw(u0: Int, v0: Int, u1: Int, v1: Int, rawW: Int, rawH: Int, rotCw: Int): List<Int> = when (rotCw) {
        0 -> listOf(u0, v0, u1, v1)
        90 -> listOf(v0, rawH - u1, v1, rawH - u0)
        180 -> listOf(rawW - u1, rawH - v1, rawW - u0, rawH - v0)
        270 -> listOf(rawW - v1, u0, rawW - v0, u1)
        else -> error("rot $rotCw")
    }

    /**
     * Transformación afín (a,b,c,d,tx,ty: x' = a·x + b·y + tx, y' = c·x + d·y + ty) que lleva un punto
     * del recorte crudo ya escalado (tamaño [w]×[h]) a la imagen derecha.
     */
    fun rawToUprightAffine(rotCw: Int, w: Double, h: Double): DoubleArray = when (rotCw) {
        0 -> doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        90 -> doubleArrayOf(0.0, -1.0, 1.0, 0.0, h, 0.0)      // (x,y) → (h − y, x)
        180 -> doubleArrayOf(-1.0, 0.0, 0.0, -1.0, w, h)      // (x,y) → (w − x, h − y)
        270 -> doubleArrayOf(0.0, 1.0, -1.0, 0.0, 0.0, w)     // (x,y) → (y, w − x)
        else -> error("rot $rotCw")
    }
}
