package com.papiroscan.app.core.cv

import android.graphics.Bitmap
import android.graphics.PointF
import kotlinx.serialization.Serializable
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Serializable
data class NormalizedQuad(
    val topLeft: SerializablePoint,
    val topRight: SerializablePoint,
    val bottomRight: SerializablePoint,
    val bottomLeft: SerializablePoint,
    val confidence: Float = 0f,
    val stageName: String = "Default"
) {
    fun asList(): List<PointF> = listOf(
        topLeft.toPointF(),
        topRight.toPointF(),
        bottomRight.toPointF(),
        bottomLeft.toPointF()
    )

    companion object {
        fun fullFrame(): NormalizedQuad = NormalizedQuad(
            topLeft = SerializablePoint(0.06f, 0.06f),
            topRight = SerializablePoint(0.94f, 0.06f),
            bottomRight = SerializablePoint(0.94f, 0.94f),
            bottomLeft = SerializablePoint(0.06f, 0.94f),
            confidence = 0f,
            stageName = "Fallback"
        )

        /** La página completa, sin margen (PDF importados, imágenes ya recortadas). */
        fun entirePage(): NormalizedQuad = NormalizedQuad(
            topLeft = SerializablePoint(0f, 0f),
            topRight = SerializablePoint(1f, 0f),
            bottomRight = SerializablePoint(1f, 1f),
            bottomLeft = SerializablePoint(0f, 1f),
            confidence = 1f,
            stageName = "Página completa"
        )

        fun cardGuideFrame(): NormalizedQuad = NormalizedQuad(
            topLeft = SerializablePoint(0.12f, 0.28f),
            topRight = SerializablePoint(0.88f, 0.28f),
            bottomRight = SerializablePoint(0.88f, 0.72f),
            bottomLeft = SerializablePoint(0.12f, 0.72f),
            confidence = 0f,
            stageName = "Guía Cédula"
        )

        fun fromPoints(points: List<PointF>, confidence: Float = 1f, stage: String = "Manual"): NormalizedQuad {
            val ordered = DocumentCornerDetector.orderPoints(points)
            return NormalizedQuad(
                topLeft = SerializablePoint(ordered[0].x, ordered[0].y),
                topRight = SerializablePoint(ordered[1].x, ordered[1].y),
                bottomRight = SerializablePoint(ordered[2].x, ordered[2].y),
                bottomLeft = SerializablePoint(ordered[3].x, ordered[3].y),
                confidence = confidence,
                stageName = stage
            )
        }
    }
}

@Serializable
data class SerializablePoint(val x: Float, val y: Float) {
    fun toPointF(): PointF = PointF(x, y)
}

data class DetectionFrameResult(
    val quad: NormalizedQuad?,
    val lighting: LightingHealth,
    val elapsedMs: Long
)

object DocumentCornerDetector {

    /** Lado mayor (px) de la imagen de trabajo para buscar candidatos. */
    private const val WORK_SIDE = 640.0

    /** Lado mayor (px) usado para el ajuste fino final en fotos (no en la vista previa en vivo). */
    private const val REFINE_SIDE = 1400.0

    /** Por debajo de esta puntuación preferimos no proponer bordes (mejor marco completo que uno erróneo). */
    private const val MIN_ACCEPT_SCORE = 0.42

    /** Probabilidad mínima de "hay documento" según la red para confiar en ella. */
    private const val ML_MIN_PROB = 0.5

    /**
     * Si la red no ve "documento" (baldosas, cuadros, pantallas, tarjetas sobre fondos raros), se acepta
     * el rectángulo clásico con el mismo umbral de siempre. En 1.0.0 se subió a 0.85 para no enmarcar
     * fotos sin documento, pero eso dejó de reconocer rectángulos que antes sí reconocía.
     */
    private const val CLASSIC_ONLY_MIN = MIN_ACCEPT_SCORE

    /** Detección completa sobre una foto: candidatos + ajuste fino en alta resolución. */
    fun detectFromBitmap(bitmap: Bitmap, preferCardAspect: Boolean = false): NormalizedQuad? {
        val rgba = ImageUtils.bitmapToRgbaMat(bitmap)
        return try {
            detectInternal(rgba, preferCardAspect, highResRefine = true).quad
        } finally {
            rgba.release()
        }
    }

    /** Detección rápida para la vista previa de la cámara (sin el ajuste en alta resolución). */
    fun detectFromRgbaMat(rgbaMat: Mat, preferCardAspect: Boolean = false): DetectionFrameResult =
        detectInternal(rgbaMat, preferCardAspect, highResRefine = false)

    // ---------------------------------------------------------------------------------------------
    // Núcleo
    // ---------------------------------------------------------------------------------------------

    private data class P(val x: Double, val y: Double) {
        operator fun plus(o: P) = P(x + o.x, y + o.y)
        operator fun minus(o: P) = P(x - o.x, y - o.y)
        operator fun times(k: Double) = P(x * k, y * k)
        fun dot(o: P) = x * o.x + y * o.y
        fun norm() = hypot(x, y)
    }

    /** Imagen de 8 bits copiada a memoria Java: evita una llamada JNI por píxel. */
    private class U8(val w: Int, val h: Int, val data: ByteArray) {
        fun at(x: Int, y: Int): Int = data[y * w + x].toInt() and 0xFF
        fun on(x: Int, y: Int): Boolean = data[y * w + x].toInt() != 0

        companion object {
            fun of(m: Mat): U8 {
                val c = if (m.isContinuous) m else m.clone()
                val arr = ByteArray(c.cols() * c.rows())
                c.get(0, 0, arr)
                if (c !== m) c.release()
                return U8(m.cols(), m.rows(), arr)
            }
        }
    }

    /** Gradiente Sobel (float) copiado a memoria Java. */
    private class Grad(val w: Int, val h: Int, val gx: FloatArray, val gy: FloatArray, val img: U8) {
        fun gxAt(x: Int, y: Int) = gx[y * w + x]
        fun gyAt(x: Int, y: Int) = gy[y * w + x]

