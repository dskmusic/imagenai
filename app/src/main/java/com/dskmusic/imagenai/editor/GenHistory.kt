package com.dskmusic.imagenai.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateListOf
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

    init {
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

    @Synchronized fun remove(e: GenEntry) { items.remove(e); File(dir, "${e.id}.png").delete(); persist() }

    @Synchronized fun removeAll(es: Collection<GenEntry>) { es.forEach { items.remove(it); File(dir, "${it.id}.png").delete() }; persist() }

    @Synchronized fun clear() { items.clear(); dir.listFiles()?.forEach { it.delete() }; persist() }
}
