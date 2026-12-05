package com.dskmusic.imagenai.editor

import android.app.ActivityManager
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dskmusic.imagenai.BusyService
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.ai.Catalog
import com.dskmusic.imagenai.ai.Diffusion
import com.dskmusic.imagenai.ai.FaceFiles
import com.dskmusic.imagenai.ai.FaceSwap
import com.dskmusic.imagenai.ai.DiffusionFiles
import com.dskmusic.imagenai.ai.ModelDef
import com.dskmusic.imagenai.ai.Ort
import com.dskmusic.imagenai.ai.PromptFilter
import com.dskmusic.imagenai.ai.PromptGen
import com.dskmusic.imagenai.ai.Upscale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Una imagen generada de la tanda actual (y su entrada en el historial). */
class GenResult(val entry: GenEntry, val bmp: Bitmap)

/**
 * Texto → imagen (SDXS, 1 paso, 512×512, sin guidance). Las imágenes de una tanda se generan seguidas con semillas
 * seed, seed+1, … y cada entrada guarda su semilla exacta: repetirla con esa semilla da la misma imagen.
 */
private const val NL = """
"""
private const val QUALITY = ", highly detailed, sharp focus, professional photography, intricate details, 8k"

class CreateViewModel(app: Application) : AndroidViewModel(app) {
    private val models get() = ImagenAIApp.models
    private val prefs get() = ImagenAIApp.prefs
    private val hist get() = ImagenAIApp.history
    private val ctx get() = getApplication<Application>()

    var prompt by mutableStateOf("")   // a propósito: no se recuerda entre sesiones
    var seed by mutableLongStateOf(prefs.lastSeed)
    var seedLocked: Boolean get() = prefs.seedLocked; set(v) { prefs.seedLocked = v }
    var count by mutableIntStateOf(prefs.genCount.coerceIn(1, 4))
    fun setCountValue(n: Int) { count = n.coerceIn(1, 4); prefs.genCount = count }

    val results = mutableStateListOf<GenResult>()
    var selected by mutableIntStateOf(0)

    var msg by mutableStateOf<Msg?>(null); private set
    /** Prompt bloqueado por el filtro: la pantalla muestra un diálogo para modificarlo. */
    var blockedPrompt by mutableStateOf<String?>(null)
    var needGroup by mutableStateOf<String?>(null)
    /** Informe del último fallo de generación (para mostrarlo en un diálogo y poder copiarlo). */
    var errorReport by mutableStateOf<String?>(null)
    var busyRes by mutableStateOf<Int?>(null); private set
    var progress by mutableFloatStateOf(0f); private set
    private var job: Job? = null
    private fun say(res: Int, arg: String? = null) { msg = Msg(res, arg) }

    private fun newSeed(): Long = (System.nanoTime() xor System.currentTimeMillis()).and(0xFFFFFFFFL)
    fun randomizeSeed() { seed = newSeed(); prefs.lastSeed = seed }

    val current: GenResult? get() = results.getOrNull(selected)

    private fun totalRamGb(): Float {
        val mi = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        return mi.totalMem / (1024f * 1024f * 1024f)
    }

    // ---- acción pendiente por falta de modelo (como en el editor) ----
    private var pendingRetry: (() -> Unit)? = null
    fun resumePending() { val r = pendingRetry; pendingRetry = null; r?.invoke() }
    fun cancelPending() { pendingRetry = null }

    // Fase actual del progreso estimado: de [pFrom] a [pTo] en unos [pExp] ms
    @Volatile private var pFrom = 0f
    @Volatile private var pTo = 0f
    @Volatile private var pT0 = 0L
    @Volatile private var pExp = 1000f
    private fun phase(from: Float, to: Float, expMs: Long) { pFrom = from; pTo = to; pExp = expMs.coerceAtLeast(500).toFloat(); pT0 = System.nanoTime() }

    fun cancel() { Ort.cancelActive(); job?.cancel() }

