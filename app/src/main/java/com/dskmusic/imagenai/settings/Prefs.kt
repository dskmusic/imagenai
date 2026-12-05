package com.dskmusic.imagenai.settings

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf

/** Ajustes de la app (SharedPreferences) con estado de Compose para que la UI reaccione. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("imagenai", Context.MODE_PRIVATE)

    private val _lang = mutableIntStateOf(sp.getInt("lang", 0))             // 0 automático (idioma del sistema), 1 español, 2 inglés
    private val _theme = mutableIntStateOf(sp.getInt("theme", 0))            // 0 auto, 1 claro, 2 oscuro, 3 OLED
    private val _accent = mutableIntStateOf(sp.getInt("accent", 0xFF00B0FF.toInt()))
    private val _tutorial = mutableStateOf(sp.getBoolean("tutorialDone", false))
    private val _wifiOnly = mutableStateOf(sp.getBoolean("wifiOnly", true))
    private val _hintScroll = mutableStateOf(sp.getBoolean("hintScroll", true))
    private val _hiRes = mutableStateOf(sp.getBoolean("hiResInpaint", false))
    private val _accel = mutableStateOf(sp.getBoolean("accel2", false))
    private val _exportFormat = mutableIntStateOf(sp.getInt("exportFormat", 0))   // 0 PNG, 1 JPEG, 2 WebP
    private val _exportQuality = mutableIntStateOf(sp.getInt("exportQuality", 92))
    private val _brushFollowsZoom = mutableStateOf(sp.getBoolean("brushFollowsZoom", false))
    private val _recents = mutableStateOf(sp.getString("recents", "")!!.split(',').mapNotNull { it.toLongOrNull()?.toInt() })
    // Modelo elegido por función (se recuerda entre sesiones): group → id.
    private val models = mutableStateMapOf<String, String>().apply {
        sp.all.forEach { (k, v) -> if (k.startsWith("model_") && v is String) put(k.removePrefix("model_"), v) }
    }

    var lang: Int get() = _lang.intValue; set(v) { _lang.intValue = v; sp.edit().putInt("lang", v).apply() }
    var theme: Int get() = _theme.intValue; set(v) { _theme.intValue = v; sp.edit().putInt("theme", v).apply() }
    var accent: Int get() = _accent.intValue; set(v) { _accent.intValue = v; sp.edit().putInt("accent", v).apply() }
    var tutorialDone: Boolean get() = _tutorial.value; set(v) { _tutorial.value = v; sp.edit().putBoolean("tutorialDone", v).apply() }
    /** Descargar modelos solo con Wi-Fi (en datos móviles se pregunta antes). */
    var wifiOnly: Boolean get() = _wifiOnly.value; set(v) { _wifiOnly.value = v; sp.edit().putBoolean("wifiOnly", v).apply() }
    /** Aceleración XNNPACK (experimental): en algunos móviles aborta el proceso al crear la sesión, por eso va desactivada. */
    var accel: Boolean get() = _accel.value; set(v) { _accel.value = v; sp.edit().putBoolean("accel2", v).apply() }
    var exportFormat: Int get() = _exportFormat.intValue; set(v) { _exportFormat.intValue = v; sp.edit().putInt("exportFormat", v).apply() }
    var exportQuality: Int get() = _exportQuality.intValue; set(v) { _exportQuality.intValue = v; sp.edit().putInt("exportQuality", v).apply() }
    /** true: el pincel escala con el zoom (tamaño fijo respecto a la imagen); false: tamaño constante en pantalla. */
    var brushFollowsZoom: Boolean get() = _brushFollowsZoom.value; set(v) { _brushFollowsZoom.value = v; sp.edit().putBoolean("brushFollowsZoom", v).apply() }
    /** Pequeño rebote en la fila de herramientas al abrir una imagen, para indicar que hay más. */
    var hintScroll: Boolean get() = _hintScroll.value; set(v) { _hintScroll.value = v; sp.edit().putBoolean("hintScroll", v).apply() }
    /** Inpainting en alta resolución: teselas de 512 px nativas en vez de reducir la zona (más nítido, más lento). */
    var hiResInpaint: Boolean get() = _hiRes.value; set(v) { _hiRes.value = v; sp.edit().putBoolean("hiResInpaint", v).apply() }
    private val _notifyDone = mutableStateOf(sp.getBoolean("notifyDone", true))
    var notifyDone: Boolean get() = _notifyDone.value; set(v) { _notifyDone.value = v; sp.edit().putBoolean("notifyDone", v).apply() }
    var notifAsked: Boolean get() = sp.getBoolean("notifAsked", false); set(v) { sp.edit().putBoolean("notifAsked", v).apply() }
    private val _saveMeta = mutableStateOf(sp.getBoolean("saveMeta", true))
    /** Incluir prompt, semilla y modelo en los metadatos (tEXt) de los PNG guardados. */
    var saveMeta: Boolean get() = _saveMeta.value; set(v) { _saveMeta.value = v; sp.edit().putBoolean("saveMeta", v).apply() }
    private val _contentFilter = mutableStateOf(sp.getBoolean("contentFilter", true))
    /** Filtro de prompts sexuales (el de menores no se puede desactivar). */
    var contentFilter: Boolean get() = _contentFilter.value; set(v) { _contentFilter.value = v; sp.edit().putBoolean("contentFilter", v).apply() }
    private val _seedLocked = mutableStateOf(sp.getBoolean("seedLocked", false))
    /** Semilla fija (repetir una imagen) en vez de aleatoria. */
    var seedLocked: Boolean get() = _seedLocked.value; set(v) { _seedLocked.value = v; sp.edit().putBoolean("seedLocked", v).apply() }
    private val _genSteps = mutableIntStateOf(sp.getInt("genSteps", 4))
    /** Pasos de difusión elegidos para los modelos de varios pasos (LCM); los de 1 paso lo ignoran. */
    var genSteps: Int get() = _genSteps.intValue; set(v) { _genSteps.intValue = v; sp.edit().putInt("genSteps", v).apply() }
    private val _enhance = mutableStateOf(sp.getBoolean("enhancePrompt", true))
    /** Añade al prompt una coletilla de calidad (solo para el modelo; el historial guarda el texto original). */
    var enhancePrompt: Boolean get() = _enhance.value; set(v) { _enhance.value = v; sp.edit().putBoolean("enhancePrompt", v).apply() }
    private val _fixFaces = mutableStateOf(sp.getBoolean("fixFaces", true))
    /** Restaura con GFPGAN las caras de las imágenes generadas (si el paquete de caras está instalado). */
    var fixFaces: Boolean get() = _fixFaces.value; set(v) { _fixFaces.value = v; sp.edit().putBoolean("fixFaces", v).apply() }
    private val _fullDec =mutableStateOf(sp.getBoolean("fullDecoder", true))
    /** VAE completo de Stable Diffusion en vez de TAESD: más detalle, algo más lento y más memoria. */
    var fullDecoder: Boolean get() = _fullDec.value; set(v) { _fullDec.value = v; sp.edit().putBoolean("fullDecoder", v).apply() }
    private val _genCount = mutableIntStateOf(sp.getInt("genCount", 1))
    var genCount: Int get() = _genCount.intValue; set(v) { _genCount.intValue = v; sp.edit().putInt("genCount", v).apply() }
    /** Último prompt y semilla (sobreviven a que Android mate el proceso). */
    var lastPrompt: String get() = sp.getString("lastPrompt", "") ?: ""; set(v) { sp.edit().putString("lastPrompt", v).apply() }
    var lastSeed: Long get() = sp.getLong("lastSeed", 0L); set(v) { sp.edit().putLong("lastSeed", v).apply() }
    /** Prompt del relleno/ampliación en el editor. */
    var fillPrompt: String get() = sp.getString("fillPrompt", "") ?: ""; set(v) { sp.edit().putString("fillPrompt", v).apply() }
    var reportedPrompts: Set<String> get() = sp.getStringSet("reported", emptySet()) ?: emptySet(); set(v) { sp.edit().putStringSet("reported", v).apply() }
    val recents: List<Int> get() = _recents.value

    fun addRecent(c: Int) {
        val l = (listOf(c) + _recents.value.filter { it != c }).take(12)
        _recents.value = l
        sp.edit().putString("recents", l.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString() }).apply()
    }

    private val _faceSel = mutableStateOf(sp.getString("faceSel", "") ?: "")
    /** Id de la cara guardada elegida para el cambio de caras ("" = ninguna). */
    var faceSel: String get() = _faceSel.value; set(v) { _faceSel.value = v; sp.edit().putString("faceSel", v).apply() }

    private val _intentChoice = mutableStateOf(sp.getString("intentChoice", "") ?: "")
    /** Destino de las fotos que llegan de otras apps (Compartir / Abrir con / Editar): "" = preguntar, "faces", "edit" o "clean". */
    var intentChoice: String get() = _intentChoice.value; set(v) { _intentChoice.value = v; sp.edit().putString("intentChoice", v).apply() }

    private val _xnnSplit = mutableStateOf(sp.getBoolean("xnnSplit", true))
    /** Con aceleración: 1 hilo en la sesión de ONNX y el resto en XNNPACK (recomendado por ONNX Runtime). Desactivarlo = el reparto anterior. */
    var xnnSplit: Boolean get() = _xnnSplit.value; set(v) { _xnnSplit.value = v; sp.edit().putBoolean("xnnSplit", v).apply() }

    private val _createFace = mutableStateOf(sp.getString("createFace", "") ?: "")
    /** Cara guardada que se pone en las imágenes de "Crear" ("" = no cambiar caras). */
    var createFace: String get() = _createFace.value; set(v) { _createFace.value = v; sp.edit().putString("createFace", v).apply() }

    /** Id del modelo elegido para [group] ("" = el de por defecto). */
    fun model(group: String): String = models[group] ?: ""
    fun setModel(group: String, id: String) { models[group] = id; sp.edit().putString("model_$group", id).apply() }
}
