package com.robotdil.fire.voice

import com.robotdil.fire.core.normalizeText

data class WakeMatch(val command: String)

/**
 * Detección de la palabra de activación «Aurex» sobre texto ya reconocido (reconocimiento local, sin internet).
 * El reconocedor en español puede escribirla de otras formas, por eso hay alias por defecto,
 * se aceptan dos palabras pegadas («au rex») y el usuario puede enseñarle las suyas (entrenamiento al abrir).
 */
object WakeWord {
    val defaultAliases: Set<String> = setOf(
        "aurex", "aurek", "aureks", "aurecs", "aurex", "orex", "oreks", "orecs", "aurejs", "auerex", "aurekz"
    )

    /** Devuelve null si la frase no empieza con la palabra de activación (se admiten hasta 2 palabras antes: «oye», «hey»...). */
    fun detect(text: String, aliases: Set<String>): WakeMatch? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (idx in 0..minOf(2, words.size - 1)) {
            if (clean(words[idx]) in aliases) return WakeMatch(words.drop(idx + 1).joinToString(" ").trim())
            if (idx + 1 < words.size && (clean(words[idx]) + clean(words[idx + 1])) in aliases) {
                return WakeMatch(words.drop(idx + 2).joinToString(" ").trim())
            }
        }
        return null
    }

    private fun clean(w: String): String = normalizeText(w).filter { it.isLetterOrDigit() }
}