        companion object {
            fun of(single8u: Mat): Grad {
                val blurred = Mat()
                val sx = Mat()
                val sy = Mat()
                try {
                    Imgproc.GaussianBlur(single8u, blurred, Size(3.0, 3.0), 0.0)
                    Imgproc.Sobel(blurred, sx, CvType.CV_32F, 1, 0, 3)
                    Imgproc.Sobel(blurred, sy, CvType.CV_32F, 0, 1, 3)
                    val n = single8u.cols() * single8u.rows()
                    val ax = FloatArray(n)
                    val ay = FloatArray(n)
                    sx.get(0, 0, ax)
                    sy.get(0, 0, ay)
                    return Grad(single8u.cols(), single8u.rows(), ax, ay, U8.of(single8u))
                } finally {
                    blurred.release(); sx.release(); sy.release()
                }
            }
        }
    }

    private data class Scored(
        val score: Double,
        val edge: Double,
        val contrast: Double,
        val area: Double,
        val stage: String,
        val quad: List<P>,
        val useChroma: Boolean
    )

    private fun detectInternal(rgbaMat: Mat, preferCardAspect: Boolean, highResRefine: Boolean): DetectionFrameResult {
        val startNs = System.nanoTime()
        if (rgbaMat.empty()) return DetectionFrameResult(null, LightingHealth.OK, 0L)

        val small = Mat()
        val bgr = Mat()
        val grayM = Mat()
        val chromaM = Mat()
        val skinM = Mat()
        try {
            val maxDim = max(rgbaMat.cols(), rgbaMat.rows()).toDouble()
            val s = if (maxDim > WORK_SIDE) WORK_SIDE / maxDim else 1.0
            val w = (rgbaMat.cols() * s).roundToInt().coerceAtLeast(64)
            val h = (rgbaMat.rows() * s).roundToInt().coerceAtLeast(64)
            Imgproc.resize(rgbaMat, small, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            val lighting = ImageUtils.analyzeLighting(small)

            Imgproc.cvtColor(small, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, grayM, Imgproc.COLOR_BGR2GRAY)
            chromaImage(bgr, chromaM)
            relaxedSkinMask(bgr, skinM)

            val skin = U8.of(skinM)
            val gGray = Grad.of(grayM)
            val gChroma = Grad.of(chromaM)
            val band = max(6, (0.025 * max(w, h)).toInt())
            val edgeThrGray = gradientThreshold(gGray)
            val edgeThrChroma = gradientThreshold(gChroma)

            val scored = ArrayList<Scored>()
            for ((stage, rough) in candidates(bgr, grayM, skinM, w, h)) {
                val useChroma = pickChroma(rough, gGray.img, gChroma.img)
                val g = if (useChroma) gChroma else gGray
                val q = refineLines(g, rough, skin, band, polarity(rough, g.img))
                if (!geometryOk(q, w, h)) continue
                val area = polyArea(q) / (w.toDouble() * h)
                val es = edgeSupport(q, g, skin, if (useChroma) edgeThrChroma else edgeThrGray)
                val cs = contrastScore(q, g.img)
                var score = 0.55 * es + 0.25 * cs + 0.20 * min(1.0, area / 0.35)
                if (preferCardAspect) score += 0.08 * cardAspectCloseness(q)
                scored += Scored(score, es, cs, area, stage, q, useChroma)
            }
            // --- Red neuronal: qué objeto es el documento (y si hay uno) ---
            var ml = DocCornerModel.predict(small, tta = highResRefine)
            // Foto final: segunda pasada de la red sobre un recorte alrededor de lo que vio (más detalle
            // por esquina). Corrige casos en que la primera pasada abarcó parte del fondo.
            if (highResRefine && ml != null && ml.probability >= ML_MIN_PROB) {
                val xs = (0 until 4).map { ml!!.corners[2 * it].coerceIn(0.0, 1.0) * w }
                val ys = (0 until 4).map { ml!!.corners[2 * it + 1].coerceIn(0.0, 1.0) * h }
                val bw = xs.max() - xs.min(); val bh = ys.max() - ys.min(); val m = 0.12
                val x0 = max(0, (xs.min() - m * bw).toInt()); val x1 = minOf(w, (xs.max() + m * bw).toInt())
                val y0 = max(0, (ys.min() - m * bh).toInt()); val y1 = minOf(h, (ys.max() + m * bh).toInt())
                if ((x1 - x0).toDouble() * (y1 - y0) < 0.9 * w * h && x1 - x0 > 40 && y1 - y0 > 40) {
                    val crop = small.submat(y0, y1, x0, x1)
                    val second = try { DocCornerModel.predict(crop, tta = true) } finally { crop.release() }
                    if (second != null && second.probability >= ML_MIN_PROB) {
                        val cw = (x1 - x0).toDouble(); val ch = (y1 - y0).toDouble()
                        ml = DocCornerModel.Result(
                            DoubleArray(8) { k -> if (k % 2 == 0) (second.corners[k] * cw + x0) / w else (second.corners[k] * ch + y0) / h },
                            ml.probability
                        )
                    }
                }
            }
            var best: Scored? = null
            if (ml != null && ml.probability >= ML_MIN_PROB) {
                val qml = orderQuad((0 until 4).map { P(ml.corners[2 * it] * w, ml.corners[2 * it + 1] * h) })
                val uc = pickChroma(qml, gGray.img, gChroma.img)
                val g = if (uc) gChroma else gGray
                val pol = polarity(qml, g.img)
                val b1 = max(8, (0.05 * max(w, h)).toInt())
                val b2 = max(6, (0.025 * max(w, h)).toInt())
                // Ajuste clásico alrededor de lo que dijo la red: primero amplio, luego fino
                val q1 = refineLines(g, qml, skin, b1, pol)
                val q2 = refineLines(g, q1, skin, b2, pol)
                val options = ArrayList<Scored>()
                options += Scored(ml.probability, 0.0, 0.0, polyArea(q2) / (w.toDouble() * h), "Red+bordes", q2, uc)
                options += Scored(ml.probability, 0.0, 0.0, polyArea(qml) / (w.toDouble() * h), "Red", qml, uc)
                // Candidatos clásicos que coinciden con la red (mismo objeto) también compiten
                for (c in scored) if (quadIoU(c.quad, qml) >= 0.80) options += c
                var bv = -1.0
                for (o in options) {
                    if (!geometryOk(o.quad, w, h)) continue
                    val gg = if (o.useChroma) gChroma else gGray
                    val es = edgeSupport(o.quad, gg, skin, if (o.useChroma) edgeThrChroma else edgeThrGray)
                    val v = es * sqrt(quadIoU(o.quad, qml))
                    if (v > bv) { bv = v; best = o.copy(edge = es, score = max(o.score, ml.probability)) }
                }
                if (best == null) best = Scored(ml.probability, 0.0, 0.0, 0.0, "Red", qml, uc)
            } else {
                // Sin red (o la red no ve documento): solo se acepta un candidato clásico muy claro
                val minScore = if (DocCornerModel.isReady) CLASSIC_ONLY_MIN else MIN_ACCEPT_SCORE
                best = selectClassic(scored)?.takeIf { it.score >= minScore }
            }
            val chosen = best ?: return DetectionFrameResult(null, lighting, elapsedMs(startNs))

            val bestImg = if (chosen.useChroma) gChroma.img else gGray.img
            val pol = polarity(chosen.quad, bestImg)
            var finalPx: List<P> = chosen.quad.map { P(it.x / s, it.y / s) } // coordenadas de rgbaMat
            if (highResRefine) {
                finalPx = refineHighRes(rgbaMat, finalPx, skinM, pol, chosen.useChroma)
            }
            val fw = rgbaMat.cols().toDouble()
            val fh = rgbaMat.rows().toDouble()
            val norm = orderQuad(finalPx.map { P((it.x / fw).coerceIn(0.0, 1.0), (it.y / fh).coerceIn(0.0, 1.0)) })
            val quad = NormalizedQuad(
                topLeft = SerializablePoint(norm[0].x.toFloat(), norm[0].y.toFloat()),
                topRight = SerializablePoint(norm[1].x.toFloat(), norm[1].y.toFloat()),
                bottomRight = SerializablePoint(norm[2].x.toFloat(), norm[2].y.toFloat()),
                bottomLeft = SerializablePoint(norm[3].x.toFloat(), norm[3].y.toFloat()),
                confidence = chosen.score.toFloat().coerceIn(0f, 1f),
                stageName = chosen.stage
            )
            return DetectionFrameResult(quad, lighting, elapsedMs(startNs))
        } finally {
            small.release(); bgr.release(); grayM.release(); chromaM.release(); skinM.release()
        }
    }

    /** Método clásico solo (sin red): mejor puntuación, prefiriendo la hoja exterior sobre recuadros internos. */
    private fun selectClassic(scored: MutableList<Scored>): Scored? {
        if (scored.isEmpty()) return null
        scored.sortByDescending { it.score }
        var best = scored[0]
        for (cand in scored.drop(1)) {
            if (cand.area > best.area * 1.12 && containsQuad(cand.quad, best.quad, 3.0) &&
                cand.edge >= 0.7 * best.edge && cand.contrast >= 0.5 && cand.score >= 0.6 * best.score
            ) {
                best = cand
            }
        }
        return best
    }

    /** Intersección/unión de dos cuadriláteros convexos (recorte de Sutherland–Hodgman, exacto). */
    private fun quadIoU(a: List<P>, b: List<P>): Double {
        val inter = clipConvex(a, b)
        val ia = if (inter.size >= 3) polyArea(inter) else 0.0
        val u = polyArea(a) + polyArea(b) - ia
        return if (u <= 1e-9) 0.0 else ia / u
    }

    private fun clipConvex(subject: List<P>, clip: List<P>): List<P> {
        var out = subject
        val cc = centroid(clip)
        for (i in clip.indices) {
            val a = clip[i]; val b = clip[(i + 1) % clip.size]
            val d = b - a
            // lado interior: el del centroide
            val sideC = d.x * (cc.y - a.y) - d.y * (cc.x - a.x)
            fun inside(p: P) = (d.x * (p.y - a.y) - d.y * (p.x - a.x)) * sideC >= 0
            val input = out
            if (input.isEmpty()) return input
            val res = ArrayList<P>()
            for (j in input.indices) {
                val cur = input[j]; val prev = input[(j + input.size - 1) % input.size]
                val ci = inside(cur); val pi = inside(prev)
                if (ci) {
                    if (!pi) lineCross(prev, cur, a, b)?.let { res += it }
                    res += cur
                } else if (pi) {
                    lineCross(prev, cur, a, b)?.let { res += it }
                }
            }
            out = res
        }
        return out
    }

    private fun lineCross(p1: P, p2: P, a: P, b: P): P? {
        val r = p2 - p1; val sv = b - a
        val den = r.x * sv.y - r.y * sv.x
        if (abs(den) < 1e-12) return null
        val t = ((a.x - p1.x) * sv.y - (a.y - p1.y) * sv.x) / den
        return P(p1.x + r.x * t, p1.y + r.y * t)
    }

    // ---------------------------------------------------------------------------------------------
    // Candidatos: varias segmentaciones; cada una propone cuadriláteros que luego se ajustan y puntúan
    // ---------------------------------------------------------------------------------------------

    private fun candidates(bgr: Mat, gray: Mat, skin: Mat, w: Int, h: Int): List<Pair<String, List<P>>> {
        val masks = ArrayList<Triple<String, Mat, Boolean>>() // nombre, máscara, ¿regiones rellenas?
        val lab = Mat()
        val labCh = ArrayList<Mat>(3)
        val chroma = Mat()
        val notSkin = Mat()
        try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, labCh)
            val l = labCh[0]
            chromaNormalized(labCh[1], labCh[2], chroma)
            Core.bitwise_not(skin, notSkin)

            // A) Papel: brillo alto (Otsu), sin piel
            run {
                val lBlur = Mat(); val paper = Mat()
                Imgproc.GaussianBlur(l, lBlur, Size(5.0, 5.0), 0.0)
                Imgproc.threshold(lBlur, paper, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
                lBlur.release()
                Core.bitwise_and(paper, notSkin, paper)
                morph(paper, Imgproc.MORPH_CLOSE, 9); morph(paper, Imgproc.MORPH_OPEN, 5)
                masks += Triple("Papel", paper, true)
            }
            // A2) Papel relativo a la iluminación local (sombras fuertes, fondos claros)
            run {
                val lBlur = Mat(); val loc = Mat()
                Imgproc.GaussianBlur(l, lBlur, Size(5.0, 5.0), 0.0)
                val blk = (max(w, h) / 6) or 1
                Imgproc.adaptiveThreshold(lBlur, loc, 255.0, Imgproc.ADAPTIVE_THRESH_MEAN_C, Imgproc.THRESH_BINARY, blk, -4.0)
                lBlur.release()
                Core.bitwise_and(loc, notSkin, loc)
                morph(loc, Imgproc.MORPH_CLOSE, 15); morph(loc, Imgproc.MORPH_OPEN, 7)
                masks += Triple("Papel local", loc, true)
            }
            // A3) Documento de color sobre fondo neutro (tarjetas, portadas)
            run {
                val cBlur = Mat(); val cm = Mat()
                Imgproc.GaussianBlur(chroma, cBlur, Size(7.0, 7.0), 0.0)
                Imgproc.threshold(cBlur, cm, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
                cBlur.release()
                Core.bitwise_and(cm, notSkin, cm)
                morph(cm, Imgproc.MORPH_CLOSE, 15); morph(cm, Imgproc.MORPH_OPEN, 7)
                masks += Triple("Color", cm, true)
            }
            // B) Bordes: Canny automático sobre gris suavizado
            run {
                val sm = Mat(); val edges = Mat()
                Imgproc.bilateralFilter(gray, sm, 7, 50.0, 50.0)
                val v = medianU8(sm)
                Imgproc.Canny(sm, edges, max(10.0, 0.66 * v), min(255.0, 1.33 * v))
                sm.release()
                morph(edges, Imgproc.MORPH_DILATE, 3); morph(edges, Imgproc.MORPH_CLOSE, 7)
                masks += Triple("Bordes", edges, false)
            }
            // C) Gradiente por canal de color
            run {
                val blurred = Mat()
                Imgproc.GaussianBlur(bgr, blurred, Size(5.0, 5.0), 0.0)
                val ch = ArrayList<Mat>(3)
                Core.split(blurred, ch)
                blurred.release()
                val acc = Mat.zeros(h, w, CvType.CV_32F)
                val dx = Mat(); val dy = Mat(); val sq = Mat()
                for (c in ch) {
                    Imgproc.Sobel(c, dx, CvType.CV_32F, 1, 0, 3)
                    Imgproc.Sobel(c, dy, CvType.CV_32F, 0, 1, 3)
                    Core.multiply(dx, dx, sq); Core.add(acc, sq, acc)
                    Core.multiply(dy, dy, sq); Core.add(acc, sq, acc)
                }
                ch.forEach { it.release() }; dx.release(); dy.release(); sq.release()
                Core.sqrt(acc, acc)
                val gm = Mat(); val gb = Mat()
                Core.normalize(acc, gm, 0.0, 255.0, Core.NORM_MINMAX, CvType.CV_8U)
                acc.release()
                Imgproc.threshold(gm, gb, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
                gm.release()
                morph(gb, Imgproc.MORPH_CLOSE, 7)
                masks += Triple("Gradiente", gb, false)
            }

            val total = w.toDouble() * h
            val out = ArrayList<Pair<String, List<P>>>()
            for ((name, m, filled) in masks) {
                val contours = ArrayList<MatOfPoint>()
                val hier = Mat()
                try {
                    Imgproc.findContours(m, contours, hier, if (filled) Imgproc.RETR_EXTERNAL else Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
                    val top = contours.sortedByDescending { Imgproc.contourArea(it) }.take(6)
                    for (c in top) {
                        val hullPts = convexHullPoints(c)
                        if (hullPts.size < 4) continue
                        val ar = polyArea(hullPts) / total
                        if (ar < 0.05 || ar > 0.985) continue
                        val q = quadFromHull(hullPts) ?: continue
                        out += name to q
                    }
                } finally {
                    contours.forEach { it.release() }
                    hier.release()
                }
            }
            return out
        } finally {
            masks.forEach { it.second.release() }
            lab.release(); labCh.forEach { it.release() }; chroma.release(); notSkin.release()
        }
    }

    private fun morph(m: Mat, op: Int, k: Int) {
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(k.toDouble(), k.toDouble()))
        try {
            Imgproc.morphologyEx(m, m, op, kernel)
        } finally {
            kernel.release()
        }
    }

    private fun medianU8(m: Mat): Double {
        val u = U8.of(m)
        val hist = IntArray(256)
        for (b in u.data) hist[b.toInt() and 0xFF]++
        val half = u.data.size / 2
        var acc = 0
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= half) return i.toDouble()
        }
        return 128.0
    }

