package com.dskmusic.imagenai.ai

import android.graphics.Bitmap
import android.graphics.Rect
import com.dskmusic.imagenai.editor.Patch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Relleno generativo con SDXS: sustituye la zona enmascarada por lo que describe el prompt.
 * Método (comprobado en escritorio, ver MODELOS.md): ventana cuadrada alrededor de la máscara → 512×512 → codificar (VAE) →
 * un paso del UNet con ruido en la zona enmascarada y latente conocido fuera → mezcla en latente → decodificar →
 * composición en píxeles con borde suavizado (fuera de la máscara el original queda intacto).
 * Si la máscara no cabe en una ventana (o se amplía el lienzo) se recorre por ventanas con solapamiento, cada una viendo lo ya generado.
 * Limitación: sin prompt el modelo inventa objetos; para borrar/rellenar sin prompt se usa MI-GAN/LaMa ([Inpaint]).
 */
object GenFill {
    private const val S = Diffusion.SIZE

    /** Lado de la ventana (en píxeles de la imagen) para una máscara de [bw]×[bh] en una imagen de [iw]×[ih]. */
    private fun windowSide(bw: Int, bh: Int, iw: Int, ih: Int): Int =
        min(max(S, (max(bw, bh) * 1.4f).toInt()), min(iw, ih)).coerceAtLeast(8)

    /** Orígenes de ventanas de lado [side] que cubren [lo, hi) dentro de [0, total). */
    private fun origins(lo: Int, hi: Int, side: Int, total: Int): List<Int> {
        if (hi - lo <= side) return listOf(((lo + hi) / 2 - side / 2).coerceIn(0, total - side))
        val out = ArrayList<Int>(); val stride = side * 3 / 4
        var p = lo.coerceIn(0, total - side)
        while (p + side < hi) { out += p; p += stride }
        out += (hi - side).coerceIn(0, total - side)
        return out.distinct()
    }

    private fun scaled(b: Bitmap, w: Int, h: Int): Bitmap = if (b.width == w && b.height == h) b else Bitmap.createScaledBitmap(b, w, h, true)

    /** Máscara de latente 64×64 (0/1): la máscara de 512 reducida y dilatada una celda, para cubrir toda la zona. */
    private fun latentMask(mask512: ByteArray): FloatArray {
        val m64 = MaskOps.resize(mask512, S, S, Diffusion.LAT, Diffusion.LAT)
        val dil = MaskOps.grow(MaskOps.threshold(m64, 8), Diffusion.LAT, Diffusion.LAT, 2)
        return FloatArray(dil.size) { if ((dil[it].toInt() and 255) > 127) 1f else 0f }
    }

