package com.dskmusic.imagenai.ai

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import java.util.Random
import kotlin.math.sqrt

/** Rutas de las 4 piezas del modelo de difusión elegido (ver models.json: text_encoder, unet, vae_decoder, vae_encoder). */
class DiffusionFiles(val textEncoder: String, val unet: String, val decoder: String, val encoder: String)

/**
 * SDXS-512-DreamShaper (1 paso, sin guidance) con ONNX Runtime. Formas fijas: 512×512 (latente 4×64×64).
 *
 * Planificador (Euler épsilon "trailing", 1 paso, t = 999) comprobado en escritorio contra la imagen de referencia:
 *   σ² = (1-ᾱ₉₉₉)/ᾱ₉₉₉ con β escalados lineales 0,00085→0,012 (1000 pasos) → σ = 14,614641229333639.
 *   Con z_t = √ᾱ·x0 + √(1-ᾱ)·n:  x0 = (z_t − √(1-ᾱ)·ε) / √ᾱ.  Para ruido puro z_t = n (el escalado de entrada se cancela).
 * VAE: latentes en escala SD (×0,18215 al codificar); el decodificador TAESD ya espera la escala de SDXS (1,0).
 * Salida del decodificador en [-1,1]: (y+1)/2 (sin ese ajuste la imagen sale sobresaturada).
 * Memoria: se cargan por turnos (texto → UNet → decodificador/codificador); nunca dos modelos grandes a la vez.
 */
object Diffusion {
    const val SIZE = 512
    const val LAT = 64
    private const val SIGMA = 14.614641229333639
    /** √ᾱ₉₉₉ y √(1-ᾱ₉₉₉). */
    private val S0 = (1.0 / sqrt(SIGMA * SIGMA + 1.0)).toFloat()
    private val S1 = (SIGMA / sqrt(SIGMA * SIGMA + 1.0)).toFloat()
    private const val VAE_SCALE = 0.18215f
    private const val TAG = "ImagenAI"

    /** Ruido gaussiano determinista (java.util.Random está especificado: misma semilla → mismos valores en cualquier móvil). */
    fun noise(seed: Long, n: Int = 4 * LAT * LAT): FloatArray {
        val r = Random(seed)
        return FloatArray(n) { r.nextGaussian().toFloat() }
    }

    private inline fun <T> timed(label: String, block: () -> T): T {
        val t0 = System.nanoTime()
        try { return block() } finally { android.util.Log.i(TAG, "$label ${(System.nanoTime() - t0) / 1_000_000} ms") }
    }

    /** Embedding del prompt (77×768). Carga el codificador de texto y lo libera al terminar. */
    fun embed(tok: ClipTokenizer, prompt: String, f: DiffusionFiles, accel: Boolean): FloatArray = timed("text encoder") {
        val ids = tok.encode(prompt).let { a -> LongArray(a.size) { a[it].toLong() } }
        val s = Ort.session("te", "te", f.textEncoder, accel)
        try {
            Ort.longs(ids, 1, 77).use { t -> Ort.run(s, mapOf(s.inputNames.first() to t)).use { Ort.floatsOut(it, 0) } }
        } finally { Ort.release("te") }
    }

    @Volatile private var cachedPrompt: String? = null
    @Volatile private var cachedEmb: FloatArray? = null

    /** Como [embed] pero recuerda el último (prompt → embedding, 236 KB): regenerar o rellenar de nuevo no recarga el codificador (492 MB). */
    fun embedCached(tok: ClipTokenizer, prompt: String, f: DiffusionFiles, accel: Boolean): FloatArray {
        val key = prompt.trim()
        cachedEmb?.let { if (key == cachedPrompt) return it }
        return embed(tok, key, f, accel).also { cachedPrompt = key; cachedEmb = it }
    }

    /** Carga el UNet (libera antes lo que hubiera en el hueco de texto: no coexisten). */
    fun prepareUnet(f: DiffusionFiles, accel: Boolean) { Ort.release("te"); Ort.session("unet", "unet", f.unet, accel) }