    private fun convexHullPoints(c: MatOfPoint): List<P> {
        val idx = MatOfInt()
        try {
            Imgproc.convexHull(c, idx)
            val pts = c.toArray()
            return idx.toArray().map { P(pts[it].x, pts[it].y) }
        } finally {
            idx.release()
        }
    }

    /** Aproxima el casco convexo a 4 vértices; si no es posible, usa el rectángulo mínimo ajustado al casco. */
    private fun quadFromHull(hull: List<P>): List<P>? {
        val hull2f = MatOfPoint2f(*hull.map { Point(it.x, it.y) }.toTypedArray())
        val approx = MatOfPoint2f()
        try {
            val peri = Imgproc.arcLength(hull2f, true)
            for (f in doubleArrayOf(0.01, 0.015, 0.02, 0.03, 0.04, 0.05, 0.07)) {
                Imgproc.approxPolyDP(hull2f, approx, f * peri, true)
                val n = approx.rows()
                if (n == 4) return orderQuad(approx.toArray().map { P(it.x, it.y) })
                if (n < 4) break
            }
            val box = Imgproc.minAreaRect(hull2f)
            val corners = arrayOfNulls<Point>(4)
            box.points(corners)
            val snapped = corners.map { r -> hull.minByOrNull { (it.x - r!!.x).pow(2) + (it.y - r.y).pow(2) }!! }
            if (snapped.toSet().size < 4) return null
            return orderQuad(snapped)
        } finally {
            hull2f.release(); approx.release()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Ajuste fino de bordes
    // ---------------------------------------------------------------------------------------------

    /**
     * Para cada lado busca, a lo largo de normales (±band px), el borde con gradiente de la polaridad
     * documento/fondo (prefiriendo el más externo para no quedarse en marcos impresos), ignora la piel,
     * ajusta una recta con RANSAC + Huber e interseca lados vecinos.
     */
    private fun refineLines(g: Grad, q: List<P>, skin: U8, band: Int, pol: Int, minGrad: Double = 12.0): List<P> {
        val centre = centroid(q)
        val lines = arrayOfNulls<DoubleArray>(4)
        val prof = DoubleArray(2 * band + 1)
        for (i in 0 until 4) {
            val a = q[i]; val b = q[(i + 1) % 4]
            val len = (b - a).norm()
            if (len < 1e-6) continue
            val d = (b - a) * (1.0 / len)
            var n = P(-d.y, d.x)
            if ((centre - (a + b) * 0.5).dot(n) > 0) n = n * -1.0
            val samples = max(16, (len / 4).toInt())
            val pts = ArrayList<P>(samples)
            for (si in 0 until samples) {
                val t = 0.06 + 0.88 * si / (samples - 1).toDouble()
                val p = a + (b - a) * t
                for (k in -band..band) {
                    val xi = (p.x + n.x * k).roundToInt()
                    val yi = (p.y + n.y * k).roundToInt()
                    prof[k + band] = if (xi < 1 || yi < 1 || xi >= g.w - 1 || yi >= g.h - 1 || skin.on(xi, yi)) {
                        0.0
                    } else {
                        val v = g.gxAt(xi, yi) * n.x + g.gyAt(xi, yi) * n.y
                        if (pol != 0 && v * pol <= 0) 0.0 else v
                    }
                }
                var kmax = 0
                for (k in prof.indices) if (abs(prof[k]) > abs(prof[kmax])) kmax = k
                val vmax = abs(prof[kmax])
                if (vmax <= minGrad) continue
                val sign = if (prof[kmax] >= 0) 1.0 else -1.0
                var kBest = kmax
                for (k in prof.size - 2 downTo kmax + 1) {
                    val v = prof[k] * sign
                    if (v >= 0.5 * vmax && v >= prof[k - 1] * sign && v >= prof[k + 1] * sign) {
                        kBest = k
                        break
                    }
                }
                pts += p + n * (kBest - band).toDouble()
            }
            if (pts.size >= 8) lines[i] = ransacLine(pts)
        }
        val out = ArrayList<P>(4)
        for (i in 0 until 4) {
            val l1 = lines[(i + 3) % 4]
            val l2 = lines[i]
            var p = if (l1 != null && l2 != null) intersect(l1, l2) else null
            if (p == null || (p - q[i]).norm() > 2.5 * band) p = q[i]
            out += P(p.x.coerceIn(0.0, (g.w - 1).toDouble()), p.y.coerceIn(0.0, (g.h - 1).toDouble()))
        }
        return orderQuad(out)
    }

    /** Ajuste final sobre la foto a ~1400 px: precisión de 1-2 px en el resultado. */
    private fun refineHighRes(rgba: Mat, qFull: List<P>, skinSmall: Mat, pol: Int, useChroma: Boolean): List<P> {
        val maxDim = max(rgba.cols(), rgba.rows()).toDouble()
        val r = min(1.0, REFINE_SIDE / maxDim)
        val big = Mat(); val bgr = Mat(); val single = Mat(); val skinBig = Mat()
        try {
            if (r < 1.0) {
                Imgproc.resize(rgba, big, Size((rgba.cols() * r).roundToInt().toDouble(), (rgba.rows() * r).roundToInt().toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            } else {
                rgba.copyTo(big)
            }
            Imgproc.cvtColor(big, bgr, Imgproc.COLOR_RGBA2BGR)
            if (useChroma) chromaImage(bgr, single) else Imgproc.cvtColor(bgr, single, Imgproc.COLOR_BGR2GRAY)
            Imgproc.resize(skinSmall, skinBig, single.size(), 0.0, 0.0, Imgproc.INTER_NEAREST)
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
            Imgproc.dilate(skinBig, skinBig, k)
            k.release()
            val g = Grad.of(single)
            val band = max(4, (0.008 * max(single.cols(), single.rows())).toInt())
            val refined = refineLines(g, qFull.map { it * r }, U8.of(skinBig), band, pol)
            return refined.map { it * (1.0 / r) }
        } finally {
            big.release(); bgr.release(); single.release(); skinBig.release()
        }
    }

    private fun ransacLine(pts: List<P>, iters: Int = 60, tol: Double = 1.5): DoubleArray {
        val rnd = java.util.Random(1L)
        var bestMask: BooleanArray? = null
        var bestCount = -1
        val n = pts.size
        repeat(iters) {
            val i = rnd.nextInt(n)
            var j = rnd.nextInt(n)
            if (j == i) j = (j + 1) % n
            val d = pts[j] - pts[i]
            val len = d.norm()
            if (len < 1e-3) return@repeat
            val nx = -d.y / len
            val ny = d.x / len
            val mask = BooleanArray(n)
            var count = 0
            for (k in 0 until n) {
                val dist = abs((pts[k].x - pts[i].x) * nx + (pts[k].y - pts[i].y) * ny)
                if (dist < tol) { mask[k] = true; count++ }
            }
            if (count > bestCount) { bestCount = count; bestMask = mask }
        }
        val mask = bestMask
        val use = if (mask != null && bestCount >= 5) pts.filterIndexed { k, _ -> mask[k] } else pts
        val m2f = MatOfPoint2f(*use.map { Point(it.x, it.y) }.toTypedArray())
        val line = Mat()
        try {
            Imgproc.fitLine(m2f, line, Imgproc.DIST_HUBER, 0.0, 0.01, 0.01)
            return doubleArrayOf(line.get(0, 0)[0], line.get(1, 0)[0], line.get(2, 0)[0], line.get(3, 0)[0])
        } finally {
            m2f.release(); line.release()
        }
    }

    private fun intersect(l1: DoubleArray, l2: DoubleArray): P? {
        val (vx1, vy1, x1, y1) = l1.let { listOf(it[0], it[1], it[2], it[3]) }
        val (vx2, vy2, x2, y2) = l2.let { listOf(it[0], it[1], it[2], it[3]) }
        val det = vx1 * (-vy2) - vy1 * (-vx2)
        if (abs(det) < 1e-6) return null
        val t = ((x2 - x1) * (-vy2) - (y2 - y1) * (-vx2)) / det
        val p = P(x1 + t * vx1, y1 + t * vy1)
        return if (p.x.isFinite() && p.y.isFinite()) p else null
    }

    // ---------------------------------------------------------------------------------------------
    // Puntuación
    // ---------------------------------------------------------------------------------------------

    private fun gradientThreshold(g: Grad): Double {
        // percentil 85 de la magnitud (sobre una muestra) * 0.5, mínimo 18
        val step = 7
        val mags = ArrayList<Float>(g.gx.size / step + 1)
        var i = 0
        while (i < g.gx.size) {
            mags += hypot(g.gx[i], g.gy[i])
            i += step
        }
        if (mags.isEmpty()) return 18.0
        mags.sort()
        val p85 = mags[((mags.size - 1) * 0.85).toInt()].toDouble()
        return max(18.0, p85 * 0.5)
    }

    /**
     * Fracción, por lado, de muestras con un gradiente fuerte, perpendicular al lado y de polaridad
     * consistente. Devuelve 0.5·media + 0.5·mínimo (un lado sin apoyo penaliza mucho).
     * Los lados que caen sobre el borde de la imagen son neutros (0.6).
     */
    private fun edgeSupport(q: List<P>, g: Grad, skin: U8, thr: Double): Double {
        val c = centroid(q)
        val perSide = DoubleArray(4)
        for (i in 0 until 4) {
            val a = q[i]; val b = q[(i + 1) % 4]
            val len = (b - a).norm()
            val d = (b - a) * (1.0 / max(len, 1e-9))
            var n = P(-d.y, d.x)
            if ((c - (a + b) * 0.5).dot(n) > 0) n = n * -1.0
            var pos = 0; var neg = 0; var total = 0; var border = 0
            val samples = max(10, (len / 3).toInt())
            for (si in 0 until samples) {
                val t = 0.05 + 0.90 * si / (samples - 1).toDouble()
                val p = a + (b - a) * t
                val x = p.x.roundToInt(); val y = p.y.roundToInt()
                if (x < 2 || y < 2 || x >= g.w - 2 || y >= g.h - 2) { border++; continue }
                if (skin.on(x, y)) continue
                total++
                var bestN = 0.0; var bestT = 0.0
                for (yy in y - 2..y + 2) for (xx in x - 2..x + 2) {
                    val gx = g.gxAt(xx, yy).toDouble(); val gy = g.gyAt(xx, yy).toDouble()
                    val vn = gx * n.x + gy * n.y
                    if (abs(vn) > abs(bestN)) { bestN = vn; bestT = abs(gx * d.x + gy * d.y) }
                }
                if (abs(bestN) > thr && abs(bestN) > 1.2 * bestT) {
                    if (bestN > 0) pos++ else neg++
                }
            }
            perSide[i] = if (total < 5) (if (border > 0) 0.6 else 0.0) else max(pos, neg).toDouble() / total
        }
        return 0.5 * perSide.average() + 0.5 * (perSide.minOrNull() ?: 0.0)
    }

    /** Media muestreada justo dentro y justo fuera de los lados (sin crear máscaras). */
    private fun inOutMeans(q: List<P>, img: U8): Pair<Double, Double>? {
        val off = max(4, (0.012 * max(img.w, img.h)).toInt()).toDouble()
        val c = centroid(q)
        var si = 0.0; var so = 0.0; var ni = 0; var no = 0
        for (i in 0 until 4) {
            val a = q[i]; val b = q[(i + 1) % 4]
            val len = (b - a).norm()
            val d = (b - a) * (1.0 / max(len, 1e-9))
            var n = P(-d.y, d.x)
            if ((c - (a + b) * 0.5).dot(n) > 0) n = n * -1.0
            for (k in 0 until 24) {
                val t = 0.1 + 0.8 * k / 23.0
                val p = a + (b - a) * t
                val xi = (p.x - n.x * off).roundToInt(); val yi = (p.y - n.y * off).roundToInt()
                val xo = (p.x + n.x * off).roundToInt(); val yo = (p.y + n.y * off).roundToInt()
                if (xi in 0 until img.w && yi in 0 until img.h) { si += img.at(xi, yi); ni++ }
                if (xo in 0 until img.w && yo in 0 until img.h) { so += img.at(xo, yo); no++ }
            }
        }
        if (ni < 10 || no < 10) return null
        return (si / ni) to (so / no)
    }

    private fun contrastScore(q: List<P>, img: U8): Double {
        val m = inOutMeans(q, img) ?: return 0.5
        return min(1.0, abs(m.first - m.second) / 60.0)
    }

    /** +1 si el fondo es más claro que el documento (gradiente hacia afuera positivo); -1 al revés. */
    private fun polarity(q: List<P>, img: U8): Int {
        val m = inOutMeans(q, img) ?: return 0
        return if (m.second > m.first) 1 else -1
    }

    /** Usar el canal de color solo cuando el documento se distingue del fondo por color y no por brillo. */
    private fun pickChroma(q: List<P>, gray: U8, chroma: U8): Boolean {
        val a = inOutMeans(q, gray) ?: return false
        val b = inOutMeans(q, chroma) ?: return false
        val dl = abs(a.first - a.second)
        val dc = abs(b.first - b.second)
        return dl < 15 && dc > 2 * dl
    }

    private fun cardAspectCloseness(q: List<P>): Double {
        val wTop = (q[1] - q[0]).norm(); val wBot = (q[2] - q[3]).norm()
        val hL = (q[3] - q[0]).norm(); val hR = (q[2] - q[1]).norm()
        val a = max(wTop + wBot, hL + hR) / max(1e-6, min(wTop + wBot, hL + hR))
        return 1.0 - min(1.0, abs(a - 1.586) / 0.6)
    }

    // ---------------------------------------------------------------------------------------------
    // Geometría
    // ---------------------------------------------------------------------------------------------

    private fun centroid(q: List<P>) = P(q.sumOf { it.x } / q.size, q.sumOf { it.y } / q.size)

    private fun polyArea(q: List<P>): Double {
        var s = 0.0
        for (i in q.indices) {
            val a = q[i]; val b = q[(i + 1) % q.size]
            s += a.x * b.y - b.x * a.y
        }
        return abs(s) * 0.5
    }

    private fun geometryOk(q: List<P>, w: Int, h: Int): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val a = q[i]; val b = q[(i + 1) % 4]; val c = q[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s == 0) return false
            if (sign == 0) sign = s else if (s != sign) return false
        }
        for (i in 0 until 4) {
            val prev = q[(i + 3) % 4]; val cur = q[i]; val next = q[(i + 1) % 4]
            val v1 = prev - cur; val v2 = next - cur
            val cos = (v1.dot(v2) / (v1.norm() * v2.norm() + 1e-9)).coerceIn(-1.0, 1.0)
            val ang = Math.toDegrees(acos(cos))
            if (ang < 45 || ang > 135) return false
        }
        val minSide = (0 until 4).minOf { (q[(it + 1) % 4] - q[it]).norm() }
        return minSide >= 0.08 * max(w, h)
    }

    /** ¿Todos los vértices de [inner] están dentro de [outer] (convexo) con tolerancia en px? */
    private fun containsQuad(outer: List<P>, inner: List<P>, tol: Double): Boolean {
        val c = centroid(outer)
        for (p in inner) {
            for (i in 0 until 4) {
                val a = outer[i]; val b = outer[(i + 1) % 4]
                val d = b - a
                val len = d.norm().coerceAtLeast(1e-9)
                var n = P(-d.y / len, d.x / len)
                if ((c - a).dot(n) < 0) n = n * -1.0 // n apunta hacia dentro
                if ((p - a).dot(n) < -tol) return false
            }
        }
        return true
    }

    /** Ordena 4 puntos como TL, TR, BR, BL (por ángulo alrededor del centro; robusto con giros de ~45°). */
    private fun orderQuad(pts: List<P>): List<P> {
        if (pts.size != 4) return pts
        val c = centroid(pts)
        val byAngle = pts.sortedBy { atan2(it.y - c.y, it.x - c.x) }
        val start = byAngle.indices.minByOrNull { byAngle[it].x + byAngle[it].y } ?: 0
        return List(4) { byAngle[(start + it) % 4] }
    }

    fun orderPoints(points: List<PointF>): List<PointF> {
        if (points.size != 4) return points
        val ordered = orderQuad(points.map { P(it.x.toDouble(), it.y.toDouble()) })
        return ordered.map { PointF(it.x.toFloat(), it.y.toFloat()) }
    }

    // ---------------------------------------------------------------------------------------------
    // Imágenes auxiliares
    // ---------------------------------------------------------------------------------------------

    /** Croma (distancia al gris en Lab) ×3, saturada a 255. */
    private fun chromaImage(bgr: Mat, dst: Mat) {
        val lab = Mat(); val ch = ArrayList<Mat>(3); val a = Mat(); val b = Mat(); val mag = Mat()
        try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, ch)
            ch[1].convertTo(a, CvType.CV_32F, 1.0, -128.0)
            ch[2].convertTo(b, CvType.CV_32F, 1.0, -128.0)
            Core.magnitude(a, b, mag)
            mag.convertTo(dst, CvType.CV_8U, 3.0, 0.0)
        } finally {
            lab.release(); ch.forEach { it.release() }; a.release(); b.release(); mag.release()
        }
    }

