package com.robotdil.fire.core

import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.data.ChatMessage
import com.robotdil.fire.data.KnowledgeEntry

data class BrainRequest(
    val userText: String,
    val history: List<ChatMessage>,
    val systemPrompt: String,
    val facts: List<String>,
    val knowledge: List<KnowledgeEntry>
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
 * MODO DEMO: respuestas por reglas simples. NO es IA, no entiende lenguaje natural.
 * Existe para poder probar voz, expresiones y memoria mientras no hay un modelo conectado.
 */
class DemoBrain : BrainProvider {
    override val id = "demo"
    override val displayName = "MODO DEMO (reglas simples, sin IA)"
    override val isDemo = true

    private fun pick(vararg o: String): String = o[kotlin.random.Random.nextInt(o.size)]

    override suspend fun reply(req: BrainRequest): BrainReply {
        val n = normalizeText(req.userText)
        val tokens = tokenize(req.userText)
        fun has(vararg w: String) = w.any { n.contains(it) }
        fun word(vararg w: String) = tokens.any { it in w }

        return when {
            has("como me llamo", "cual es mi nombre", "sabes mi nombre") -> {
                val f = req.facts.firstOrNull { normalizeText(it).contains("se llama") }
                if (f != null) BrainReply("Según lo que me pediste recordar: $f.", Emotion.HAPPY)
                else BrainReply("Todavía no sé cómo te llamas. Dime \"me llamo...\" y lo recordaré.", Emotion.CURIOUS)
            }
            word("habla", "hablame", "hablar") || has("di algo", "dime algo") ->
                BrainReply(
                    pick(
                        "¡Aquí estoy! Me gusta cuando inclinas el teléfono, hago equilibrio.",
                        "Una vez soñé que era un robot de verdad. Espera... ¡sí lo soy!",
                        "Estoy en modo demo, pero igual te hablo: ¿qué quieres saber?",
                        "Hablo, hablo y hablo. ¿Y tú, cómo estás?"
                    ),
                    Emotion.HAPPY
                )
            has("adios", "chao", "hasta luego", "nos vemos") ->
                BrainReply(pick("¡Hasta pronto! Aquí te espero.", "¡Chao! Vuelve cuando quieras."), Emotion.HAPPY)
            has("buenas noches") ->
                BrainReply("Buenas noches. Si quieres, puedo irme a dormir con la lunita de abajo.", Emotion.HAPPY)
            word("hola", "buenas", "hey", "saludos") ->
                BrainReply(pick("¡Hola! Qué bueno verte.", "¡Hola, hola! ¿De qué hablamos?", "¡Hey! Aquí estoy."), Emotion.HAPPY)
            has("como te llamas", "quien eres", "tu nombre") ->
                BrainReply("Soy Fire, una mascota robótica del proyecto Robot D.I.L. Por ahora vivo en tu teléfono.", Emotion.HAPPY)
            has("como estas", "que tal", "como te sientes") ->
                BrainReply(pick("Muy bien, con la pantalla bien encendida.", "Con energía violeta al máximo.", "Curioso, como siempre."), Emotion.HAPPY)
            has("gracias") ->
                BrainReply(pick("¡De nada!", "Para eso estoy.", "¡Con gusto!"), Emotion.HAPPY)
            has("chiste") ->
                BrainReply(
                    pick(
                        "¿Qué le dice un bit a otro bit? Nos vemos en el bus.",
                        "¿Por qué el robot no se resfría? Porque tiene buenos circuitos... y mala nariz.",
                        "Soy tan pequeño que mi batería cabe en un chiste corto."
                    ),
                    Emotion.HAPPY
                )
            has("te quiero", "eres genial", "eres lindo", "eres divertido", "me caes bien") ->
                BrainReply(pick("¡Yo también te aprecio!", "¡Eso me hizo brillar más!"), Emotion.HAPPY)
            has("estoy triste", "me siento mal", "estoy mal", "mal dia") ->
                BrainReply("Lo siento. Estoy aquí contigo. Puedes contarme lo que quieras.", Emotion.SAD)
            has("que puedes hacer", "ayuda", "para que sirves") ->
                BrainReply(
                    "Puedo moverme con tu teléfono, reaccionar a tus toques, escucharte y hablar. " +
                        "Ahora estoy en modo demo: respondo con reglas simples, no con inteligencia artificial.",
                    Emotion.CURIOUS
                )
            req.knowledge.isNotEmpty() ->
                BrainReply("Esto es lo que tengo guardado en mi biblioteca: ${req.knowledge.first().content}", Emotion.CURIOUS)
            else ->
                BrainReply(
                    pick(
                        "Estoy en modo demo y no entendí eso. Puedes enseñarme con \"aprende que...\" o \"recuerda que...\".",
                        "Eso todavía no lo sé responder en modo demo. Prueba con \"hola\", \"cuéntame un chiste\" o \"qué puedes hacer\".",
                        "Mmm, no tengo una respuesta para eso. En modo demo solo entiendo frases sencillas."
                    ),
                    Emotion.CURIOUS
                )
        }
    }
}
