package com.robotdil.fire.core

import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.behavior.FirePersonality
import com.robotdil.fire.data.SettingsData
import kotlinx.coroutines.CancellationException

/**
 * FIRE CORE: procesamiento de conversaciones.
 * Orden: comandos de memoria/biblioteca/investigación -> contexto (memoria + conocimiento) -> cerebro activo.
 */
class FireCore(
    private val memory: FireMemory,
    private val knowledge: FireKnowledge,
    private val learning: FireLearning,
    private val research: FireResearch,
    private val settings: () -> SettingsData
) {
    private val demo = DemoBrain()

    /** Aquí se registran los cerebros disponibles. Añade el tuyo con otro `id`. */
    fun activeBrain(): BrainProvider {
        val s = settings()
        return when (s.brainId) {
            "openai" -> OpenAiCompatibleBrain(s.apiUrl, s.apiKey, s.apiModel)
            else -> demo
        }
    }

    suspend fun process(userText: String): BrainReply {
        handleCommand(userText)?.let { return it }

        val req = BrainRequest(
            userText = userText,
            history = memory.history(8),
            systemPrompt = FirePersonality.systemPrompt,
            facts = memory.facts().map { it.text },
            knowledge = knowledge.search(userText)
        )
        return try {
            activeBrain().reply(req)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fallback = demo.reply(req)
            BrainReply(
                "No pude usar el modelo configurado (${e.message ?: e.javaClass.simpleName}). " +
                    "Respondo en modo demo: ${fallback.text}",
                Emotion.SAD
            )
        }
    }

    private val reRemember = Regex("^\\s*(?:fire[,:]?\\s*)?recuerda que\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reLearn = Regex("^\\s*(?:fire[,:]?\\s*)?(?:aprende|apréndete) que\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reName = Regex("^\\s*(?:me llamo|mi nombre es)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reForgetAll = Regex("^\\s*(?:fire[,:]?\\s*)?olvida todo\\s*[.!]?\\s*$", RegexOption.IGNORE_CASE)
    private val reForget = Regex("^\\s*(?:fire[,:]?\\s*)?olvida que\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reResearch = Regex("^\\s*(?:fire[,:]?\\s*)?(?:investiga|busca información sobre)\\s+(.+)$", RegexOption.IGNORE_CASE)

    private suspend fun handleCommand(text: String): BrainReply? {
        val t = text.trim()
        val n = normalizeText(t)

        reRemember.find(t)?.let {
            val fact = it.groupValues[1].trim().trimEnd('.', '!')
            memory.remember(fact)
            return BrainReply("Listo, lo recordaré: $fact.", Emotion.HAPPY)
        }
        reName.find(t)?.let {
            val name = it.groupValues[1].trim().trimEnd('.', '!')
            memory.forgetMatching("se llama")
            memory.remember("El usuario se llama $name")
            return BrainReply("¡Mucho gusto, $name! Lo recordaré.", Emotion.HAPPY)
        }
        reLearn.find(t)?.let {
            val content = it.groupValues[1].trim().trimEnd('.', '!')
            val title = if (content.length > 40) content.take(40) + "…" else content
            learning.teach(title, content)
            return BrainReply(
                "Anotado en mi biblioteca. Ojo: no me entreno con esto; solo lo consulto cuando hablamos del tema.",
                Emotion.CURIOUS
            )
        }
        if (reForgetAll.matches(t)) {
            memory.forgetAll()
            return BrainReply("Hecho, olvidé todos los datos que me pediste recordar.", Emotion.SAD)
        }
        reForget.find(t)?.let {
            val count = memory.forgetMatching(it.groupValues[1])
            return if (count > 0) BrainReply("Olvidado ($count dato(s)).", Emotion.SAD)
            else BrainReply("No encontré nada guardado sobre eso.", Emotion.CURIOUS)
        }
        if (n.contains("que recuerdas") || n.contains("que sabes de mi")) {
            val facts = memory.facts()
            return if (facts.isEmpty()) BrainReply("Todavía no me pediste recordar nada.", Emotion.CURIOUS)
            else BrainReply("Recuerdo esto: " + facts.joinToString("; ") { it.text } + ".", Emotion.HAPPY)
        }
        reResearch.find(t)?.let {
            val result = research.run(it.groupValues[1].trim())
            return if (result == null) {
                BrainReply(
                    "Mi módulo de investigación todavía no está conectado a ninguna fuente externa, " +
                        "así que no puedo investigar eso. Prefiero no inventar una respuesta.",
                    Emotion.CURIOUS
                )
            } else {
                BrainReply(result.summary + " Fuentes: " + result.sources.joinToString(", "), Emotion.CURIOUS)
            }
        }
        return null
    }
}
