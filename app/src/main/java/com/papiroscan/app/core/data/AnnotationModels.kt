package com.papiroscan.app.core.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import com.papiroscan.app.core.cv.SerializablePoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Serializable
enum class AnnotationShapeType(val label: String) {
    RECTANGLE("Rectángulo"),
    ROUNDED_RECT("Redondeado"),
    OVAL("Óvalo"),
    LINE("Línea"),
    /** Tapa un dato sensible con negro sólido. Al exportar no queda nada debajo (ni texto OCR). */
    REDACT("Ocultar dato")
}

@Serializable
enum class AnnotationFontFamily(val label: String) {
    SANS("Arial / Sans"),
    SERIF("Times / Serif"),
    MONOSPACE("Courier / Mono"),
    CURSIVE("Manuscrita"),
    CONDENSED("Condensada");

    fun toComposeFontFamily(): FontFamily = when (this) {
        SANS -> FontFamily.SansSerif
        SERIF -> FontFamily.Serif
        MONOSPACE -> FontFamily.Monospace
        CURSIVE -> FontFamily.Cursive
        CONDENSED -> FontFamily.SansSerif
    }

    fun applyToPaint(paint: Paint, isBold: Boolean, isItalic: Boolean) {
        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        paint.textSkewX = 0f
        paint.textScaleX = 1f
        paint.isFakeBoldText = false

        when (this) {
            SANS -> {
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, style)
            }
            SERIF -> {
                val ttf = loadFirstExistingFont(
                    if (isBold) listOf("/system/fonts/NotoSerif-Bold.ttf", "/system/fonts/DroidSerif-Bold.ttf")
                    else listOf("/system/fonts/NotoSerif-Regular.ttf", "/system/fonts/DroidSerif-Regular.ttf")
                )
                paint.typeface = if (ttf != null) Typeface.create(ttf, style) else Typeface.create(Typeface.SERIF, style)
                if (ttf == null && isBold) paint.isFakeBoldText = true
                if (isItalic) paint.textSkewX = -0.20f
            }
            MONOSPACE -> {
                val ttf = loadFirstExistingFont(
                    listOf("/system/fonts/DroidSansMono.ttf", "/system/fonts/CutiveMono.ttf", "/system/fonts/RobotoMono-Regular.ttf")
                )
                paint.typeface = if (ttf != null) Typeface.create(ttf, style) else Typeface.create(Typeface.MONOSPACE, style)
                if (isBold) paint.isFakeBoldText = true
                if (isItalic) paint.textSkewX = -0.18f
            }
            CURSIVE -> {
                val ttf = loadFirstExistingFont(
                    listOf(
                        "/system/fonts/DancingScript-Regular.ttf",
                        "/system/fonts/DancingScript-Bold.ttf",
                        "/system/fonts/ComingSoon.ttf",
                        "/system/fonts/CarroisGothicSC-Regular.ttf"
                    )
                )
                if (ttf != null) {
                    paint.typeface = Typeface.create(ttf, style)
                } else {
                    val serifTtf = loadFirstExistingFont(listOf("/system/fonts/NotoSerif-Italic.ttf", "/system/fonts/NotoSerif-Regular.ttf"))
                    paint.typeface = serifTtf ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                    paint.textSkewX = -0.28f
                }
                if (isBold) paint.isFakeBoldText = true
            }
            CONDENSED -> {
                val ttf = loadFirstExistingFont(
                    if (isBold) listOf("/system/fonts/RobotoCondensed-Bold.ttf", "/system/fonts/RobotoStatic-Bold.ttf")
                    else listOf("/system/fonts/RobotoCondensed-Regular.ttf", "/system/fonts/RobotoCondensed-Light.ttf")
                )
                if (ttf != null) {
                    paint.typeface = Typeface.create(ttf, style)
                } else {
                    paint.typeface = Typeface.create("sans-serif-condensed", style)
                    paint.textScaleX = 0.78f
                }
                if (isBold) paint.isFakeBoldText = true
                if (isItalic) paint.textSkewX = -0.18f
            }
        }
    }

    fun toAndroidTypeface(isBold: Boolean, isItalic: Boolean): Typeface {
        val p = Paint()
        applyToPaint(p, isBold, isItalic)
        return p.typeface ?: Typeface.DEFAULT
    }

    companion object {
        private val fontCache = HashMap<String, Typeface?>()

        private fun loadFirstExistingFont(paths: List<String>): Typeface? {
            for (path in paths) {
                val cached = synchronized(fontCache) {
                    if (fontCache.containsKey(path)) return@synchronized fontCache[path] to true
                    null to false
                }
                if (cached.second) {
                    if (cached.first != null) return cached.first
                    continue
                }
                val loaded = runCatching {
                    val f = File(path)
                    if (f.exists() && f.canRead()) Typeface.createFromFile(f) else null
                }.getOrNull()
                synchronized(fontCache) { fontCache[path] = loaded }
                if (loaded != null) return loaded
            }
            return null
        }
    }
}

