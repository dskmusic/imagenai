package com.dskmusic.imagenai.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader

/** Qué poner detrás del sujeto: 0 transparente, 1 color, 2 degradado, 3 fondo desenfocado, 4 imagen. */
data class BgSettings(
    val kind: Int = 1,             // 0 transparente, 1 color liso (blanco por defecto), 2 degradado, 3 desenfoque, 4 imagen
    val color1: Int = 0xFFFFFFFF.toInt(),
    val color2: Int = 0xFF7C4DFF.toInt(),
    val blur: Int = 12,            // 4..48 (factor de reducción: más alto = más desenfoque)
    val image: Bitmap? = null,
)

object BgCompose {
    private val dstIn = PorterDuffXfermode(PorterDuff.Mode.DST_IN)

    fun blurred(src: Bitmap, level: Int): Bitmap {
        val f = level.coerceAtLeast(2)
        return Bitmap.createScaledBitmap(src, (src.width / f).coerceAtLeast(2), (src.height / f).coerceAtLeast(2), true)
    }

    /** Dibuja solo el fondo elegido en [dst]. */
    fun drawBackground(c: Canvas, src: Bitmap, dst: RectF, s: BgSettings, blurBmp: Bitmap?) {
        when (s.kind) {
            1 -> c.drawRect(dst, Paint().apply { color = s.color1 })
            2 -> c.drawRect(dst, Paint().apply { shader = LinearGradient(dst.left, dst.top, dst.right, dst.bottom, s.color1, s.color2, Shader.TileMode.CLAMP) })
            3 -> if (blurBmp != null) c.drawBitmap(blurBmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            4 -> s.image?.let { img ->
                // "center crop"
                val k = maxOf(dst.width() / img.width, dst.height() / img.height)
                val w = img.width * k; val h = img.height * k
                val l = dst.left + (dst.width() - w) / 2; val t = dst.top + (dst.height() - h) / 2
                c.save(); c.clipRect(dst)
                c.drawBitmap(img, null, RectF(l, t, l + w, t + h), Paint(Paint.FILTER_BITMAP_FLAG))
                c.restore()
            }
        }
    }

    /** Vista previa: fondo + sujeto recortado con [matte] (ALPHA_8) en [dst]. */
    fun draw(c: Canvas, src: Bitmap, matte: Bitmap, dst: RectF, s: BgSettings, blurBmp: Bitmap?, smooth: Boolean) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { isFilterBitmap = smooth }
        drawBackground(c, src, dst, s, blurBmp)
        val layer = c.saveLayer(dst, null)
        c.drawBitmap(src, null, dst, p)
        c.drawBitmap(matte, null, dst, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = dstIn })
        c.restoreToCount(layer)
    }

    /** Render final a la resolución de la imagen, píxel a píxel (sin depender de modos de mezcla del canvas). */
    fun render(src: Bitmap, matte: Bitmap, s: BgSettings): Bitmap {
        val w = src.width; val h = src.height; val n = w * h
        val fg = IntArray(n).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        val m = com.dskmusic.imagenai.ai.MaskOps.toBytes(matte)
        var bgPx: IntArray? = null
        if (s.kind != 0) {
            val bb = if (s.kind == 3) blurred(src, s.blur) else null
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            drawBackground(Canvas(b), src, RectF(0f, 0f, w.toFloat(), h.toFloat()), s, bb)
            bgPx = IntArray(n).also { b.getPixels(it, 0, w, 0, 0, w, h) }
            b.recycle(); bb?.recycle()
        }
        val out = IntArray(n)
        for (i in 0 until n) {
            val f = fg[i]
            val fa = (((f ushr 24) and 255) * (m[i].toInt() and 255) + 127) / 255
            val bp = bgPx
            if (bp == null) { out[i] = (fa shl 24) or (f and 0xFFFFFF); continue }
            val b = bp[i]; val ba = (b ushr 24) and 255
            val oa = fa + ba * (255 - fa) / 255
            if (oa == 0) { out[i] = 0; continue }
            val kb = ba * (255 - fa) / 255
            val r = (((f shr 16) and 255) * fa + ((b shr 16) and 255) * kb) / oa
            val g = (((f shr 8) and 255) * fa + ((b shr 8) and 255) * kb) / oa
            val bl = ((f and 255) * fa + (b and 255) * kb) / oa
            out[i] = (oa shl 24) or (r.coerceAtMost(255) shl 16) or (g.coerceAtMost(255) shl 8) or bl.coerceAtMost(255)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}
