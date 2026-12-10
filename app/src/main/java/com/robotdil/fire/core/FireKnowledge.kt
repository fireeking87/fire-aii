package com.robotdil.fire.core

import com.robotdil.fire.data.FireDb
import com.robotdil.fire.data.KnowledgeEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FIRE KNOWLEDGE: biblioteca de conocimientos.
 *
 * Versión 1: búsqueda por palabras clave (NO es RAG con embeddings todavía).
 * Punto de extensión: sustituir [search] por una búsqueda vectorial manteniendo la misma firma.
 */
class FireKnowledge(private val db: FireDb) {

    /** Conocimientos incluidos (solo datos que vienen del diseño del proyecto). id negativo = solo lectura. */
    private val bundled = listOf(
        KnowledgeEntry(
            -1, 0, "Qué es Fire",
            "Fire es una mascota robótica del proyecto Robot D.I.L. Su primera versión es FIRE ANDROID 1.0, " +
                "una aplicación Android. Más adelante se conectará a un robot físico.",
            "Incluido en la app"
        ),
        KnowledgeEntry(
            -2, 0, "Diseño de Fire",
            "Fire tiene cabeza rectangular de esquinas redondeadas, carcasa negra con bordes morados, " +
                "pantalla facial negra, dos ojos ovalados morados con reflejos, boca pequeña sonriente, " +
                "dos círculos laterales morados y pequeñas alas o antenas oscuras con bordes morados.",
            "Incluido en la app"
        ),
        KnowledgeEntry(
            -3, 0, "Robot físico futuro",
            "El robot físico usará un ESP32 con USB-C, una pantalla circular GC9A01 (no es táctil), " +
                "sensores táctiles TTP223 y comunicación por Bluetooth BLE o Wi-Fi. Todavía no está implementado.",
            "Incluido en la app"
        )
    )

    private val stop = setOf(
        "que", "como", "cual", "cuales", "quien", "donde", "cuando", "por", "para", "con", "sin", "una", "uno",
        "los", "las", "del", "que", "es", "son", "eres", "soy", "me", "mi", "tu", "te", "se", "lo", "la", "el",
        "un", "de", "en", "y", "o", "a", "al", "hola", "buenas", "hey", "dime", "sobre", "algo", "sabes"
    )

    suspend fun all(): List<KnowledgeEntry> = withContext(Dispatchers.IO) { bundled + db.knowledge() }

    suspend fun addUserEntry(title: String, content: String, source: String = "Enseñado por el usuario"): Long =
        withContext(Dispatchers.IO) { db.insertKnowledge(title.trim(), content.trim(), source) }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) { if (id > 0) db.deleteKnowledge(id) }

    suspend fun search(query: String, max: Int = 3): List<KnowledgeEntry> {
        val tokens = tokenize(query).filter { it.length >= 3 && it !in stop }.toSet()
        if (tokens.isEmpty()) return emptyList()
        val needed = minOf(2, tokens.size)
        return all()
            .map { e ->
                val words = tokenize(e.title + " " + e.content).toSet()
                e to tokens.count { it in words }
            }
            .filter { it.second >= needed }
            .sortedByDescending { it.second }
            .take(max)
            .map { it.first }
    }
}
