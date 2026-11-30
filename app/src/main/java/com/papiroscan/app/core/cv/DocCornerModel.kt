package com.papiroscan.app.core.cv

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.nio.FloatBuffer
import kotlin.math.exp

/**
 * Red neuronal pequeña (1,9 MB, DocCornerNet "LEAN", licencia MIT, de scanic) que mira la foto completa
 * y dice DÓNDE está el documento (sus 4 esquinas aproximadas) y si hay uno. Distingue la hoja de una
 * tabla impresa, un recuadro, la mesa o la mano, que es justo donde fallaban los métodos clásicos.
 * La precisión fina (1-2 px) la pone después el ajuste clásico de bordes.
 *
 * Entrada: 224×224 RGB estirada (sin bandas), normalización ImageNet, NHWC.
 * Salida: 8 coordenadas normalizadas TL,TR,BR,BL y un logit de "hay documento".
 */
object DocCornerModel {
    private const val TAG = "DocCornerModel"
    private const val ASSET = "models/doccornernet_lean.ort"
    private const val S = 224
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    @Volatile private var session: OrtSession? = null
    @Volatile private var failed = false
    private val lock = Any()

    class Result(val corners: DoubleArray, val probability: Double) // x0,y0..x3,y3 normalizados

    /** Carga el modelo (una vez). Si falla, el detector sigue funcionando solo con el método clásico. */
    fun init(context: Context) {
        if (session != null || failed) return
        synchronized(lock) {
            if (session != null || failed) return
            try {
                val bytes = context.applicationContext.assets.open(ASSET).use { it.readBytes() }
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(2)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                session = OrtEnvironment.getEnvironment().createSession(bytes, opts)
            } catch (t: Throwable) {
                failed = true
                Log.w(TAG, "Modelo de esquinas no disponible: ${t.message}")
            }
        }
    }

    val isReady: Boolean get() = session != null

    /**
     * @param rgba imagen RGBA (cualquier tamaño).
     * @param tta true = 4 pasadas (normal, espejo horizontal, espejo vertical, girada) y mediana:
     *   esquinas más estables para la foto final. false = 1 pasada (vista previa en vivo).
     */
    fun predict(rgba: Mat, tta: Boolean): Result? {
        val s = session ?: return null
        return try {
            val base = runOnce(s, rgba) ?: return null
            if (!tta) return base
            val variants = ArrayList<Result>(4)
            variants += base
            val tmp = Mat()
            try {
                Core.flip(rgba, tmp, 1) // espejo horizontal
                runOnce(s, tmp)?.let { r -> variants += Result(DoubleArray(8) { i -> if (i % 2 == 0) 1.0 - r.corners[i] else r.corners[i] }, r.probability) }
                Core.flip(rgba, tmp, 0) // espejo vertical
                runOnce(s, tmp)?.let { r -> variants += Result(DoubleArray(8) { i -> if (i % 2 == 1) 1.0 - r.corners[i] else r.corners[i] }, r.probability) }
                Core.rotate(rgba, tmp, Core.ROTATE_90_COUNTERCLOCKWISE) // (x,y) -> (y, 1-x)
                runOnce(s, tmp)?.let { r -> variants += Result(DoubleArray(8) { i -> if (i % 2 == 0) 1.0 - r.corners[i + 1] else r.corners[i - 1] }, r.probability) }
            } finally {
                tmp.release()
            }
            // Alinear el orden de esquinas de cada variante con la base y tomar la mediana por coordenada
            val aligned = variants.map { alignTo(base.corners, it.corners) }
            val med = DoubleArray(8) { k -> aligned.map { it[k] }.sorted().let { v -> if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2 } }
            Result(med, variants.map { it.probability }.average())
        } catch (t: Throwable) {
            Log.w(TAG, "Fallo al inferir: ${t.message}")
            null
        }
    }

    private fun runOnce(s: OrtSession, rgba: Mat): Result? {
        val small = Mat()
        try {
            Imgproc.resize(rgba, small, Size(S.toDouble(), S.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            val ch = small.channels()
            val px = ByteArray(S * S * ch)
            small.get(0, 0, px)
            val buf = FloatBuffer.allocate(S * S * 3)
            var o = 0
            for (i in 0 until S * S) {
                val b = i * ch
                buf.put(o++, ((px[b].toInt() and 0xFF) / 255f - MEAN[0]) / STD[0])
                buf.put(o++, ((px[b + 1].toInt() and 0xFF) / 255f - MEAN[1]) / STD[1])
                buf.put(o++, ((px[b + 2].toInt() and 0xFF) / 255f - MEAN[2]) / STD[2])
            }
            val env = OrtEnvironment.getEnvironment()
            OnnxTensor.createTensor(env, buf, longArrayOf(1, S.toLong(), S.toLong(), 3)).use { input ->
                s.run(mapOf(s.inputNames.first() to input)).use { out ->
                    var coords: FloatArray? = null
                    var logit: Float? = null
                    for (entry in out) {
                        val t = entry.value as? OnnxTensor ?: continue
                        val fb = t.floatBuffer
                        val arr = FloatArray(fb.remaining()).also { fb.get(it) }
                        if (arr.size == 8) coords = arr else if (arr.size == 1) logit = arr[0]
                    }
                    val c = coords ?: return null
                    val p = logit?.let { 1.0 / (1.0 + exp(-it.toDouble())) } ?: 1.0
                    return Result(DoubleArray(8) { c[it].toDouble().coerceIn(-0.05, 1.05) }, p)
                }
            }
        } finally {
            small.release()
        }
    }

    /** Reordena las 4 esquinas de [c] para que correspondan con las de [ref] (rotación cíclica más cercana). */
    private fun alignTo(ref: DoubleArray, c: DoubleArray): DoubleArray {
        // primero ordenar por ángulo alrededor del centro (TL,TR,BR,BL), luego probar los 4 desplazamientos
        val pts = (0 until 4).map { doubleArrayOf(c[2 * it], c[2 * it + 1]) }
        val cx = pts.sumOf { it[0] } / 4; val cy = pts.sumOf { it[1] } / 4
        val byAngle = pts.sortedBy { kotlin.math.atan2(it[1] - cy, it[0] - cx) }
        var best = DoubleArray(8); var bd = Double.MAX_VALUE
        for (sft in 0 until 4) {
            val cand = DoubleArray(8)
            var d = 0.0
            for (k in 0 until 4) {
                val p = byAngle[(k + sft) % 4]
                cand[2 * k] = p[0]; cand[2 * k + 1] = p[1]
                d += kotlin.math.abs(p[0] - ref[2 * k]) + kotlin.math.abs(p[1] - ref[2 * k + 1])
            }
            if (d < bd) { bd = d; best = cand }
        }
        return best
    }
}