@Serializable
enum class ArrowStyle(val label: String) {
    SINGLE("Simple"),
    DOUBLE("Doble punta"),
    DASHED("Punteada")
}

@Serializable
enum class StampPreset(val label: String, val colorArgb: Long) {
    CONFIDENCIAL("CONFIDENCIAL", 0xFFDC2626L),
    PAGADO("PAGADO", 0xFF16A34AL),
    APROBADO("APROBADO", 0xFF2563EBL),
    URGENTE("URGENTE", 0xFFEA580CL),
    BORRADOR("BORRADOR", 0xFF64748BL),
    COPIA("COPIA FIEL", 0xFF7C3AEDL)
}

/**
 * Los nombres serializados conservan el paquete original (com.prismascan.app) a propósito: así se
 * pueden restaurar los respaldos hechos con PrismaScan, la versión anterior de la app.
 */
@Serializable
sealed interface AnnotationElement {
    val id: String

    @Serializable
    @SerialName("com.prismascan.app.core.data.AnnotationElement.InkStroke")
    data class InkStroke(
        override val id: String,
        val points: List<SerializablePoint>,
        val colorArgb: Long,
        val strokeWidthNorm: Float = 0.006f,
        val isHighlighter: Boolean = false,
        val isBackgroundEraser: Boolean = false
    ) : AnnotationElement

    @Serializable
    @SerialName("com.prismascan.app.core.data.AnnotationElement.TextAnnotation")
    data class TextAnnotation(
        override val id: String,
        val text: String,
        val xNorm: Float,
        val yNorm: Float,
        val colorArgb: Long = 0xFF0F172AL,
        val fontSizeNorm: Float = 0.032f,
        val fontSizePt: Float = 14f,
        val fontFamily: AnnotationFontFamily = AnnotationFontFamily.SANS,
        val isBold: Boolean = true,
        val isItalic: Boolean = false
    ) : AnnotationElement

    @Serializable
    @SerialName("com.prismascan.app.core.data.AnnotationElement.ArrowAnnotation")
    data class ArrowAnnotation(
        override val id: String,
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val colorArgb: Long = 0xFFDC2626L,
        val strokeWidthNorm: Float = 0.006f,
        val style: ArrowStyle = ArrowStyle.SINGLE
    ) : AnnotationElement

    @Serializable
    @SerialName("com.prismascan.app.core.data.AnnotationElement.ShapeAnnotation")
    data class ShapeAnnotation(
        override val id: String,
        val shapeType: AnnotationShapeType,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val colorArgb: Long = 0xFF2563EBL,
        val filled: Boolean = false,
        val strokeWidthNorm: Float = 0.005f
    ) : AnnotationElement

    @Serializable
    @SerialName("com.prismascan.app.core.data.AnnotationElement.StampAnnotation")
    data class StampAnnotation(
        override val id: String,
        val label: String,
        val centerX: Float = 0.5f,
        val centerY: Float = 0.5f,
        val scale: Float = 1.0f,
        val rotationDeg: Float = -14f,
        val colorArgb: Long = 0xFFDC2626L
    ) : AnnotationElement

    @Serializable
    @SerialName("com.prismascan.app.core.data.AnnotationElement.SignatureAnnotation")
    data class SignatureAnnotation(
        override val id: String,
        val imagePath: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val tintColorArgb: Long? = null
    ) : AnnotationElement
}

