package com.dskmusic.imagenai.ai

import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Rect
import com.dskmusic.imagenai.editor.Patch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Inpainting con LaMa (entrada fija 512x512, imagen 0..1, máscara 1 = hueco, salida 0..255) o MI-GAN
 * (uint8, máscara 0 = hueco / 255 = conservar, tamaño libre). Se procesa una ventana alrededor de la máscara y el
 * resultado se mezcla en la imagen original con borde suavizado.
 *
 * Normal: si la ventana pasa de 512 px se reduce a 512 (rápido, pero emborrona).
 * Alta resolución ([hiRes]): se recorre la ventana en teselas de 512 px a resolución nativa, con solapamiento, y cada
 * tesela rellena solo su zona central (las siguientes ya ven lo rellenado). Más lento, más nítido.
 */
object Inpaint {
    private const val S = 512
    private const val MARGIN = 48

    fun run(work: Bitmap, mask: ByteArray, def: ModelDef, path: String, accel: Boolean, hiRes: Boolean, progress: (Float) -> Unit): Patch? {
        val iw = work.width; val ih = work.height
        val bb = MaskOps.bbox(mask, iw, ih) ?: return null
        val bw = bb[2] - bb[0]; val bh = bb[3] - bb[1]
        // Ventana = caja de la máscara + contexto (al menos 192 px por lado cuando la imagen lo permite).
        val margin = max(48, (max(bw, bh) * 0.6f).toInt())
        var l = max(0, bb[0] - margin); var t = max(0, bb[1] - margin)
        var r = min(iw, bb[2] + margin); var b = min(ih, bb[3] + margin)
        val minSide = 192
        if (r - l < minSide) { val c = (r + l) / 2; l = max(0, c - minSide / 2); r = min(iw, l + minSide); l = max(0, r - minSide) }
        if (b - t < minSide) { val c = (b + t) / 2; t = max(0, c - minSide / 2); b = min(ih, t + minSide); t = max(0, b - minSide) }
        val ww = r - l; val wh = b - t

        val lama = def.id == "lama"
        var crop = Bitmap.createBitmap(work, l, t, ww, wh)
        if (crop === work) crop = work.copy(Bitmap.Config.ARGB_8888, false)   // createBitmap puede devolver el mismo bitmap
        val origPx = IntArray(ww * wh).also { crop.getPixels(it, 0, ww, 0, 0, ww, wh) }
        val maskWin = MaskOps.crop(mask, iw, l, t, r, b)
        progress(0.05f)
        val session = Ort.main(def.id, path, accel)
        progress(0.1f)

        val res: IntArray = if (hiRes && (ww > S || wh > S)) {
            tiled(session, lama, origPx, maskWin, ww, wh, progress)
        } else {
            val scale = if (lama) min(S.toFloat() / ww, S.toFloat() / wh) else min(1f, S.toFloat() / max(ww, wh))
            val sw = max(8, (ww * scale).roundToInt()); val sh = max(8, (wh * scale).roundToInt())
            val scaled = if (sw == ww && sh == wh) crop else Bitmap.createScaledBitmap(crop, sw, sh, true)
            val px = IntArray(sw * sh).also { scaled.getPixels(it, 0, sw, 0, 0, sw, sh) }
            if (scaled !== crop) scaled.recycle()
            val maskS = MaskOps.resize(maskWin, ww, wh, sw, sh)
            progress(0.3f)
            val resPx = fill(session, lama, px, maskS, sw, sh)
            progress(0.85f)
            if (sw == ww && sh == wh) resPx else {
                val small = Bitmap.createBitmap(resPx, sw, sh, Bitmap.Config.ARGB_8888)
                val big = Bitmap.createScaledBitmap(small, ww, wh, true)
                IntArray(ww * wh).also { big.getPixels(it, 0, ww, 0, 0, ww, wh) }.also { small.recycle(); if (big !== small) big.recycle() }
            }
        }

        // Mezcla: dentro de la máscara, resultado de la IA; en el borde, degradado suave; fuera, original intacto.
        val soft = MaskOps.boxBlur(maskWin, ww, wh, 3)
        val out = IntArray(ww * wh)
        for (i in 0 until ww * wh) {
            val a = max(maskWin[i].toInt() and 255, soft[i].toInt() and 255)
            val o = origPx[i]
            out[i] = if (a == 0) o else if (a == 255) res[i] else {
                val k = a / 255f; val m = 1f - k; val q = res[i]
                val aa = (((o ushr 24) and 255) * m + ((q ushr 24) and 255) * k).roundToInt()
                val rr = (((o shr 16) and 255) * m + ((q shr 16) and 255) * k).roundToInt()
                val gg = (((o shr 8) and 255) * m + ((q shr 8) and 255) * k).roundToInt()
                val bl = ((o and 255) * m + (q and 255) * k).roundToInt()
                (aa shl 24) or (rr shl 16) or (gg shl 8) or bl
            }
        }
        val after = Bitmap.createBitmap(out, ww, wh, Bitmap.Config.ARGB_8888)
        progress(1f)
        return Patch(Rect(l, t, r, b), crop, after)
    }

