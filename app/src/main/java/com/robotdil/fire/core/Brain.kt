package com.robotdil.fire.core

import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.data.ChatMessage
import com.robotdil.fire.data.KnowledgeEntry

data class BrainRequest(
    val userText: String,
    val history: List<ChatMessage>,
    val systemPrompt: String,
    val facts: List<String>,
    val knowledge: List<KnowledgeEntry>,
    /** Resultados de una búsqueda en internet ya hecha (con su fuente), o vacío. */
    val web: String = ""
)

data class BrainReply(val text: String, val emotion: Emotion? = null)

/**
 * Interfaz intercambiable del "cerebro". Para conectar otro modelo basta con implementarla
 * y registrarla en [FireCore.activeBrain]:
 *  - Modelo local (llama.cpp, MediaPipe LLM, ONNX...).
 *  - Modelo por API.
 *  - RAG propio: usar [BrainRequest.knowledge].
 *  - Modelo propio entrenado/adaptado.
 */
interface BrainProvider {
    val id: String
    val displayName: String

    /** true = no es inteligencia artificial real; la interfaz debe mostrarlo. */
    val isDemo: Boolean

    suspend fun reply(req: BrainRequest): BrainReply
}

/**
 * SIN MODELO (modo básico): NO es inteligencia artificial. Solo responde saludos, identidad y lo que hay en memoria.
 * La hora, la fecha y las cuentas las resuelve [Basics] antes de llegar aquí.
 * Para conversar de verdad hay que conectar un modelo (Gemini, Groq u otro) en Ajustes.
 */
class DemoBrain : BrainProvider {
    override val id = "demo"
    override val displayName = "Sin modelo (básico, sin IA)"
    override val isDemo = true

    private fun pick(vararg o: String): String = o[kotlin.random.Random.nextInt(o.size)]

    override suspend fun reply(req: BrainRequest): BrainReply {
        val n = normalizeText(req.userText)
        val tokens = tokenize(req.userText)
        fun has(vararg w: String) = w.any { n.contains(it) }
        fun word(vararg w: String) = tokens.any { it in w }

        return when {
            has("como me llamo", "cual es mi nombre", "sabes mi nombre", "quien soy") -> {
                val f = req.facts.firstOrNull { normalizeText(it).contains("se llama") }
                if (f != null) BrainReply("Sí. ${f.replace("El usuario", "Tú")}.")
                else BrainReply("Todavía no sé cómo te llamas. Dime «me llamo…» y lo recordaré.")
            }
            word("hola", "buenas", "hey", "saludos") -> BrainReply(pick("Hola. Aquí estoy.", "Hola, ¿en qué te ayudo?"))
            has("como te llamas", "quien eres", "tu nombre") ->
                BrainReply("Soy AUREX, tu asistente personal. Ahora mismo sin un modelo conectado soy muy limitado.")
            has("gracias") -> BrainReply(pick("De nada.", "Con gusto."))
            has("que puedes hacer", "ayuda", "para que sirves") ->
                BrainReply(
                    "Sin modelo: te digo la hora, la fecha, hago cuentas, y recuerdo lo que me pidas. " +
                        "Conecta Gemini o Groq en Ajustes para conversar de todo."
                )
            req.knowledge.isNotEmpty() -> BrainReply("En mi biblioteca tengo: ${req.knowledge.first().content}")
            else -> BrainReply(
                "Eso necesita un modelo de IA y no hay ninguno conectado. Ponle una clave de Gemini o Groq en Ajustes."
            )
        }
    }
}
