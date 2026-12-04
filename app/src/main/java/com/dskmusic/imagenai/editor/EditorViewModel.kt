package com.dskmusic.imagenai.editor

import android.app.ActivityManager
import android.app.Application
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dskmusic.imagenai.BusyService
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.ai.Catalog
import com.dskmusic.imagenai.ai.DetBox
import com.dskmusic.imagenai.ai.Matting
import com.dskmusic.imagenai.ai.ObjDet
import com.dskmusic.imagenai.ai.TextDet
import com.dskmusic.imagenai.ai.Diffusion
import com.dskmusic.imagenai.ai.DiffusionFiles
import com.dskmusic.imagenai.ai.Extend
import com.dskmusic.imagenai.ai.GenFill
import com.dskmusic.imagenai.ai.Inpaint
import com.dskmusic.imagenai.ai.MaskOps
import com.dskmusic.imagenai.ai.ModelDef
import com.dskmusic.imagenai.ai.Ort
import com.dskmusic.imagenai.ai.Outpaint
import com.dskmusic.imagenai.ai.PromptFilter
import com.dskmusic.imagenai.ai.SamEngine
import com.dskmusic.imagenai.ai.SamPoint
import com.dskmusic.imagenai.ai.Upscale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Rellenar (máscara + prompt opcional) o Ampliar el lienzo. */
/** Rellenar (máscara + prompt opcional), Ampliar el lienzo o Quitar fondo (solo en "Borrar y recortar"). */
enum class Mode { FILL, EXTEND, BG }

/** [draws]: un dedo dibuja; [taps]: un toque actúa (un dedo desplaza); HAND: un dedo desplaza. */
enum class Tool(val draws: Boolean = false, val taps: Boolean = false) {
    HAND, BRUSH(draws = true), ERASER(draws = true), LASSO(draws = true), RECT(draws = true),
    REVERT(draws = true), TAP(taps = true),
    // Borrar y recortar: pinceles del recorte (restaurar / borrar fondo) y detección automática de texto y objetos.
    RESTORE(draws = true), ERASE_BG(draws = true), TEXT(taps = true), OBJECTS(taps = true),
}

/** Mensaje para el usuario (recurso + argumento opcional); [id] distingue repeticiones. */
class Msg(val res: Int, val arg: String? = null, val id: Long = System.nanoTime())

class EditorViewModel(app: Application) : AndroidViewModel(app) {
    private val models get() = ImagenAIApp.models
    private val prefs get() = ImagenAIApp.prefs
    private val ctx get() = getApplication<Application>()

    // ---- imagen ----
    var work by mutableStateOf<Bitmap?>(null); private set
    var original: Bitmap? = null; private set
    /** Dónde queda la imagen original dentro del lienzo actual (cambia al ampliar el lienzo). */
    var origX = 0f; private set
    var origY = 0f; private set
    /** Escala de la imagen original en el lienzo actual (<1 si al ampliar hubo que reducir la imagen). */
    var origScale = 1f; private set
    var rev by mutableIntStateOf(0); private set          // el contenido de [work] cambió
    val history = History()
    var loading by mutableStateOf(false); private set
    var comparing by mutableStateOf(false)
    /** El rebote de la fila de herramientas ya se mostró para esta imagen. */
    var toolsHinted = false
    val imgW get() = work?.width ?: 0
    val imgH get() = work?.height ?: 0
    /** Datos de generación de la imagen abierta (si viene de "Crear"); se guardan en los metadatos del PNG. */
    var meta: GenMeta? = null; private set

    // ---- UI / mensajes ----
    var msg by mutableStateOf<Msg?>(null); private set
    var needGroup by mutableStateOf<String?>(null)        // falta descargar el modelo de esta función
    var busyRes by mutableStateOf<Int?>(null); private set
    var progress by mutableFloatStateOf(0f); private set
    private var job: Job? = null
    private fun say(res: Int, arg: String? = null) { msg = Msg(res, arg) }
    /** Muestra el nombre de una herramienta (pulsación larga). */
    fun hint(res: Int) = say(res)

    /** Reporte dentro de la app de un resultado generativo del editor: bloquea ese texto en este dispositivo. */
    fun reportGenerated() {
        val m = meta ?: return
        prefs.reportedPrompts = prefs.reportedPrompts + PromptFilter.key(m.prompt)
        PromptFilter.reported = prefs.reportedPrompts
        say(R.string.report_done)
    }

    // ---- herramientas ----
    var mode by mutableStateOf(Mode.FILL); private set
    var tool by mutableStateOf(Tool.BRUSH); private set
    var brush by mutableFloatStateOf(32f)                 // dp a zoom "ajustar" (ver EditorCanvas)
    var hardness by mutableFloatStateOf(0.7f)
    var brushPreview by mutableStateOf(false)             // se está moviendo el slider de tamaño/dureza
    var expandPx by mutableIntStateOf(8)
    /** Estamos en la sección "Borrar y recortar": el relleno nunca es generativo (sin prompt) y el panel es el de limpieza. */
    var clean by mutableStateOf(false); private set

    fun selectTool(t: Tool) {
        if (t != tool) {
            samDone()
            if ((t == Tool.TEXT && boxesKind != Tool.TEXT) || (t == Tool.OBJECTS && boxesKind != Tool.OBJECTS) || !(t == Tool.TEXT || t == Tool.OBJECTS)) clearBoxes()
        }
        tool = t
    }

