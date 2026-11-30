package com.papiroscan.app.core.cv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import org.opencv.calib3d.Calib3d
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDMatch
import org.opencv.core.MatOfKeyPoint
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.features2d.BFMatcher
import org.opencv.features2d.ORB
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

data class BookCurveEstimate(
    val topBow: Float,
    val bottomBow: Float,
    val inliersCount: Int
)

object BookDewarper {

    fun estimateBookCurveRansac(bitmap: Bitmap): BookCurveEstimate {
        val rgba = ImageUtils.bitmapToRgbaMat(bitmap)
        val gray = Mat()
        val resized = Mat()
        val binary = Mat()
        val morphed = Mat()
        val hierarchy = Mat()
        val contours = ArrayList<MatOfPoint>()
        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val targetW = 480.0
            val scale = targetW / gray.cols().coerceAtLeast(1)
            val targetH = (gray.rows() * scale).roundToInt().coerceIn(120, 900)
            Imgproc.resize(gray, resized, Size(targetW, targetH.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)

            Imgproc.adaptiveThreshold(
                resized,
                binary,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                21,
                9.0
            )

            val horizKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(24.0, 3.0))
            try {
                Imgproc.morphologyEx(binary, morphed, Imgproc.MORPH_CLOSE, horizKernel)
            } finally {
                horizKernel.release()
            }

            Imgproc.findContours(morphed, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)

            data class Sample(val x: Float, val dy: Float, val yPos: Float)
            val topSamples = mutableListOf<Sample>()
            val bottomSamples = mutableListOf<Sample>()

            for (c in contours) {
                val box = Imgproc.boundingRect(c)
                if (box.width < targetW * 0.18 || box.height > targetH * 0.14 || box.height < 3) continue
                val pts = c.toArray()
                if (pts.size < 12) continue

                val byCol = HashMap<Int, MutableList<Int>>()
                for (p in pts) {
                    val bucket = (p.x / 6.0).toInt()
                    byCol.getOrPut(bucket) { mutableListOf() }.add(p.y.toInt())
                }
                if (byCol.size < 6) continue

                val lineMeans = byCol.entries.map { (bucket, ys) ->
                    val cx = (bucket * 6 + 3).toFloat()
                    val cy = ys.average().toFloat()
                    cx to cy
                }
                val meanY = lineMeans.map { it.second }.average().toFloat()
                val yPosNorm = (meanY / targetH.toFloat()).coerceIn(0f, 1f)

                for ((cx, cy) in lineMeans) {
                    val xNorm = (cx / targetW.toFloat()) * 2f - 1f
                    val dy = (cy - meanY) / targetH.toFloat()
                    val sample = Sample(xNorm, dy, yPosNorm)
                    if (yPosNorm < 0.5f) topSamples += sample else bottomSamples += sample
                }
            }

            fun fitQuadraticRansac(samples: List<Sample>): Pair<Float, Int> {
                if (samples.size < 12) return 0f to 0
                val rng = Random(42)
                var bestA = 0f
                var bestInliers = 0
                val threshold = 0.012f

                repeat(90) {
                    val s = samples[rng.nextInt(samples.size)]
                    val denom = (s.x * s.x - 0.333f)
                    if (abs(denom) < 0.08f) return@repeat
                    val candidateA = (s.dy / denom).coerceIn(-0.18f, 0.18f)

                    var inliers = 0
                    for (pt in samples) {
                        val pred = candidateA * (pt.x * pt.x - 0.333f)
                        if (abs(pt.dy - pred) < threshold) inliers++
                    }
                    if (inliers > bestInliers) {
                        bestInliers = inliers
                        bestA = candidateA
                    }
                }
                return (-bestA).coerceIn(-0.16f, 0.16f) to bestInliers
            }

            val (topA, topInliers) = fitQuadraticRansac(topSamples)
            val (botA, botInliers) = fitQuadraticRansac(bottomSamples)
            val resolvedBot = if (botInliers >= 8) botA else topA
            val resolvedTop = if (topInliers >= 8) topA else resolvedBot

            return BookCurveEstimate(
                topBow = resolvedTop,
                bottomBow = resolvedBot,
                inliersCount = topInliers + botInliers
            )
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            morphed.release()
            binary.release()
            resized.release()
            gray.release()
            rgba.release()
        }
    }

    fun applyBookDewarp(bitmap: Bitmap, topBow: Float, bottomBow: Float): Bitmap {
        if (abs(topBow) < 0.004f && abs(bottomBow) < 0.004f) {
            return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        val rgba = ImageUtils.bitmapToRgbaMat(bitmap)
        val w = rgba.cols()
        val h = rgba.rows()
        val mapX = Mat(h, w, CvType.CV_32FC1)
        val mapY = Mat(h, w, CvType.CV_32FC1)
        val dst = Mat()
        try {
            val total = w * h
            val bufX = FloatArray(total)
            val bufY = FloatArray(total)

            val horizArch = FloatArray(w)
            val halfW = (w - 1).coerceAtLeast(1) / 2f
            for (x in 0 until w) {
                val xn = (x - halfW) / halfW
                horizArch[x] = 1f - xn * xn
            }

            val denomH = (h - 1).coerceAtLeast(1).toFloat()
            for (y in 0 until h) {
                val yn = y / denomH
                val bowWeight = topBow * (1f - yn) + bottomBow * yn
                val rowOffset = y * w
                for (x in 0 until w) {
                    val idx = rowOffset + x
                    bufX[idx] = x.toFloat()
                    val shiftY = bowWeight * h * horizArch[x]
                    bufY[idx] = (y + shiftY).coerceIn(0f, denomH)
                }
            }

            mapX.put(0, 0, bufX)
            mapY.put(0, 0, bufY)

            Imgproc.remap(rgba, dst, mapX, mapY, Imgproc.INTER_CUBIC, Core.BORDER_REPLICATE)
            return ImageUtils.rgbaMatToBitmap(dst)
        } finally {
            rgba.release()
            mapX.release()
            mapY.release()
            dst.release()
        }
    }

    fun autoDeskew(bitmap: Bitmap): Bitmap {
        val rgba = ImageUtils.bitmapToRgbaMat(bitmap)
        val gray = Mat()
        val edges = Mat()
        val lines = Mat()
        val dst = Mat()
        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)
            Imgproc.Canny(gray, edges, 50.0, 150.0)

            val minLen = min(rgba.cols(), rgba.rows()) * 0.14
            Imgproc.HoughLinesP(edges, lines, 1.0, Math.PI / 180.0, 60, minLen, 18.0)
            if (lines.rows() == 0) {
                return bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }

            val angles = mutableListOf<Double>()
            for (i in 0 until lines.rows()) {
                val vec = lines.get(i, 0) ?: continue
                val dx = vec[2] - vec[0]
                val dy = vec[3] - vec[1]
                val deg = Math.toDegrees(atan2(dy, dx))
                if (abs(deg) <= 18.0) angles += deg
            }
            if (angles.isEmpty()) {
                return bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }

            angles.sort()
            val medianAngle = angles[angles.size / 2]
            if (abs(medianAngle) < 0.45) {
                return bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }

            val center = Point(rgba.cols() / 2.0, rgba.rows() / 2.0)
            val rotMat = Imgproc.getRotationMatrix2D(center, medianAngle, 1.0)
            try {
                Imgproc.warpAffine(
                    rgba,
                    dst,
                    rotMat,
                    rgba.size(),
                    Imgproc.INTER_CUBIC,
                    Core.BORDER_REPLICATE
                )
            } finally {
                rotMat.release()
            }
            return ImageUtils.rgbaMatToBitmap(dst)
        } finally {
            rgba.release()
            gray.release()
            edges.release()
            lines.release()
            dst.release()
        }
    }

    fun composeIdCardFrontBack(front: Bitmap, back: Bitmap): Bitmap {
        val cardW = max(front.width, back.width).coerceIn(900, 1800)
        val frontH = (cardW.toFloat() * front.height / front.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(120)
        val backH = (cardW.toFloat() * back.height / back.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(120)

        val outerPad = (cardW * 0.08f).roundToInt().coerceAtLeast(48)
        val gap = (cardW * 0.06f).roundToInt().coerceAtLeast(36)

        val totalW = cardW + outerPad * 2
        val totalH = outerPad * 2 + frontH + gap + backH

        val canvasBmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBmp)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(218, 224, 232)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

        val topRect = Rect(outerPad, outerPad, outerPad + cardW, outerPad + frontH)
        canvas.drawBitmap(front, null, topRect, paint)
        canvas.drawRect(topRect, borderPaint)

        val botTop = outerPad + frontH + gap
        val botRect = Rect(outerPad, botTop, outerPad + cardW, botTop + backH)
        canvas.drawBitmap(back, null, botRect, paint)
        canvas.drawRect(botRect, borderPaint)

        return canvasBmp
    }

    /**
     * Une de 2 a 100 capturas preservando exactamente la proporción y simetría de cada imagen.
     * - Si gridColumns > 1 compone una cuadrícula simétrica limpia (ideal para 4..100 fotos).
     * - Si marginPx == 0 intenta detectar solapamiento real consecutivo con ORB + estimateAffinePartial2D
     *   validado geométricamente (sin deformación proyectiva). Si no hay solapamiento válido,
     *   concatena limpiamente borde con borde sin ocultar ni estirar ninguna captura.
     * - Si marginPx > 0 inserta separadores blancos uniformes en una sola pasada de alta calidad.
     */
    fun stitchLargeDocument(
        bitmaps: List<Bitmap>,
        verticalOrder: Boolean = true,
        marginPx: Int = 28,
        gridColumns: Int = 1
    ): Bitmap? {
        if (bitmaps.isEmpty()) return null
        if (bitmaps.size == 1) return bitmaps.first().copy(Bitmap.Config.ARGB_8888, false)

        if (gridColumns > 1) {
            return composeInGrid(bitmaps, columns = gridColumns.coerceIn(2, 6), marginPx = marginPx.coerceAtLeast(16))
        }

        if (marginPx <= 0) {
            return composeContinuousWithSafeOrb(bitmaps, verticalOrder)
        }

        return composeStripCleanly(bitmaps, verticalOrder, marginPx)
    }

    private fun composeStripCleanly(
        bitmaps: List<Bitmap>,
        verticalOrder: Boolean,
        marginPx: Int
    ): Bitmap {
        val maxTotalPixels = 22_000_000.0
        val count = bitmaps.size

        if (verticalOrder) {
            val baseTargetW = bitmaps.maxOf { it.width }.coerceIn(600, 1600)
            val rawHeights = bitmaps.map { bmp ->
                val aspect = bmp.height.toDouble() / bmp.width.coerceAtLeast(1)
                (baseTargetW * aspect).roundToInt().coerceAtLeast(40)
            }
            val rawTotalH = rawHeights.sum() + marginPx * (count - 1)
            val rawPixels = baseTargetW.toDouble() * rawTotalH.toDouble()
            val downscale = if (rawPixels > maxTotalPixels) sqrt(maxTotalPixels / rawPixels) else 1.0

            val finalW = (baseTargetW * downscale).roundToInt().coerceAtLeast(360)
            val scaledMargin = (marginPx * downscale).roundToInt().coerceAtLeast(if (marginPx > 0) 4 else 0)
            val finalHeights = bitmaps.map { bmp ->
                val aspect = bmp.height.toDouble() / bmp.width.coerceAtLeast(1)
                (finalW * aspect).roundToInt().coerceAtLeast(24)
            }
            val totalH = (finalHeights.sum() + scaledMargin * (count - 1)).coerceAtLeast(100)

            val out = Bitmap.createBitmap(finalW, totalH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            var y = 0
            bitmaps.forEachIndexed { idx, bmp ->
                val h = finalHeights[idx]
                canvas.drawBitmap(bmp, null, Rect(0, y, finalW, y + h), paint)
                y += h + scaledMargin
            }
            return out
        } else {
            val baseTargetH = bitmaps.maxOf { it.height }.coerceIn(600, 1600)
            val rawWidths = bitmaps.map { bmp ->
                val aspect = bmp.width.toDouble() / bmp.height.coerceAtLeast(1)
                (baseTargetH * aspect).roundToInt().coerceAtLeast(40)
            }
            val rawTotalW = rawWidths.sum() + marginPx * (count - 1)
            val rawPixels = rawTotalW.toDouble() * baseTargetH.toDouble()
            val downscale = if (rawPixels > maxTotalPixels) sqrt(maxTotalPixels / rawPixels) else 1.0

            val finalH = (baseTargetH * downscale).roundToInt().coerceAtLeast(360)
            val scaledMargin = (marginPx * downscale).roundToInt().coerceAtLeast(if (marginPx > 0) 4 else 0)
            val finalWidths = bitmaps.map { bmp ->
                val aspect = bmp.width.toDouble() / bmp.height.coerceAtLeast(1)
                (finalH * aspect).roundToInt().coerceAtLeast(24)
            }
            val totalW = (finalWidths.sum() + scaledMargin * (count - 1)).coerceAtLeast(100)

            val out = Bitmap.createBitmap(totalW, finalH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            var x = 0
            bitmaps.forEachIndexed { idx, bmp ->
                val w = finalWidths[idx]
                canvas.drawBitmap(bmp, null, Rect(x, 0, x + w, finalH), paint)
                x += w + scaledMargin
            }
            return out
        }
    }

    private fun composeInGrid(
        bitmaps: List<Bitmap>,
        columns: Int,
        marginPx: Int
    ): Bitmap {
        val rows = ceil(bitmaps.size.toDouble() / columns).toInt().coerceAtLeast(1)
        val maxTotalPixels = 22_000_000.0
        val avgAspect = bitmaps.map { it.height.toDouble() / it.width.coerceAtLeast(1) }.average().coerceIn(0.4, 2.2)

        val baseCellW = (2400 / columns).coerceIn(320, 1100)
        val rawCellH = (baseCellW * avgAspect).roundToInt().coerceAtLeast(240)
        val rawTotalW = columns * baseCellW + (columns + 1) * marginPx
        val rawTotalH = rows * rawCellH + (rows + 1) * marginPx
        val scale = if (rawTotalW.toDouble() * rawTotalH > maxTotalPixels) {
            sqrt(maxTotalPixels / (rawTotalW.toDouble() * rawTotalH))
        } else {
            1.0
        }

        val cellW = (baseCellW * scale).roundToInt().coerceAtLeast(160)
        val cellH = (rawCellH * scale).roundToInt().coerceAtLeast(140)
        val gap = (marginPx * scale).roundToInt().coerceAtLeast(6)
        val totalW = columns * cellW + (columns + 1) * gap
        val totalH = rows * cellH + (rows + 1) * gap

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        bitmaps.forEachIndexed { idx, bmp ->
            val r = idx / columns
            val c = idx % columns
            val boxLeft = gap + c * (cellW + gap)
            val boxTop = gap + r * (cellH + gap)

            val fitScale = min(cellW.toFloat() / bmp.width.coerceAtLeast(1), cellH.toFloat() / bmp.height.coerceAtLeast(1))
            val drawW = (bmp.width * fitScale).roundToInt().coerceAtLeast(1)
            val drawH = (bmp.height * fitScale).roundToInt().coerceAtLeast(1)
            val left = boxLeft + (cellW - drawW) / 2
            val top = boxTop + (cellH - drawH) / 2
            canvas.drawBitmap(bmp, null, Rect(left, top, left + drawW, top + drawH), paint)
        }
        return out
    }

    private fun composeContinuousWithSafeOrb(
        bitmaps: List<Bitmap>,
        verticalOrder: Boolean
    ): Bitmap {
        val count = bitmaps.size
        val maxTotalPixels = 22_000_000.0

        val baseRef = if (verticalOrder) {
            bitmaps.maxOf { it.width }.coerceIn(600, 1500)
        } else {
            bitmaps.maxOf { it.height }.coerceIn(600, 1500)
        }

        val normalizedSizes = bitmaps.map { bmp ->
            if (verticalOrder) {
                val h = (baseRef * (bmp.height.toDouble() / bmp.width.coerceAtLeast(1))).roundToInt().coerceAtLeast(40)
                baseRef to h
            } else {
                val w = (baseRef * (bmp.width.toDouble() / bmp.height.coerceAtLeast(1))).roundToInt().coerceAtLeast(40)
                w to baseRef
            }
        }

        val overlaps = IntArray(count - 1)
        for (i in 0 until count - 1) {
            overlaps[i] = estimateSafeSequentialOverlapPx(
                first = bitmaps[i],
                second = bitmaps[i + 1],
                firstNormSize = normalizedSizes[i],
                secondNormSize = normalizedSizes[i + 1],
                verticalOrder = verticalOrder
            )
        }

        val rawSpan = if (verticalOrder) {
            normalizedSizes.sumOf { it.second } - overlaps.sum()
        } else {
            normalizedSizes.sumOf { it.first } - overlaps.sum()
        }.coerceAtLeast(100)

        val rawPixels = baseRef.toDouble() * rawSpan.toDouble()
        val downscale = if (rawPixels > maxTotalPixels) sqrt(maxTotalPixels / rawPixels) else 1.0

        val outW: Int
        val outH: Int
        if (verticalOrder) {
            outW = (baseRef * downscale).roundToInt().coerceAtLeast(360)
            outH = (rawSpan * downscale).roundToInt().coerceAtLeast(120)
        } else {
            outW = (rawSpan * downscale).roundToInt().coerceAtLeast(120)
            outH = (baseRef * downscale).roundToInt().coerceAtLeast(360)
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var cursor = 0.0
        bitmaps.forEachIndexed { idx, bmp ->
            val (nw, nh) = normalizedSizes[idx]
            val dw = (nw * downscale).roundToInt().coerceAtLeast(1)
            val dh = (nh * downscale).roundToInt().coerceAtLeast(1)
            val pos = cursor.roundToInt()

            if (verticalOrder) {
                val top = pos.coerceIn(0, (outH - 1).coerceAtLeast(0))
                val bottom = (top + dh).coerceAtMost(outH)
                canvas.drawBitmap(bmp, null, Rect(0, top, outW, bottom), paint)
                val ov = if (idx < overlaps.size) overlaps[idx] * downscale else 0.0
                cursor += max(24.0, dh - ov)
            } else {
                val left = pos.coerceIn(0, (outW - 1).coerceAtLeast(0))
                val right = (left + dw).coerceAtMost(outW)
                canvas.drawBitmap(bmp, null, Rect(left, 0, right, outH), paint)
                val ov = if (idx < overlaps.size) overlaps[idx] * downscale else 0.0
                cursor += max(24.0, dw - ov)
            }
        }
        return out
    }

    private fun estimateSafeSequentialOverlapPx(
        first: Bitmap,
        second: Bitmap,
        firstNormSize: Pair<Int, Int>,
        secondNormSize: Pair<Int, Int>,
        verticalOrder: Boolean
    ): Int {
        val matA = ImageUtils.bitmapToRgbaMat(first)
        val matB = ImageUtils.bitmapToRgbaMat(second)
        val grayA = Mat()
        val grayB = Mat()
        val smallA = Mat()
        val smallB = Mat()
        val kpA = MatOfKeyPoint()
        val kpB = MatOfKeyPoint()
        val descA = Mat()
        val descB = Mat()
        val matches = MatOfDMatch()

        try {
            Imgproc.cvtColor(matA, grayA, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.cvtColor(matB, grayB, Imgproc.COLOR_RGBA2GRAY)

            val proxyScaleA = (640.0 / max(grayA.cols(), grayA.rows())).coerceAtMost(1.0)
            val proxyScaleB = (640.0 / max(grayB.cols(), grayB.rows())).coerceAtMost(1.0)
            val aw = (grayA.cols() * proxyScaleA).roundToInt().coerceAtLeast(48)
            val ah = (grayA.rows() * proxyScaleA).roundToInt().coerceAtLeast(48)
            val bw = (grayB.cols() * proxyScaleB).roundToInt().coerceAtLeast(48)
            val bh = (grayB.rows() * proxyScaleB).roundToInt().coerceAtLeast(48)

            Imgproc.resize(grayA, smallA, Size(aw.toDouble(), ah.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.resize(grayB, smallB, Size(bw.toDouble(), bh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)

            val orb = ORB.create(750)
            orb.detectAndCompute(smallA, Mat(), kpA, descA)
            orb.detectAndCompute(smallB, Mat(), kpB, descB)
            if (descA.empty() || descB.empty()) return 0

            val matcher = BFMatcher.create(Core.NORM_HAMMING, true)
            matcher.match(descB, descA, matches)
            val good = matches.toArray()
                .sortedBy { it.distance }
                .take(70)
                .filter { it.distance < 42f }

            if (good.size < 14) return 0

            val listA = kpA.toArray()
            val listB = kpB.toArray()
            val ptsA = good.map { listA[it.trainIdx].pt }
            val ptsB = good.map { listB[it.queryIdx].pt }

            val matPtsA = MatOfPoint2f(*ptsA.toTypedArray())
            val matPtsB = MatOfPoint2f(*ptsB.toTypedArray())
            val inliersMask = Mat()
            val affine = Calib3d.estimateAffinePartial2D(matPtsB, matPtsA, inliersMask, Calib3d.RANSAC, 4.5)
            try {
                if (affine.empty()) return 0
                val inliers = Core.countNonZero(inliersMask)
                if (inliers < 12) return 0

                val a = affine.get(0, 0)?.getOrNull(0) ?: return 0
                val b = affine.get(1, 0)?.getOrNull(0) ?: return 0
                val tx = affine.get(0, 2)?.getOrNull(0) ?: return 0
                val ty = affine.get(1, 2)?.getOrNull(0) ?: return 0

                val scale = hypot(a, b)
                val angleDeg = Math.toDegrees(atan2(b, a))
                if (scale !in 0.84..1.18 || abs(angleDeg) > 6.5) return 0

                return if (verticalOrder) {
                    if (abs(tx) > aw * 0.14) return 0
                    val overlapProxy = ah - ty
                    val ratio = overlapProxy / ah.toDouble()
                    if (ratio in 0.05..0.52) {
                        val normFactor = firstNormSize.second.toDouble() / ah.toDouble()
                        (overlapProxy * normFactor).roundToInt()
                            .coerceIn(0, min(firstNormSize.second, secondNormSize.second) / 2)
                    } else 0
                } else {
                    if (abs(ty) > ah * 0.14) return 0
                    val overlapProxy = aw - tx
                    val ratio = overlapProxy / aw.toDouble()
                    if (ratio in 0.05..0.52) {
                        val normFactor = firstNormSize.first.toDouble() / aw.toDouble()
                        (overlapProxy * normFactor).roundToInt()
                            .coerceIn(0, min(firstNormSize.first, secondNormSize.first) / 2)
                    } else 0
                }
            } finally {
                matPtsA.release()
                matPtsB.release()
                inliersMask.release()
                affine.release()
            }
        } finally {
            matA.release()
            matB.release()
            grayA.release()
            grayB.release()
            smallA.release()
            smallB.release()
            kpA.release()
            kpB.release()
            descA.release()
            descB.release()
            matches.release()
        }
    }

    fun enhanceWhiteboard(bgr: Mat): Mat {
        val denoised = Mat()
        val lab = Mat()
        val out = Mat()
        val chans = ArrayList<Mat>(3)
        try {
            Imgproc.bilateralFilter(bgr, denoised, 5, 35.0, 35.0)
            Imgproc.cvtColor(denoised, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, chans)
            val normL = DocumentProcessor.normalizeIlluminationPro(chans[0])
            val claheL = Mat()
            val clahe = Imgproc.createCLAHE(2.0, Size(8.0, 8.0))
            try {
                clahe.apply(normL, claheL)
                chans[0].release()
                chans[0] = claheL.clone()
                chans[1].convertTo(chans[1], -1, 1.20, 128.0 * (1.0 - 1.20))
                chans[2].convertTo(chans[2], -1, 1.20, 128.0 * (1.0 - 1.20))
                Core.merge(chans, lab)
                Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2BGR)
                return out.clone()
            } finally {
                normL.release()
                claheL.release()
            }
        } finally {
            chans.forEach { it.release() }
            denoised.release()
            lab.release()
            out.release()
        }
    }

    fun restoreVintageDocument(bgr: Mat): Mat {
        val denoised = Mat()
        val lab = Mat()
        val out = Mat()
        val chans = ArrayList<Mat>(3)
        try {
            Photo.fastNlMeansDenoisingColored(bgr, denoised, 4f, 4f, 7, 15)
            Imgproc.cvtColor(denoised, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, chans)
            val normL = DocumentProcessor.normalizeIlluminationPro(chans[0])
            val claheL = Mat()
            val stretched = Mat()
            val clahe = Imgproc.createCLAHE(2.4, Size(8.0, 8.0))
            try {
                clahe.apply(normL, claheL)
                claheL.convertTo(stretched, -1, 1.15, -14.0)
                chans[0].release()
                chans[0] = stretched.clone()
                chans[1].convertTo(chans[1], -1, 0.72, 128.0 * (1.0 - 0.72))
                chans[2].convertTo(chans[2], -1, 0.72, 128.0 * (1.0 - 0.72))
                Core.merge(chans, lab)
                Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2BGR)
                return out.clone()
            } finally {
                normL.release()
                claheL.release()
                stretched.release()
            }
        } finally {
            chans.forEach { it.release() }
            denoised.release()
            lab.release()
            out.release()
        }
    }
}
