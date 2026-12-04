package com.dskmusic.imagenai.ai

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Recuadro detectado (en píxeles de la imagen). [label] vacío en texto. */
data class DetBox(val rect: RectF, val label: String = "", val selected: Boolean = true)

/** Detección de texto con PP-OCRv3 det (DBNet): mapa de probabilidad → componentes conectados → recuadros. */
object TextDet {
    fun run(work: Bitmap, def: ModelDef, path: String, accel: Boolean): List<DetBox> {
        val w = work.width; val h = work.height
        val ratio = min(1f, 960f / max(w, h))
        val rw = max(32, ((w * ratio) / 32f).roundToInt() * 32); val rh = max(32, ((h * ratio) / 32f).roundToInt() * 32)
        val small = Bitmap.createScaledBitmap(work, rw, rh, true)
        val px = IntArray(rw * rh).also { small.getPixels(it, 0, rw, 0, 0, rw, rh) }
        if (small !== work) small.recycle()
        val n = rw * rh
        val data = FloatArray(3 * n)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f); val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        for (i in 0 until n) {      // PaddleOCR trabaja en BGR
            val p = px[i]
            data[i] = ((p and 255) / 255f - mean[0]) / std[0]
            data[n + i] = (((p shr 8) and 255) / 255f - mean[1]) / std[1]
            data[2 * n + i] = (((p shr 16) and 255) / 255f - mean[2]) / std[2]
        }
        val s = Ort.main(def.id, path, accel)
        val prob = Ort.floats(data, 1, 3, rh.toLong(), rw.toLong()).use { t ->
            Ort.run(s, mapOf(s.inputNames.first() to t)).use { Ort.floatsOut(it, 0) }
        }
        // Componentes conectados (4 vecinos) sobre prob > 0.3.
        val label = IntArray(n)
        val stack = IntArray(n)
        val boxes = ArrayList<DetBox>()
        val sx = w.toFloat() / rw; val sy = h.toFloat() / rh
        for (start in 0 until n) {
            if (label[start] != 0 || prob[start] <= 0.3f) continue
            var sp = 0; stack[sp++] = start; label[start] = 1
            var x0 = rw; var y0 = rh; var x1 = 0; var y1 = 0; var cnt = 0; var sum = 0f
            while (sp > 0) {
                val i = stack[--sp]
                val x = i % rw; val y = i / rw
                cnt++; sum += prob[i]
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
                if (x > 0 && label[i - 1] == 0 && prob[i - 1] > 0.3f) { label[i - 1] = 1; stack[sp++] = i - 1 }
                if (x < rw - 1 && label[i + 1] == 0 && prob[i + 1] > 0.3f) { label[i + 1] = 1; stack[sp++] = i + 1 }
                if (y > 0 && label[i - rw] == 0 && prob[i - rw] > 0.3f) { label[i - rw] = 1; stack[sp++] = i - rw }
                if (y < rh - 1 && label[i + rw] == 0 && prob[i + rw] > 0.3f) { label[i + rw] = 1; stack[sp++] = i + rw }
            }
            if (cnt < 12 || sum / cnt < 0.5f) continue
            // "Unclip" de DB: la región predicha es una versión encogida del texto; se expande area*1.5/perímetro.
            val bw = (x1 - x0 + 1).toFloat(); val bh = (y1 - y0 + 1).toFloat()
            val d = bw * bh * 1.5f / (2f * (bw + bh))
            val r = RectF(
                ((x0 - d) * sx).coerceAtLeast(0f), ((y0 - d) * sy).coerceAtLeast(0f),
                ((x1 + 1 + d) * sx).coerceAtMost(w.toFloat()), ((y1 + 1 + d) * sy).coerceAtMost(h.toFloat()),
            )
            if (r.width() >= 4 && r.height() >= 4) boxes += DetBox(r)
        }
        return boxes
    }
}