    /** Genera [count] imágenes. Con semilla no fija se elige una nueva; con semilla fija se repite exactamente. */
    fun generate() {
        if (busyRes != null) return
        if (Ort.pinned) { say(R.string.busy_other); return }   // el editor está usando los modelos
        val p = prompt.trim()
        if (p.isEmpty()) { say(R.string.err_no_prompt); return }
        if (PromptFilter.blocked(p)) { blockedPrompt = p; return }
        val def: ModelDef = models.selected(Catalog.GEN)?.takeIf { models.isReady(it.id) } ?: run {
            pendingRetry = { generate() }; needGroup = Catalog.GEN; return
        }
        if (def.minRamGb > 0 && totalRamGb() < def.minRamGb * 0.75f) say(R.string.hint_low_ram, def.minRamGb.toString())
        if (!prefs.seedLocked) seed = newSeed()
        prefs.lastSeed = seed
        val baseSeed = seed; val n = count
        val f = models.diffusion(def)
        val tok = ImagenAIApp.tokenizer
        val label = R.string.busy_gen
        busyRes = label; progress = 0f; phase(0f, 0f, 1000)   // sin restos de la fase anterior
        results.clear(); selected = 0   // la imagen anterior no se queda: así no hay salto de una imagen a otra
        Ort.pin()
        BusyService.start(ctx, label)
        val ctxInfo = "model=${def.id} kind=${def.kind} size=512x512 steps=${f.steps} accel=${prefs.accel} fullDecoder=${f.fullDecoder != null} enhance=${prefs.enhancePrompt} count=$n"
        val j = viewModelScope.launch(Dispatchers.Default, CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            var ok = false
            val ticker = launch {
                var k = 0
                while (true) {
                    // progreso estimado: SDXS genera en un paso y no hay avance real entre medias; se avanza según lo que tardó la anterior
                    val est = pFrom + (pTo - pFrom) * minOf(0.95f, (System.nanoTime() - pT0) / 1e6f / pExp)
                    if (est > progress) progress = est
                    if (k++ % 6 == 0) BusyService.update(ctx, label, progress)
                    kotlinx.coroutines.delay(120)
                }
            }
            try {
                progress = 0.02f; phase(0.02f, 0.15f, 9000)
                val emb = Diffusion.embedCached(tok, if (prefs.enhancePrompt) p + QUALITY else p, f, prefs.accel)
                Diffusion.prepareUnet(f, prefs.accel)
                progress = 0.15f
                // Con cara elegida, las imágenes se guardan al final: primero se generan todas y luego se cambia la cara (un modelo grande cada vez).
                val ident = faceIdentity()
                val post = ident != null || (prefs.fixFaces && FaceFiles.of(models) != null)   // cambio de cara y/o restauración
                val raw = ArrayList<Triple<Bitmap, Long, Long>>()   // imagen, semilla, ms de generación
                val vae = if (f.fullDecoder != null) 1 else 0
                val gen = if (post) 0.7f else 1f
                var first = true
                var lastMs = hist.items.firstOrNull()?.ms?.takeIf { it > 0 } ?: 6000L
                suspend fun publish(bmp: Bitmap, s: Long, ms: Long) {
                    // en el hilo principal para que historial y tanda se actualicen a la vez y la imagen salga ya abajo, en el historial
                    withContext(Dispatchers.Main) {
                        val entry = hist.add(bmp, p, s, def.id, f.steps, ms, vae)
                        if (first) { results.clear(); selected = 0; first = false }; results.add(GenResult(entry, bmp))
                    }
                }
                for (i in 0 until n) {
                    if (self?.isActive == false) throw CancellationException()
                    val s = baseSeed + i
                    val tImg = System.nanoTime()
                    val span = (gen - 0.15f) / n
                    phase(0.15f + span * i, 0.15f + span * (i + 1), lastMs)
                    val x0 = Diffusion.generateLatent(emb, s, f, prefs.accel)
                    val bmp = Diffusion.decode(x0, f, prefs.accel)
                    val ms = (System.nanoTime() - tImg) / 1_000_000
                    lastMs = ms
                    if (post) raw.add(Triple(bmp, s, ms)) else publish(bmp, s, ms)
                    progress = 0.15f + (gen - 0.15f) * (i + 1f) / n
                }
                if (post) {
                    Diffusion.release()
                    val tSwap = System.nanoTime()
                    val out = swapAll(raw.map { it.first }, ident, { self?.isActive == false }) { progress = gen + (1f - gen) * it }
                    val swapMs = (System.nanoTime() - tSwap) / 1_000_000 / raw.size   // el cambio de cara se reparte entre las imágenes
                    raw.forEachIndexed { i, (_, s, ms) -> publish(out[i], s, ms + swapMs) }
                }
                ok = true
                if (totalRamGb() < 10f) Diffusion.release()
            } catch (e: CancellationException) {
                // cancelado: las imágenes ya hechas se conservan
            } catch (e: OutOfMemoryError) {
                android.util.Log.e("ImagenAI", "generate OOM", e)
                Ort.releaseAll(); say(R.string.err_memory)
                val r = buildReport(e, ctxInfo); withContext(Dispatchers.Main) { errorReport = r }
            } catch (e: Throwable) {
                android.util.Log.e("ImagenAI", "generate failed", e)
                if (isActive) say(R.string.err_ai)
                val r = buildReport(e, ctxInfo); withContext(Dispatchers.Main) { errorReport = r }
            } finally {
                ticker.cancel()
                Ort.unpin()
                withContext(NonCancellable + Dispatchers.Main) {
                    if (job === self) {
                        busyRes = null; BusyService.stop(ctx)
                        if (ok && prefs.notifyDone && !ImagenAIApp.visible) BusyService.done(ctx, label)
                    }
                }
            }
        }
        job = j
        j.start()
    }

