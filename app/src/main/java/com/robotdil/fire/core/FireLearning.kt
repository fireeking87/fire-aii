package com.robotdil.fire.core

import com.robotdil.fire.research.Findings

/**
 * FIRE LEARNING: lo que AUREX va sabiendo.
 *  - [teach]: lo que el usuario enseña («aprende que…» o desde Memoria).
 *  - [keep]: lo que AUREX investigó en internet; queda en la biblioteca para consultarlo después sin volver a buscar.
 *
 * Es ampliar una biblioteca consultable, no entrenar ningún modelo.
 */
class FireLearning(private val knowledge: FireKnowledge) {
    suspend fun teach(title: String, content: String): Long = knowledge.addUserEntry(title, content)

    /** Guarda lo investigado (una sola vez por tema). */
    suspend fun keep(f: Findings) {
        if (f.evidence.isBlank()) return
        val title = f.query.replaceFirstChar { it.uppercase() }
        if (knowledge.all().any { it.title.equals(title, ignoreCase = true) }) return
        val from = f.refs.map { it.host }.distinct().joinToString(", ").ifEmpty { "internet" }
        knowledge.addUserEntry(title, f.evidence.lines().joinToString(" ") { it.removePrefix("- ") }.take(900), "Investigado en: $from")
    }
}