    /**
     * Rellena [mask] (w*h, 0..255) de [src] (no se modifica) y devuelve el parche, o null si la máscara está vacía.
     * [seed]: semilla base (cada ventana suma su índice).
     */
    fun run(
        src: Bitmap, mask: ByteArray, prompt: String, seed: Long, tok: ClipTokenizer, f: DiffusionFiles, accel: Boolean,
        progress: (Float) -> Unit, cancelled: () -> Boolean,
    ): Patch? {
        val iw = src.width; val ih = src.height
        val bb = MaskOps.bbox(mask, iw, ih) ?: return null
        val side = windowSide(bb[2] - bb[0], bb[3] - bb[1], iw, ih)
        // Región de trabajo: caja de la máscara + una ventana de contexto por cada lado.
        val rl = max(0, bb[0] - side); val rt = max(0, bb[1] - side)
        val rr = min(iw, bb[2] + side); val rb = min(ih, bb[3] + side)
        val rw = rr - rl; val rh = rb - rt
        var cur = Bitmap.createBitmap(src, rl, rt, rw, rh)
        if (cur === src || !cur.isMutable) cur = cur.copy(Bitmap.Config.ARGB_8888, true)
        val remaining = MaskOps.crop(mask, iw, rl, rt, rr, rb)
        val xs = origins(bb[0] - rl, bb[2] - rl, side, rw); val ys = origins(bb[1] - rt, bb[3] - rt, side, rh)

        progress(0.02f)
        val emb = Diffusion.embedCached(tok, prompt, f, accel)
        progress(0.1f)
        Diffusion.prepareUnet(f, accel)
        var changed: Rect? = null
        var done = 0
        val total = xs.size * ys.size
        for (wy in ys) for (wx in xs) {
            done++
            if (cancelled()) throw kotlinx.coroutines.CancellationException()
            // ¿queda máscara en esta ventana?
            val win = ByteArray(side * side)
            var any = false
            for (y in 0 until side) for (x in 0 until side) {
                val v = remaining[(wy + y) * rw + wx + x]
                if ((v.toInt() and 255) > 0) { win[y * side + x] = v; if ((v.toInt() and 255) > 127) any = true }
            }
            if (!any) { progress(0.1f + 0.88f * done / total); continue }

            val crop = Bitmap.createBitmap(cur, wx, wy, side, side)
            val origPx = IntArray(side * side).also { crop.getPixels(it, 0, side, 0, 0, side, side) }
            val crop512 = scaled(crop, S, S)
            val mask512 = MaskOps.resize(win, side, side, S, S)
            val lm = latentMask(mask512)
            val z0 = Diffusion.encode(crop512, f, accel)
            if (crop512 !== crop) crop512.recycle()
            crop.recycle()
            progress(0.1f + 0.88f * (done - 0.6f) / total)
            if (cancelled()) throw kotlinx.coroutines.CancellationException()

            val lat = Diffusion.sample(emb, seed + done, f, accel, Known(z0, lm)) { k -> progress(0.1f + 0.88f * (done - 0.6f + 0.5f * k) / total) }
            val gen512 = Diffusion.decode(lat, f, accel)
            val gen = scaled(gen512, side, side)
            val genPx = IntArray(side * side).also { gen.getPixels(it, 0, side, 0, 0, side, side) }
            if (gen !== gen512) gen.recycle()
            gen512.recycle()

            // Composición: IA dentro de la máscara, degradado en el borde, original fuera.
            val soft = MaskOps.boxBlur(win, side, side, max(2, side / 128))
            val out = IntArray(side * side)
            for (i in out.indices) {
                val a = max(win[i].toInt() and 255, soft[i].toInt() and 255)
                val o = origPx[i]; val g = genPx[i]
                out[i] = if (a == 0) o else if (a == 255) g else {
                    val k = a / 255f; val m = 1f - k
                    (255 shl 24) or
                        ((((o shr 16) and 255) * m + ((g shr 16) and 255) * k).roundToInt() shl 16) or
                        ((((o shr 8) and 255) * m + ((g shr 8) and 255) * k).roundToInt() shl 8) or
                        (((o and 255) * m + (g and 255) * k).roundToInt())
                }
            }
            cur.setPixels(out, 0, side, wx, wy, side, side)
            // Esa parte de la máscara ya está hecha.
            for (y in 0 until side) for (x in 0 until side) if (win[y * side + x].toInt() != 0) remaining[(wy + y) * rw + wx + x] = 0
            val r = Rect(wx, wy, wx + side, wy + side)
            changed = changed?.also { it.union(r) } ?: r
            progress(0.1f + 0.88f * done / total)
        }
        val ch = changed ?: run { cur.recycle(); return null }
        val before = Bitmap.createBitmap(src, rl + ch.left, rt + ch.top, ch.width(), ch.height())
            .let { if (it === src) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        val after = Bitmap.createBitmap(cur, ch.left, ch.top, ch.width(), ch.height())
            .let { if (it === cur) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        cur.recycle()
        progress(1f)
        return Patch(Rect(rl + ch.left, rt + ch.top, rl + ch.right, rt + ch.bottom), before, after)
    }
}
