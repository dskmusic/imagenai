package com.dskmusic.imagenai.ai

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/** Punto de usuario en píxeles de la imagen; [positive] = "esto sí" / "esto no". */
data class SamPoint(val x: Float, val y: Float, val positive: Boolean)

/**
 * MobileSAM (Acly, ONNX). El encoder recibe la imagen RGB 0..255 con el lado largo a 1024 (normaliza y rellena dentro
 * del grafo) y se ejecuta una vez por imagen; el decoder es casi instantáneo por cada toque.
 * Puntos en el marco de 1024 px; sin caja se añade un punto de relleno (0,0) con etiqueta -1; la caja usa etiquetas 2 y 3.
 */
class SamEngine {
    private var embedding: FloatArray? = null
    private var iw = 0
    private var ih = 0
    private var rw = 0
    private var rh = 0
    private var sc = 1f

    val ready get() = embedding != null

    fun invalidate() { embedding = null }

    /** Calcula el embedding de la imagen actual (libera el encoder al terminar). */
    fun encode(work: Bitmap, encPath: String, accel: Boolean) {
        iw = work.width; ih = work.height
        sc = 1024f / max(iw, ih)
        rw = (iw * sc).roundToInt().coerceAtLeast(1); rh = (ih * sc).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(work, rw, rh, true)
        val px = IntArray(rw * rh).also { small.getPixels(it, 0, rw, 0, 0, rw, rh) }
        if (small !== work) small.recycle()
        val data = FloatArray(rw * rh * 3)
        for (i in px.indices) {
            val p = px[i]
            data[i * 3] = ((p shr 16) and 255).toFloat(); data[i * 3 + 1] = ((p shr 8) and 255).toFloat(); data[i * 3 + 2] = (p and 255).toFloat()
        }
        val s = Ort.main("sam_enc", encPath, accel)
        try {
            val name = s.inputNames.first()
            embedding = Ort.floats(data, rh.toLong(), rw.toLong(), 3).use { t -> Ort.run(s, mapOf(name to t)).use { Ort.floatsOut(it, 0) } }
        } finally { Ort.releaseMain() }   // el encoder (28 MB) no se queda cargado
    }

    /** Máscara (w*h, 0..255) del objeto a partir de puntos o de una caja (en píxeles de la imagen). */
    fun decode(points: List<SamPoint>, box: RectF?, decPath: String, accel: Boolean): ByteArray {
        val emb = embedding ?: error("no embedding")
        val coords = ArrayList<Float>(); val labels = ArrayList<Float>()
        if (box != null) {
            coords += listOf(box.left * sc, box.top * sc, box.right * sc, box.bottom * sc); labels += listOf(2f, 3f)
        } else {
            for (p in points) { coords += p.x * sc; coords += p.y * sc; labels += if (p.positive) 1f else 0f }
            coords += 0f; coords += 0f; labels += -1f
        }
        val n = labels.size.toLong()
        val s = Ort.aux("sam_dec", decPath, accel)
        val logits = Ort.floats(emb, 1, 256, 64, 64).use { te ->
            Ort.floats(coords.toFloatArray(), 1, n, 2).use { tc ->
                Ort.floats(labels.toFloatArray(), 1, n).use { tl ->
                    Ort.floats(FloatArray(256 * 256), 1, 1, 256, 256).use { tm ->
                        Ort.floats(floatArrayOf(0f), 1).use { th ->
                            Ort.floats(floatArrayOf(rh.toFloat(), rw.toFloat()), 2).use { tz ->
                                Ort.run(s, mapOf("image_embeddings" to te, "point_coords" to tc, "point_labels" to tl, "mask_input" to tm, "has_mask_input" to th, "orig_im_size" to tz))
                                    .use { Ort.floatsOut(it, 0) }
                            }
                        }
                    }
                }
            }
        }
        // logits (rh x rw) → probabilidad suave → escala de la imagen
        val prob = FloatArray(logits.size) { 1f / (1f + exp(-logits[it])) }
        return MaskOps.resizeFloat(prob, rw, rh, iw, ih, 0f, 1f)
    }
}
