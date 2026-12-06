package com.papiroscan.app.core.cv

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Quitar sombras (versión 1.2.0).
 *
 * Estima la luz que recibe el papel en cada zona y la divide, así el papel queda blanco y parejo
 * conservando tinta y colores. Mejoras frente a la versión anterior:
 *  - Sombras duras (la del celular o la mano): el borde de la sombra se ajusta a la imagen con un
 *    filtro guiado, en vez de dejar una franja oscura.
 *  - Fotos, logos y bloques oscuros ya no se «lavan»: solo cuenta como papel lo que es claro y del
 *    color del papel; lo demás toma la luz del papel que lo rodea.
 *  - Donde se aclara mucho (sombra profunda) se suaviza el grano del sensor.
 *
 * Probado con documentos sintéticos (tools/pruebas_sombras): en una sombra dura el error en el borde
 * baja de 56,6 a 15,2 y la variación del papel de 21,4 a 5,8; un bloque oscuro queda en 62-85
 * (original 80) en vez de 139-143.
 */
object ShadowRemover {
    private const val WORK_SIDE = 640.0
    private const val TARGET_WHITE = 248.0

    fun remove(bgr: Mat): Mat {
        val w = bgr.cols(); val h = bgr.rows()
        if (w < 32 || h < 32) return bgr.clone()
        val tmp = ArrayList<Mat>()
        fun <T : Mat> keep(m: T): T { tmp += m; return m }
        try {
            val s = (WORK_SIDE / max(w, h)).coerceAtMost(1.0)
            val sw = (w * s).roundToInt().coerceAtLeast(32); val sh = (h * s).roundToInt().coerceAtLeast(32)
            val small8 = keep(Mat()); Imgproc.resize(bgr, small8, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            val small = keep(Mat()); small8.convertTo(small, CvType.CV_32FC3)
            val gray8 = keep(Mat()); Imgproc.cvtColor(small8, gray8, Imgproc.COLOR_BGR2GRAY)
            val gray = keep(Mat()); gray8.convertTo(gray, CvType.CV_32F)

            // 1) Fondo local («papel» de cada zona): un cierre pequeño borra letras y líneas finas.
            val b = (max(5, (max(sw, sh) / 90.0).roundToInt())) or 1
            val kernel = keep(Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(b.toDouble(), b.toDouble())))
            val bg = keep(Mat()); Imgproc.morphologyEx(small, bg, Imgproc.MORPH_CLOSE, kernel)
            val k3 = keep(Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)))
            Imgproc.dilate(bg, bg, k3)
            val ch = ArrayList<Mat>(3); Core.split(bg, ch); tmp += ch
            val lum = keep(Mat()); Core.add(ch[0], ch[1], lum); Core.add(lum, ch[2], lum); Core.multiply(lum, Scalar(1.0 / 3.0), lum)

            // 2) Color del papel bien iluminado (percentil 95 de cada canal).
            val ref = DoubleArray(3) { c -> percentile95(ch[c]) }
            val refMean = ref.average().coerceAtLeast(1.0)

            // 3) Es papel si es claro y de su mismo color (las sombras oscurecen, no cambian mucho el tono).
            val lumSafe = keep(Mat()); Core.max(lum, Scalar(1.0), lumSafe)
            val chroma = keep(Mat.zeros(sh, sw, CvType.CV_32F))
            val t = keep(Mat())
            for (c in 0 until 3) {
                Core.divide(ch[c], lumSafe, t)
                Core.subtract(t, Scalar(ref[c] / refMean), t)
                Core.absdiff(t, Scalar(0.0), t)
                Core.add(chroma, t, chroma)
            }
            val m1 = keep(Mat()); Core.compare(lum, Scalar(0.30 * refMean), m1, Core.CMP_GT)
            val m2 = keep(Mat()); Core.compare(chroma, Scalar(0.30), m2, Core.CMP_LT)
            val valid8 = keep(Mat()); Core.bitwise_and(m1, m2, valid8)
            val validF = keep(Mat()); valid8.convertTo(validF, CvType.CV_32F, 1.0 / 255.0)

            // 4) Zonas que no son papel (fotos, logos, texto grueso): toman la luz del papel vecino.
            val valid3 = keep(Mat()); Core.merge(listOf(validF, validF, validF), valid3)
            val bgMasked = keep(Mat()); Core.multiply(bg, valid3, bgMasked)
            val filled = keep(Mat.zeros(sh, sw, CvType.CV_32FC3))
            val have = keep(Mat.zeros(sh, sw, CvType.CV_8U))
            val num = keep(Mat()); val den = keep(Mat()); val den3 = keep(Mat()); val cand = keep(Mat())
            val okA = keep(Mat()); val okB = keep(Mat()); val ok = keep(Mat())
            for (sig in doubleArrayOf(2.0, 6.0, 16.0, 40.0)) {
                Imgproc.GaussianBlur(bgMasked, num, Size(0.0, 0.0), sig)
                Imgproc.GaussianBlur(validF, den, Size(0.0, 0.0), sig)
                Core.compare(den, Scalar(0.15), okA, Core.CMP_GT)
                Core.compare(have, Scalar(0.0), okB, Core.CMP_EQ)
                Core.bitwise_and(okA, okB, ok)
                Core.max(den, Scalar(1e-6), den)
                Core.merge(listOf(den, den, den), den3)
                Core.divide(num, den3, cand)
                cand.copyTo(filled, ok)
                Core.bitwise_or(have, ok, have)
            }
            val notHave = keep(Mat()); Core.compare(have, Scalar(0.0), notHave, Core.CMP_EQ)
            filled.setTo(Scalar(ref[0], ref[1], ref[2]), notHave)
            bg.copyTo(filled, valid8)