    /** Pestaña Manual/Auto del panel. */
    fun showTab(auto: Boolean) {
        if (mode != Mode.FILL) switchMode(Mode.FILL)
        if (auto && !tool.taps) selectTool(Tool.TAP) else if (!auto && tool.taps) selectTool(Tool.BRUSH)
    }

    fun switchMode(m: Mode) {
        if (m == mode) return
        samDone(); clearBoxes()
        mode = m
        tool = if (m == Mode.FILL) Tool.BRUSH else Tool.HAND
    }

    // ---- prompt / semilla ----
    var prompt by mutableStateOf(prefs.fillPrompt)
    var seed by mutableLongStateOf(prefs.lastSeed)
    var seedLocked: Boolean get() = prefs.seedLocked; set(v) { prefs.seedLocked = v }
    private fun nextSeed(): Long = if (prefs.seedLocked) seed else (System.nanoTime() xor System.currentTimeMillis()).and(0xFFFFFFFFL).also { seed = it; prefs.lastSeed = it }

    // ---- ampliar lienzo ----
    var ext by mutableStateOf(Extend(0, 0, 0, 0))
    /** Tamaño del lienzo que se ve en pantalla (con la ampliación pendiente en modo Ampliar). */
    val viewW get() = if (mode == Mode.EXTEND) ext.width(imgW) else imgW
    val viewH get() = if (mode == Mode.EXTEND) ext.height(imgH) else imgH

    /** Relación de aspecto objetivo (ancho/alto): amplía centrado lo necesario; no recorta nunca (si ya es mayor en ese lado, no toca). */
    fun extendToRatio(r: Float) {
        val w = imgW; val h = imgH
        if (w == 0 || h == 0) return
        var nw = w; var nh = h
        if (w.toFloat() / h < r) nw = (h * r).roundToInt() else nh = (w / r).roundToInt()
        val dx = nw - w; val dy = nh - h
        ext = Extend(dx / 2, dy / 2, dx - dx / 2, dy - dy / 2)
    }

    /** Ampliar un lado un [pct] % de la dimensión correspondiente (0 = nada). */
    fun setSide(side: Int, pct: Int) {
        val base = if (side == 0 || side == 2) imgW else imgH
        val v = (base * pct / 100f).roundToInt()
        ext = when (side) { 0 -> ext.copy(left = v); 1 -> ext.copy(top = v); 2 -> ext.copy(right = v); else -> ext.copy(bottom = v) }
    }
    fun sidePct(side: Int): Int {
        val base = (if (side == 0 || side == 2) imgW else imgH).coerceAtLeast(1)
        val v = when (side) { 0 -> ext.left; 1 -> ext.top; 2 -> ext.right; else -> ext.bottom }
        return (v * 100f / base).roundToInt()
    }

    // ---- máscara de selección (ALPHA_8, tamaño de la imagen) ----
    var mask: Bitmap? = null; private set
    var maskRev by mutableIntStateOf(0); private set
    val lasso = mutableStateListOf<Offset>()               // vista previa del lazo (coordenadas de imagen)
    var rectA by mutableStateOf<Offset?>(null); private set
    var rectB by mutableStateOf<Offset?>(null); private set
    private var backup: Bitmap? = null
    private var last: Offset? = null
    private val maskHist = SnapStack()
    private val matteHist = SnapStack()
    private fun histFor() = if (tool == Tool.RESTORE || tool == Tool.ERASE_BG) matteHist else maskHist
    private fun snap(b: Bitmap?, h: SnapStack) { if (b != null) h.push(b.copy(Bitmap.Config.ALPHA_8, true)) }

    /** Trazo temporal de Restaurar (devuelve píxeles de [original]); se vuelca a la imagen al soltar. */
    var revMask: Bitmap? = null; private set
    private fun strokeTarget(): Bitmap? = when (tool) { Tool.RESTORE, Tool.ERASE_BG -> matte; Tool.REVERT -> revMask; else -> mask }
    private fun touch() { if (tool == Tool.RESTORE || tool == Tool.ERASE_BG) matteRev++ else maskRev++ }

    private fun brushPaint(size: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        strokeWidth = size; color = 0xFFFFFFFF.toInt()
        if (tool == Tool.ERASER || tool == Tool.ERASE_BG) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        if (hardness < 0.97f) maskFilter = BlurMaskFilter(max(0.6f, size / 2f * (1f - hardness)), BlurMaskFilter.Blur.NORMAL)
    }

    /** [sizePx]: diámetro del pincel en píxeles de la imagen. */
    fun strokeStart(p: Offset, sizePx: Float) {
        val t = strokeTarget() ?: return
        backup?.recycle(); backup = t.copy(Bitmap.Config.ALPHA_8, true)
        when (tool) {
            Tool.LASSO -> { lasso.clear(); lasso += p }
            Tool.RECT -> { rectA = p; rectB = p }
            else -> { last = p; strokeDot(p, sizePx) }
        }
    }

    fun strokeMove(p: Offset, sizePx: Float) {
        val t = strokeTarget() ?: return
        when (tool) {
            Tool.LASSO -> lasso += p
            Tool.RECT -> rectB = p
            else -> {
                val a = last ?: p
                Canvas(t).drawLine(a.x, a.y, p.x, p.y, brushPaint(sizePx))
                last = p; touch()
            }
        }
    }