    private fun starts(total: Int, t: Int, stride: Int): List<Int> {
        if (total <= t) return listOf(0)
        val s = ArrayList<Int>(); var p = 0
        while (p + t < total) { s += p; p += stride }
        s += total - t
        return s
    }

    /** Recorre la ventana en teselas nativas; cada una rellena solo su zona central (sin el margen, salvo en los bordes de la ventana). */
    private fun tiled(session: OrtSession, lama: Boolean, orig: IntArray, maskWin: ByteArray, ww: Int, wh: Int, progress: (Float) -> Unit): IntArray {
        val cur = orig.copyOf()
        val remaining = maskWin.copyOf()
        val tw = min(S, ww); val th = min(S, wh)
        val xs = starts(ww, tw, tw - 2 * MARGIN); val ys = starts(wh, th, th - 2 * MARGIN)
        var done = 0
        for (ty in ys) for (tx in xs) {
            done++
            // ¿Queda hueco en la zona central de esta tesela?
            val cx0 = if (tx == 0) tx else tx + MARGIN; val cx1 = if (tx + tw >= ww) tx + tw else tx + tw - MARGIN
            val cy0 = if (ty == 0) ty else ty + MARGIN; val cy1 = if (ty + th >= wh) ty + th else ty + th - MARGIN
            var any = false
            loop@ for (y in cy0 until cy1) for (x in cx0 until cx1) if ((remaining[y * ww + x].toInt() and 255) > 127) { any = true; break@loop }
            if (!any) { progress(0.1f + 0.85f * done / (xs.size * ys.size)); continue }
            val px = IntArray(tw * th); val mk = ByteArray(tw * th)
            for (y in 0 until th) {
                System.arraycopy(cur, (ty + y) * ww + tx, px, y * tw, tw)
                System.arraycopy(remaining, (ty + y) * ww + tx, mk, y * tw, tw)
            }
            val res = fill(session, lama, px, mk, tw, th)
            for (y in cy0 until cy1) for (x in cx0 until cx1) {
                val i = y * ww + x
                if ((remaining[i].toInt() and 255) > 127) { cur[i] = res[(y - ty) * tw + (x - tx)]; remaining[i] = 0 }
            }
            progress(0.1f + 0.85f * done / (xs.size * ys.size))
        }
        return cur
    }

    /** Ejecuta el modelo sobre una imagen de sw x sh (≤ 512 en LaMa; se rellena hasta 512). Devuelve ARGB opaco. */
    private fun fill(session: OrtSession, lama: Boolean, px: IntArray, maskS: ByteArray, sw: Int, sh: Int): IntArray {
        val resPx = IntArray(sw * sh)
        if (lama) {
            val n = S * S
            val img = FloatArray(3 * n); val msk = FloatArray(n)
            for (y in 0 until S) {
                val sy = min(y, sh - 1)
                for (x in 0 until S) {
                    val sx = min(x, sw - 1)
                    val p = px[sy * sw + sx]
                    val o = y * S + x
                    img[o] = ((p shr 16) and 255) / 255f; img[n + o] = ((p shr 8) and 255) / 255f; img[2 * n + o] = (p and 255) / 255f
                    if (y < sh && x < sw && (maskS[y * sw + x].toInt() and 255) > 100) msk[o] = 1f
                }
            }
            val out = Ort.floats(img, 1, 3, S.toLong(), S.toLong()).use { ti ->
                Ort.floats(msk, 1, 1, S.toLong(), S.toLong()).use { tm ->
                    Ort.run(session, mapOf("image" to ti, "mask" to tm)).use { Ort.floatsOut(it, 0) }
                }
            }
            for (y in 0 until sh) for (x in 0 until sw) {
                val o = y * S + x
                val rr = out[o].roundToInt().coerceIn(0, 255); val gg = out[n + o].roundToInt().coerceIn(0, 255); val bl = out[2 * n + o].roundToInt().coerceIn(0, 255)
                resPx[y * sw + x] = (255 shl 24) or (rr shl 16) or (gg shl 8) or bl
            }
        } else {
            val n = sw * sh
            val img = ByteArray(3 * n); val msk = ByteArray(n)
            for (i in 0 until n) {
                val p = px[i]
                img[i] = (p shr 16).toByte(); img[n + i] = (p shr 8).toByte(); img[2 * n + i] = p.toByte()
                msk[i] = if ((maskS[i].toInt() and 255) > 100) 0 else 255.toByte()
            }
            val out = Ort.bytes(img, 1, 3, sh.toLong(), sw.toLong()).use { ti ->
                Ort.bytes(msk, 1, 1, sh.toLong(), sw.toLong()).use { tm ->
                    Ort.run(session, mapOf("image" to ti, "mask" to tm)).use { Ort.bytesOut(it, 0) }
                }
            }
            for (i in 0 until n) {
                resPx[i] = (255 shl 24) or ((out[i].toInt() and 255) shl 16) or ((out[n + i].toInt() and 255) shl 8) or (out[2 * n + i].toInt() and 255)
            }
        }
        return resPx
    }
}
