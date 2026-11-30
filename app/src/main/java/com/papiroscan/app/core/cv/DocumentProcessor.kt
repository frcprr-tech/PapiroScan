package com.papiroscan.app.core.cv

import android.graphics.Bitmap
import android.graphics.RectF
import kotlinx.serialization.Serializable
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Serializable
enum class FilterPreset(val displayName: String) {
    ORIGINAL("Original"),
    COLOR_MAGIC("Magia Color"),
    CRISP_COLOR("Nítido Color"),
    CRISP_DOCUMENT("Nítido B/N"),
    BLACK_AND_WHITE("Blanco/Negro"),
    GRAYSCALE("Grises HD"),
    THERMAL_RECEIPT("Recibo"),
    WHITEBOARD("Pizarra HD"),
    VINTAGE_RESTORE("Restaurar")
}

@Serializable
data class ImageAdjustments(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val sharpness: Float = 0.15f,
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    /** Quitar dedos (el nombre se conserva para no romper borradores y documentos guardados). */
    val cleanFingersAndShadows: Boolean = false,
    /** Quitar sombras: aplana la iluminación conservando colores. */
    val removeShadows: Boolean = false,
    /** Zonas pintadas a mano para borrar (dedos, manchas, grapas…); se rellenan con el papel. */
    val eraseStrokes: List<EraseStroke> = emptyList(),
    /** Máscaras PNG de objetos borrados con el Lazo IA (no destructivo: la foto original se conserva). */
    val eraseMasks: List<String> = emptyList(),
    /** "Blanco real": quita el tinte de la luz y deja el papel blanco, sin otros cambios (pensado para Original). */
    val trueWhite: Boolean = false
)

/** Trazo del borrador manual. Puntos normalizados (0..1) sobre la página ya girada; radio relativo al ancho. */
@Serializable
data class EraseStroke(val points: List<SerializablePoint>, val radius: Float)

data class SmartLassoResult(
    val cleanedBackgroundBitmap: Bitmap,
    val extractedObjectBitmap: Bitmap?,
    val objectBoundsNorm: RectF,
    /** Zona borrada (blanco = borrar). Se guarda como máscara para que el borrado no sea destructivo. */
    val removalMask: Bitmap? = null
)

object DocumentProcessor {

    fun renderFullPipeline(
        rawSource: Bitmap,
        quad: NormalizedQuad,
        bookTopBow: Float,
        bookBottomBow: Float,
        autoDeskew: Boolean,
        preset: FilterPreset,
        adjustments: ImageAdjustments,
        frame: ImageUtils.FrameGeometry? = null
    ): Bitmap {
        var stage = warpDocument(rawSource, quad, frame)

        if (abs(bookTopBow) >= 0.004f || abs(bookBottomBow) >= 0.004f) {
            val dewarped = BookDewarper.applyBookDewarp(stage, bookTopBow, bookBottomBow)
            stage.recycle()
            stage = dewarped
        }

        if (autoDeskew) {
            val deskewed = BookDewarper.autoDeskew(stage)
            stage.recycle()
            stage = deskewed
        }

        val finalBmp = applyEdits(stage, preset, adjustments)
        stage.recycle()
        return finalBmp
    }