@Serializable
data class WatermarkConfig(
    val text: String = "",
    val opacity: Float = 0.22f,
    val colorArgb: Long = 0xFF334155L,
    val angleDeg: Float = -35f
)

class AnnotationHistory(initial: List<AnnotationElement>) {
    private val undoStack = ArrayDeque<List<AnnotationElement>>()
    private val redoStack = ArrayDeque<List<AnnotationElement>>()

    var current: List<AnnotationElement> = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun commit(next: List<AnnotationElement>) {
        undoStack.addLast(current)
        redoStack.clear()
        current = next
    }

    fun undo(): List<AnnotationElement> {
        if (undoStack.isEmpty()) return current
        redoStack.addLast(current)
        current = undoStack.removeLast()
        return current
    }

    fun redo(): List<AnnotationElement> {
        if (redoStack.isEmpty()) return current
        undoStack.addLast(current)
        current = redoStack.removeLast()
        return current
    }
}

object AnnotationRenderer {

    fun ptToNormSize(pt: Float): Float = (pt / 595f).coerceIn(0.008f, 0.22f)

    fun renderOntoBitmap(
        base: Bitmap,
        annotations: List<AnnotationElement>,
        watermark: WatermarkConfig? = null
    ): Bitmap {
        if (annotations.isEmpty() && (watermark == null || watermark.text.isBlank())) {
            return base
        }

        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val maxDim = max(w, h)

        for (item in annotations) {
            when (item) {
                is AnnotationElement.InkStroke -> drawStroke(canvas, out, item, w, h, maxDim)
                is AnnotationElement.TextAnnotation -> drawText(canvas, item, w, h, maxDim)
                is AnnotationElement.ArrowAnnotation -> drawArrow(canvas, item, w, h, maxDim)
                is AnnotationElement.ShapeAnnotation -> drawShape(canvas, item, w, h, maxDim)
                is AnnotationElement.StampAnnotation -> drawStamp(canvas, item, w, h, maxDim)
                is AnnotationElement.SignatureAnnotation -> drawSignature(canvas, item, w, h)
            }
        }

        if (watermark != null && watermark.text.isNotBlank()) {
            drawWatermark(canvas, watermark, w, h, maxDim)
        }

        return out
    }

    private fun sampleLocalPaperColor(bitmap: Bitmap?, xNorm: Float, yNorm: Float): Int {
        if (bitmap == null || bitmap.isRecycled || bitmap.width < 4 || bitmap.height < 4) {
            return Color.WHITE
        }
        val cx = (xNorm * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val cy = (yNorm * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        val radius = max(12, min(bitmap.width, bitmap.height) / 40)
        val samples = mutableListOf<Int>()
        val offsets = listOf(-radius to 0, radius to 0, 0 to -radius, 0 to radius)
        for ((dx, dy) in offsets) {
            val sx = (cx + dx).coerceIn(0, bitmap.width - 1)
            val sy = (cy + dy).coerceIn(0, bitmap.height - 1)
            samples += bitmap.getPixel(sx, sy)
        }
        return samples.maxByOrNull { px ->
            0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
        } ?: Color.WHITE
    }

    private fun drawStroke(
        canvas: Canvas,
        surfaceBitmap: Bitmap?,
        stroke: AnnotationElement.InkStroke,
        w: Float,
        h: Float,
        maxDim: Float
    ) {
        if (stroke.points.isEmpty()) return
        val resolvedColor = if (stroke.isBackgroundEraser) {
            if (stroke.colorArgb != 0L) stroke.colorArgb.toInt()
            else sampleLocalPaperColor(surfaceBitmap, stroke.points.first().x, stroke.points.first().y)
        } else {
            stroke.colorArgb.toInt()
        }

        val strokePx = (stroke.strokeWidthNorm * maxDim).coerceAtLeast(3f)
        if (stroke.points.size == 1) {
            val pt = stroke.points.first()
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = resolvedColor
                style = Paint.Style.FILL
                if (stroke.isHighlighter) alpha = 95
            }
            canvas.drawCircle(pt.x * w, pt.y * h, strokePx / 2f, dotPaint)
            return
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resolvedColor
            style = Paint.Style.STROKE
            strokeCap = if (stroke.isHighlighter) Paint.Cap.SQUARE else Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = strokePx
            if (stroke.isHighlighter) alpha = 95
        }
        val path = Path()
        val first = stroke.points.first()
        path.moveTo(first.x * w, first.y * h)
        for (i in 1 until stroke.points.size) {
            val prev = stroke.points[i - 1]
            val curr = stroke.points[i]
            val midX = ((prev.x + curr.x) * 0.5f) * w
            val midY = ((prev.y + curr.y) * 0.5f) * h
            path.quadTo(prev.x * w, prev.y * h, midX, midY)
        }
        val last = stroke.points.last()
        path.lineTo(last.x * w, last.y * h)
        canvas.drawPath(path, paint)
    }

    private fun drawText(
        canvas: Canvas,
        item: AnnotationElement.TextAnnotation,
        w: Float,
        h: Float,
        maxDim: Float
    ) {
        val normSize = if (item.fontSizePt > 0f) ptToNormSize(item.fontSizePt) else item.fontSizeNorm
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = item.colorArgb.toInt()
            textSize = (normSize * maxDim).coerceAtLeast(12f)
            item.fontFamily.applyToPaint(this, item.isBold, item.isItalic)
        }
        val lines = item.text.split("\n")
        val lineHeight = paint.fontSpacing
        var y = item.yNorm * h
        for (line in lines) {
            canvas.drawText(line, item.xNorm * w, y, paint)
            y += lineHeight
        }
    }

