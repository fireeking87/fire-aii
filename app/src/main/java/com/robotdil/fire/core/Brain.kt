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
    override val displayName = "Básico (sin internet ni IA)"
    override val isDemo = true

    private fun pick(vararg o: String): String = o[kotlin.random.Random.nextInt(o.size)]

    override suspend fun reply(req: BrainRequest): BrainReply {
        val n = normalizeText(req.userText)
        val tokens = tokenize(req.userText)
        fun has(vararg w: String) = w.any { n.contains(it) }
        fun word(vararg w: String) = tokens.any { it in w }
        val hour = java.time.LocalTime.now().hour

        return when {
            has("como me llamo", "cual es mi nombre", "sabes mi nombre", "quien soy") ->
                BrainReply("Eres ${Profile.PREFERRED}, de El Salvador. Tienes ${Profile.age()} años y estudiarás Desarrollo de Software en ESFE Ágape.")
            has("cuantos anos tengo", "mi edad", "cuando naci", "mi cumple") ->
                BrainReply("Tienes ${Profile.age()} años. Naciste el 29 de marzo de 2007.")
            has("mis proyectos", "que proyectos tengo", "en que proyectos") ->
                BrainReply("Tus proyectos son AUREX, SeñasSV o LESSA, y Robot D.I.L. con Fire.")
            has("que voy a estudiar", "mi carrera", "donde voy a estudiar", "donde estudio") ->
                BrainReply("Técnico en Ingeniería en Desarrollo de Software en ESFE Ágape, desde 2027.")
            has("mi computadora", "mi compu", "mi laptop") ->
                BrainReply("Una Lenovo IdeaPad 3 con Ryzen 5 3500U, 8 gigas de RAM y Fedora Linux.")
            has("mi telefono", "mi celular") -> BrainReply("Un Infinix Hot 60 Pro con Android 16.")
            has("buenos dias") -> BrainReply(if (hour < 12) "Buenos días, Luis." else "Buenos días, aunque ya no es de mañana.")
            has("buenas tardes") -> BrainReply("Buenas tardes, Luis.")
            has("buenas noches") -> BrainReply("Buenas noches, Luis. Descansa.")
            word("hola", "buenas", "hey", "saludos", "ey") -> BrainReply(pick("Hola, Luis.", "Hola. ¿Qué hacemos?", "Aquí estoy."))
            has("como estas", "que tal", "como te sientes", "como andas") ->
                BrainReply(pick("Todo en orden, Luis. ¿Y tú?", "Funcionando al cien. ¿Cómo vas tú?"))
            has("que haces", "que estas haciendo") -> BrainReply("Aquí, atento por si me necesitas.")
            has("como te llamas", "quien eres", "tu nombre") ->
                BrainReply("Soy AUREX, tu asistente personal. Sin internet me quedo en modo básico.")
            has("gracias") -> BrainReply(pick("De nada.", "Con gusto.", "Para eso estoy."))
            has("te quiero", "eres genial", "eres el mejor", "buen trabajo") -> BrainReply(pick("Gracias, Luis.", "Eso me sube la energía."))
            has("estoy triste", "me siento mal", "estoy mal", "mal dia") ->
                BrainReply("Lo siento, Luis. Aquí estoy. Cuéntame lo que quieras.")
            has("estoy aburrido", "me aburro") ->
                BrainReply("Podríamos avanzar en AUREX, o en SeñasSV. ¿Cuál te llama más?")
            has("tengo sueno", "tengo sueño") -> BrainReply("Entonces descansa. Mañana el código sigue aquí.")
            has("tengo hambre") -> BrainReply("Come algo. Con el estómago vacío no se programa bien.")
            has("chiste") -> BrainReply(
                pick(
                    "¿Por qué los programadores confunden Halloween con Navidad? Porque 31 de octubre es igual a 25 de diciembre.",
                    "Hay 10 tipos de personas: las que entienden binario y las que no.",
                    "Un SQL entra a un bar, se acerca a dos mesas y pregunta: ¿puedo unirme?",
                    "No es un bug, es una funcionalidad no documentada."
                )
            )
            has("que puedes hacer", "ayuda", "para que sirves") ->
                BrainReply("Sin internet: hora, fecha, cuentas, recordar cosas y charlas básicas. Con internet, conversar de todo y buscar.")
            req.knowledge.isNotEmpty() -> BrainReply("En mi biblioteca tengo: ${req.knowledge.first().content}")
            else -> BrainReply(pick("Eso necesita internet, Luis.", "Sin conexión no puedo con eso todavía.", "Eso lo respondo cuando vuelva el internet."))
        }
    }
}
