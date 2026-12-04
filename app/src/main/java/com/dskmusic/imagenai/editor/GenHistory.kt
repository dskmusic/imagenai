package com.dskmusic.imagenai.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Una generación guardada: imagen en filesDir/history/<id>.png + sus datos para repetirla. */
@Serializable
data class GenEntry(val id: Long, val prompt: String, val seed: Long, val model: String, val steps: Int = 1, val time: Long = id, val name: String = "", val ms: Long = 0, val vae: Int = -1)

@Serializable
class GenIndex(val items: List<GenEntry> = emptyList())

/**
 * Historial local de generaciones (opcional, con botón de borrar todo en Ajustes). Guarda las últimas [MAX] imágenes de 512×512
 * como PNG (~0,4 MB cada una). Así una generación larga no se pierde si Android mata el proceso.
 */
class GenHistory(ctx: Context) {
    companion object { const val MAX = 200 }

    private val dir = File(ctx.filesDir, "history").apply { mkdirs() }
    private val index = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true }
    val items = mutableStateListOf<GenEntry>()

    /** Borrado reciente que aún se puede deshacer: los PNG esperan en history/trash hasta que pasa el tiempo. */
    class Trashed(val token: Int, val entries: List<GenEntry>)
    private val trash = File(dir, "trash").apply { mkdirs() }
    var pending by mutableStateOf<Trashed?>(null); private set
    private var tokens = 0

    init {
        trash.listFiles()?.forEach { it.delete() }   // lo que quedó pendiente al cerrar la app se borra de verdad
        runCatching { if (index.isFile) items += json.decodeFromString<GenIndex>(index.readText()).items.filter { File(dir, "${it.id}.png").isFile } }
    }

    private fun persist() { runCatching { index.writeText(json.encodeToString(GenIndex.serializer(), GenIndex(items.toList()))) } }

    /** Guarda [b] y devuelve su entrada (la más reciente va la primera). */
    @Synchronized fun add(b: Bitmap, prompt: String, seed: Long, model: String, steps: Int = 1, ms: Long = 0, vae: Int = -1): GenEntry {
        var id = System.currentTimeMillis()
        while (items.any { it.id == id }) id++
        val e = GenEntry(id, prompt, seed, model, steps, ms = ms, vae = vae)
        File(dir, "$id.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        items.add(0, e)
        while (items.size > MAX) File(dir, "${items.removeAt(items.lastIndex).id}.png").delete()
        persist()
        return e
    }

    /** [sample] > 1 decodifica reducida (miniaturas). */
    fun load(e: GenEntry, sample: Int = 1): Bitmap? = runCatching {
        BitmapFactory.decodeFile(File(dir, "${e.id}.png").path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inSampleSize = sample })
    }.getOrNull()

    /** Pone [name] (vacío = sin nombre) a la imagen y devuelve la entrada actualizada. */
    @Synchronized fun rename(e: GenEntry, name: String): GenEntry {
        val n = e.copy(name = name.trim().take(60))
        val i = items.indexOfFirst { it.id == e.id }
        if (i >= 0) { items[i] = n; persist() }
        return n
    }

    /** Quita las imágenes de la lista pero las conserva un rato para poder [undo]. Un borrado nuevo confirma el anterior. */
    @Synchronized fun softRemove(es: Collection<GenEntry>) {
        if (es.isEmpty()) return
        commit()
        val list = es.toList()
        list.forEach { e -> items.remove(e); File(dir, "${e.id}.png").renameTo(File(trash, "${e.id}.png")) }
        persist()
        pending = Trashed(++tokens, list)
    }

    /** Borra de verdad lo pendiente (si [token] es el actual, o siempre si es null). */
    @Synchronized fun commit(token: Int? = null) {
        val p = pending ?: return
        if (token != null && token != p.token) return
        p.entries.forEach { File(trash, "${it.id}.png").delete() }
        pending = null
    }

    /** Devuelve lo último borrado al historial (en su sitio, por fecha). */
    @Synchronized fun undo(): List<GenEntry> {
        val p = pending ?: return emptyList()
        p.entries.forEach { File(trash, "${it.id}.png").renameTo(File(dir, "${it.id}.png")) }
        val all = (items.toList() + p.entries).sortedByDescending { it.time }
        items.clear(); items.addAll(all)
        persist(); pending = null
        return p.entries
    }

    @Synchronized fun remove(e: GenEntry) { items.remove(e); File(dir, "${e.id}.png").delete(); persist() }

    @Synchronized fun removeAll(es: Collection<GenEntry>) { es.forEach { items.remove(it); File(dir, "${it.id}.png").delete() }; persist() }

    @Synchronized fun clear() { items.clear(); dir.listFiles()?.forEach { it.delete() }; persist() }
}