    private fun drawArrow(
        canvas: Canvas,
        arrow: AnnotationElement.ArrowAnnotation,
        w: Float,
        h: Float,
        maxDim: Float
    ) {
        val sx = arrow.startX * w
        val sy = arrow.startY * h
        val ex = arrow.endX * w
        val ey = arrow.endY * h
        val thickness = (arrow.strokeWidthNorm * maxDim).coerceAtLeast(4f)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = arrow.colorArgb.toInt()
            style = Paint.Style.STROKE
            strokeWidth = thickness
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            if (arrow.style == ArrowStyle.DASHED) {
                pathEffect = DashPathEffect(floatArrayOf(thickness * 3f, thickness * 2.2f), 0f)
            }
        }
        canvas.drawLine(sx, sy, ex, ey, linePaint)

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = arrow.colorArgb.toInt()
            style = Paint.Style.STROKE
            strokeWidth = thickness
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun drawHead(tipX: Float, tipY: Float, fromX: Float, fromY: Float) {
            val angle = atan2((tipY - fromY).toDouble(), (tipX - fromX).toDouble())
            val headLen = (thickness * 4.2f).coerceAtLeast(22f)
            val spread = Math.toRadians(28.0)
            val x1 = tipX - headLen * cos(angle - spread).toFloat()
            val y1 = tipY - headLen * sin(angle - spread).toFloat()
            val x2 = tipX - headLen * cos(angle + spread).toFloat()
            val y2 = tipY - headLen * sin(angle + spread).toFloat()
            val headPath = Path().apply {
                moveTo(tipX, tipY)
                lineTo(x1, y1)
                moveTo(tipX, tipY)
                lineTo(x2, y2)
            }
            canvas.drawPath(headPath, headPaint)
        }

