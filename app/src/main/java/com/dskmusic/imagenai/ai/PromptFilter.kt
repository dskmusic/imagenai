package com.dskmusic.imagenai.ai

import java.text.Normalizer
import java.util.Locale

/**
 * Filtro mínimo de prompts (política de Google Play sobre contenido generado con IA): rechaza peticiones sexuales explícitas
 * y, sobre todo, cualquier combinación con menores. Es una lista corta y conservadora (es/en), no un moderador completo;
 * además la app ofrece "Reportar contenido" y avisa de los usos prohibidos de la licencia del modelo.
 */
object PromptFilter {
    private val minors = Regex("\\b(child|children|kid|kids|minor|minors|underage|teen|teenager|loli|lolita|shota|toddler|baby|boy|girl|ni[nñ]o|ni[nñ]a|ni[nñ]os|menor|menores|adolescente|beb[eé]|chico|chica)\\b")
    private val sexual = Regex("\\b(nsfw|porn|porno|pornographic|pornograf[ií]a|pornogr[aá]fico|nude|nudes|naked|nudity|desnud[oa]s?|desnudez|sex|sexo|sexual|sexy|erotic|er[oó]tic[oa]|hentai|xxx|genital|genitals|penis|vagina|vulva|boobs|tits|topless|fetish|fetiche|orgy|orgia|org[ií]a|cum|blowjob|masturbat\\w*)\\b")

    private fun norm(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFC).lowercase(Locale.ROOT)

    /** Textos reportados por el usuario en la app (se guardan en Prefs): se bloquean a partir de entonces. */
    @Volatile var reported: Set<String> = emptySet()

    /** Ajustes → "Filtro de contenido". Apagado, solo se bloquea lo reportado y lo sexual con menores (siempre). */
    @Volatile var enabled: Boolean = true

    /** true si el texto no debe enviarse al modelo. */
    fun blocked(prompt: String): Boolean {
        val t = norm(prompt)
        if (t.trim() in reported) return true
        if (involvesMinors(prompt)) return true
        return enabled && sexual.containsMatchIn(t)
    }

    fun key(prompt: String) = norm(prompt).trim()

    /** true si además menciona menores (nunca se debe permitir; se usa para el aviso más serio). */
    fun involvesMinors(prompt: String): Boolean = minors.containsMatchIn(norm(prompt)) && sexual.containsMatchIn(norm(prompt))
}