            // 5) Suavizar la luz respetando los bordes de la sombra (filtro guiado por la imagen).
            val r = max(4, b)
            val eps = (0.02 * 255.0) * (0.02 * 255.0)
            val illumCh = ArrayList<Mat>(3); Core.split(filled, illumCh); tmp += illumCh
            val guided = guidedFilterChannels(gray, illumCh, r, eps); tmp += guided
            for (g in guided) Imgproc.GaussianBlur(g, g, Size(0.0, 0.0), 1.0)

            // 6) A tamaño completo, canal por canal (menos memoria): salida = foto × blanco / luz.
            val srcCh = ArrayList<Mat>(3); Core.split(bgr, srcCh); tmp += srcCh
            val outCh = ArrayList<Mat>(3)
            val full = keep(Mat()); val srcF = keep(Mat())
            for (c in 0 until 3) {
                Imgproc.resize(guided[c], full, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_CUBIC)
                Core.max(full, Scalar(12.0), full)
                Core.divide(TARGET_WHITE, full, full)
                srcCh[c].convertTo(srcF, CvType.CV_32F)
                Core.multiply(srcF, full, srcF)
                val o = Mat(); srcF.convertTo(o, CvType.CV_8U)
                outCh += o
            }
            full.release(); srcF.release()
            val out = Mat(); Core.merge(outCh, out)
            outCh.forEach { it.release() }

            // 7) Donde se aclaró mucho (sombra profunda) se suaviza el grano sin tocar los bordes del texto.
            val meanIllum = keep(Mat()); Core.add(guided[0], guided[1], meanIllum); Core.add(meanIllum, guided[2], meanIllum)
            Core.multiply(meanIllum, Scalar(1.0 / 3.0), meanIllum)
            val strong = keep(Mat()); Core.compare(meanIllum, Scalar(TARGET_WHITE / 1.7), strong, Core.CMP_LT)
            if (Core.countNonZero(strong) > 0) {
                val strongFull = keep(Mat()); Imgproc.resize(strong, strongFull, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)
                val smooth = keep(Mat()); Imgproc.bilateralFilter(out, smooth, 5, 18.0, 5.0)
                smooth.copyTo(out, strongFull)
            }
            return out
        } finally {
            tmp.forEach { runCatching { it.release() } }
        }
    }

    /** Filtro guiado (He et al.) de varios canales con la misma guía; devuelve Mats nuevos (CV_32F). */
    private fun guidedFilterChannels(guide: Mat, inputs: List<Mat>, r: Int, eps: Double): List<Mat> {
        val ks = Size((2 * r + 1).toDouble(), (2 * r + 1).toDouble())
        fun box(src: Mat, dst: Mat) = Imgproc.boxFilter(src, dst, -1, ks, Point(-1.0, -1.0), true, Core.BORDER_REFLECT)
        val mI = Mat(); box(guide, mI)
        val ii = Mat(); Core.multiply(guide, guide, ii)
        val vI = Mat(); box(ii, vI)
        val mI2 = Mat(); Core.multiply(mI, mI, mI2)
        Core.subtract(vI, mI2, vI); Core.add(vI, Scalar(eps), vI)
        val out = ArrayList<Mat>(inputs.size)
        val mp = Mat(); val ip = Mat(); val cIp = Mat(); val a = Mat(); val bb = Mat(); val ma = Mat(); val mb = Mat(); val tmp = Mat()
        try {
            for (p in inputs) {
                box(p, mp)
                Core.multiply(guide, p, ip); box(ip, cIp)
                Core.multiply(mI, mp, tmp); Core.subtract(cIp, tmp, cIp)
                Core.divide(cIp, vI, a)
                Core.multiply(a, mI, tmp); Core.subtract(mp, tmp, bb)
                box(a, ma); box(bb, mb)
                val q = Mat(); Core.multiply(ma, guide, q); Core.add(q, mb, q)
                out += q
            }
        } finally {
            listOf(mI, ii, vI, mI2, mp, ip, cIp, a, bb, ma, mb, tmp).forEach { it.release() }
        }
        return out
    }

    /** Percentil 95 de un canal CV_32F con valores 0-255. */
    private fun percentile95(channel: Mat): Double {
        val c8 = Mat(); channel.convertTo(c8, CvType.CV_8U)
        try {
            val n = (c8.total()).toInt()
            if (n == 0) return 245.0
            val bytes = ByteArray(n); c8.get(0, 0, bytes)
            val hist = IntArray(256); for (v in bytes) hist[v.toInt() and 0xFF]++
            val target = (n * 0.95).toInt(); var acc = 0
            for (i in 0 until 256) { acc += hist[i]; if (acc >= target) return i.toDouble().coerceAtLeast(40.0) }
            return 245.0
        } finally { c8.release() }
    }
}