        drawHead(ex, ey, sx, sy)
        if (arrow.style == ArrowStyle.DOUBLE) {
            drawHead(sx, sy, ex, ey)
        }
    }

    private fun drawShape(
        canvas: Canvas,
        shape: AnnotationElement.ShapeAnnotation,
        w: Float,
        h: Float,
        maxDim: Float
    ) {
        val rect = RectF(
            min(shape.left, shape.right) * w,
            min(shape.top, shape.bottom) * h,
            max(shape.left, shape.right) * w,
            max(shape.top, shape.bottom) * h
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = shape.colorArgb.toInt()
            style = if (shape.filled && shape.shapeType != AnnotationShapeType.LINE) {
                Paint.Style.FILL
            } else {
                Paint.Style.STROKE
            }
            strokeWidth = (shape.strokeWidthNorm * maxDim).coerceAtLeast(3.5f)
            strokeCap = Paint.Cap.ROUND
            if (shape.filled && shape.shapeType != AnnotationShapeType.LINE) alpha = 85
            if (shape.shapeType == AnnotationShapeType.REDACT) { color = android.graphics.Color.BLACK; style = Paint.Style.FILL; alpha = 255; isAntiAlias = false }
        }
        when (shape.shapeType) {
            AnnotationShapeType.RECTANGLE -> canvas.drawRect(rect, paint)
            AnnotationShapeType.REDACT -> canvas.drawRect(
                RectF(kotlin.math.floor(rect.left), kotlin.math.floor(rect.top), kotlin.math.ceil(rect.right), kotlin.math.ceil(rect.bottom)), paint
            )
            AnnotationShapeType.ROUNDED_RECT -> {
                val r = min(rect.width(), rect.height()) * 0.16f
                canvas.drawRoundRect(rect, r, r, paint)
            }
            AnnotationShapeType.OVAL -> canvas.drawOval(rect, paint)
            AnnotationShapeType.LINE -> canvas.drawLine(
                shape.left * w,
                shape.top * h,
                shape.right * w,
                shape.bottom * h,
                paint
            )
        }
    }

    private fun drawStamp(
        canvas: Canvas,
        stamp: AnnotationElement.StampAnnotation,
        w: Float,
        h: Float,
        maxDim: Float
    ) {
        val cx = stamp.centerX * w
        val cy = stamp.centerY * h
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stamp.colorArgb.toInt()
            textSize = (0.042f * maxDim * stamp.scale).coerceAtLeast(24f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.12f
            textAlign = Paint.Align.CENTER
            alpha = 215
        }
        val textW = textPaint.measureText(stamp.label)
        val fm = textPaint.fontMetrics
        val textH = fm.descent - fm.ascent
        val padX = textH * 0.6f
        val padY = textH * 0.35f

        val outerRect = RectF(
            -textW / 2f - padX,
            -textH / 2f - padY,
            textW / 2f + padX,
            textH / 2f + padY
        )
        val innerRect = RectF(
            outerRect.left + 6f,
            outerRect.top + 6f,
            outerRect.right - 6f,
            outerRect.bottom - 6f
        )

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stamp.colorArgb.toInt()
            style = Paint.Style.STROKE
            strokeWidth = (0.006f * maxDim * stamp.scale).coerceAtLeast(4f)
            alpha = 215
        }
        val thinPaint = Paint(borderPaint).apply {
            strokeWidth = (borderPaint.strokeWidth * 0.45f).coerceAtLeast(2f)
        }

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(stamp.rotationDeg)
        canvas.drawRoundRect(outerRect, 14f, 14f, borderPaint)
        canvas.drawRoundRect(innerRect, 10f, 10f, thinPaint)
        val baseline = -(fm.ascent + fm.descent) / 2f
        canvas.drawText(stamp.label, 0f, baseline, textPaint)
        canvas.restore()
    }

    private fun drawSignature(
        canvas: Canvas,
        sig: AnnotationElement.SignatureAnnotation,
        w: Float,
        h: Float
    ) {
        val bmp = BitmapFactory.decodeFile(sig.imagePath) ?: return
        val dst = RectF(sig.left * w, sig.top * h, sig.right * w, sig.bottom * h)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            sig.tintColorArgb?.let { tint ->
                colorFilter = PorterDuffColorFilter(tint.toInt(), PorterDuff.Mode.SRC_IN)
            }
        }
        canvas.drawBitmap(bmp, null, dst, paint)
        bmp.recycle()
    }

    private fun drawWatermark(
        canvas: Canvas,
        watermark: WatermarkConfig,
        w: Float,
        h: Float,
        maxDim: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = watermark.colorArgb.toInt()
            alpha = (watermark.opacity.coerceIn(0.05f, 0.85f) * 255).toInt()
            textSize = (0.040f * maxDim).coerceAtLeast(24f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val stepX = (paint.measureText(watermark.text) + maxDim * 0.16f).coerceAtLeast(180f)
        val stepY = maxDim * 0.22f

        canvas.save()
        canvas.rotate(watermark.angleDeg, w / 2f, h / 2f)
        var y = -h * 0.4f
        while (y < h * 1.4f) {
            var x = -w * 0.4f
            while (x < w * 1.4f) {
                canvas.drawText(watermark.text, x, y, paint)
                x += stepX
            }
            y += stepY
        }
        canvas.restore()
    }
}
