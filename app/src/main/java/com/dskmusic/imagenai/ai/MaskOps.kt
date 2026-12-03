package com.dskmusic.imagenai.ai

import android.graphics.Bitmap
import java.nio.ByteBuffer
import kotlin.math.floor

/** Operaciones sobre máscaras de un canal (0..255) guardadas como ByteArray de w*h. En pantalla se usan Bitmap ALPHA_8. */
object MaskOps {
    fun newMask(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)

    /** ALPHA_8 → bytes empaquetados w*h (respeta rowBytes). */
    fun toBytes(b: Bitmap): ByteArray {
        val w = b.width; val h = b.height; val rb = b.rowBytes
        val buf = ByteBuffer.allocate(rb * h)
        b.copyPixelsToBuffer(buf)
        val src = buf.array()
        if (rb == w) return src
        val out = ByteArray(w * h)
        for (y in 0 until h) System.arraycopy(src, y * rb, out, y * w, w)
        return out
    }

    /** Escribe [a] (w*h) dentro del bitmap ALPHA_8 [dst] (mismo tamaño). */
    fun writeTo(dst: Bitmap, a: ByteArray) {
        val w = dst.width; val h = dst.height; val rb = dst.rowBytes
        val buf = ByteBuffer.allocate(rb * h)
        if (rb == w) buf.put(a) else for (y in 0 until h) buf.put(a, y * w, w).position((y + 1) * rb)
        buf.rewind()
        dst.copyPixelsFromBuffer(buf)
    }

    fun fromBytes(a: ByteArray, w: Int, h: Int): Bitmap = newMask(w, h).also { writeTo(it, a) }

    /** Caja que contiene los píxeles > [thr]: (left, top, right, bottom) con right/bottom exclusivos, o null si está vacía. */
    fun bbox(a: ByteArray, w: Int, h: Int, thr: Int = 127): IntArray? {
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) if ((a[row + x].toInt() and 255) > thr) {
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; b = y
            }
        }
        return if (r < 0) null else intArrayOf(l, t, r + 1, b + 1)
    }

    fun isEmpty(a: ByteArray, thr: Int = 0): Boolean { for (v in a) if ((v.toInt() and 255) > thr) return false; return true }

    fun invert(a: ByteArray): ByteArray = ByteArray(a.size) { (255 - (a[it].toInt() and 255)).toByte() }

    fun threshold(a: ByteArray, thr: Int): ByteArray = ByteArray(a.size) { if ((a[it].toInt() and 255) > thr) 255.toByte() else 0 }

    /** Desenfoque de caja separable en O(n), independiente del radio. */
    fun boxBlur(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r <= 0) return src.copyOf()
        val d = 2 * r + 1
        val tmp = ByteArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var sum = 0
            for (i in -r..r) sum += src[row + i.coerceIn(0, w - 1)].toInt() and 255
            for (x in 0 until w) {
                tmp[row + x] = (sum / d).toByte()
                sum += (src[row + (x + r + 1).coerceAtMost(w - 1)].toInt() and 255) - (src[row + (x - r).coerceAtLeast(0)].toInt() and 255)
            }
        }
        val out = ByteArray(w * h)
        for (x in 0 until w) {
            var sum = 0
            for (i in -r..r) sum += tmp[i.coerceIn(0, h - 1) * w + x].toInt() and 255
            for (y in 0 until h) {
                out[y * w + x] = (sum / d).toByte()
                sum += (tmp[(y + r + 1).coerceAtMost(h - 1) * w + x].toInt() and 255) - (tmp[(y - r).coerceAtLeast(0) * w + x].toInt() and 255)
            }
        }
        return out
    }

    /** Expande ([px] > 0) o contrae ([px] < 0) la máscara aproximadamente [px] píxeles (desenfoque + umbral). */
    fun grow(a: ByteArray, w: Int, h: Int, px: Int): ByteArray {
        if (px == 0) return a.copyOf()
        val b = boxBlur(boxBlur(a, w, h, kotlin.math.abs(px)), w, h, kotlin.math.abs(px) / 2)
        return threshold(b, if (px > 0) 10 else 245).let { t ->
            // Nunca perder la máscara original al expandir, ni añadir al contraer.
            ByteArray(a.size) { i ->
                val o = a[i].toInt() and 255; val n = t[i].toInt() and 255
                (if (px > 0) maxOf(o, n) else minOf(o, n)).toByte()
            }
        }
    }

    /** Bilinear de bytes (0..255) a otro tamaño. */
    fun resize(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
        if (sw == dw && sh == dh) return src.copyOf()
        val out = ByteArray(dw * dh)
        val xs = IntArray(dw); val xf = FloatArray(dw)
        for (x in 0 until dw) {
            val fx = ((x + 0.5f) * sw / dw - 0.5f).coerceIn(0f, sw - 1f)
            xs[x] = floor(fx).toInt().coerceAtMost(sw - 1); xf[x] = fx - xs[x]
        }
        for (y in 0 until dh) {
            val fy = ((y + 0.5f) * sh / dh - 0.5f).coerceIn(0f, sh - 1f)
            val y0 = floor(fy).toInt().coerceAtMost(sh - 1); val y1 = (y0 + 1).coerceAtMost(sh - 1); val ty = fy - y0
            for (x in 0 until dw) {
                val x0 = xs[x]; val x1 = (x0 + 1).coerceAtMost(sw - 1); val tx = xf[x]
                val a = src[y0 * sw + x0].toInt() and 255; val b = src[y0 * sw + x1].toInt() and 255
                val c = src[y1 * sw + x0].toInt() and 255; val d = src[y1 * sw + x1].toInt() and 255
                val v = (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty
                out[y * dw + x] = (v + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /** Bilinear de un mapa de floats (rango [lo]..[hi]) a bytes 0..255 de otro tamaño. */
    fun resizeFloat(src: FloatArray, sw: Int, sh: Int, dw: Int, dh: Int, lo: Float = 0f, hi: Float = 1f): ByteArray {
        val out = ByteArray(dw * dh)
        val k = 255f / (hi - lo).coerceAtLeast(1e-6f)
        val xs = IntArray(dw); val xf = FloatArray(dw)
        for (x in 0 until dw) {
            val fx = ((x + 0.5f) * sw / dw - 0.5f).coerceIn(0f, sw - 1f)
            xs[x] = floor(fx).toInt().coerceAtMost(sw - 1); xf[x] = fx - xs[x]
        }
        for (y in 0 until dh) {
            val fy = ((y + 0.5f) * sh / dh - 0.5f).coerceIn(0f, sh - 1f)
            val y0 = floor(fy).toInt().coerceAtMost(sh - 1); val y1 = (y0 + 1).coerceAtMost(sh - 1); val ty = fy - y0
            for (x in 0 until dw) {
                val x0 = xs[x]; val x1 = (x0 + 1).coerceAtMost(sw - 1); val tx = xf[x]
                val v = (src[y0 * sw + x0] * (1 - tx) + src[y0 * sw + x1] * tx) * (1 - ty) + (src[y1 * sw + x0] * (1 - tx) + src[y1 * sw + x1] * tx) * ty
                out[y * dw + x] = (((v - lo) * k) + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /** Recorta la región [x0,y0,x1,y1) de una máscara w*? . */
    fun crop(a: ByteArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int): ByteArray {
        val cw = x1 - x0; val ch = y1 - y0
        val out = ByteArray(cw * ch)
        for (y in 0 until ch) System.arraycopy(a, (y0 + y) * w + x0, out, y * cw, cw)
        return out
    }
}
