package com.robotdil.fire.voice

import com.robotdil.fire.core.normalizeText

data class WakeMatch(val command: String)

/**
 * Detección de la palabra de activación «Fire» sobre texto ya reconocido.
 * El reconocedor en español puede escribir «Fire» de varias formas («fair», «faire»...),
 * por eso hay alias por defecto y el usuario puede enseñarle los suyos (Configuración > Manos libres).
 */
object WakeWord {
    val defaultAliases: Set<String> = setOf("fire", "fair", "faire", "fayer", "faier", "fiar", "fiare", "fyre", "fai", "faiar")

    /** Devuelve null si la frase no empieza con la palabra de activación (se admiten hasta 2 palabras antes: «oye», «hey»...). */
    fun detect(text: String, aliases: Set<String>): WakeMatch? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val idx = words.indexOfFirst { w -> clean(w) in aliases }
        if (idx < 0 || idx > 2) return null
        val command = words.drop(idx + 1).joinToString(" ").trim()
        return WakeMatch(command)
    }

    private fun clean(w: String): String = normalizeText(w).filter { it.isLetterOrDigit() }
}