    /** [frame]: si [source] es solo un recorte de la foto, la geometría de la foto completa (px del recorte). */
    fun warpDocument(source: Bitmap, quad: NormalizedQuad, frame: ImageUtils.FrameGeometry? = null): Bitmap {
        val w = source.width.toDouble()
        val h = source.height.toDouble()

        val tl = Point(quad.topLeft.x * w, quad.topLeft.y * h)
        val tr = Point(quad.topRight.x * w, quad.topRight.y * h)
        val br = Point(quad.bottomRight.x * w, quad.bottomRight.y * h)
        val bl = Point(quad.bottomLeft.x * w, quad.bottomLeft.y * h)

        val topWidth = hypot(tr.x - tl.x, tr.y - tl.y)
        val bottomWidth = hypot(br.x - bl.x, br.y - bl.y)
        val leftHeight = hypot(bl.x - tl.x, bl.y - tl.y)
        val rightHeight = hypot(br.x - tr.x, br.y - tr.y)

        val maxW = max(topWidth, bottomWidth).coerceAtLeast(32.0)
        val maxH = max(leftHeight, rightHeight).coerceAtLeast(32.0)
        val measuredAspect = maxW / maxH

        // La proporción real se calcula respecto al centro de la foto COMPLETA (no del recorte)
        val aspect3d = if (frame != null) {
            val ox = frame.offsetX; val oy = frame.offsetY
            estimateRectTrueAspectRatio(
                Point(tl.x + ox, tl.y + oy), Point(tr.x + ox, tr.y + oy),
                Point(br.x + ox, br.y + oy), Point(bl.x + ox, bl.y + oy),
                frame.width, frame.height
            )
        } else estimateRectTrueAspectRatio(tl, tr, br, bl, w, h)
        val finalAspect = if (aspect3d != null && aspect3d in (measuredAspect * 0.82)..(measuredAspect * 1.18)) {
            aspect3d
        } else {
            measuredAspect
        }.coerceIn(0.20, 5.0)

        val dstW: Int
        val dstH: Int
        if (finalAspect >= 1.0) {
            dstW = maxW.roundToInt().coerceIn(280, 3200)
            dstH = (dstW / finalAspect).roundToInt().coerceIn(200, 4200)
        } else {
            dstH = maxH.roundToInt().coerceIn(280, 4200)
            dstW = (dstH * finalAspect).roundToInt().coerceIn(200, 3200)
        }

        val srcMat = ImageUtils.bitmapToRgbaMat(source)
        val dstMat = Mat()
        val srcPts = MatOfPoint2f(tl, tr, br, bl)
        val dstPts = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((dstW - 1).toDouble(), 0.0),
            Point((dstW - 1).toDouble(), (dstH - 1).toDouble()),
            Point(0.0, (dstH - 1).toDouble())
        )
        val transform = Imgproc.getPerspectiveTransform(srcPts, dstPts)
        return try {
            Imgproc.warpPerspective(srcMat, dstMat, transform, Size(dstW.toDouble(), dstH.toDouble()), Imgproc.INTER_CUBIC)
            ImageUtils.rgbaMatToBitmap(dstMat)
        } finally {
            srcMat.release(); dstMat.release(); srcPts.release(); dstPts.release(); transform.release()
        }
    }

    private fun estimateRectTrueAspectRatio(
        tl: Point, tr: Point, br: Point, bl: Point, imgW: Double, imgH: Double
    ): Double? {
        val u0 = imgW * 0.5; val v0 = imgH * 0.5; val f = max(imgW, imgH) * 1.15
        val m1x = tl.x - u0; val m1y = tl.y - v0; val m2x = tr.x - u0; val m2y = tr.y - v0
        val m3x = bl.x - u0; val m3y = bl.y - v0; val m4x = br.x - u0; val m4y = br.y - v0
        val detA = (m2x - m4x) * (m3y - m4y) - (m2y - m4y) * (m3x - m4x)
        if (abs(detA) < 1e-3) return null
        val n2 = (m1x - m2x + m4x - m3x) * (m3y - m4y) - (m1y - m2y + m4y - m3y) * (m3x - m4x)
        val n3 = (m2x - m4x) * (m1y - m2y + m4y - m3y) - (m2y - m4y) * (m1x - m2x + m4x - m3x)
        val lambda2 = n2 / detA + 1.0; val lambda3 = n3 / detA + 1.0
        if (lambda2 <= 0.15 || lambda3 <= 0.15) return null
        val k2Val = lambda2 - 1.0; val k3Val = lambda3 - 1.0
        if (abs(k2Val) < 0.03 && abs(k3Val) < 0.03) return null
        val v1x = lambda2 * m2x - m1x; val v1y = lambda2 * m2y - m1y; val v1z = k2Val * f
        val v2x = lambda3 * m3x - m1x; val v2y = lambda3 * m3y - m1y; val v2z = k3Val * f
        val norm1 = sqrt(v1x * v1x + v1y * v1y + v1z * v1z)
        val norm2 = sqrt(v2x * v2x + v2y * v2y + v2z * v2z)
        if (norm2 < 1e-3) return null
        val ratio = norm1 / norm2
        return if (ratio.isFinite() && ratio > 0.1) ratio else null
    }

    fun applyEdits(warpedSource: Bitmap, preset: FilterPreset, adjustments: ImageAdjustments): Bitmap {
        val rgba = ImageUtils.bitmapToRgbaMat(warpedSource)
        val bgr = Mat()
        try {
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            var current = ImageUtils.rotateMatDegrees(bgr, adjustments.rotationDegrees)
            if (adjustments.flipHorizontal) {
                val flipped = Mat(); Core.flip(current, flipped, 1); current.release(); current = flipped
            }
            if (adjustments.flipVertical) {
                val flipped = Mat(); Core.flip(current, flipped, 0); current.release(); current = flipped
            }
            if (adjustments.cleanFingersAndShadows) {
                val cleaned = removeFingers(current)
                current.release(); current = cleaned
            }
            if (adjustments.removeShadows) {
                val flat = removeShadows(current)
                current.release(); current = flat
            }
            if (adjustments.eraseStrokes.isNotEmpty()) {
                val erased = eraseStrokes(current, adjustments.eraseStrokes)
                current.release(); current = erased
            }
            for (maskPath in adjustments.eraseMasks) {
                val erased = eraseWithMaskFile(current, maskPath) ?: continue
                current.release(); current = erased
            }
            val filtered = when (preset) {
                FilterPreset.ORIGINAL -> if (adjustments.trueWhite) applyTrueWhite(current) else current.clone()
                FilterPreset.COLOR_MAGIC -> applyColorMagic(current)
                FilterPreset.CRISP_COLOR -> applyCrispColor(current)
                FilterPreset.CRISP_DOCUMENT -> applyCrispDocument(current)
                FilterPreset.BLACK_AND_WHITE -> applyCleanBlackAndWhite(current)
                FilterPreset.GRAYSCALE -> applyGrayscaleHd(current)
                FilterPreset.THERMAL_RECEIPT -> applyThermalReceipt(current)
                FilterPreset.WHITEBOARD -> BookDewarper.enhanceWhiteboard(current)
                FilterPreset.VINTAGE_RESTORE -> BookDewarper.restoreVintageDocument(current)
            }
            current.release()
            val adjusted = applyManualAdjustments(filtered, adjustments)
            filtered.release()
            val outRgba = Mat()
            try {
                Imgproc.cvtColor(adjusted, outRgba, Imgproc.COLOR_BGR2RGBA)
                return ImageUtils.rgbaMatToBitmap(outRgba)
            } finally {
                outRgba.release(); adjusted.release()
            }
        } finally {
            rgba.release(); bgr.release()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Quitar dedos
    // ---------------------------------------------------------------------------------------------

    /**
     * Elimina dedos que entran desde el borde de la página.
     *
     * A diferencia de un umbral fijo de "color piel" (que borraba dibujos y letras de color y fallaba
     * con dedos muy iluminados), aquí la piel se mide RELATIVA al tono del papel de esa foto y cada
     * región candidata debe parecerse a un dedo: entra desde el borde, es redondeada (no un recuadro
     * impreso), tiene sombreado de volumen y no contiene trazos oscuros de impresión.
     * La zona se rellena con el papel que la rodea; no cambia el brillo del resto de la página.
     */
    fun removeFingers(bgr: Mat): Mat {
        if (bgr.cols() < 80 || bgr.rows() < 80) return bgr.clone()
        val found = detectFingerMask(bgr) ?: return bgr.clone()
        return try {
            fillWithSurroundingPaper(bgr, found.mask, found.skinSoft)
        } finally {
            found.mask.release()
            found.skinSoft.release()
        }
    }

    /** [mask]: dedos a borrar. [skinSoft]: cuánta piel hay alrededor de cada píxel (0-255). */
    class FingerMasks(val mask: Mat, val skinSoft: Mat)

    /** Borrador manual: rellena con el papel de alrededor todo lo que el usuario pintó. */
    fun eraseStrokes(bgr: Mat, strokes: List<EraseStroke>): Mat {
        val w = bgr.cols(); val h = bgr.rows()
        val mask = Mat.zeros(h, w, CvType.CV_8UC1)
        val everywhere = Mat(h, w, CvType.CV_8UC1, Scalar(255.0)) // sin protección de tinta: el usuario decide
        try {
            for (st in strokes) {
                val r = max(2, (st.radius * w).roundToInt())
                val pts = st.points.map { Point((it.x * w).toDouble(), (it.y * h).toDouble()) }
                if (pts.isEmpty()) continue
                Imgproc.circle(mask, pts[0], r, Scalar(255.0), -1)
                for (i in 1 until pts.size) {
                    Imgproc.line(mask, pts[i - 1], pts[i], Scalar(255.0), 2 * r)
                    Imgproc.circle(mask, pts[i], r, Scalar(255.0), -1)
                }
            }
            return fillWithSurroundingPaper(bgr, mask, everywhere)
        } finally {
            mask.release(); everywhere.release()
        }
    }

    /** Borra con una máscara guardada (Lazo IA); la máscara se escala al tamaño actual de la página. */
    fun eraseWithMaskFile(bgr: Mat, path: String): Mat? {
        val f = java.io.File(path)
        if (!f.exists()) return null
        val bmp = android.graphics.BitmapFactory.decodeFile(f.absolutePath) ?: return null
        val rgba = ImageUtils.bitmapToRgbaMat(bmp)
        bmp.recycle()
        val gray = Mat(); val mask = Mat()
        val everywhere = Mat(bgr.rows(), bgr.cols(), CvType.CV_8UC1, Scalar(255.0))
        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.resize(gray, mask, Size(bgr.cols().toDouble(), bgr.rows().toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Imgproc.threshold(mask, mask, 127.0, 255.0, Imgproc.THRESH_BINARY)
            if (Core.countNonZero(mask) == 0) return null
            return fillWithSurroundingPaper(bgr, mask, everywhere)
        } finally {
            rgba.release(); gray.release(); mask.release(); everywhere.release()
        }
    }

    /** Máscaras (tamaño completo, 8 bits) de los dedos detectados, o null si no hay ninguno. */
    fun detectFingerMask(bgr: Mat): FingerMasks? {
        val fullW = bgr.cols(); val fullH = bgr.rows()
        val s = (700.0 / max(fullW, fullH)).coerceAtMost(1.0)
        val sw = (fullW * s).roundToInt().coerceAtLeast(32)
        val sh = (fullH * s).roundToInt().coerceAtLeast(32)
        val n = sw * sh

        val small = Mat(); val ycc = Mat(); val gray = Mat(); val hsv = Mat()
        val cand = Mat(); val blurred = Mat(); val lap = Mat(); val labels = Mat(); val stats = Mat(); val cents = Mat()
        val outArr = ByteArray(n)
        val compMask = Mat(); val inner = Mat()
        val k5 = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        val k11 = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(11.0, 11.0))
        val k7 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        val k9 = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
        try {
            Imgproc.resize(bgr, small, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            // Papel de color piel (rosado, rojo, salmón): todo él parecería "dedo". Se omite la detección.
            run {
                val raw = Mat()
                try {
                    Imgproc.cvtColor(small, raw, Imgproc.COLOR_BGR2HSV)
                    val rawArr = ByteArray(n * 3).also { raw.get(0, 0, it) }
                    var skinLike = 0
                    for (i in 0 until n) {
                        val hh = rawArr[i * 3].toInt() and 0xFF
                        val ss = rawArr[i * 3 + 1].toInt() and 0xFF
                        val vv = rawArr[i * 3 + 2].toInt() and 0xFF
                        if ((hh <= 20 || hh >= 165) && ss > 70 && vv > 80) skinLike++
                    }
                    if (skinLike > n * 0.5) return null
                } finally { raw.release() }
            }
            // Independiente de la luz: balance de blancos/exposición tomando el papel como referencia y
            // luego se aplanan sombras y manchas de color del papel (así solo la piel queda "coloreada")
            normalizeToPaper(small)
            flattenLocalPaper(small)
            Imgproc.cvtColor(small, ycc, Imgproc.COLOR_BGR2YCrCb)
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_BGR2GRAY)
            Imgproc.cvtColor(small, hsv, Imgproc.COLOR_BGR2HSV)

            val yccArr = ByteArray(n * 3).also { ycc.get(0, 0, it) }
            val grayArr = ByteArray(n).also { gray.get(0, 0, it) }
            val hsvArr = ByteArray(n * 3).also { hsv.get(0, 0, it) }

            // Tono del papel: mediana de Cr/Cb en el 40 % de píxeles más claros
            val grayHist = IntArray(256)
            for (b in grayArr) grayHist[b.toInt() and 0xFF]++
            var acc = 0; var p60 = 255
            for (i in 0..255) { acc += grayHist[i]; if (acc >= n * 0.60) { p60 = i; break } }
            val crHist = IntArray(256); val cbHist = IntArray(256); var paperCount = 0
            for (i in 0 until n) {
                if ((grayArr[i].toInt() and 0xFF) >= p60) {
                    crHist[yccArr[i * 3 + 1].toInt() and 0xFF]++
                    cbHist[yccArr[i * 3 + 2].toInt() and 0xFF]++
                    paperCount++
                }
            }
            if (paperCount < 100) return null
            val cr0 = histMedian(crHist, paperCount)
            val cb0 = histMedian(cbHist, paperCount)

            // Candidatos: más rojizo y menos azulado que el papel, no demasiado oscuro
            val candArr = ByteArray(n)
            for (i in 0 until n) {
                val y = yccArr[i * 3].toInt() and 0xFF
                val cr = (yccArr[i * 3 + 1].toInt() and 0xFF) - cr0
                val cb = (yccArr[i * 3 + 2].toInt() and 0xFF) - cb0
                if (cr > 7 && cb < 2 && cr - cb > 12 && y > 60) candArr[i] = 255.toByte()
            }
            cand.create(sh, sw, CvType.CV_8UC1)
            cand.put(0, 0, candArr)
            Imgproc.morphologyEx(cand, cand, Imgproc.MORPH_OPEN, k5)
            Imgproc.morphologyEx(cand, cand, Imgproc.MORPH_CLOSE, k11)

            Imgproc.GaussianBlur(gray, blurred, Size(3.0, 3.0), 0.0)
            Imgproc.Laplacian(blurred, lap, CvType.CV_32F, 3, 1.0, 0.0)
            val lapArr = FloatArray(n).also { lap.get(0, 0, it) }

            // Tinta = trazos finos y oscuros (black-hat). La piel oscura es oscura pero no fina: no es tinta.
            val inkArr = ByteArray(n)
            run {
                val kb = max(5, (0.015 * max(sw, sh)).toInt()) or 1
                val kBh = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(kb.toDouble(), kb.toDouble()))
                val bh = Mat(); val inkM = Mat()
                try {
                    Imgproc.morphologyEx(gray, bh, Imgproc.MORPH_BLACKHAT, kBh)
                    Imgproc.threshold(bh, inkM, 35.0, 255.0, Imgproc.THRESH_BINARY)
                    inkM.get(0, 0, inkArr)
                } finally {
                    bh.release(); inkM.release(); kBh.release()
                }
            }

            val count = Imgproc.connectedComponentsWithStats(cand, labels, stats, cents, 8, CvType.CV_32S)
            if (count <= 1) return null
            val labelArr = IntArray(n).also { labels.get(0, 0, it) }
            val border = max(3, (0.01 * max(sw, sh)).toInt())
            var found = false

            for (c in 1 until count) {
                val bx = stats.get(c, Imgproc.CC_STAT_LEFT)[0].toInt()
                val by = stats.get(c, Imgproc.CC_STAT_TOP)[0].toInt()
                val bw = stats.get(c, Imgproc.CC_STAT_WIDTH)[0].toInt()
                val bh = stats.get(c, Imgproc.CC_STAT_HEIGHT)[0].toInt()
                val area = stats.get(c, Imgproc.CC_STAT_AREA)[0]
                val frac = area / n
                if (frac < 0.002 || frac > 0.20) continue
                // Debe entrar desde el borde de la página
                val touchesBorder = bx < border || by < border || bx + bw > sw - border || by + bh > sh - border
                if (!touchesBorder) continue
                val rectangularity = area / (bw.toDouble() * bh)
                if (rectangularity >= 0.95) continue // barras y recuadros impresos

                Core.compare(labels, Scalar(c.toDouble()), compMask, Core.CMP_EQ)
                Imgproc.erode(compMask, inner, k7)
                val innerArr = ByteArray(n).also { inner.get(0, 0, it) }
                var cnt = 0; var lapSum = 0.0; var ySum = 0.0; var ySq = 0.0; var dark = 0; var skinHue = 0
                for (y in by until by + bh) {
                    for (x in bx until bx + bw) {
                        val i = y * sw + x
                        if (innerArr[i].toInt() == 0) continue
                        cnt++
                        lapSum += abs(lapArr[i])
                        val yy = (yccArr[i * 3].toInt() and 0xFF).toDouble()
                        ySum += yy; ySq += yy * yy
                        if (inkArr[i].toInt() != 0) dark++
                        val hue = hsvArr[i * 3].toInt() and 0xFF
                        if (hue <= 25 || hue >= 165) skinHue++
                    }
                }
                if (cnt < 30) continue
                val tex = lapSum / cnt
                val yMean = ySum / cnt
                val yStd = sqrt((ySq / cnt - yMean * yMean).coerceAtLeast(0.0))
                val darkFrac = dark.toDouble() / cnt
                val hueFrac = skinHue.toDouble() / cnt
                val solidity = area / convexHullArea(compMask).coerceAtLeast(1.0)

                // Piel lisa sin ningún trazo de tinta: se aceptan formas menos compactas (pulgar con la
                // mano detrás, dedo cortado por el borde) que con el criterio estricto se descartaban.
                val clean = tex < 15.0 && darkFrac < 0.02
                val looksLikeFinger = tex >= 3.0 && tex < 30.0 && yStd > 6.0 && darkFrac < 0.12 &&
                    solidity > (if (clean) 0.42 else 0.55) && rectangularity < (if (clean) 0.95 else 0.88) &&
                    hueFrac > 0.6
                if (looksLikeFinger) {
                    // Copiar este componente a la máscara de salida
                    for (y in by until by + bh) for (x in bx until bx + bw) {
                        if (labelArr[y * sw + x] == c) outArr[y * sw + x] = 255.toByte()
                    }
                    found = true
                }
            }
            if (!found) return null

            // Crecer hacia el resto del dedo (uña clara, brillos) y su sombra gris sobre el papel:
            // solo píxeles del mismo color que el dedo detectado, sin cruzar bordes nítidos (recuadros
            // impresos) y nunca sobre tinta.
            run {
                val crs = IntArray(256); val cbs = IntArray(256); var cntSel = 0
                for (i in 0 until n) if (outArr[i].toInt() != 0) {
                    val cr = (yccArr[i * 3 + 1].toInt() and 0xFF) - cr0 + 128
                    val cb = (yccArr[i * 3 + 2].toInt() and 0xFF) - cb0 + 128
                    crs[cr.coerceIn(0, 255)]++; cbs[cb.coerceIn(0, 255)]++; cntSel++
                }
                val mcr = histMedian(crs, cntSel) - 128
                val mcb = histMedian(cbs, cntSel) - 128
                val gxM = Mat(); val gyM = Mat()
                Imgproc.Sobel(gray, gxM, CvType.CV_32F, 1, 0, 3)
                Imgproc.Sobel(gray, gyM, CvType.CV_32F, 0, 1, 3)
                val gxA = FloatArray(n).also { gxM.get(0, 0, it) }
                val gyA = FloatArray(n).also { gyM.get(0, 0, it) }
                gxM.release(); gyM.release()
                val weak = BooleanArray(n)
                for (i in 0 until n) {
                    if (inkArr[i].toInt() != 0) continue
                    if (gxA[i] * gxA[i] + gyA[i] * gyA[i] >= 120f * 120f) continue
                    val y = yccArr[i * 3].toInt() and 0xFF
                    val cr = (yccArr[i * 3 + 1].toInt() and 0xFF) - cr0
                    val cb = (yccArr[i * 3 + 2].toInt() and 0xFF) - cb0
                    val similar = abs(cr - mcr) < 9 && abs(cb - mcb) < 9 && cr > 2
                    val shadow = y < 205 && abs(cr) < 6 && abs(cb) < 6
                    // yema rosada y uña clara: cualquier tono más rojo que el papel
                    val reddish = cr > 3 && cr - cb > 6
                    weak[i] = similar || shadow || reddish
                }
                val iterations = max(8, (0.03 * max(sw, sh)).toInt())
                var cur = outArr
                repeat(iterations) {
                    val next = cur.copyOf()
                    var changed = false
                    for (y in 0 until sh) for (x in 0 until sw) {
                        val i = y * sw + x
                        if (cur[i].toInt() != 0 || !weak[i]) continue
                        val hit = (x > 0 && cur[i - 1].toInt() != 0) || (x < sw - 1 && cur[i + 1].toInt() != 0) ||
                            (y > 0 && cur[i - sw].toInt() != 0) || (y < sh - 1 && cur[i + sw].toInt() != 0) ||
                            (x > 0 && y > 0 && cur[i - sw - 1].toInt() != 0) || (x < sw - 1 && y > 0 && cur[i - sw + 1].toInt() != 0) ||
                            (x > 0 && y < sh - 1 && cur[i + sw - 1].toInt() != 0) || (x < sw - 1 && y < sh - 1 && cur[i + sw + 1].toInt() != 0)
                        if (hit) { next[i] = 255.toByte(); changed = true }
                    }
                    cur = next
                    if (!changed) return@repeat
                }
                System.arraycopy(cur, 0, outArr, 0, n)
            }

            // Uñas pintadas, anillos o la sombra oscura pegada al dedo: manchas SÓLIDAS que no son papel
            // (no trazos finos de tinta), que tocan el dedo y quedan casi enteras a poca distancia de él.
            run {
                val grayArr = ByteArray(n).also { gray.get(0, 0, it) }
                val nonPaper = Mat(sh, sw, CvType.CV_8UC1)
                val np = ByteArray(n)
                for (i in 0 until n) {
                    val g = grayArr[i].toInt() and 0xFF
                    val cr = (yccArr[i * 3 + 1].toInt() and 0xFF) - cr0
                    val cb = (yccArr[i * 3 + 2].toInt() and 0xFF) - cb0
                    if (abs(g - 235) + abs(cr) + abs(cb) > 45) np[i] = 1
                }
                nonPaper.put(0, 0, np)
                val ks = max(5, (0.012 * max(sw, sh)).toInt()) or 1
                val kSolid = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(ks.toDouble(), ks.toDouble()))
                Imgproc.morphologyEx(nonPaper, nonPaper, Imgproc.MORPH_OPEN, kSolid)
                kSolid.release()
                val finger = Mat(sh, sw, CvType.CV_8UC1).also { it.put(0, 0, outArr) }
                val reachK = (0.08 * max(sw, sh)).toInt() or 1
                val kReach = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(reachK.toDouble(), reachK.toDouble()))
                val reach = Mat(); Imgproc.dilate(finger, reach, kReach); kReach.release()
                val near = Mat(); Imgproc.dilate(finger, near, Mat.ones(3, 3, CvType.CV_8U))
                val lab2 = Mat()
                val nComp = Imgproc.connectedComponents(nonPaper, lab2, 8, CvType.CV_32S)
                if (nComp > 1) {
                    val labArr = IntArray(n).also { lab2.get(0, 0, it) }
                    val reachArr = ByteArray(n).also { reach.get(0, 0, it) }
                    val nearArr = ByteArray(n).also { near.get(0, 0, it) }
                    val touches = BooleanArray(nComp); val total = IntArray(nComp); val outside = IntArray(nComp)
                    for (i in 0 until n) {
                        val l = labArr[i]; if (l == 0) continue
                        total[l]++
                        if (reachArr[i].toInt() == 0) outside[l]++
                        if (nearArr[i].toInt() != 0) touches[l] = true
                    }
                    for (i in 0 until n) {
                        val l = labArr[i]
                        if (l != 0 && touches[l] && outside[l] < 0.15 * total[l] && reachArr[i].toInt() != 0) outArr[i] = 255.toByte()
                    }
                }
                nonPaper.release(); finger.release(); reach.release(); near.release(); lab2.release()
            }

            val out = Mat(sh, sw, CvType.CV_8UC1)
            out.put(0, 0, outArr)
            val kd = max(9, (0.02 * max(sw, sh)).toInt()) or 1
            val kGrow = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(kd.toDouble(), kd.toDouble()))
            Imgproc.dilate(out, out, kGrow)
            kGrow.release()
            val full = Mat()
            Imgproc.resize(out, full, Size(fullW.toDouble(), fullH.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            out.release()
            val soft = Mat()
            val softFull = Mat()
            Imgproc.GaussianBlur(cand, soft, Size(0.0, 0.0), 6.0)
            Imgproc.resize(soft, softFull, Size(fullW.toDouble(), fullH.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            soft.release()
            return FingerMasks(full, softFull)
        } finally {
            small.release(); ycc.release(); gray.release(); hsv.release(); cand.release(); blurred.release()
            lap.release(); labels.release(); stats.release(); cents.release()
            compMask.release(); inner.release(); k5.release(); k11.release(); k7.release(); k9.release()
        }
    }

    /** Balance de blancos y exposición usando el papel (40 % de píxeles más claros) como blanco. */
    private fun normalizeToPaper(small: Mat) {
        val n = small.cols() * small.rows()
        val gray = Mat()
        Imgproc.cvtColor(small, gray, Imgproc.COLOR_BGR2GRAY)
        val g = ByteArray(n).also { gray.get(0, 0, it) }
        gray.release()
        val px = ByteArray(n * 3).also { small.get(0, 0, it) }
        val hist = IntArray(256)
        for (b in g) hist[b.toInt() and 0xFF]++
        var acc = 0; var p60 = 255
        for (i in 0..255) { acc += hist[i]; if (acc >= n * 0.60) { p60 = i; break } }
        val hb = IntArray(256); val hg = IntArray(256); val hr = IntArray(256)
        var cnt = 0
        for (i in 0 until n) {
            if ((g[i].toInt() and 0xFF) >= p60) {
                hb[px[i * 3].toInt() and 0xFF]++
                hg[px[i * 3 + 1].toInt() and 0xFF]++
                hr[px[i * 3 + 2].toInt() and 0xFF]++
                cnt++
            }
        }
        if (cnt < 50) return
        val rb = histMedian(hb, cnt).coerceAtLeast(25).toDouble()
        val rg = histMedian(hg, cnt).coerceAtLeast(25).toDouble()
        val rr = histMedian(hr, cnt).coerceAtLeast(25).toDouble()
        Core.multiply(small, Scalar(235.0 / rb, 235.0 / rg, 235.0 / rr), small)
        if ((rb + rg + rr) / 3.0 < 150.0) {
            // Poca luz: la ganancia amplifica el ruido; se suaviza conservando bordes
            val tmp = Mat()
            Imgproc.bilateralFilter(small, tmp, 7, 30.0, 7.0)
            tmp.copyTo(small)
            tmp.release()
        }
    }

    /** Divide cada canal por el nivel local del papel (filtro de máximo más ancho que un dedo). */
    private fun flattenLocalPaper(small: Mat) {
        val w = small.cols(); val h = small.rows()
        val k = max(15, (0.18 * max(w, h)).toInt()) or 1
        val kk = max(5, k / 4) or 1
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(kk.toDouble(), kk.toDouble()))
        val channels = ArrayList<Mat>(3)
        val outs = ArrayList<Mat>(3)
        try {
            Core.split(small, channels)
            for (c in channels) {
                val sm = Mat(); val bg = Mat(); val bgF = Mat(); val cF = Mat(); val o = Mat()
                try {
                    Imgproc.resize(c, sm, Size(max(1, w / 4).toDouble(), max(1, h / 4).toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                    Imgproc.dilate(sm, bg, kernel)
                    Imgproc.GaussianBlur(bg, bg, Size(0.0, 0.0), kk / 3.0)
                    Imgproc.resize(bg, bgF, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                    bgF.convertTo(bgF, CvType.CV_32F)
                    Core.max(bgF, Scalar(20.0), bgF)
                    c.convertTo(cF, CvType.CV_32F)
                    Core.divide(cF, bgF, o, 235.0)
                    val o8 = Mat()
                    o.convertTo(o8, CvType.CV_8U)
                    outs += o8
                } finally {
                    sm.release(); bg.release(); bgF.release(); cF.release(); o.release()
                }
            }
            Core.merge(outs, small)
        } finally {
            channels.forEach { it.release() }
            outs.forEach { it.release() }
            kernel.release()
        }
    }

    private fun histMedian(hist: IntArray, total: Int): Int {
        var acc = 0
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= total / 2) return i
        }
        return 128
    }

    private fun convexHullArea(mask8u: Mat): Double {
        val pts = MatOfPoint()
        val idx = MatOfInt()
        try {
            Core.findNonZero(mask8u, pts)
            if (pts.rows() < 3) return 0.0
            Imgproc.convexHull(pts, idx)
            val all = pts.toArray()
            val hull = MatOfPoint(*idx.toArray().map { all[it] }.toTypedArray())
            return try { Imgproc.contourArea(hull) } finally { hull.release() }
        } finally {
            pts.release(); idx.release()
        }
    }

    /**
     * Rellena la máscara con el papel que la rodea: se reconstruye sobre una copia pequeña sin texto
     * (filtro de máximo) para no arrastrar letras, y se mezcla con un borde suave.
     */
    private fun fillWithSurroundingPaper(bgr: Mat, mask: Mat, skinSoft: Mat): Mat {
        val w = bgr.cols(); val h = bgr.rows()
        val s = (400.0 / max(w, h)).coerceAtMost(1.0)
        val sz = Size((w * s).roundToInt().coerceAtLeast(16).toDouble(), (h * s).roundToInt().coerceAtLeast(16).toDouble())
        val small = Mat(); val smallMask = Mat(); val bg = Mat(); val filled = Mat(); val big = Mat()
        val alpha = Mat(); val alpha3 = Mat(); val srcF = Mat(); val bigF = Mat(); val diff = Mat(); val out = Mat()
        val k3 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        val k7 = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0))
        try {
            Imgproc.resize(bgr, small, sz, 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.resize(mask, smallMask, sz, 0.0, 0.0, Imgproc.INTER_NEAREST)
            Imgproc.threshold(smallMask, smallMask, 127.0, 255.0, Imgproc.THRESH_BINARY)
            Imgproc.dilate(smallMask, smallMask, k3)
            Imgproc.dilate(small, bg, k7) // quita el texto antes de reconstruir el papel
            Photo.inpaint(bg, smallMask, filled, 9.0, Photo.INPAINT_TELEA)
            Imgproc.GaussianBlur(filled, filled, Size(5.0, 5.0), 0.0)
            Imgproc.resize(filled, big, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)

            mask.convertTo(alpha, CvType.CV_32F, 1.0 / 255.0)
            run {
                // Dentro de la máscara el relleno es total (sin "fantasma" del dedo); solo se difumina hacia afuera
                val hard = Mat()
                Imgproc.threshold(alpha, hard, 0.5, 1.0, Imgproc.THRESH_BINARY)
                Imgproc.GaussianBlur(alpha, alpha, Size(0.0, 0.0), 3.0)
                Core.max(alpha, hard, alpha)
                hard.release()
            }
            // Nunca pintar sobre tinta: trazos finos y oscuros (black-hat) fuera de zonas de piel.
            // Así, si la máscara toca texto por error, el texto se conserva; los pliegues del dedo no.
            run {
                val g = Mat(); val gb = Mat(); val bh = Mat(); val ink = Mat(); val darker = Mat(); val gF = Mat(); val gbF = Mat()
                val notSkin = Mat()
                val k = max(5, (0.012 * max(w, h)).toInt()) or 1
                val kEll = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(k.toDouble(), k.toDouble()))
                try {
                    Imgproc.cvtColor(bgr, g, Imgproc.COLOR_BGR2GRAY)
                    Imgproc.cvtColor(big, gb, Imgproc.COLOR_BGR2GRAY)
                    Imgproc.morphologyEx(g, bh, Imgproc.MORPH_BLACKHAT, kEll)
                    Imgproc.threshold(bh, ink, 35.0, 255.0, Imgproc.THRESH_BINARY)
                    g.convertTo(gF, CvType.CV_32F)
                    gb.convertTo(gbF, CvType.CV_32F, 0.70)
                    Core.compare(gF, gbF, darker, Core.CMP_LT)
                    Core.bitwise_and(ink, darker, ink)
                    Imgproc.threshold(skinSoft, notSkin, 110.0, 255.0, Imgproc.THRESH_BINARY_INV)
                    Core.bitwise_and(ink, notSkin, ink)
                    Imgproc.dilate(ink, ink, k3)
                    alpha.setTo(Scalar(0.0), ink)
                } finally {
                    g.release(); gb.release(); bh.release(); ink.release(); darker.release(); gF.release(); gbF.release()
                    notSkin.release(); kEll.release()
                }
            }
            Imgproc.cvtColor(alpha, alpha3, Imgproc.COLOR_GRAY2BGR)
            bgr.convertTo(srcF, CvType.CV_32FC3)
            big.convertTo(bigF, CvType.CV_32FC3)
            Core.subtract(bigF, srcF, diff)
            Core.multiply(diff, alpha3, diff)
            Core.add(srcF, diff, srcF)
            srcF.convertTo(out, CvType.CV_8UC3)
            return out.clone()
        } finally {
            small.release(); smallMask.release(); bg.release(); filled.release(); big.release()
            alpha.release(); alpha3.release(); srcF.release(); bigF.release(); diff.release(); out.release()
            k3.release(); k7.release()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Quitar sombras
    // ---------------------------------------------------------------------------------------------

    /**
     * Aplana la iluminación canal por canal (sombras de la mano o del teléfono, viñeteado) sin
     * convertir a gris: el papel queda blanco uniforme y los colores impresos se conservan.
     */
    fun removeShadows(bgr: Mat): Mat {
        val w = bgr.cols(); val h = bgr.rows()
        if (w < 32 || h < 32) return bgr.clone()
        val s = (320.0 / max(w, h)).coerceAtMost(1.0)
        val smallSize = Size((w * s).roundToInt().coerceAtLeast(16).toDouble(), (h * s).roundToInt().coerceAtLeast(16).toDouble())
        val channels = ArrayList<Mat>(3)
        val outChannels = ArrayList<Mat>(3)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(15.0, 15.0))
        try {
            Core.split(bgr, channels)
            for (c in channels) {
                val small = Mat(); val bg = Mat(); val bgF = Mat(); val cF = Mat(); val norm = Mat()
                try {
                    Imgproc.resize(c, small, smallSize, 0.0, 0.0, Imgproc.INTER_AREA)
                    Imgproc.dilate(small, bg, kernel)          // el fondo es el papel (lo más claro)
                    Imgproc.medianBlur(bg, bg, 21)
                    Imgproc.GaussianBlur(bg, bg, Size(0.0, 0.0), 6.0)
                    Imgproc.resize(bg, bgF, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                    bgF.convertTo(bgF, CvType.CV_32F)
                    Core.max(bgF, Scalar(20.0), bgF)
                    c.convertTo(cF, CvType.CV_32F)
                    Core.divide(cF, bgF, norm, 245.0)
                    val o = Mat()
                    norm.convertTo(o, CvType.CV_8U)
                    outChannels += o
                } finally {
                    small.release(); bg.release(); bgF.release(); cF.release(); norm.release()
                }
            }
            val merged = Mat()
            Core.merge(outChannels, merged)
            return merged
        } finally {
            channels.forEach { it.release() }
            outChannels.forEach { it.release() }
            kernel.release()
        }
    }

    fun segmentAndCleanWithSmartLasso(source: Bitmap, lassoNormPoints: List<SerializablePoint>): SmartLassoResult? {
        if (lassoNormPoints.size < 3 || source.width < 32 || source.height < 32) return null
        val fullRgba = ImageUtils.bitmapToRgbaMat(source)
        val fullBgr = Mat(); val smallBgr = Mat(); val gcMask = Mat()
        val bgModel = Mat(); val fgModel = Mat(); val binSmall = Mat()
        val binFull = Mat(); val binDilated = Mat(); val inpaintedBgr = Mat(); val outCleanRgba = Mat()

        try {
            Imgproc.cvtColor(fullRgba, fullBgr, Imgproc.COLOR_RGBA2BGR)
            val fullW = fullBgr.cols(); val fullH = fullBgr.rows()
            val minXNorm = lassoNormPoints.minOf { it.x }.coerceIn(0f, 1f)
            val maxXNorm = lassoNormPoints.maxOf { it.x }.coerceIn(0f, 1f)
            val minYNorm = lassoNormPoints.minOf { it.y }.coerceIn(0f, 1f)
            val maxYNorm = lassoNormPoints.maxOf { it.y }.coerceIn(0f, 1f)
            if (maxXNorm - minXNorm < 0.015f || maxYNorm - minYNorm < 0.015f) return null

            val scale = (680.0 / max(fullW, fullH)).coerceAtMost(1.0)
            val sw = (fullW * scale).roundToInt().coerceAtLeast(32); val sh = (fullH * scale).roundToInt().coerceAtLeast(32)
            Imgproc.resize(fullBgr, smallBgr, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)

            gcMask.create(sh, sw, CvType.CV_8UC1)
            gcMask.setTo(Scalar(Imgproc.GC_BGD.toDouble()))

            val polyPts = lassoNormPoints.map { Point((it.x * sw).toDouble().coerceIn(0.0, (sw - 1).toDouble()), (it.y * sh).toDouble().coerceIn(0.0, (sh - 1).toDouble())) }
            val polyMat = MatOfPoint(*polyPts.toTypedArray())
            val insideMask = Mat.zeros(sh, sw, CvType.CV_8UC1)
            val erodedInside = Mat()
            val erodeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
            try {
                Imgproc.fillPoly(insideMask, listOf(polyMat), Scalar(255.0))
                gcMask.setTo(Scalar(Imgproc.GC_PR_FGD.toDouble()), insideMask)
                Imgproc.erode(insideMask, erodedInside, erodeKernel)
                if (Core.countNonZero(erodedInside) > 25) gcMask.setTo(Scalar(Imgproc.GC_FGD.toDouble()), erodedInside)

                val rect = Rect((minXNorm * sw).roundToInt().coerceIn(0, sw - 2), (minYNorm * sh).roundToInt().coerceIn(0, sh - 2), ((maxXNorm - minXNorm) * sw).roundToInt().coerceIn(2, sw), ((maxYNorm - minYNorm) * sh).roundToInt().coerceIn(2, sh))
                runCatching { Imgproc.grabCut(smallBgr, gcMask, rect, bgModel, fgModel, 3, Imgproc.GC_INIT_WITH_MASK) }

                binSmall.create(sh, sw, CvType.CV_8UC1); binSmall.setTo(Scalar(0.0))
                val fgd = Mat(); val prFgd = Mat()
                try {
                    Core.compare(gcMask, Scalar(Imgproc.GC_FGD.toDouble()), fgd, Core.CMP_EQ)
                    Core.compare(gcMask, Scalar(Imgproc.GC_PR_FGD.toDouble()), prFgd, Core.CMP_EQ)
                    Core.bitwise_or(fgd, prFgd, binSmall)
                } finally { fgd.release(); prFgd.release() }
                if (Core.countNonZero(binSmall) < max(16, Core.countNonZero(insideMask) / 20)) insideMask.copyTo(binSmall)
            } finally { polyMat.release(); insideMask.release(); erodedInside.release(); erodeKernel.release() }

            Imgproc.resize(binSmall, binFull, Size(fullW.toDouble(), fullH.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)

            val contours = ArrayList<MatOfPoint>(); val hier = Mat()
            var objLeft = (minXNorm * fullW).roundToInt(); var objTop = (minYNorm * fullH).roundToInt()
            var objRight = (maxXNorm * fullW).roundToInt(); var objBottom = (maxYNorm * fullH).roundToInt()
            try {
                Imgproc.findContours(binFull.clone(), contours, hier, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
                val largest = contours.maxByOrNull { Imgproc.contourArea(it) }
                if (largest != null && Imgproc.contourArea(largest) > 25.0) {
                    val br = Imgproc.boundingRect(largest)
                    objLeft = br.x.coerceIn(0, fullW - 1); objTop = br.y.coerceIn(0, fullH - 1)
                    objRight = (br.x + br.width).coerceIn(objLeft + 1, fullW); objBottom = (br.y + br.height).coerceIn(objTop + 1, fullH)
                }
            } finally { contours.forEach { it.release() }; hier.release() }

            val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
            try { Imgproc.dilate(binFull, binDilated, dilateKernel) } finally { dilateKernel.release() }

            Photo.inpaint(fullBgr, binDilated, inpaintedBgr, 9.0, Photo.INPAINT_TELEA)
            Imgproc.cvtColor(inpaintedBgr, outCleanRgba, Imgproc.COLOR_BGR2RGBA)
            val cleanedBmp = ImageUtils.rgbaMatToBitmap(outCleanRgba)

            val cropRect = Rect(objLeft, objTop, (objRight - objLeft).coerceAtLeast(1), (objBottom - objTop).coerceAtLeast(1))
            val subRgba = fullRgba.submat(cropRect); val subMask = binFull.submat(cropRect)
            val extractedBmp = try {
                val chans = ArrayList<Mat>(4); Core.split(subRgba, chans)
                try {
                    subMask.copyTo(chans[3])
                    val mergedObj = Mat(); Core.merge(chans, mergedObj)
                    try { ImageUtils.rgbaMatToBitmap(mergedObj) } finally { mergedObj.release() }
                } finally { chans.forEach { it.release() } }
            } finally { subRgba.release(); subMask.release() }

            val maskBmp = run {
                val maskRgba = Mat()
                try {
                    Imgproc.cvtColor(binDilated, maskRgba, Imgproc.COLOR_GRAY2RGBA)
                    ImageUtils.rgbaMatToBitmap(maskRgba)
                } finally { maskRgba.release() }
            }
            return SmartLassoResult(
                cleanedBmp, extractedBmp,
                RectF(objLeft.toFloat() / fullW, objTop.toFloat() / fullH, objRight.toFloat() / fullW, objBottom.toFloat() / fullH),
                maskBmp
            )
        } finally {
            fullRgba.release(); fullBgr.release(); smallBgr.release(); gcMask.release()
            bgModel.release(); fgModel.release(); binSmall.release(); binFull.release()
            binDilated.release(); inpaintedBgr.release(); outCleanRgba.release()
        }
    }

    private fun applyColorMagic(bgr: Mat): Mat {
        val lab = Mat(); val converted = Mat(); val chans = ArrayList<Mat>(3)
        try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab); Core.split(lab, chans)
            neutralizePaperCast(chans)
            val lNorm = normalizeIlluminationPro(chans[0]); val lBlend = Mat()
            Core.addWeighted(lNorm, 0.84, chans[0], 0.16, 0.0, lBlend)
            val (pLow, pHigh) = computePercentiles(lBlend, 0.02, 0.86)
            val lToned = applyToneCurveLut(lBlend, pLow.coerceIn(10, 52), pHigh.coerceIn(192, 240), 1.12)
            val aBoost = Mat(); val bBoost = Mat()
            chans[1].convertTo(aBoost, -1, 1.14, 128.0 * (1.0 - 1.14))
            chans[2].convertTo(bBoost, -1, 1.14, 128.0 * (1.0 - 1.14))
            chans[0].release(); chans[1].release(); chans[2].release()
            chans[0] = lToned; chans[1] = aBoost; chans[2] = bBoost
            Core.merge(chans, lab); Imgproc.cvtColor(lab, converted, Imgproc.COLOR_Lab2BGR)
            lNorm.release(); lBlend.release()
            return unsharpMask(converted, 1.0, 0.38)
        } finally { chans.forEach { it.release() }; lab.release(); converted.release() }
    }

    /**
     * Quita el tinte de la luz (LED azulado, bombillo cálido) tomando el papel como referencia: el 30 %
     * más claro de la página debe quedar neutro. Medido en fotos reales: el tinte de la luz cae sobre el
     * eje azul-amarillo y es pequeño (|b| ≤ 10), mientras que un papel de color (recibo amarillo o verde)
     * tiene mucho más color o se aleja por el eje verde-rojo; esos se respetan.
     */
    private fun neutralizePaperCast(chans: List<Mat>) {
        val l = chans[0]; val a = chans[1]; val b = chans[2]
        val n = l.rows() * l.cols()
        if (n < 100) return
        val la = ByteArray(n).also { l.get(0, 0, it) }
        val aa = ByteArray(n).also { a.get(0, 0, it) }
        val ba = ByteArray(n).also { b.get(0, 0, it) }
        val hist = IntArray(256)
        val step = max(1, n / 200_000)
        var cnt = 0
        var i = 0
        while (i < n) { hist[la[i].toInt() and 0xFF]++; cnt++; i += step }
        var acc = 0; var thr = 255
        for (v in 255 downTo 0) { acc += hist[v]; if (acc >= cnt * 0.30) { thr = v; break } }
        val ha = IntArray(256); val hb = IntArray(256); var m = 0
        i = 0
        while (i < n) {
            if ((la[i].toInt() and 0xFF) >= thr) { ha[aa[i].toInt() and 0xFF]++; hb[ba[i].toInt() and 0xFF]++; m++ }
            i += step
        }
        if (m < 50) return
        val pa = histMedian(ha, m) - 128.0
        val pb = histMedian(hb, m) - 128.0
        fun fade(v: Double, full: Double, zero: Double): Double {
            val av = abs(v)
            return when { av <= full -> 1.0; av >= zero -> 0.0; else -> (zero - av) / (zero - full) }
        }
        val sa = -pa * fade(pa, 5.0, 8.0)
        val sb = -pb * fade(pb, 10.0, 18.0)
        if (abs(sa) >= 0.5) Core.add(a, Scalar(sa), a)
        if (abs(sb) >= 0.5) Core.add(b, Scalar(sb), b)
    }

    /**
     * Blanco real: el papel queda blanco y neutro (sin azul ni amarillo de la luz) y lo demás conserva
     * sus colores. Solo dos operaciones: corrección de tinte con el papel como referencia y una ganancia
     * de luz para que el papel llegue a ~245. Papeles de color de verdad se respetan (ver neutralizePaperCast).
     */
    private fun applyTrueWhite(bgr: Mat): Mat {
        val lab = Mat(); val out = Mat(); val chans = ArrayList<Mat>(3)
        try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab); Core.split(lab, chans)
            neutralizePaperCast(chans)
            val l = chans[0]
            val n = l.rows() * l.cols()
            val la = ByteArray(n).also { l.get(0, 0, it) }
            val hist = IntArray(256); var i = 0; val step = max(1, n / 200_000); var cnt = 0
            while (i < n) { hist[la[i].toInt() and 0xFF]++; cnt++; i += step }
            // mediana del 30 % más claro = nivel del papel
            var acc = 0; var thr = 255
            for (v in 255 downTo 0) { acc += hist[v]; if (acc >= cnt * 0.30) { thr = v; break } }
            var m = 0; var half = 0; for (v in thr..255) m += hist[v]
            var paper = 255
            for (v in thr..255) { half += hist[v]; if (half >= m / 2) { paper = v; break } }
            val gain = (245.0 / paper.coerceAtLeast(60)).coerceIn(1.0, 1.6)
            if (gain > 1.01) l.convertTo(l, -1, gain, 0.0)
            Core.merge(chans, lab)
            Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2BGR)
            return out.clone()
        } finally { chans.forEach { it.release() }; lab.release(); out.release() }
    }

    private fun applyCrispColor(bgr: Mat): Mat {
        val smooth = Mat(); val lab = Mat(); val converted = Mat(); val chans = ArrayList<Mat>(3)
        try {
            Imgproc.bilateralFilter(bgr, smooth, 5, 18.0, 18.0)
            Imgproc.cvtColor(smooth, lab, Imgproc.COLOR_BGR2Lab); Core.split(lab, chans)
            neutralizePaperCast(chans)
            val lNorm = normalizeIlluminationPro(chans[0]); val lBlend = Mat()
            Core.addWeighted(lNorm, 0.90, chans[0], 0.10, 0.0, lBlend)
            val (pLow, pHigh) = computePercentiles(lBlend, 0.025, 0.80)
            val lCrisp = applyToneCurveLut(lBlend, pLow.coerceIn(28, 76), pHigh.coerceIn(182, 230), 1.24)
            val aBoost = Mat(); val bBoost = Mat()
            chans[1].convertTo(aBoost, -1, 1.22, 128.0 * (1.0 - 1.22))
            chans[2].convertTo(bBoost, -1, 1.22, 128.0 * (1.0 - 1.22))
            val whitePaperMask = Mat()
            Imgproc.threshold(lCrisp, whitePaperMask, 240.0, 255.0, Imgproc.THRESH_BINARY)
            aBoost.setTo(Scalar(128.0), whitePaperMask); bBoost.setTo(Scalar(128.0), whitePaperMask); whitePaperMask.release()
            chans[0].release(); chans[1].release(); chans[2].release()
            chans[0] = lCrisp; chans[1] = aBoost; chans[2] = bBoost
            Core.merge(chans, lab); Imgproc.cvtColor(lab, converted, Imgproc.COLOR_Lab2BGR)
            lNorm.release(); lBlend.release()
            return unsharpMask(converted, 0.88, 0.54)
        } finally { chans.forEach { it.release() }; smooth.release(); lab.release(); converted.release() }
    }

    private fun applyCrispDocument(bgr: Mat): Mat {
        val gray = Mat(); val smooth = Mat(); val out = Mat()
        try {
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            val norm = normalizeIlluminationPro(gray)
            try {
                Imgproc.bilateralFilter(norm, smooth, 5, 16.0, 16.0)
                val (pLow, pHigh) = computePercentiles(smooth, 0.025, 0.80)
                val toned = applyToneCurveLut(smooth, pLow.coerceIn(32, 78), pHigh.coerceIn(182, 232), 1.24)
                val sharp = unsharpMask(toned, 0.9, 0.52); toned.release()
                try { Imgproc.cvtColor(sharp, out, Imgproc.COLOR_GRAY2BGR); return out.clone() } finally { sharp.release() }
            } finally { norm.release() }
        } finally { gray.release(); smooth.release(); out.release() }
    }

    private fun applyCleanBlackAndWhite(bgr: Mat): Mat {
        val gray = Mat(); val smooth = Mat(); val out = Mat()
        try {
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            val norm = normalizeIlluminationPro(gray)
            try {
                Imgproc.bilateralFilter(norm, smooth, 5, 18.0, 18.0)
                val (_, pHigh) = computePercentiles(smooth, 0.02, 0.72)
                val whitePt = pHigh.coerceIn(172, 212); val blackPt = (whitePt - 78).coerceIn(70, 145)
                val crisp = applyToneCurveLut(smooth, blackPt, whitePt, 1.45)
                val sharp = unsharpMask(crisp, 0.85, 0.40); crisp.release()
                try { Imgproc.cvtColor(sharp, out, Imgproc.COLOR_GRAY2BGR); return out.clone() } finally { sharp.release() }
            } finally { norm.release() }
        } finally { gray.release(); smooth.release(); out.release() }
    }

    private fun applyGrayscaleHd(bgr: Mat): Mat {
        val lab = Mat(); val chans = ArrayList<Mat>(3); val lBlend = Mat(); val out = Mat()
        try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab); Core.split(lab, chans)
            val norm = normalizeIlluminationPro(chans[0])
            try {
                Core.addWeighted(norm, 0.55, chans[0], 0.45, 0.0, lBlend)
                val (pLow, pHigh) = computePercentiles(lBlend, 0.015, 0.90)
                val toned = applyToneCurveLut(lBlend, pLow.coerceIn(8, 36), pHigh.coerceIn(205, 244), 1.06)
                try { Imgproc.cvtColor(toned, out, Imgproc.COLOR_GRAY2BGR); return out.clone() } finally { toned.release() }
            } finally { norm.release() }
        } finally { chans.forEach { it.release() }; lab.release(); lBlend.release(); out.release() }
    }

    private fun applyThermalReceipt(bgr: Mat): Mat {
        val gray = Mat(); val claheOut = Mat(); val out = Mat(); val clahe = Imgproc.createCLAHE(2.2, Size(8.0, 8.0))
        try {
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            val norm = normalizeIlluminationPro(gray)
            try {
                clahe.apply(norm, claheOut)
                val (pLow, pHigh) = computePercentiles(claheOut, 0.03, 0.78)
                val toned = applyToneCurveLut(claheOut, pLow.coerceIn(55, 118), pHigh.coerceIn(178, 224), 1.40)
                val sharp = unsharpMask(toned, 0.9, 0.50); toned.release()
                try { Imgproc.cvtColor(sharp, out, Imgproc.COLOR_GRAY2BGR); return out.clone() } finally { sharp.release() }
            } finally { norm.release() }
        } finally { gray.release(); claheOut.release(); out.release() }
    }

    fun normalizeIlluminationPro(singleChannel: Mat, proxyMax: Double = 320.0): Mat {
        val w = singleChannel.cols().coerceAtLeast(1); val h = singleChannel.rows().coerceAtLeast(1)
        val scale = (proxyMax / max(w, h)).coerceAtMost(1.0)
        val pw = (w * scale).roundToInt().coerceAtLeast(24); val ph = (h * scale).roundToInt().coerceAtLeast(24)
        val small = Mat(); val dilated = Mat(); val smoothSmall = Mat(); val bgFull = Mat(); val normalized = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(15.0, 15.0))
        try {
            Imgproc.resize(singleChannel, small, Size(pw.toDouble(), ph.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.morphologyEx(small, dilated, Imgproc.MORPH_DILATE, kernel)
            Imgproc.GaussianBlur(dilated, smoothSmall, Size(31.0, 31.0), 0.0)
            Imgproc.resize(smoothSmall, bgFull, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Core.max(bgFull, Scalar(12.0), bgFull)
            Core.divide(singleChannel, bgFull, normalized, 255.0)
            return normalized
        } finally { kernel.release(); small.release(); dilated.release(); smoothSmall.release(); bgFull.release() }
    }

    private fun computePercentiles(singleChannel: Mat, lowFraction: Double, highFraction: Double): Pair<Int, Int> {
        val hist = Mat(); val channels = MatOfInt(0); val histSize = MatOfInt(256); val ranges = MatOfFloat(0f, 256f)
        try {
            Imgproc.calcHist(listOf(singleChannel), channels, Mat(), hist, histSize, ranges)
            val total = (singleChannel.rows() * singleChannel.cols()).toDouble().coerceAtLeast(1.0)
            val lowTarget = total * lowFraction; val highTarget = total * highFraction
            var accum = 0.0; var lowBin = 0; var highBin = 255; var foundLow = false
            for (i in 0..255) {
                accum += hist.get(i, 0)[0]
                if (!foundLow && accum >= lowTarget) { lowBin = i; foundLow = true }
                if (accum >= highTarget) { highBin = i; break }
            }
            return lowBin to max(lowBin + 20, highBin)
        } finally { hist.release(); channels.release(); histSize.release(); ranges.release() }
    }

    private fun applyToneCurveLut(src: Mat, blackPoint: Int, whitePoint: Int, gamma: Double): Mat {
        val span = (whitePoint - blackPoint).coerceAtLeast(1).toDouble()
        val table = ByteArray(256)
        for (i in 0..255) {
            val t = ((i - blackPoint) / span).coerceIn(0.0, 1.0)
            table[i] = (t.pow(gamma) * 255.0).roundToInt().coerceIn(0, 255).toByte()
        }
        val lut = Mat(1, 256, CvType.CV_8UC1); val dst = Mat()
        return try { lut.put(0, 0, table); Core.LUT(src, lut, dst); dst } finally { lut.release() }
    }

    private fun unsharpMask(src: Mat, sigma: Double, amount: Double): Mat {
        val blurred = Mat(); val dst = Mat()
        return try { Imgproc.GaussianBlur(src, blurred, Size(0.0, 0.0), sigma); Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, dst); dst } finally { blurred.release() }
    }

    private fun applyManualAdjustments(bgr: Mat, adj: ImageAdjustments): Mat {
        var working = bgr.clone()
        if (adj.contrast != 1f || adj.brightness != 0f) {
            val bc = Mat(); working.convertTo(bc, -1, adj.contrast.toDouble(), adj.brightness.toDouble()); working.release(); working = bc
        }
        if (adj.saturation != 1f) {
            val hsv = Mat(); Imgproc.cvtColor(working, hsv, Imgproc.COLOR_BGR2HSV)
            val chans = ArrayList<Mat>(3); Core.split(hsv, chans)
            try {
                chans[1].convertTo(chans[1], -1, adj.saturation.toDouble(), 0.0)
                Core.merge(chans, hsv); val back = Mat(); Imgproc.cvtColor(hsv, back, Imgproc.COLOR_HSV2BGR); working.release(); working = back
            } finally { chans.forEach { it.release() }; hsv.release() }
        }
        if (adj.sharpness > 0.02f) {
            val sharp = unsharpMask(working, 0.95, adj.sharpness.toDouble()); working.release(); working = sharp
        }
        return working
    }
}