    /** Croma normalizado 0..255 (para segmentar documentos de color). */
    private fun chromaNormalized(aCh: Mat, bCh: Mat, dst: Mat) {
        val a = Mat(); val b = Mat(); val mag = Mat()
        try {
            aCh.convertTo(a, CvType.CV_32F, 1.0, -128.0)
            bCh.convertTo(b, CvType.CV_32F, 1.0, -128.0)
            Core.magnitude(a, b, mag)
            Core.normalize(mag, dst, 0.0, 255.0, Core.NORM_MINMAX, CvType.CV_8U)
        } finally {
            a.release(); b.release(); mag.release()
        }
    }

    /** Máscara de piel amplia (solo para ignorar dedos al buscar bordes). */
    private fun relaxedSkinMask(bgr: Mat, dst: Mat) {
        val ycc = Mat(); val hsv = Mat(); val m1 = Mat(); val lo = Mat(); val hi = Mat(); val hs = Mat()
        val kOpen = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        val kClose = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
        try {
            Imgproc.cvtColor(bgr, ycc, Imgproc.COLOR_BGR2YCrCb)
            Core.inRange(ycc, Scalar(40.0, 135.0, 77.0), Scalar(240.0, 180.0, 127.0), m1)
            Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV)
            Core.inRange(hsv, Scalar(0.0, 35.0, 45.0), Scalar(25.0, 200.0, 255.0), lo)
            Core.inRange(hsv, Scalar(165.0, 35.0, 45.0), Scalar(180.0, 200.0, 255.0), hi)
            Core.bitwise_or(lo, hi, hs)
            Core.bitwise_and(m1, hs, dst)
            Imgproc.morphologyEx(dst, dst, Imgproc.MORPH_OPEN, kOpen)
            Imgproc.morphologyEx(dst, dst, Imgproc.MORPH_CLOSE, kClose)
        } finally {
            ycc.release(); hsv.release(); m1.release(); lo.release(); hi.release(); hs.release()
            kOpen.release(); kClose.release()
        }
    }

    private fun elapsedMs(startNs: Long): Long = (System.nanoTime() - startNs) / 1_000_000L


    fun hasHumanSkinInMargins(bitmap: Bitmap, quad: NormalizedQuad? = null): Boolean {
        val rgba = ImageUtils.bitmapToRgbaMat(bitmap)
        val bgr = Mat()
        val small = Mat()
        val skinMask = Mat()
        try {
            val maxDim = max(rgba.cols(), rgba.rows()).toDouble()
            val scale = (360.0 / maxDim).coerceAtMost(1.0)
            val tw = (rgba.cols() * scale).roundToInt().coerceAtLeast(32)
            val th = (rgba.rows() * scale).roundToInt().coerceAtLeast(32)
            Imgproc.resize(rgba, small, Size(tw.toDouble(), th.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.cvtColor(small, bgr, Imgproc.COLOR_RGBA2BGR)
            buildStrictSkinMask(bgr, skinMask)

            val border = Mat.zeros(th, tw, CvType.CV_8UC1)
            try {
                if (quad != null) {
                    val pts = quad.asList().map { Point((it.x * tw).toDouble(), (it.y * th).toDouble()) }
                    val poly = MatOfPoint(*pts.toTypedArray())
                    val ringOuter = Mat.zeros(th, tw, CvType.CV_8UC1)
                    val ringInner = Mat.zeros(th, tw, CvType.CV_8UC1)
                    val erodeK = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(23.0, 23.0))
                    try {
                        Imgproc.fillPoly(ringOuter, listOf(poly), Scalar(255.0))
                        Imgproc.erode(ringOuter, ringInner, erodeK)
                        Core.subtract(ringOuter, ringInner, border)
                    } finally {
                        poly.release(); ringOuter.release(); ringInner.release(); erodeK.release()
                    }
                } else {
                    val mx = (tw * 0.14).roundToInt().coerceAtLeast(10)
                    val my = (th * 0.14).roundToInt().coerceAtLeast(10)
                    Imgproc.rectangle(border, Point(0.0, 0.0), Point(tw.toDouble(), my.toDouble()), Scalar(255.0), -1)
                    Imgproc.rectangle(border, Point(0.0, (th - my).toDouble()), Point(tw.toDouble(), th.toDouble()), Scalar(255.0), -1)
                    Imgproc.rectangle(border, Point(0.0, 0.0), Point(mx.toDouble(), th.toDouble()), Scalar(255.0), -1)
                    Imgproc.rectangle(border, Point((tw - mx).toDouble(), 0.0), Point(tw.toDouble(), th.toDouble()), Scalar(255.0), -1)
                }
                Core.bitwise_and(skinMask, border, border)
                val skinPixels = Core.countNonZero(border)
                return (skinPixels.toDouble() / (tw * th).coerceAtLeast(1).toDouble()) >= 0.012
            } finally {
                border.release()
            }
        } finally {
            rgba.release(); bgr.release(); small.release(); skinMask.release()
        }
    }

    /**
     * Máscara estricta de piel humana: exige saturación >= 40 y Cr >= 136 (YCrCb AND HSV)
     * para evitar falsos positivos sobre papel blanco iluminado con flash/linterna o papel crema.
     */
    private fun buildStrictSkinMask(bgr: Mat, dstSkinMask: Mat) {
        val ycrcb = Mat()
        val hsv = Mat()
        val maskYcc = Mat()
        val maskHsvLow = Mat()
        val maskHsvHigh = Mat()
        val maskHsv = Mat()
        val combined = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0))
        try {
            Imgproc.cvtColor(bgr, ycrcb, Imgproc.COLOR_BGR2YCrCb)
            Core.inRange(ycrcb, Scalar(50.0, 136.0, 78.0), Scalar(235.0, 176.0, 126.0), maskYcc)

            Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV)
            Core.inRange(hsv, Scalar(1.0, 40.0, 50.0), Scalar(22.0, 180.0, 240.0), maskHsvLow)
            Core.inRange(hsv, Scalar(168.0, 40.0, 50.0), Scalar(180.0, 180.0, 240.0), maskHsvHigh)
            Core.bitwise_or(maskHsvLow, maskHsvHigh, maskHsv)

            Core.bitwise_and(maskYcc, maskHsv, combined)
            Imgproc.morphologyEx(combined, dstSkinMask, Imgproc.MORPH_OPEN, kernel)
        } finally {
            ycrcb.release(); hsv.release(); maskYcc.release()
            maskHsvLow.release(); maskHsvHigh.release(); maskHsv.release()
            combined.release(); kernel.release()
        }
    }
}

