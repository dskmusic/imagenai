package com.dskmusic.imagenai

import android.app.Application
import com.dskmusic.imagenai.ai.Catalog
import com.dskmusic.imagenai.ai.ClipTokenizer
import com.dskmusic.imagenai.ai.Ort
import com.dskmusic.imagenai.editor.GenHistory
import com.dskmusic.imagenai.models.ModelManager
import com.dskmusic.imagenai.settings.Prefs

class ImagenAIApp : Application() {
    companion object {
        lateinit var prefs: Prefs
        lateinit var models: ModelManager
        lateinit var history: GenHistory
        lateinit var faces: com.dskmusic.imagenai.ai.FaceStore
        private lateinit var app: ImagenAIApp
        /** Tokenizador CLIP: se carga la primera vez que se usa (parsea 1 MB de vocabulario). */
        val tokenizer: ClipTokenizer by lazy { ClipTokenizer(app) }
        /** La actividad está en pantalla (para avisar solo si el usuario está en otra app). */
        @Volatile var visible = false
    }

    override fun onCreate() {
        super.onCreate()
        app = this
        prefs = Prefs(this)
        models = ModelManager(this, Catalog.load(this), prefs)
        history = GenHistory(this)
        faces = com.dskmusic.imagenai.ai.FaceStore(this)
        com.dskmusic.imagenai.ai.PromptFilter.reported = prefs.reportedPrompts
        com.dskmusic.imagenai.ai.PromptFilter.enabled = prefs.contentFilter
    }

    /** Libera los modelos cargados si el sistema necesita memoria. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // ponytail: si hay una inferencia en curso no se cierra la sesión (crash nativo al volver de otra app).
        if (level >= TRIM_MEMORY_RUNNING_LOW && !Ort.busy && !Ort.pinned) Ort.releaseAll()
    }
}
