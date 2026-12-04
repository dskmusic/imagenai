package com.dskmusic.imagenai.settings

import android.content.Context
import android.util.Base64
import com.dskmusic.imagenai.ai.FaceStore
import com.dskmusic.imagenai.ai.SavedFace
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exportar / importar toda la configuración en un JSON: todos los ajustes (SharedPreferences "imagenai") y las caras guardadas
 * (identidad y miniatura en base64). No incluye imágenes ni el historial de generaciones. Al importar se mezcla: los ajustes del
 * archivo pisan los actuales y las caras con la misma id se sobrescriben; las demás se conservan.
 */
object ConfigBackup {
    private const val VERSION = 1

    fun export(ctx: Context, faces: FaceStore): String {
        val prefs = JSONObject()
        ctx.getSharedPreferences("imagenai", Context.MODE_PRIVATE).all.forEach { (k, v) ->
            prefs.put(k, JSONObject().apply {
                when (v) {
                    is Boolean -> put("t", "b").put("v", v)
                    is Int -> put("t", "i").put("v", v)
                    is Long -> put("t", "l").put("v", v)
                    is Float -> put("t", "f").put("v", v.toDouble())
                    is Set<*> -> put("t", "s").put("v", JSONArray(v.map { it.toString() }))
                    else -> put("t", "t").put("v", v.toString())
                }
            })
        }
        val fa = JSONArray()
        faces.items.toList().forEach { f ->
            fa.put(JSONObject().put("id", f.id).put("name", f.name).put("n", f.n).put("created", f.created)
                .put("emb", Base64.encodeToString(faces.rawBin(f.id), Base64.NO_WRAP))
                .put("thumb", faces.rawThumb(f.id)?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: ""))
        }
        return JSONObject().put("app", "ImagenAI").put("version", VERSION).put("prefs", prefs).put("faces", fa).toString(1)
    }

    /** Devuelve (ajustes, caras) importados, o lanza si el archivo no es una copia de ImagenAI. */
    fun import(ctx: Context, faces: FaceStore, text: String): Pair<Int, Int> {
        val j = JSONObject(text)
        require(j.optString("app") == "ImagenAI") { "not an ImagenAI backup" }
        val p = j.getJSONObject("prefs")
        val ed = ctx.getSharedPreferences("imagenai", Context.MODE_PRIVATE).edit()
        p.keys().forEach { k ->
            val o = p.getJSONObject(k)
            when (o.getString("t")) {
                "b" -> ed.putBoolean(k, o.getBoolean("v"))
                "i" -> ed.putInt(k, o.getInt("v"))
                "l" -> ed.putLong(k, o.getLong("v"))
                "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                "s" -> ed.putStringSet(k, o.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
                else -> ed.putString(k, o.getString("v"))
            }
        }
        ed.commit()
        val fa = j.getJSONArray("faces")
        for (i in 0 until fa.length()) {
            val o = fa.getJSONObject(i)
            val th = o.optString("thumb")
            faces.restore(SavedFace(o.getString("id"), o.getString("name"), o.getInt("n"), o.getLong("created")),
                Base64.decode(o.getString("emb"), Base64.NO_WRAP), if (th.isEmpty()) null else Base64.decode(th, Base64.NO_WRAP))
        }
        return p.length() to fa.length()
    }
}