    var inspiring by mutableStateOf(false); private set
    var inspiringRandom by mutableStateOf(false); private set
    private var magicBase = ""; private var magicLast = ""

    /** Amplía el prompt con MagicPrompt ([random]: inventa uno desde cero). Si el texto es el último resultado, vuelve a partir de la idea original (otra variante). */
    fun inspire(random: Boolean = false) {
        if (busyRes != null || inspiring) return
        if (!random && prompt.isBlank()) return
        if (Ort.pinned) { say(R.string.busy_other); return }
        val def = models.selected(Catalog.PROMPT)?.takeIf { models.isReady(it.id) } ?: run { pendingRetry = { inspire(random) }; needGroup = Catalog.PROMPT; return }
        val base = if (random) "" else if (prompt == magicLast && magicBase.isNotEmpty()) magicBase else prompt.trim()
        inspiring = true; inspiringRandom = random; say(if (random) R.string.magic_working_random else R.string.magic_working)
        Ort.pin()
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val txt = PromptGen.expand(ctx, models.path(def, 0), base)
                if (txt.isBlank()) throw IllegalStateException("prompt vacío")
                withContext(Dispatchers.Main) { prompt = txt; magicBase = base; magicLast = txt; say(if (random) R.string.magic_done_random else R.string.magic_done) }
            } catch (e: CancellationException) {
            } catch (e: Throwable) {
                android.util.Log.e("ImagenAI", "inspire failed", e)
                say(if (e is OutOfMemoryError) R.string.err_memory else R.string.err_ai)
            } finally {
                Ort.unpin(); Ort.release("pgen")
                withContext(NonCancellable + Dispatchers.Main) { inspiring = false }
            }
        }
    }

    /** Restaura (GFPGAN) las caras de [r] y guarda el resultado como una generación nueva (la original no se toca). */
    fun fixFaces(r: GenResult) {
        if (busyRes != null) return
        if (Ort.pinned) { say(R.string.busy_other); return }
        val files = FaceFiles.of(models) ?: run { pendingRetry = { fixFaces(r) }; needGroup = Catalog.FACES; return }
        val label = R.string.busy_fix_faces
        busyRes = label; progress = 0.3f
        Ort.pin()
        BusyService.start(ctx, label)
        val j = viewModelScope.launch(Dispatchers.Default, CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            var ok = false
            try {
                if (totalRamGb() < 10f) Diffusion.release()
                val faces = FaceSwap.detect(r.bmp, files)
                if (faces.isEmpty()) { say(R.string.err_no_face_fix); return@launch }
                progress = 0.6f
                val out = FaceSwap.restore(r.bmp, files, faces, 1f) { self?.isActive == false }
                val e0 = r.entry
                withContext(Dispatchers.Main) {
                    val e = hist.rename(hist.add(out, e0.prompt, e0.seed, e0.model, e0.steps, e0.ms, e0.vae), ctx.getString(R.string.face_fixed_name))
                    results.add(GenResult(e, out)); selected = results.lastIndex
                    say(R.string.face_fixed_done)
                }
                ok = true
            } catch (e: CancellationException) {
            } catch (e: Throwable) {
                android.util.Log.e("ImagenAI", "fixFaces failed", e)
                if (e is OutOfMemoryError) Ort.releaseAll()
                say(if (e is OutOfMemoryError) R.string.err_memory else R.string.err_ai)
            } finally {
                FaceSwap.release()
                Ort.unpin()
                withContext(NonCancellable + Dispatchers.Main) {
                    if (job === self) {
                        busyRes = null; BusyService.stop(ctx)
                        if (ok && prefs.notifyDone && !ImagenAIApp.visible) BusyService.done(ctx, label)
                    }
                }
            }
        }
        job = j
        j.start()
    }

    /** Identidad de la cara elegida para "Crear", o null si no hay cara, faltan los modelos o la cara ya no existe. */
    private fun faceIdentity(): FloatArray? {
        val id = prefs.createFace.ifEmpty { return null }
        if (!models.isReady("faceswap") || ImagenAIApp.faces.get(id) == null) return null
        return runCatching { ImagenAIApp.faces.identity(id) }.getOrNull()
    }

    /**
     * Cambia la cara de cada imagen y la restaura (GFPGAN). Una imagen sin cara detectable se queda como está, sin error.
     * Primero se detecta en todas, luego se cambia y se restaura (un modelo grande cargado cada vez).
     */
    private fun swapAll(src: List<Bitmap>, ident: FloatArray?, cancelled: () -> Boolean, prog: (Float) -> Unit): List<Bitmap> {
        val files = FaceFiles.of(models) ?: return src
        val out = ArrayList<Bitmap>(src)
        try {
            val faces = src.mapIndexed { i, b -> FaceSwap.detect(b, files).also { prog(0.2f * (i + 1) / src.size) } }
            src.forEachIndexed { i, b ->
                if (faces[i].isEmpty()) return@forEachIndexed
                try {
                    out[i] = if (ident != null) FaceSwap.swap(b, files, faces[i].map { it to ident }, 1f, cancelled).first
                    else FaceSwap.restore(b, files, faces[i], 1f, cancelled)   // sin cara elegida: solo mejorar las que salieron
                } catch (e: CancellationException) { throw e
                } catch (e: Throwable) { android.util.Log.e("ImagenAI", "swap in create", e) }   // se conserva la imagen original
                prog(0.2f + 0.8f * (i + 1) / src.size)
            }
        } finally { FaceSwap.release() }
        return out
    }

    /** Texto del fallo: dispositivo, ajustes, cadena de excepciones y las últimas líneas del logcat de la propia app. */
    private fun buildReport(e: Throwable, info: String): String {
        val sb = StringBuilder()
        sb.append("ImagenAI ").append(com.dskmusic.imagenai.BuildConfig.VERSION_NAME).append(NL)
        sb.append("Device: ").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL).append(", Android ").append(android.os.Build.VERSION.SDK_INT).append(", RAM ").append("%.1f GB".format(totalRamGb())).append(NL)
        sb.append(info).append(NL).append(NL).append(android.util.Log.getStackTraceString(e)).append(NL).append("--- logcat ---").append(NL)
        try {
            val p = ProcessBuilder("logcat", "-d", "-t", "120").redirectErrorStream(true).start()
            sb.append(p.inputStream.bufferedReader().readText().takeLast(6000))
            p.destroy()
        } catch (x: Throwable) { sb.append("(logcat no disponible: ").append(x.message).append(")") }
        return sb.toString()
    }

    /** Otra semilla distinta con el mismo prompt. */
    fun regenerate() { if (busyRes != null) return; seedLocked = false; generate() }

    /** Carga una entrada del historial: muestra su imagen y deja prompt y semilla listos para repetirla (semilla fija). */
    fun load(e: GenEntry) {
        if (busyRes != null) return
        viewModelScope.launch {
            val b = withContext(Dispatchers.IO) { hist.load(e) } ?: run { say(R.string.err_decode); return@launch }
            prompt = e.prompt; seed = e.seed; prefs.lastSeed = e.seed
            results.clear(); results.add(GenResult(e, b)); selected = 0
        }
    }

    /** Reporte dentro de la app: se quita la imagen del historial y su texto queda bloqueado en este dispositivo. */
    fun reportAndRemove(r: GenResult) {
        val k = PromptFilter.key(r.entry.prompt)
        prefs.reportedPrompts = prefs.reportedPrompts + k
        PromptFilter.reported = prefs.reportedPrompts
        hist.remove(r.entry)
        val i = results.indexOf(r)
        if (i >= 0) results.removeAt(i)
        selected = 0
        say(R.string.report_done)
    }

    /** Cambia el nombre de una imagen (en el historial y en la tanda que se ve). */
    fun rename(e: GenEntry, name: String) {
        val n = hist.rename(e, name)
        val i = results.indexOfFirst { it.entry.id == e.id }
        if (i >= 0) results[i] = GenResult(n, results[i].bmp)
    }

    /** Borra una imagen del historial y de la tanda que se ve. */
    private var removedResults = emptyList<Pair<Int, GenResult>>()

    fun delete(e: GenEntry) = delete(listOf(e))

    /** Borra del historial y de la tanda que se ve, con opción de deshacer unos segundos ([undoDelete]). */
    fun delete(es: List<GenEntry>) {
        val ids = es.map { it.id }.toSet()
        removedResults = results.withIndex().filter { it.value.entry.id in ids }.map { it.index to it.value }
        hist.softRemove(es)
        results.removeAll { it.entry.id in ids }
        selected = selected.coerceIn(0, (results.size - 1).coerceAtLeast(0))
    }

    fun undoDelete() {
        hist.undo()
        removedResults.forEach { (i, r) -> results.add(i.coerceAtMost(results.size), r) }
        removedResults = emptyList()
    }

    fun metaOf(r: GenResult) = GenMeta(r.entry.prompt, r.entry.seed, r.entry.model, r.entry.steps)

    private fun metaMap(r: GenResult): Map<String, String>? = if (prefs.saveMeta) metaOf(r).toMap() else null

    // ---- guardar / compartir ----
    /** Guarda [r0] (por defecto la imagen elegida; el archivo de generaciones pasa la suya). */
    fun save(o: SaveOptions, r0: GenResult? = current) {
        val r = r0 ?: return
        if (busyRes != null) return
        val md = metaMap(r); val w = r.bmp
        fun done(name: String?, bw: Int, bh: Int) {
            if (name != null) say(R.string.saved_ok, "$name · ${bw}×${bh}") else say(R.string.err_save)
            android.widget.Toast.makeText(ctx, if (name != null) ctx.getString(R.string.saved_ok, "$name · ${bw}×${bh}") else ctx.getString(R.string.err_save), android.widget.Toast.LENGTH_LONG).show()
        }
        if (o.scale <= 1) {
            viewModelScope.launch {
                val n = withContext(Dispatchers.IO) { ImageIO.save(ctx, w, o.format, o.quality, o.name, md) }
                done(n, w.width, w.height)
            }
            return
        }
        if (Ort.pinned) { say(R.string.busy_other); return }
        val label = R.string.busy_upscale
        busyRes = label; progress = 0f
        Ort.pin()
        BusyService.start(ctx, label)
        val j = viewModelScope.launch(Dispatchers.Default, CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            val ticker = launch { while (true) { BusyService.update(ctx, label, progress); kotlinx.coroutines.delay(700) } }
            try {
                val big = Upscale.run(ctx, w, o.scale, { progress = it }, { self?.isActive == false })
                try {
                    val n = ImageIO.save(ctx, big, o.format, o.quality, o.name, md)
                    withContext(Dispatchers.Main) { done(n, big.width, big.height) }
                } finally { big.recycle() }
            } catch (e: CancellationException) {
            } catch (e: OutOfMemoryError) { say(R.string.err_memory)
            } catch (e: Throwable) { android.util.Log.e("ImagenAI", "upscale failed", e); if (isActive) say(R.string.err_ai)
            } finally {
                ticker.cancel(); Ort.unpin()
                withContext(NonCancellable + Dispatchers.Main) { if (job === self) { busyRes = null; BusyService.stop(ctx) } }
            }
        }
        job = j
        j.start()
    }

    fun share(onIntent: (android.content.Intent) -> Unit) {
        val r = current ?: return
        val md = metaMap(r)
        viewModelScope.launch {
            val i = withContext(Dispatchers.IO) { ImageIO.shareIntent(ctx, r.bmp, prefs.exportFormat, prefs.exportQuality, md) }
            if (i != null) onIntent(i) else say(R.string.err_save)
        }
    }

    /** Copia mutable de la imagen elegida para abrirla en el editor. */
    fun baseForEditor(): Pair<Bitmap, GenMeta>? {
        val r = current ?: return null
        return r.bmp.copy(Bitmap.Config.ARGB_8888, true) to metaOf(r)
    }

    override fun onCleared() { cancel(); results.clear() }
}
