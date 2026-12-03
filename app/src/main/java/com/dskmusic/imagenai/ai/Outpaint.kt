package com.dskmusic.imagenai.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import com.dskmusic.imagenai.editor.Patch
import kotlin.math.max
import kotlin.math.roundToInt

/** Cuánto se amplía cada lado, en píxeles de la imagen. */
data class Extend(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val none get() = left <= 0 && top <= 0 && right <= 0 && bottom <= 0
    fun width(w: Int) = w + left + right
    fun height(h: Int) = h + top + bottom
}

/**
 * Ampliar el lienzo (outpainting) = relleno sobre un lienzo agrandado con la máscara en la parte nueva.
 * La parte nueva se rellena antes replicando el borde (así el codificador ve algo plausible, no negro).
 * [filler] hace el relleno de verdad: [GenFill] (con prompt) o MI-GAN/LaMa (sin prompt).
 * Con [genMaxSide] > 0 el relleno se calcula en una copia reducida (lado largo ≤ genMaxSide) y la parte nueva se amplía
 * después; los píxeles originales nunca se tocan.
 */
object Outpaint {
    /** Tope de píxeles del lienzo resultante (memoria: bitmap + máscara + copias). */
    const val MAX_PIXELS = 16_000_000L
    const val MAX_SIDE = 4096

    /** Factor (≥1) por el que hay que reducir la imagen para que el lienzo resultante (relación exacta) quepa en los límites. */
    fun shrinkFactor(w: Int, h: Int, e: Extend): Float {
        val cw = e.width(w).toFloat(); val ch = e.height(h).toFloat()
        return maxOf(1f, cw / MAX_SIDE, ch / MAX_SIDE, kotlin.math.sqrt(cw * ch / MAX_PIXELS))
    }

    fun run(
        work: Bitmap, ext: Extend, genMaxSide: Int,
        filler: (Bitmap, ByteArray, (Float) -> Unit) -> Patch?,
        progress: (Float) -> Unit,
    ): Patch? {
        if (ext.none) return null
        // Si el lienzo pedido no cabe, se reduce la imagen (no la ampliación: así se mantiene la relación de aspecto).
        val shrink = shrinkFactor(work.width, work.height, ext)
        val src = if (shrink > 1f) Bitmap.createScaledBitmap(work, (work.width / shrink).roundToInt().coerceAtLeast(1), (work.height / shrink).roundToInt().coerceAtLeast(1), true) else work
        val e = if (shrink > 1f) Extend((ext.left / shrink).roundToInt(), (ext.top / shrink).roundToInt(), (ext.right / shrink).roundToInt(), (ext.bottom / shrink).roundToInt()) else ext
        val w = src.width; val h = src.height
        val cw = e.width(w); val ch = e.height(h)
        val ox = max(0, e.left); val oy = max(0, e.top)   // origen de la imagen en el lienzo
        val canvas = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val mask = ByteArray(cw * ch)
        // Relleno previo por replicación del borde + máscara de la parte nueva.
        val srcRow = IntArray(w); val outRow = IntArray(cw)
        for (y in 0 until ch) {
            val sy = (y - oy).coerceIn(0, h - 1)
            src.getPixels(srcRow, 0, w, 0, sy, w, 1)
            val inside = y - oy in 0 until h
            for (x in 0 until cw) {
                val sx = (x - ox).coerceIn(0, w - 1)
                outRow[x] = srcRow[sx]
                if (!inside || x - ox !in 0 until w) mask[y * cw + x] = 255.toByte()
            }
            canvas.setPixels(outRow, 0, cw, 0, y, cw, 1)
        }
        if (src !== work) src.recycle()
        progress(0.02f)
        val k = if (genMaxSide > 0) max(cw, ch).toFloat() / genMaxSide else 1f
        val result: Bitmap
        if (k <= 1f) {
            val p = filler(canvas, mask) { progress(0.02f + 0.96f * it) } ?: run { canvas.recycle(); return null }
            Canvas(canvas).drawBitmap(p.after, p.rect.left.toFloat(), p.rect.top.toFloat(), null)
            result = canvas
        } else {
            val sw = (cw / k).roundToInt().coerceAtLeast(8); val sh = (ch / k).roundToInt().coerceAtLeast(8)
            val small = Bitmap.createScaledBitmap(canvas, sw, sh, true).let { if (it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true) }
            val smallMask = MaskOps.threshold(MaskOps.resize(mask, cw, ch, sw, sh), 127)
            val p = filler(small, smallMask) { progress(0.02f + 0.9f * it) }
            if (p == null) { small.recycle(); canvas.recycle(); return null }
            Canvas(small).drawBitmap(p.after, p.rect.left.toFloat(), p.rect.top.toFloat(), null)
            val up = Bitmap.createScaledBitmap(small, cw, ch, true)
            small.recycle()
            // La parte nueva sale de la copia ampliada (con borde suave); el original queda intacto.
            val soft = MaskOps.boxBlur(mask, cw, ch, max(2, k.roundToInt()))
            val a = IntArray(cw); val b = IntArray(cw)
            for (y in 0 until ch) {
                canvas.getPixels(a, 0, cw, 0, y, cw, 1); up.getPixels(b, 0, cw, 0, y, cw, 1)
                for (x in 0 until cw) {
                    val m = max(mask[y * cw + x].toInt() and 255, soft[y * cw + x].toInt() and 255)
                    if (m == 0) continue
                    if (m == 255) { a[x] = b[x]; continue }
                    val f = m / 255f; val g = 1f - f; val o = a[x]; val q = b[x]
                    a[x] = (255 shl 24) or
                        ((((o shr 16) and 255) * g + ((q shr 16) and 255) * f).roundToInt() shl 16) or
                        ((((o shr 8) and 255) * g + ((q shr 8) and 255) * f).roundToInt() shl 8) or
                        (((o and 255) * g + (q and 255) * f).roundToInt())
                }
                canvas.setPixels(a, 0, cw, 0, y, cw, 1)
            }
            up.recycle()
            result = canvas
        }
        progress(1f)
        val before = work.copy(Bitmap.Config.ARGB_8888, false)
        return Patch(Rect(0, 0, cw, ch), before, result, canvas = true, ox = ox, oy = oy, scale = 1f / shrink)
    }
}
