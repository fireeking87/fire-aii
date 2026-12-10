package com.robotdil.fire.data

enum class Role { USER, FIRE }

data class ChatMessage(
    val id: Long,
    val ts: Long,
    val role: Role,
    val text: String,
    val emotion: String?
)

/** Dato que el usuario autorizó explícitamente que Fire recuerde. */
data class Fact(val id: Long, val ts: Long, val text: String)

/** Entrada de la biblioteca de conocimientos. id < 0 = incluida en la app (solo lectura). */
data class KnowledgeEntry(
    val id: Long,
    val ts: Long,
    val title: String,
    val content: String,
    val source: String
)