    fun strokeEnd() {
        val m = mask
        when (tool) {
            Tool.LASSO -> if (m != null && lasso.size > 2) {
                val path = Path().apply { moveTo(lasso[0].x, lasso[0].y); for (i in 1 until lasso.size) lineTo(lasso[i].x, lasso[i].y); close() }
                Canvas(m).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFFFFFFFF.toInt() })
                maskRev++
            }
            Tool.RECT -> {
                val a = rectA; val b = rectB
                if (m != null && a != null && b != null) {
                    Canvas(m).drawRect(RectF(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y)), Paint().apply { color = 0xFFFFFFFF.toInt() })
                    maskRev++
                }
            }
            else -> {}
        }
        lasso.clear(); rectA = null; rectB = null; last = null
        if (tool == Tool.REVERT) { commitRevert(); backup?.recycle() } else backup?.let { histFor().push(it) }
        backup = null
    }

    /** Un segundo dedo cancela el trazo en curso (se está haciendo zoom). */
    fun strokeCancel() {
        val b = backup; val t = strokeTarget()
        if (b != null && t != null) { Canvas(t).apply { drawColor(0, PorterDuff.Mode.CLEAR); drawBitmap(b, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }) }; touch() }
        lasso.clear(); rectA = null; rectB = null; last = null
        backup?.recycle(); backup = null
    }

    /** Un toque con pincel/goma deja un punto. */
    fun dot(p: Offset, sizePx: Float) {
        if (strokeTarget() == null || tool == Tool.LASSO || tool == Tool.RECT) return
        if (tool == Tool.REVERT) { strokeDot(p, sizePx); commitRevert(); return }
        snap(strokeTarget(), histFor())
        strokeDot(p, sizePx)
        backup?.recycle(); backup = null; last = null
    }

    /** Copia de [original] sobre [work] lo pintado en [revMask], como un parche deshacible (solo si el lienzo no ha cambiado de tamaño). */
    private fun commitRevert() {
        val w = work; val o = original; val m = revMask ?: return
        if (w == null || o == null || o.width != w.width || o.height != w.height) { m.eraseColor(0); maskRev++; return }
        val b = MaskOps.toBytes(m); val W = w.width
        var x0 = W; var y0 = w.height; var x1 = -1; var y1 = -1
        for (i in b.indices) if (b[i].toInt() != 0) { val x = i % W; val y = i / W; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        if (x1 < 0) { maskRev++; return }
        val r = Rect(x0, y0, x1 + 1, y1 + 1)
        val before = Bitmap.createBitmap(w, r.left, r.top, r.width(), r.height())
        val piece = Bitmap.createBitmap(o, r.left, r.top, r.width(), r.height()).copy(Bitmap.Config.ARGB_8888, true)
        val mpart = Bitmap.createBitmap(m, r.left, r.top, r.width(), r.height())
        Canvas(piece).drawBitmap(mpart, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        val after = before.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(after).drawBitmap(piece, 0f, 0f, null)
        piece.recycle(); mpart.recycle()
        m.eraseColor(0); maskRev++
        // Si no cambia ningún píxel (p. ej. se pinta sobre algo ya original) no se crea paso: no debe borrar el rehacer.
        if (!differs(before, after)) { before.recycle(); after.recycle(); return }
        replaceWork(history.apply(w, Patch(r, before, after))); afterEdit()
    }

    /** ¿Algún canal cambia más de 2? Mezclar un píxel ya original da diferencias de ±1 por redondeo: eso no es un paso. */
    private fun differs(a: Bitmap, b: Bitmap): Boolean {
        val w = a.width; val x = IntArray(w); val y = IntArray(w)
        for (r in 0 until a.height) {
            a.getPixels(x, 0, w, 0, r, w, 1); b.getPixels(y, 0, w, 0, r, w, 1)
            for (i in 0 until w) {
                val p = x[i]; val q = y[i]
                if (p == q) continue
                if (Math.abs((p ushr 24) - (q ushr 24)) > 2 || Math.abs(((p shr 16) and 255) - ((q shr 16) and 255)) > 2 ||
                    Math.abs(((p shr 8) and 255) - ((q shr 8) and 255)) > 2 || Math.abs((p and 255) - (q and 255)) > 2) return true
            }
        }
        return false
    }

    private fun strokeDot(p: Offset, sizePx: Float) {
        val t = strokeTarget() ?: return
        Canvas(t).drawPoint(p.x, p.y, brushPaint(sizePx))
        touch()
    }

    private fun bgJob(block: suspend () -> Unit) = viewModelScope.launch(Dispatchers.Default) { block() }

    /** Vacía la selección sin dejar rastro en el historial (tras rellenar). */
    private fun resetMask() { samGen++; mask?.let { it.eraseColor(0) }; maskRev++; samPoints.clear(); samBase = null; maskHist.clear() }

    fun clearMask() { snap(mask, maskHist); samGen++; mask?.let { it.eraseColor(0) }; maskRev++; samPoints.clear(); samBase = null }

    fun invertMask() {
        val m = mask ?: return
        snap(m, maskHist)
        bgJob { val b = MaskOps.invert(MaskOps.toBytes(m)); MaskOps.writeTo(m, b); maskRev++ }
    }

    fun growMask(px: Int) {
        val m = mask ?: return
        snap(m, maskHist)
        bgJob { val b = MaskOps.grow(MaskOps.toBytes(m), m.width, m.height, px); MaskOps.writeTo(m, b); maskRev++ }
    }

    // ---- abrir / cerrar ----
    fun open(uri: Uri, restoreMask: ByteArray? = null, clean: Boolean = false) {
        loading = true
        viewModelScope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { ImageIO.decode(ctx, uri) }
                setImage(bmp, null, clean)
                // Tras morir el proceso: la selección guardada vuelve si las dimensiones coinciden.
                val m = mask
                if (restoreMask != null && m != null && restoreMask.size == m.width * m.height) { MaskOps.writeTo(m, restoreMask); maskRev++ }
            } catch (e: OutOfMemoryError) {
                say(R.string.err_memory)
            } catch (e: Throwable) {
                android.util.Log.e("ImagenAI", "decode failed", e)
                say(R.string.err_decode)
            } finally { loading = false }
        }
    }

    /** Abre una imagen ya en memoria (desde "Crear" → Editar), con sus datos de generación. */
    fun openBitmap(bmp: Bitmap, m: GenMeta?) {
        val b = if (bmp.isMutable && bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, true)
        setImage(b, m)
    }

    private fun setImage(bmp: Bitmap, m: GenMeta?, cleanMode: Boolean = false) {
        cancelAi()
        Ort.releaseAll()
        original?.recycle()
        original = bmp.copy(Bitmap.Config.ARGB_8888, false)
        work = bmp
        origX = 0f; origY = 0f; origScale = 1f; ext = Extend(0, 0, 0, 0); meta = m
        mask = MaskOps.newMask(bmp.width, bmp.height); revMask = MaskOps.newMask(bmp.width, bmp.height)
        history.clear(); maskHist.clear(); sam.invalidate(); samPoints.clear(); samBase = null
        mode = Mode.FILL; tool = Tool.BRUSH; comparing = false; toolsHinted = false
        clean = cleanMode; matte = null; matteHist.clear(); matteRev++; clearBoxes(); bg = BgSettings(); edgeShift = 0; edgeFeather = 0
        rev++; maskRev++
    }

    /** Cambia la imagen de trabajo; si el tamaño cambió (ampliar el lienzo) se rehacen las máscaras. */
    private fun replaceWork(b: Bitmap) {
        val old = work
        work = b
        if (old == null || old.width != b.width || old.height != b.height) {
            mask = MaskOps.newMask(b.width, b.height); revMask = MaskOps.newMask(b.width, b.height)
            maskHist.clear(); samPoints.clear(); samBase = null; maskRev++
        }
    }

    /** Sale del editor: libera bitmaps y modelos. */
    fun close() {
        cancelAi()
        Ort.releaseAll(); sam.invalidate()
        work = null; original?.recycle(); original = null; mask = null; revMask = null; meta = null
        matte = null; matteHist.clear(); clearBoxes(); clean = false
        history.clear(); maskHist.clear(); samPoints.clear()
        System.gc()
    }

    override fun onCleared() { close() }

    // ---- deshacer ----
    /** Deshacer/rehacer actúa sobre la selección y, agotada ésta, sobre la imagen. */
    private val onMask get() = mode == Mode.FILL && tool != Tool.REVERT   // con Restaurar, deshacer va al historial de la imagen
    private val onMatte get() = matteRev >= 0 && mode == Mode.BG && matte != null
    val canUndo: Boolean get() = if (onMatte) matteHist.canUndo else (onMask && maskHist.canUndo) || history.canUndo
    val canRedo: Boolean get() = if (onMatte) matteHist.canRedo else (onMask && maskHist.canRedo) || history.canRedo

    fun undo() {
        if (busyRes != null) return
        val m = mask; val mt = matte
        if (onMatte && mt != null) { matteHist.undo(mt); matteRev++; return }
        if (onMask && maskHist.canUndo && m != null) { maskHist.undo(m); maskRev++; samDone(); return }
        val w = work ?: return
        val canvasPatch = history.lastIsCanvas(undo = true)
        replaceWork(history.undo(w))
        if (canvasPatch != null) { origX = (origX - canvasPatch.ox) / canvasPatch.scale; origY = (origY - canvasPatch.oy) / canvasPatch.scale; origScale /= canvasPatch.scale }
        afterEdit()
    }

    fun redo() {
        if (busyRes != null) return
        val m = mask; val mt = matte
        if (onMatte && mt != null) { matteHist.redo(mt); matteRev++; return }
        if (onMask && maskHist.canRedo && m != null) { maskHist.redo(m); maskRev++; samDone(); return }
        val w = work ?: return
        val canvasPatch = history.lastIsCanvas(undo = false)
        replaceWork(history.redo(w))
        if (canvasPatch != null) { origX = origX * canvasPatch.scale + canvasPatch.ox; origY = origY * canvasPatch.scale + canvasPatch.oy; origScale *= canvasPatch.scale }
        afterEdit()
    }
    private fun afterEdit() { rev++; sam.invalidate(); samPoints.clear(); samBase = null; clearBoxes() }

    // ---- IA: infraestructura ----
    fun cancelAi() { Ort.cancelActive(); job?.cancel() }

    /** Acción en espera de que se descargue un modelo: al terminar la descarga se reanuda sola. */
    private var pendingRetry: (() -> Unit)? = null
    fun resumePending() { val r = pendingRetry; pendingRetry = null; r?.invoke() }
    fun cancelPending() { pendingRetry = null }

    private fun need(group: String, retry: () -> Unit): ModelDef? {
        val d = models.selected(group)
        if (d == null || !models.isReady(d.id)) { pendingRetry = retry; needGroup = group; return null }
        if (d.minRamGb > 0 && totalRamGb() < d.minRamGb * 0.75f) say(R.string.hint_low_ram, d.minRamGb.toString())
        return d
    }

    private fun totalRamGb(): Float {
        val mi = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        return mi.totalMem / (1024f * 1024f * 1024f)
    }

    /** Con menos de 10 GB de RAM los modelos de difusión (~1,5 GB) no se dejan cargados entre operaciones. */
    private fun releaseDiffusionIfLowRam() { if (totalRamGb() < 10f) Diffusion.release() }

    private fun files(d: ModelDef) = models.diffusion(d)

    private fun runAi(label: Int, block: suspend () -> Unit) {
        if (busyRes != null) return
        if (Ort.pinned) { say(R.string.busy_other); return }   // otra pantalla (Crear) está usando los modelos
        busyRes = label; progress = 0f
        Ort.pin()
        BusyService.start(ctx, label)
        val j = viewModelScope.launch(Dispatchers.Default, CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            var ok = false
            val ticker = launch { while (true) { BusyService.update(ctx, label, progress); kotlinx.coroutines.delay(700) } }
            try {
                block(); ok = true
            } catch (e: CancellationException) {
                // cancelado por el usuario
            } catch (e: OutOfMemoryError) {
                Ort.releaseAll(); say(R.string.err_memory)
            } catch (e: Throwable) {
                android.util.Log.e("ImagenAI", "ai failed", e)
                if (isActive) say(R.string.err_ai)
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

    /** Aplica un cambio (rect o lienzo nuevo) a la imagen de trabajo. */
    private suspend fun commit(p: Patch?) = withContext(Dispatchers.Main) {
        val w = work
        if (p != null && w != null) {
            val res = history.apply(w, p)
            if (p.canvas) { origX = origX * p.scale + p.ox; origY = origY * p.scale + p.oy; origScale *= p.scale; ext = Extend(0, 0, 0, 0) }
            replaceWork(res); rev++; sam.invalidate(); samPoints.clear(); samBase = null; clearBoxes()
        }
    }

    // ---- Rellenar ----
    /**
     * Rellena la selección. Con prompt: relleno generativo (SDXS, 512×512 por ventana). Sin prompt: relleno coherente
     * (MI-GAN/LaMa), que no inventa objetos.
     */
    fun fill() {
        val w = work ?: return; val m = mask ?: return
        if (busyRes != null) return
        val generative = !clean && prompt.isNotBlank()   // en "Borrar y recortar" nunca se genera: siempre MI-GAN/LaMa
        if (generative && PromptFilter.blocked(prompt)) { say(R.string.err_prompt_blocked); return }
        val def = need(if (generative) Catalog.GEN else Catalog.INPAINT) { fill() } ?: return
        val p = prompt.trim(); if (!clean) prefs.fillPrompt = prompt
        val sd = if (generative) nextSeed() else 0L
        runAi(if (generative) R.string.busy_gen_fill else R.string.busy_inpaint) {
            var bytes = MaskOps.toBytes(m)
            if (MaskOps.isEmpty(bytes, 127)) { say(R.string.err_no_mask); return@runAi }
            bytes = MaskOps.grow(bytes, w.width, w.height, expandPx)
            val self = coroutineContext[Job]
            val patch = if (generative)
                GenFill.run(w, bytes, p, sd, ImagenAIApp.tokenizer, files(def), prefs.accel, { progress = it }, { self?.isActive == false })
            else
                Inpaint.run(w, bytes, def, models.path(def), prefs.accel, prefs.hiResInpaint) { progress = it }
            coroutineContext.ensureActive()
            if (generative && patch != null) meta = GenMeta(p, sd, def.id, files(def).steps, "inpaint")
            commit(patch)
            withContext(Dispatchers.Main) { resetMask() }
            if (generative) releaseDiffusionIfLowRam()
            var cnt = 0
            for (v in bytes) if ((v.toInt() and 255) > 127) cnt++
            if (!generative && def.id == "migan" && cnt > bytes.size / 8) say(R.string.hint_big_area)
        }
    }

    // ---- Cambiar caras ----
    /**
     * Pone la cara guardada [faceId] en las caras de la imagen y las restaura ([restore] 0..1). Si hay selección, solo las caras cuyo
     * centro cae dentro de ella (así se elige cuáles con el pincel, el lazo o "tocar objeto"); sin selección, todas.
     * Es un cambio más del historial: se puede deshacer.
     */
    fun swapFaces(faceId: String, restore: Float) {
        val w = work ?: return
        if (busyRes != null) return
        need(Catalog.FACES) { swapFaces(faceId, restore) } ?: return
        val files = com.dskmusic.imagenai.ai.FaceFiles.of(models) ?: return
        val ident = runCatching { ImagenAIApp.faces.identity(faceId) }.getOrNull() ?: return
        val bytes = mask?.let { MaskOps.toBytes(it) }?.takeIf { !MaskOps.isEmpty(it, 127) }
        runAi(R.string.busy_swap) {
            val self = coroutineContext[Job]
            try {
                var faces = com.dskmusic.imagenai.ai.FaceSwap.detect(w, files)
                if (bytes != null) faces = faces.filter { f ->
                    val x = ((f.box[0] + f.box[2]) / 2).toInt().coerceIn(0, w.width - 1); val y = ((f.box[1] + f.box[3]) / 2).toInt().coerceIn(0, w.height - 1)
                    (bytes[y * w.width + x].toInt() and 255) > 127
                }
                if (faces.isEmpty()) { say(R.string.err_no_face_edit); return@runAi }
                progress = 0.05f
                val total = faces.size * (if (restore > 0f) 2 else 1)
                val (out, _) = com.dskmusic.imagenai.ai.FaceSwap.swap(w, files, faces.map { it to ident }, restore, { self?.isActive == false }) { stp, a, b ->
                    val done = when (stp) {
                        com.dskmusic.imagenai.ai.FaceSwap.FaceStep.LOAD_SWAP -> 0
                        com.dskmusic.imagenai.ai.FaceSwap.FaceStep.SWAP -> a - 1
                        com.dskmusic.imagenai.ai.FaceSwap.FaceStep.LOAD_RESTORE -> b
                        com.dskmusic.imagenai.ai.FaceSwap.FaceStep.RESTORE -> b + a - 1
                    }
                    progress = 0.05f + 0.95f * done / total
                }
                coroutineContext.ensureActive()
                // El cambio solo toca el entorno de las caras: se guarda ese rectángulo para el historial (no la imagen entera).
                val m = faces.maxOf { maxOf(it.box[2] - it.box[0], it.box[3] - it.box[1]) }
                val l = (faces.minOf { it.box[0] } - m).toInt().coerceIn(0, w.width - 1); val t = (faces.minOf { it.box[1] } - m).toInt().coerceIn(0, w.height - 1)
                val r = (faces.maxOf { it.box[2] } + m).toInt().coerceIn(l + 1, w.width); val b = (faces.maxOf { it.box[3] } + m).toInt().coerceIn(t + 1, w.height)
                val patch = Patch(Rect(l, t, r, b), Bitmap.createBitmap(w, l, t, r - l, b - t), Bitmap.createBitmap(out, l, t, r - l, b - t))
                out.recycle()
                commit(patch)
                withContext(Dispatchers.Main) { resetMask() }
            } finally { com.dskmusic.imagenai.ai.FaceSwap.release() }
        }
    }

    // ---- Ampliar el lienzo ----
    fun extend() {
        val w = work ?: return
        if (busyRes != null) return
        val e = ext
        if (e.none) { say(R.string.err_no_extend); return }
        val generative = prompt.isNotBlank()
        if (generative && PromptFilter.blocked(prompt)) { say(R.string.err_prompt_blocked); return }
        val def = need(if (generative) Catalog.GEN else Catalog.INPAINT) { extend() } ?: return
        val p = prompt.trim(); prefs.fillPrompt = prompt
        val sd = if (generative) nextSeed() else 0L
        runAi(R.string.busy_extend) {
            val self = coroutineContext[Job]
            val patch = Outpaint.run(w, e, if (generative) 1280 else 0, { canvas, mk, prog ->
                if (generative) GenFill.run(canvas, mk, p, sd, ImagenAIApp.tokenizer, files(def), prefs.accel, prog, { self?.isActive == false })
                else Inpaint.run(canvas, mk, def, models.path(def), prefs.accel, true, prog)
            }) { progress = it }
            coroutineContext.ensureActive()
            if (generative && patch != null) meta = GenMeta(p, sd, def.id, files(def).steps, "outpaint")
            commit(patch)
            if (patch != null) say(R.string.extend_done, "${patch.after.width}×${patch.after.height}")
            if (generative) releaseDiffusionIfLowRam()
        }
    }

    // ---- Tocar objeto (SAM) ----
    private val sam = SamEngine()
    val samPoints = mutableStateListOf<SamPoint>()
    var samPositive by mutableStateOf(true)
    private var samBase: ByteArray? = null
    private var samGen = 0

    fun samTap(p: Offset) {
        val w = work ?: return; val m = mask ?: return
        val def = need(Catalog.SAM) { samTap(p) } ?: return
        if (busyRes != null) return
        if (samPoints.isEmpty()) samBase = MaskOps.toBytes(m)
        samPoints += SamPoint(p.x, p.y, samPositive)
        val gen = samGen
        runAi(R.string.busy_sam) {
            try {
                if (!sam.ready) { sam.encode(w, models.path(def, 0), prefs.accel); progress = 0.6f }
                coroutineContext.ensureActive()
                val res = sam.decode(samPoints.toList(), null, models.path(def, 1), prefs.accel)
                coroutineContext.ensureActive()
                if (gen != samGen) return@runAi
                val base = samBase
                val out = ByteArray(res.size) { i ->
                    val r = if ((res[i].toInt() and 255) > 127) 255 else 0
                    max(r, if (base != null) base[i].toInt() and 255 else 0).toByte()
                }
                snap(m, maskHist)
                MaskOps.writeTo(m, out); maskRev++
            } catch (e: Throwable) {
                samPoints.removeLastOrNull(); if (samPoints.isEmpty()) samBase = null
                throw e
            }
        }
    }

    /** Deshace los toques de SAM: la máscara vuelve a como estaba antes del primer toque. */
    fun samReset() {
        val m = mask ?: return
        samGen++
        val b = samBase
        snap(m, maskHist)
        m.eraseColor(0)
        if (b != null) MaskOps.writeTo(m, b)
        samPoints.clear(); samBase = null
        maskRev++
    }

    /** Da por buena la selección de SAM (queda en la máscara). */
    fun samDone() { samGen++; samPoints.clear(); samBase = null }

    fun onTap(p: Offset) {
        when (tool) {
            Tool.TAP -> samTap(p)
            Tool.TEXT, Tool.OBJECTS -> toggleBoxAt(p)
            else -> {}
        }
    }

    // ---- Detectar texto y objetos (Borrar y recortar) ----
    val boxes = mutableStateListOf<DetBox>()
    var boxesKind by mutableStateOf<Tool?>(null); private set
    private fun clearBoxes() { boxes.clear(); boxesKind = null }

    fun detectText() {
        val w = work ?: return
        val def = need(Catalog.TEXT) { detectText() } ?: return
        runAi(R.string.busy_text) {
            val r = TextDet.run(w, def, models.path(def), prefs.accel)
            coroutineContext.ensureActive()
            withContext(Dispatchers.Main) { boxes.clear(); boxes += r; boxesKind = Tool.TEXT; if (r.isEmpty()) say(R.string.err_no_text) }
        }
    }

    fun detectObjects() {
        val w = work ?: return
        val def = need(Catalog.OBJECTS) { detectObjects() } ?: return
        runAi(R.string.busy_objects) {
            val r = ObjDet.run(w, def, models.path(def), prefs.accel)
            coroutineContext.ensureActive()
            withContext(Dispatchers.Main) { boxes.clear(); boxes += r; boxesKind = Tool.OBJECTS; if (r.isEmpty()) say(R.string.err_no_objects) }
        }
    }

    /** Alterna la selección del recuadro bajo el punto (el más pequeño que lo contiene). */
    private fun toggleBoxAt(p: Offset) {
        val i = boxes.indices.filter { boxes[it].rect.contains(p.x, p.y) }.minByOrNull { boxes[it].rect.width() * boxes[it].rect.height() } ?: return
        boxes[i] = boxes[i].copy(selected = !boxes[i].selected)
    }

    fun setAllBoxes(sel: Boolean) { for (i in boxes.indices) boxes[i] = boxes[i].copy(selected = sel) }

    /** Pasa los recuadros elegidos a la selección (con MobileSAM si son objetos y hay modelo) y, opcionalmente, borra rellenando (MI-GAN/LaMa). */
    fun boxesToMask(thenRemove: Boolean) {
        val w = work ?: return; val m = mask ?: return
        val sel = boxes.filter { it.selected }
        if (sel.isEmpty()) { say(R.string.err_no_box); return }
        val kind = boxesKind
        val samDef = if (kind == Tool.OBJECTS) models.selected(Catalog.SAM)?.takeIf { models.isReady(it.id) } else null
        val fillRect = { r: RectF, pad: Float ->
            Canvas(m).drawRect(RectF(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad), Paint().apply { color = 0xFFFFFFFF.toInt() })
        }
        if (samDef == null) {
            snap(m, maskHist)
            sel.forEach { fillRect(it.rect, if (kind == Tool.TEXT) 2f else 0f) }
            maskRev++; clearBoxes()
            if (kind == Tool.OBJECTS) say(R.string.hint_boxes_rect)
            if (thenRemove) fill()
            return
        }
        runAi(R.string.busy_sam) {
            if (!sam.ready) { sam.encode(w, models.path(samDef, 0), prefs.accel); progress = 0.5f }
            val bytes = MaskOps.toBytes(m)
            for (b in sel) {
                coroutineContext.ensureActive()
                val r = sam.decode(emptyList(), b.rect, models.path(samDef, 1), prefs.accel)
                for (i in bytes.indices) if ((r[i].toInt() and 255) > 127) bytes[i] = 255.toByte()
            }
            snap(m, maskHist)
            MaskOps.writeTo(m, bytes)
            withContext(Dispatchers.Main) { maskRev++; clearBoxes() }
            // El relleno es otra tarea de IA: se lanza cuando esta ya terminó (si no, el candado de modelos la rechazaría).
            if (thenRemove) coroutineContext[Job]?.invokeOnCompletion { if (it == null) viewModelScope.launch(Dispatchers.Main) { fill() } }
        }
    }

    // ---- Quitar fondo ----
    var matte: Bitmap? = null; private set
    var matteRev by mutableIntStateOf(0); private set
    var bg by mutableStateOf(BgSettings())
    var edgeShift by mutableIntStateOf(0)
    var edgeFeather by mutableIntStateOf(0)
    private var blurCache: Triple<Int, Int, Bitmap>? = null

    fun removeBackground() {
        val w = work ?: return
        val def = need(Catalog.BG) { removeBackground() } ?: return
        runAi(R.string.busy_bg) {
            val bytes = Matting.run(w, def, models.path(def), prefs.accel) { progress = it }
            coroutineContext.ensureActive()
            withContext(Dispatchers.Main) { matte = MaskOps.fromBytes(bytes, w.width, w.height); matteHist.clear(); matteRev++; tool = Tool.RESTORE }
        }
    }

    /** Usa la selección (p. ej. la de "Tocar objeto") como sujeto. */
    fun matteFromSelection() {
        val m = mask ?: return; val w = work ?: return
        val b = MaskOps.toBytes(m)
        if (MaskOps.isEmpty(b, 127)) { say(R.string.err_no_mask); return }
        matte = MaskOps.fromBytes(b, w.width, w.height); matteHist.clear(); matteRev++; tool = Tool.RESTORE
    }

    fun invertMatte() { val m = matte ?: return; snap(m, matteHist); MaskOps.writeTo(m, MaskOps.invert(MaskOps.toBytes(m))); matteRev++ }

    fun applyEdge() {
        val m = matte ?: return
        if (edgeShift == 0 && edgeFeather == 0) return
        val s = edgeShift; val f = edgeFeather
        snap(m, matteHist)
        bgJob {
            var b = MaskOps.toBytes(m)
            if (s != 0) b = MaskOps.grow(b, m.width, m.height, s)
            if (f > 0) b = MaskOps.boxBlur(MaskOps.boxBlur(b, m.width, m.height, f), m.width, m.height, f)
            MaskOps.writeTo(m, b); matteRev++
            withContext(Dispatchers.Main) { edgeShift = 0; edgeFeather = 0 }
        }
    }

    fun discardMatte() { matte = null; matteHist.clear(); matteRev++ }

    fun setBgImage(uri: Uri) {
        viewModelScope.launch {
            try {
                val b = withContext(Dispatchers.IO) { ImageIO.decode(ctx, uri) }
                bg = bg.copy(kind = 4, image = b)
            } catch (e: Throwable) { say(R.string.err_decode) }
        }
    }

    /** Versión reducida de la imagen para el fondo desenfocado (en caché por nivel y revisión). */
    fun blurPreview(level: Int): Bitmap? {
        val w = work ?: return null
        val c = blurCache
        if (c != null && c.first == level && c.second == rev) return c.third
        val b = BgCompose.blurred(w, level)
        blurCache = Triple(level, rev, b)
        return b
    }

    fun applyBackground() {
        val w = work ?: return; val mt = matte ?: return
        if (busyRes != null) return
        busyRes = R.string.busy_apply; progress = 0f
        BusyService.start(ctx, R.string.busy_apply)
        job = viewModelScope.launch(Dispatchers.Default) {
            try {
                val after = BgCompose.render(w, mt, bg)
                val before = w.copy(Bitmap.Config.ARGB_8888, false)
                commit(Patch(Rect(0, 0, w.width, w.height), before, after))
                withContext(Dispatchers.Main) { matte = null; matteHist.clear(); matteRev++; tool = Tool.HAND }
            } catch (e: OutOfMemoryError) { say(R.string.err_memory)
            } catch (e: Throwable) { android.util.Log.e("ImagenAI", "apply bg failed", e); say(R.string.err_ai)
            } finally { withContext(NonCancellable + Dispatchers.Main) { busyRes = null; BusyService.stop(ctx) } }
        }
    }


    // ---- Guardar / compartir ----
    private fun metaMap(): Map<String, String>? = if (prefs.saveMeta) (meta?.toMap() ?: linkedMapOf("Software" to "ImagenAI by DSK")) else null

    fun save() = save(SaveOptions(ImageIO.defaultName(), prefs.exportFormat, prefs.exportQuality, 1))

    /** Guarda con las opciones elegidas; con ampliación 2x/4x pasa antes por Real-ESRGAN. */
    fun save(o: SaveOptions) {
        val w = work ?: return
        if (busyRes != null) return
        val md = metaMap()
        fun done(name: String?, bw: Int, bh: Int) {
            android.util.Log.d("ImagenAI", "save done name=$name ${bw}x$bh")
            if (name != null) { history.markSaved(); say(R.string.saved_ok, "$name · ${bw}×${bh}") } else say(R.string.err_save)
            // Además del aviso centrado, un aviso del sistema que no depende de la pantalla del editor.
            android.widget.Toast.makeText(ctx, if (name != null) ctx.getString(R.string.saved_ok, "$name · ${bw}×${bh}") else ctx.getString(R.string.err_save), android.widget.Toast.LENGTH_LONG).show()
        }
        if (o.scale <= 1) {
            viewModelScope.launch {
                val n = withContext(Dispatchers.IO) { ImageIO.save(ctx, w, o.format, o.quality, o.name, md) }
                done(n, w.width, w.height)
            }
            return
        }
        runAi(R.string.busy_upscale) {
            android.util.Log.d("ImagenAI", "upscale start x${o.scale} ${w.width}x${w.height}")
            val big = Upscale.run(ctx, w, o.scale, { progress = it }, { job?.isActive == false })
            android.util.Log.d("ImagenAI", "upscale ok ${big.width}x${big.height}")
            try {
                val n = ImageIO.save(ctx, big, o.format, o.quality, o.name, md)
                withContext(Dispatchers.Main) { done(n, big.width, big.height) }
            } finally { big.recycle() }
        }
    }

    fun share(onIntent: (android.content.Intent) -> Unit) {
        val w = work ?: return
        val md = metaMap()
        viewModelScope.launch {
            val i = withContext(Dispatchers.IO) { ImageIO.shareIntent(ctx, w, prefs.exportFormat, prefs.exportQuality, md) }
            if (i != null) onIntent(i) else say(R.string.err_save)
        }
    }
}
