package com.dskmusic.imagenai.ai

import android.graphics.Bitmap
import kotlin.math.max

/**
 * Quitar fondo con U²-Netp (320) o IS-Net (1024), con el mismo preprocesado que rembg:
 * imagen reescalada, dividida por su máximo, (x - media) / desviación; salida normalizada entre su mínimo y máximo.
 * Devuelve el matte (alfa 0..255, w*h) a la resolución de la imagen.
 */
object Matting {
    fun run(work: Bitmap, def: ModelDef, path: String, accel: Boolean, progress: (Float) -> Unit): ByteArray {
        val isnet = def.id == "isnet"
        val s = if (isnet) 1024 else 320
        val mean = if (isnet) floatArrayOf(0.5f, 0.5f, 0.5f) else floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = if (isnet) floatArrayOf(1f, 1f, 1f) else floatArrayOf(0.229f, 0.224f, 0.225f)
        val small = Bitmap.createScaledBitmap(work, s, s, true)
        val px = IntArray(s * s).also { small.getPixels(it, 0, s, 0, 0, s, s) }
        if (small !== work) small.recycle()
        var mx = 1
        for (p in px) mx = max(mx, max((p shr 16) and 255, max((p shr 8) and 255, p and 255)))
        val n = s * s
        val data = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = px[i]
            data[i] = (((p shr 16) and 255).toFloat() / mx - mean[0]) / std[0]
            data[n + i] = (((p shr 8) and 255).toFloat() / mx - mean[1]) / std[1]
            data[2 * n + i] = ((p and 255).toFloat() / mx - mean[2]) / std[2]
        }
        progress(0.15f)
        val session = Ort.main(def.id, path, accel)
        progress(0.35f)
        val inName = session.inputNames.first()
        val out = Ort.floats(data, 1, 3, s.toLong(), s.toLong()).use { t ->
            Ort.run(session, mapOf(inName to t)).use { Ort.floatsOut(it, 0) }
        }
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (v in out) { if (v < lo) lo = v; if (v > hi) hi = v }
        progress(0.85f)
        return MaskOps.resizeFloat(out, s, s, work.width, work.height, lo, hi)
    }
}
