package com.dskmusic.imagenai.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Un cambio deshacible: solo el rectángulo modificado (antes y después), no la imagen entera.
 * Con [canvas] = true (ampliar el lienzo) cambia el tamaño: [before]/[after] son las imágenes completas y
 * ([ox], [oy]) es dónde queda la imagen anterior dentro del lienzo nuevo, a escala [scale] (<1 si hubo que reducirla).
 */
class Patch(val rect: Rect, val before: Bitmap, val after: Bitmap, val canvas: Boolean = false, val ox: Int = 0, val oy: Int = 0, val scale: Float = 1f) {
    val bytes: Long get() = before.allocationByteCount.toLong() + after.allocationByteCount
    var id = 0
}

/** Historial por deltas con presupuesto de memoria: al pasarse se olvidan los cambios más antiguos. */
class History(private val budget: Long = 256L shl 20) {
    private val undoList = ArrayList<Patch>()
    private val redoList = ArrayList<Patch>()
    private var counter = 0
    private var savedId = 0
    private val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    /** Cambia con cada operación (para que la UI reaccione). */
    var version by mutableIntStateOf(0)
        private set

    val canUndo get() = version >= 0 && undoList.isNotEmpty()
    val canRedo get() = version >= 0 && redoList.isNotEmpty()
    private val currentId get() = undoList.lastOrNull()?.id ?: 0
    val dirty get() = version >= 0 && currentId != savedId

    /** El cambio que se va a deshacer ([undo] = true) o rehacer, si es un cambio de lienzo. */
    fun lastIsCanvas(undo: Boolean): Patch? = (if (undo) undoList.lastOrNull() else redoList.lastOrNull())?.takeIf { it.canvas }

    fun markSaved() { savedId = currentId; version++ }

    fun clear() { undoList.clear(); redoList.clear(); counter = 0; savedId = 0; version++ }

    /** Aplica [p] sobre [work] y lo registra. Devuelve la imagen de trabajo resultante (otra si cambió el lienzo). */
    fun apply(work: Bitmap, p: Patch): Bitmap {
        val res = draw(work, p, p.after)
        p.id = ++counter
        undoList += p; redoList.clear()
        var total = undoList.sumOf { it.bytes }
        while (total > budget && undoList.size > 1) { total -= undoList.removeAt(0).bytes }
        version++
        return res
    }

    fun undo(work: Bitmap): Bitmap {
        val p = undoList.removeLastOrNull() ?: return work
        val res = draw(work, p, p.before); redoList += p; version++
        return res
    }

    fun redo(work: Bitmap): Bitmap {
        val p = redoList.removeLastOrNull() ?: return work
        val res = draw(work, p, p.after); undoList += p; version++
        return res
    }

    private fun draw(work: Bitmap, p: Patch, src: Bitmap): Bitmap {
        // Cambio de lienzo: la imagen de trabajo pasa a ser una copia mutable (la guardada en el historial no se toca).
        if (p.canvas) return src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(work).drawBitmap(src, p.rect.left.toFloat(), p.rect.top.toFloat(), srcPaint)
        return work
    }
}

/**
 * Deshacer/rehacer de una máscara ALPHA_8 por instantáneas completas, con presupuesto de memoria.
 * ponytail: instantánea entera por paso; si pesa, guardar solo la caja modificada.
 */
class SnapStack(private val budget: Long = 96L shl 20) {
    private val undoList = ArrayList<Bitmap>()
    private val redoList = ArrayList<Bitmap>()
    private val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    var version by mutableIntStateOf(0)
        private set
    val canUndo get() = version >= 0 && undoList.isNotEmpty()
    val canRedo get() = version >= 0 && redoList.isNotEmpty()

    /** [before]: copia del estado previo al cambio (la pila se queda con ella). */
    fun push(before: Bitmap) {
        undoList += before
        redoList.forEach { it.recycle() }; redoList.clear()
        var total = undoList.sumOf { it.allocationByteCount.toLong() }
        while (total > budget && undoList.size > 1) { val o = undoList.removeAt(0); total -= o.allocationByteCount; o.recycle() }
        version++
    }

    fun undo(cur: Bitmap) = swap(cur, undoList, redoList)
    fun redo(cur: Bitmap) = swap(cur, redoList, undoList)

    private fun swap(cur: Bitmap, from: ArrayList<Bitmap>, to: ArrayList<Bitmap>) {
        val b = from.removeLastOrNull() ?: return
        to += cur.copy(Bitmap.Config.ALPHA_8, true)
        // Un A8 se dibuja como máscara de cobertura: hay que vaciar antes o los píxeles a 0 no se restauran.
        Canvas(cur).apply { drawColor(0, PorterDuff.Mode.CLEAR); drawBitmap(b, 0f, 0f, null) }
        b.recycle(); version++
    }

    fun clear() { undoList.forEach { it.recycle() }; redoList.forEach { it.recycle() }; undoList.clear(); redoList.clear(); version++ }
}