/** Detección de objetos con YOLOX (nano/tiny): BGR 0..255, letterbox 416, salida [1,3549,85] sin decodificar. */
object ObjDet {
    private const val S = 416
    val names = listOf(
        "person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck", "boat", "traffic light", "fire hydrant",
        "stop sign", "parking meter", "bench", "bird", "cat", "dog", "horse", "sheep", "cow", "elephant", "bear", "zebra", "giraffe",
        "backpack", "umbrella", "handbag", "tie", "suitcase", "frisbee", "skis", "snowboard", "sports ball", "kite", "baseball bat",
        "baseball glove", "skateboard", "surfboard", "tennis racket", "bottle", "wine glass", "cup", "fork", "knife", "spoon", "bowl",
        "banana", "apple", "sandwich", "orange", "broccoli", "carrot", "hot dog", "pizza", "donut", "cake", "chair", "couch",
        "potted plant", "bed", "dining table", "toilet", "tv", "laptop", "mouse", "remote", "keyboard", "cell phone", "microwave",
        "oven", "toaster", "sink", "refrigerator", "book", "clock", "vase", "scissors", "teddy bear", "hair drier", "toothbrush",
    )

    fun run(work: Bitmap, def: ModelDef, path: String, accel: Boolean, scoreThr: Float = 0.35f): List<DetBox> {
        val w = work.width; val h = work.height
        val r = min(S.toFloat() / h, S.toFloat() / w)
        val nw = max(1, (w * r).toInt()); val nh = max(1, (h * r).toInt())
        val small = Bitmap.createScaledBitmap(work, nw, nh, true)
        val px = IntArray(nw * nh).also { small.getPixels(it, 0, nw, 0, 0, nw, nh) }
        if (small !== work) small.recycle()
        val n = S * S
        val data = FloatArray(3 * n) { 114f }
        for (y in 0 until nh) for (x in 0 until nw) {
            val p = px[y * nw + x]; val o = y * S + x
            data[o] = (p and 255).toFloat(); data[n + o] = ((p shr 8) and 255).toFloat(); data[2 * n + o] = ((p shr 16) and 255).toFloat()
        }
        val s = Ort.main(def.id, path, accel)
        val out = Ort.floats(data, 1, 3, S.toLong(), S.toLong()).use { t ->
            Ort.run(s, mapOf(s.inputNames.first() to t)).use { Ort.floatsOut(it, 0) }
        }
        class Cand(val rect: RectF, val score: Float, val cls: Int)
        val cands = ArrayList<Cand>()
        var idx = 0
        for (stride in intArrayOf(8, 16, 32)) {
            val g = S / stride
            for (gy in 0 until g) for (gx in 0 until g) {
                val o = idx * 85; idx++
                val obj = out[o + 4]
                if (obj < 0.05f) continue
                var best = 0; var bs = 0f
                for (c in 0 until 80) { val v = out[o + 5 + c]; if (v > bs) { bs = v; best = c } }
                val score = obj * bs
                if (score < scoreThr) continue
                val cx = (out[o] + gx) * stride; val cy = (out[o + 1] + gy) * stride
                val bw = exp(out[o + 2]) * stride; val bh = exp(out[o + 3]) * stride
                cands += Cand(
                    RectF(((cx - bw / 2) / r).coerceIn(0f, w.toFloat()), ((cy - bh / 2) / r).coerceIn(0f, h.toFloat()),
                        ((cx + bw / 2) / r).coerceIn(0f, w.toFloat()), ((cy + bh / 2) / r).coerceIn(0f, h.toFloat())),
                    score, best,
                )
            }
        }
        // NMS (IoU 0,45) independiente de la clase.
        cands.sortByDescending { it.score }
        val keep = ArrayList<Cand>()
        for (c in cands) {
            if (keep.none { iou(it.rect, c.rect) > 0.45f }) keep += c
            if (keep.size >= 30) break
        }
        return keep.filter { it.rect.width() > 4 && it.rect.height() > 4 }.map { DetBox(it.rect, names.getOrElse(it.cls) { "" }, false) }
    }

    private fun iou(a: RectF, b: RectF): Float {
        val l = max(a.left, b.left); val t = max(a.top, b.top); val r = min(a.right, b.right); val bt = min(a.bottom, b.bottom)
        val inter = max(0f, r - l) * max(0f, bt - t)
        val u = a.width() * a.height() + b.width() * b.height() - inter
        return if (u <= 0f) 0f else inter / u
    }
}
