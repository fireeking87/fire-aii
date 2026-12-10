package com.robotdil.fire.core

data class ResearchResult(val summary: String, val sources: List<String>)

/** Fuente externa de investigación (buscador, API, etc.). Aún no hay ninguna implementada. */
interface ResearchSource {
    val name: String
    suspend fun research(query: String): ResearchResult
}

/**
 * FIRE RESEARCH: investigación mediante fuentes externas.
 *
 * ESTADO: sin fuente conectada. [run] devuelve null y el núcleo lo dice con honestidad;
 * jamás se presenta una búsqueda que no ocurrió.
 */
class FireResearch(private val source: ResearchSource? = null) {
    val isConnected: Boolean get() = source != null

    suspend fun run(query: String): ResearchResult? = source?.research(query)
}