class CornerStabilizer(
    private val alpha: Float = 0.28f,
    private val requiredStableFrames: Int = 4
) {
    private var current: NormalizedQuad? = null
    private var pendingJumpQuad: NormalizedQuad? = null
    private var missedFrames = 0
    var stableFrames = 0
        private set

    @Synchronized
    fun update(detected: NormalizedQuad?): NormalizedQuad? {
        if (detected == null) {
            missedFrames++
            pendingJumpQuad = null
            if (missedFrames >= 2) stableFrames = (stableFrames - 1).coerceAtLeast(0)
            if (missedFrames > 7) { current = null; stableFrames = 0 }
            return current
        }

        missedFrames = 0
        val prev = current
        if (prev == null) {
            current = detected
            pendingJumpQuad = null
            stableFrames = 1
            return current
        }

        val delta = maxMovement(prev, detected)
        if (delta > 0.18f) {
            val pending = pendingJumpQuad
            if (pending != null && maxMovement(pending, detected) < 0.09f) {
                current = detected; pendingJumpQuad = null; stableFrames = 1
            } else {
                pendingJumpQuad = detected
            }
            return current
        }

        pendingJumpQuad = null

        val effectiveAlpha = when {
            delta < 0.015f -> 0.08f
            delta < 0.045f -> alpha * 0.78f
            else -> alpha
        }

        val smoothed = NormalizedQuad(
            topLeft = lerp(prev.topLeft, detected.topLeft, effectiveAlpha),
            topRight = lerp(prev.topRight, detected.topRight, effectiveAlpha),
            bottomRight = lerp(prev.bottomRight, detected.bottomRight, effectiveAlpha),
            bottomLeft = lerp(prev.bottomLeft, detected.bottomLeft, effectiveAlpha),
            confidence = detected.confidence,
            stageName = detected.stageName
        )

        stableFrames = when {
            delta < 0.032f && detected.confidence >= 0.54f -> (stableFrames + 1).coerceAtMost(requiredStableFrames + 4)
            delta < 0.060f && detected.confidence >= 0.52f -> (stableFrames - 1).coerceAtLeast(0)
            else -> 0
        }

        current = smoothed
        return smoothed
    }

    fun stabilityProgress(): Float = (stableFrames.toFloat() / requiredStableFrames.toFloat()).coerceIn(0f, 1f)

    fun isReadyForAutoCapture(): Boolean = stableFrames >= requiredStableFrames

    @Synchronized
    fun resetStability() {
        stableFrames = 0
        pendingJumpQuad = null
    }

    /** Olvida también el marco suavizado (al girar el teléfono el anterior ya no corresponde). */
    @Synchronized
    fun resetAll() {
        current = null
        pendingJumpQuad = null
        missedFrames = 0
        stableFrames = 0
    }

    private fun lerp(a: SerializablePoint, b: SerializablePoint, t: Float): SerializablePoint =
        SerializablePoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    private fun maxMovement(a: NormalizedQuad, b: NormalizedQuad): Float {
        val listA = a.asList(); val listB = b.asList()
        var maxD = 0f
        for (i in 0..3) {
            val d = hypot(listA[i].x - listB[i].x, listA[i].y - listB[i].y)
            if (d > maxD) maxD = d
        }
        return maxD
    }
}
