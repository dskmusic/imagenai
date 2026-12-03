package com.dskmusic.imagenai.ai

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ModelFile(val name: String, val size: Long, val sha256: String, val url: String)

/**
 * [minRamGb]: RAM total recomendada (aviso si el móvil tiene menos). [steps]: pasos de difusión que soporta (0 = no aplica).
 * [maxSide]: lado máximo que admite (0 = libre).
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
    val groups = listOf(GEN, INPAINT, SAM)

    /** Modelo por defecto de cada función (el más ligero). */
    private val defaults = mapOf(GEN to "sdxs", INPAINT to "migan", SAM to "mobilesam")

    fun load(ctx: Context): List<ModelDef> =
        Json { ignoreUnknownKeys = true }
            .decodeFromString<CatalogFile>(ctx.assets.open("models.json").bufferedReader().use { it.readText() }).models

    fun defaultId(group: String) = defaults[group] ?: ""
}
