package com.robotdil.fire.core

/**
 * FIRE LEARNING: incorporación CONTROLADA de conocimientos.
 *
 * Qué hace: añade a la biblioteca solo lo que el usuario enseña explícitamente
 * ("aprende que ..." o desde la pantalla de Memoria > Biblioteca). Nada se añade solo.
 *
 * Qué NO hace: no entrena ni ajusta ningún modelo. Esto es ampliar una biblioteca consultable,
 * no aprendizaje neuronal. Cuando exista un pipeline de ajuste fino / RAG propio, se conectará aquí.
 */
class FireLearning(private val knowledge: FireKnowledge) {
    suspend fun teach(title: String, content: String): Long = knowledge.addUserEntry(title, content)
}
