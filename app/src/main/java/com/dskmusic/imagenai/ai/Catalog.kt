package com.dskmusic.imagenai.ai

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
/** [mirrors]: copias alternativas (p. ej. en las Releases del repo) por si la fuente original ya no está disponible. */
data class ModelFile(val name: String, val size: Long, val sha256: String, val url: String, val mirrors: List<String> = emptyList())

/**
 * [minRamGb]: RAM total recomendada (aviso si el móvil tiene menos). [steps]: pasos de difusión que soporta (0 = no aplica).
 * [maxSide]: lado máximo que admite (0 = libre). Solo difusión: [kind] "euler1" (1 paso, p. ej. SDXS, SD-Turbo) o "lcm" (varios pasos);
 * [guidance] y [condDim]: guidance embebida del LCM (entrada timestep_cond); [embedDim]: ancho del embedding de texto (768 CLIP-L, 1024 OpenCLIP-H);
 * [padId]: id de relleno del tokenizador (49407 en SD 1.x, 0 en SD 2.x).
 */
@Serializable
data class ModelDef(
    val id: String,
    val group: String,
    val tier: String,
    val name: String,
    val license: String,
    val files: List<ModelFile>,
    val minRamGb: Int = 0,
    val steps: Int = 0,
    val maxSide: Int = 0,
    val kind: String = "euler1",
    val guidance: Float = 8f,
    val condDim: Int = 0,
    val embedDim: Int = 768,
    val padId: Int = 49407,
) {
    val totalSize: Long get() = files.sumOf { it.size }
}

@Serializable
private data class CatalogFile(val models: List<ModelDef>)

/** Catálogo de modelos: datos en assets/models.json (añadir o cambiar un modelo no toca la lógica). */
object Catalog {
    /** Generación de imágenes (texto → imagen y relleno con prompt): texto + UNet + VAE decoder + VAE encoder. */
    const val GEN = "gen"
    /** Relleno sin prompt (MI-GAN ligero / LaMa calidad). */
    const val INPAINT = "inpaint"
    const val SAM = "sam"
    /** Quitar fondo (U²-Netp ligero / IS-Net calidad), detección de texto y de objetos (sección "Borrar y recortar"). */
    const val BG = "bg"
    const val TEXT = "text"
    const val OBJECTS = "objects"
    /** Cambio de caras: detector, identidad, intercambiador y restauración (un solo paquete). */
    const val FACES = "faces"
    /** Ampliar el prompt con un modelo de texto pequeño (MagicPrompt). */
    const val PROMPT = "prompt"
    val groups = listOf(GEN, INPAINT, SAM, BG, TEXT, OBJECTS, FACES, PROMPT)

    /** Modelo por defecto de cada función (el más ligero). */
    private val defaults = mapOf(GEN to "sdxs-fp16", INPAINT to "migan", SAM to "mobilesam", FACES to "faceswap", PROMPT to "magicprompt", BG to "u2netp", TEXT to "ppocr_det", OBJECTS to "yolox_nano")

    fun load(ctx: Context): List<ModelDef> =
        Json { ignoreUnknownKeys = true }
            .decodeFromString<CatalogFile>(ctx.assets.open("models.json").bufferedReader().use { it.readText() }).models

    fun defaultId(group: String) = defaults[group] ?: ""
}
