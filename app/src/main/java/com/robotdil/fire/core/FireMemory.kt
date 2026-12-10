package com.robotdil.fire.core

import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.data.ChatMessage
import com.robotdil.fire.data.Fact
import com.robotdil.fire.data.FireDb
import com.robotdil.fire.data.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FIRE MEMORY: memoria persistente local.
 *  - Historial de conversaciones (para contexto).
 *  - Datos autorizados: solo se guarda lo que el usuario pide explícitamente ("recuerda que...").
 *
 * Importante: guardar texto NO es aprendizaje neuronal. Es memoria que se le entrega al cerebro como contexto.
 */
class FireMemory(private val db: FireDb) {

    suspend fun saveMessage(role: Role, text: String, emotion: Emotion? = null) = withContext(Dispatchers.IO) {
        db.insertMessage(role, text, emotion?.name)
    }

    suspend fun history(limit: Int): List<ChatMessage> = withContext(Dispatchers.IO) { db.messages(limit) }

    suspend fun clearMessages() = withContext(Dispatchers.IO) { db.clearMessages() }

    suspend fun facts(): List<Fact> = withContext(Dispatchers.IO) { db.facts() }

    suspend fun remember(text: String) = withContext(Dispatchers.IO) { db.insertFact(text.trim()) }

    suspend fun forget(id: Long) = withContext(Dispatchers.IO) { db.deleteFact(id) }

    suspend fun forgetAll() = withContext(Dispatchers.IO) { db.clearFacts() }

    /** Borra los datos cuyo texto contiene [query] (sin acentos ni mayúsculas). Devuelve cuántos borró. */
    suspend fun forgetMatching(query: String): Int = withContext(Dispatchers.IO) {
        val q = normalizeText(query).trim()
        if (q.isEmpty()) return@withContext 0
        val targets = db.facts().filter { normalizeText(it.text).contains(q) }
        targets.forEach { db.deleteFact(it.id) }
        targets.size
    }
}