    /** Un paso del UNet: devuelve el latente x0 estimado a partir de [zt] (= ruido puro o mezcla con el latente conocido). */
    fun x0(zt: FloatArray, emb: FloatArray, f: DiffusionFiles, accel: Boolean): FloatArray = timed("unet") {
        val s = Ort.session("unet", "unet", f.unet, accel)
        val eps = Ort.floats(zt, 1, 4, LAT.toLong(), LAT.toLong()).use { tz ->
            Ort.longs(longArrayOf(999L), 1).use { tt ->
                Ort.floats(emb, 1, 77, 768).use { te ->
                    Ort.run(s, mapOf("sample" to tz, "timestep" to tt, "encoder_hidden_states" to te)).use { Ort.floatsOut(it, 0) }
                }
            }
        }
        FloatArray(zt.size) { (zt[it] - S1 * eps[it]) / S0 }
    }

    /** Texto → latente x0 con la semilla dada. */
    fun generateLatent(emb: FloatArray, seed: Long, f: DiffusionFiles, accel: Boolean): FloatArray = x0(noise(seed), emb, f, accel)

    /** Entrada del UNet para inpainting: ruido donde [mask] (0..1 por celda de latente) y latente conocido con ruido fuera. */
    fun blendInput(z0: FloatArray, mask: FloatArray, seed: Long): FloatArray {
        val n = noise(seed)
        val plane = LAT * LAT
        val out = FloatArray(n.size)
        for (c in 0 until 4) for (i in 0 until plane) {
            val k = c * plane + i
            val known = S0 * z0[k] + S1 * n[k]
            out[k] = mask[i] * n[k] + (1f - mask[i]) * known
        }
        return out
    }

    /** Mezcla final en latente: IA dentro de la máscara, latente original fuera. */
    fun blendOutput(x0: FloatArray, z0: FloatArray, mask: FloatArray): FloatArray {
        val plane = LAT * LAT
        return FloatArray(x0.size) { k -> val m = mask[k % plane]; m * x0[k] + (1f - m) * z0[k] }
    }

    /** Latente → bitmap 512×512 opaco. Carga el decodificador TAESD (pequeño: 5 MB) y lo deja en su hueco. */
    fun decode(lat: FloatArray, f: DiffusionFiles, accel: Boolean): Bitmap = timed("vae decode") {
        val s = Ort.session("dec", "dec", f.decoder, accel)
        val out = Ort.floats(lat, 1, 4, LAT.toLong(), LAT.toLong()).use { t -> Ort.run(s, mapOf(s.inputNames.first() to t)).use { Ort.floatsOut(it, 0) } }
        val n = SIZE * SIZE
        val px = IntArray(n)
        for (i in 0 until n) {
            val r = (((out[i] + 1f) * 127.5f) + 0.5f).toInt().coerceIn(0, 255)
            val g = (((out[n + i] + 1f) * 127.5f) + 0.5f).toInt().coerceIn(0, 255)
            val b = (((out[2 * n + i] + 1f) * 127.5f) + 0.5f).toInt().coerceIn(0, 255)
            px[i] = (255 shl 24) or (r shl 16) or (g shl 8) or b
        }
        Bitmap.createBitmap(px, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    /** Bitmap 512×512 → latente escalado (×0,18215). Carga el codificador VAE (136 MB). */
    fun encode(bmp: Bitmap, f: DiffusionFiles, accel: Boolean): FloatArray = timed("vae encode") {
        require(bmp.width == SIZE && bmp.height == SIZE)
        val n = SIZE * SIZE
        val px = IntArray(n).also { bmp.getPixels(it, 0, SIZE, 0, 0, SIZE, SIZE) }
        val data = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = px[i]
            data[i] = ((p shr 16) and 255) / 127.5f - 1f
            data[n + i] = ((p shr 8) and 255) / 127.5f - 1f
            data[2 * n + i] = (p and 255) / 127.5f - 1f
        }
        val s = Ort.session("venc", "venc", f.encoder, accel)
        val lat = Ort.floats(data, 1, 3, SIZE.toLong(), SIZE.toLong()).use { t -> Ort.run(s, mapOf(s.inputNames.first() to t)).use { Ort.floatsOut(it, 0) } }
        if (lat.size != 4 * LAT * LAT) throw IllegalStateException("vae encoder output ${lat.size}")
        FloatArray(lat.size) { lat[it] * VAE_SCALE }
    }

    /** Libera todo lo de difusión (al terminar o al salir). */
    fun release() { listOf("te", "unet", "dec", "venc").forEach { Ort.release(it) } }

    fun checkCancelled(c: () -> Boolean) { if (c()) throw CancellationException() }
}
