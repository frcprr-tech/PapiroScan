import com.papiroscan.app.core.cv.RegionMath
fun main() {
    val quads = listOf(
        doubleArrayOf(0.30,0.25, 0.72,0.28, 0.70,0.80, 0.28,0.77),
        doubleArrayOf(0.05,0.02, 0.98,0.04, 0.96,0.97, 0.02,0.99),
        doubleArrayOf(0.55,0.10, 0.95,0.12, 0.93,0.45, 0.57,0.43))
    for (rot in listOf(0, 90, 180, 270)) {
        val (rw, rh) = if (rot == 90 || rot == 270) 3000 to 4000 else 4000 to 3000
        quads.forEachIndexed { i, q ->
            val p = RegionMath.plan(q, rw, rh, rot, 4096)!!
            println("rot=$rot quad=$i raw=(${p.rawX0},${p.rawY0},${p.rawX1},${p.rawY1}) up=(${p.upX0},${p.upY0},${p.upX1},${p.upY1}) scale=${"%.4f".format(p.scale)} q=${p.quadInCrop.joinToString(",") { "%.6f".format(it) }}")
        }
    }
    // 50 MP, 3 casos de la prueba de calidad
    for (q in listOf(doubleArrayOf(0.32,0.22,0.66,0.24,0.67,0.78,0.30,0.76), doubleArrayOf(0.20,0.06,0.80,0.08,0.82,0.95,0.18,0.93), doubleArrayOf(0.03,0.02,0.97,0.03,0.98,0.98,0.02,0.97))) {
        val p = RegionMath.plan(q, 8160, 6144, 0, 4096)!!
        println("50MP out=${p.outW}x${p.outH} scale=${"%.4f".format(p.scale)} frame=(${"%.2f".format(p.frameOffsetX)},${"%.2f".format(p.frameOffsetY)},${"%.2f".format(p.frameW)},${"%.2f".format(p.frameH)})")
    }
    // afín: cada esquina del recorte crudo cae donde debe en la imagen derecha
    for (rot in listOf(0,90,180,270)) {
        val w = 300.0; val h = 200.0; val m = RegionMath.rawToUprightAffine(rot, w, h)
        val pts = listOf(0.0 to 0.0, w to 0.0, w to h, 0.0 to h).map { (x, y) -> (m[0]*x + m[1]*y + m[4]) to (m[2]*x + m[3]*y + m[5]) }
        println("afin rot=$rot " + pts.joinToString(" ") { "(${it.first.toInt()},${it.second.toInt()})" })
    }
}
