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
    private val settings: () -> SettingsData,
    private val online: () -> Boolean = { true },
    private val tools: Tools? = null,
    private val spotify: com.robotdil.fire.services.SpotifyService? = null,
    private val gmail: com.robotdil.fire.services.GmailService? = null
) {
    private val demo = DemoBrain()

    /** Aquí se registran los cerebros disponibles. Añade el tuyo con otro `id`. */
    fun activeBrain(): BrainProvider {
        val s = settings()
        return when (s.brainId) {
            "gemini" -> OpenAiCompatibleBrain(
                "https://generativelanguage.googleapis.com/v1beta/openai/", s.geminiKey, s.geminiModel, "Gemini"
            )
            "groq" -> OpenAiCompatibleBrain("https://api.groq.com/openai/v1", s.apiKey, s.apiModel, "Groq")
            "openai" -> OpenAiCompatibleBrain(s.apiUrl, s.apiKey, s.apiModel, "API propia")
            else -> demo
        }
    }

    /** Prueba rápida del cerebro configurado: devuelve la respuesta o el error tal cual. */
    suspend fun test(): String = try {
        val b = activeBrain()
        if (b.isDemo) "No hay ningún modelo seleccionado."
        else "${b.displayName}: " + b.reply(
            BrainRequest("Responde solo: funciono.", emptyList(), FirePersonality.systemPrompt, emptyList(), emptyList())
        ).text
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Falló: ${e.message ?: e.javaClass.simpleName}"
    }

    suspend fun process(userText: String): BrainReply {
        val r = processInner(userText)
        return if (tools != null && tagRe.containsMatchIn(r.text)) r.copy(text = tools.runTags(r.text)) else r
    }

    private val tagRe = Regex("\\[(ALARMA|TEMPORIZADOR|EVENTO|CORREO):", RegexOption.IGNORE_CASE)

    private val musicRe = Regex("^(?:pon|ponme|pone|reproduce|reproduceme|toca)\\s+(?:la cancion |el album |musica de |algo de |musica |una cancion de )?(.+?)(?:\\s+en spotify)?$")
    private val notMusic = Regex("^(?:alarma|temporizador|recordatorio|evento|cronometro|reunion|correo|el despertador|un temporizador|una alarma)")

    /** Acciones locales rápidas (sin pasar por el modelo): música y calendario. */
    private suspend fun localAction(t: Tools, text: String): String? {
        val n = normalizeText(text).trim().trim('.', '!', '?', ',')
        when (n) {
            "pausa", "pausar", "pausa la musica", "pausa la cancion", "para la musica", "detener la musica", "quita la musica" ->
                return t.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
            "reanuda", "reanudar", "continua", "continua la musica", "sigue la musica", "reanuda la musica",
            "pon musica", "reproduce musica", "pon algo de musica", "musica" ->
                return t.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
            "siguiente", "siguiente cancion", "pon la siguiente", "salta", "cambia la cancion" ->
                return t.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
            "anterior", "cancion anterior", "la anterior" -> return t.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
        if (Regex("que tengo (?:para )?(hoy|manana)|tengo algo (hoy|manana)|mi agenda|mi calendario|que eventos tengo|que hay en mi agenda").containsMatchIn(n)) {
            return t.agenda(if (n.contains("manana")) 1 else 0)
        }
        val sp = spotify?.takeIf { it.connected }
        if (sp != null && Regex("^(?:que suena|que cancion es esta|que estoy escuchando|como se llama esta cancion)").containsMatchIn(n)) {
            return sp.nowPlaying()
        }
        val gm = gmail
        if (gm != null) {
            val off = "Gmail no está conectado, señor. Se conecta en Ajustes."
            if (Regex("correos? (?:nuevos?|sin leer|pendientes?)|tengo (?:algun )?(?:correo|mail)|mis correos|revisa (?:mi )?(?:correo|bandeja)|bandeja de entrada|que correos tengo").containsMatchIn(n)) {
                return if (gm.connected) gm.unread() else off
            }
            if (Regex("ultimo (?:correo|mail)|lee (?:mi |el )?(?:ultimo )?correo").containsMatchIn(n)) {
                return if (gm.connected) gm.latest() else off
            }
        }
        musicRe.find(n)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotEmpty() && !notMusic.containsMatchIn(q)) return if (sp != null) sp.play(q) else t.playMusic(q)
        }
        return null
    }

    private suspend fun processInner(userText: String): BrainReply {
        handleCommand(userText)?.let { return it }
        tools?.let { t -> localAction(t, userText)?.let { return BrainReply(it) } }
        Basics.answer(userText)?.let { return BrainReply(it) }

        val base = BrainRequest(
            userText = userText,
            history = memory.history(8),
            systemPrompt = FirePersonality.systemPrompt,
            facts = memory.facts().map { it.text },
            knowledge = knowledge.search(userText)
        )
        // Sin internet, el cerebro en línea se cambia solo al básico (charlas sencillas); con internet vuelve a Gemini.
        val configured = activeBrain()
        val brain = if (!configured.isDemo && !online()) demo else configured
        val offline = configured !== brain

        // Clima: Open-Meteo directo (rápido y real), sin pasar por el modelo.
        if (Weather.isWeather(userText)) {
            if (!online()) return BrainReply("No tengo internet para ver el clima, señor.")
            val city = Weather.cityIn(userText)
                ?: memory.facts().firstOrNull { it.text.contains("vive en") }?.text?.substringAfter("vive en")?.trim()
                ?: return BrainReply("¿De qué ciudad, señor? Dígame «vivo en…» y la recordaré.")
            return try {
                BrainReply(Weather.report(city))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BrainReply("No pude consultar el clima: ${e.message ?: e.javaClass.simpleName}.")
            }
        }

        // Búsqueda pedida explícitamente: «busca…», «investiga…».
        reResearch.find(userText.trim())?.let { m ->
            if (offline || !online()) return BrainReply("No tengo internet para buscar eso ahora, señor.")
            return answerWithWeb(brain, base, m.groupValues[1].trim())
        }

        // Preguntas que claramente necesitan datos de hoy: se busca de una vez, sin la vuelta extra del modelo.
        if (!brain.isDemo && reLive2.containsMatchIn(normalizeText(userText))) return answerWithWeb(brain, base, userText)

        return try {
            val first = brain.reply(base)
            // El modelo decide si necesita internet respondiendo [BUSCAR: consulta].
            val ask = reSearchTag.find(first.text)
            if (ask != null && !brain.isDemo) answerWithWeb(brain, base, ask.groupValues[1].trim()) else first
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Falla de red (sin conexión, tiempo agotado): charla básica. Falla del servicio (clave, cuota): se dice.
            val net = e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.net.ConnectException ||
                (e is java.io.IOException && e.message?.startsWith("HTTP") != true)
            if (net) demo.reply(base) else BrainReply("No pude usar el modelo: ${e.message ?: e.javaClass.simpleName}.")
        }
    }

    private suspend fun answerWithWeb(brain: BrainProvider, base: BrainRequest, query: String): BrainReply {
        val result = try {
            research.run(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return BrainReply("No pude buscar en internet: ${e.message ?: e.javaClass.simpleName}.")
        } ?: return BrainReply("Mi búsqueda en internet no está conectada.")
        if (brain.isDemo) {
            return BrainReply(plain(result.summary.lines().first()))
        }
        return try {
            val r = brain.reply(base.copy(web = result.summary))
            if (reSearchTag.containsMatchIn(r.text)) {
                BrainReply(plain(result.summary.lines().first()))
            } else r
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BrainReply("Encontré esto pero no pude redactarlo con el modelo (${e.message ?: e.javaClass.simpleName}): " +
                plain(result.summary.lines().first()))
        }
    }

    /** Quita el prefijo «Wikipedia…», el «(fuente: …)» y el guion: solo el dato. */
    private fun plain(line: String) = line.removePrefix("- ")
        .replace(Regex("\\(fuente:[^)]*\\)"), "")
        .replace(Regex("^Wikipedia, «[^»]*»:\\s*"), "")
        .trim()

    private val reLive2 = Regex("noticias|precio (?:del|de la|de)|cotizacion|dolar|bitcoin|quien gano|resultado de|ultimas|que paso")
    private val reSearchTag = Regex("^\\s*\\[BUSCAR:\\s*(.+?)]", RegexOption.IGNORE_CASE)

    private val reRemember = Regex("^\\s*(?:fire[,:]?\\s*)?recuerda que\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reLearn = Regex("^\\s*(?:fire[,:]?\\s*)?(?:aprende|apréndete) que\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reName = Regex("^\\s*(?:me llamo|mi nombre es)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reForgetAll = Regex("^\\s*(?:fire[,:]?\\s*)?olvida todo\\s*[.!]?\\s*$", RegexOption.IGNORE_CASE)
    private val reForget = Regex("^\\s*(?:fire[,:]?\\s*)?olvida que\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reResearch = Regex("^\\s*(?:aurex[,:]?\\s*)?(?:investiga|busca en internet|busca información sobre|busca)\\s+(.+)$", RegexOption.IGNORE_CASE)

    private val reLive = Regex("^\\s*vivo en\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reFrom = Regex("^\\s*soy de\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val reAge = Regex("^\\s*tengo\\s+(\\d{1,3})\\s+anos?\\s*$", RegexOption.IGNORE_CASE)

    private suspend fun handleCommand(text: String): BrainReply? {
        val t = text.trim()
        val n = normalizeText(t)

        reLive.find(t)?.let {
            val v = it.groupValues[1].trim().trimEnd('.', '!')
            memory.forgetMatching("vive en"); memory.remember("El usuario vive en $v")
            return BrainReply("Anotado: vives en $v.")
        }
        reFrom.find(t)?.let {
            val v = it.groupValues[1].trim().trimEnd('.', '!')
            memory.forgetMatching("es de "); memory.remember("El usuario es de $v")
            return BrainReply("Anotado: eres de $v.")
        }
        reAge.find(normalizeText(t))?.let {
            memory.forgetMatching("usuario tiene"); memory.remember("El usuario tiene ${it.groupValues[1]} años")
            return BrainReply("Anotado: tienes ${it.groupValues[1]} años.")
        }
        if (n.contains("quien soy") || n.contains("sabes quien soy")) {
            val facts = memory.facts()
            return if (facts.isEmpty()) BrainReply("Aún no sé nada de ti. Dime «me llamo…» y lo que quieras que recuerde.")
            else BrainReply("Esto es lo que sé de ti: " + facts.joinToString("; ") { it.text.removePrefix("El usuario ") } + ".")
        }

        reRemember.find(t)?.let {
            val fact = it.groupValues[1].trim().trimEnd('.', '!')
            memory.remember(fact)
            return BrainReply("Listo, lo recordaré: $fact.", Emotion.HAPPY)
        }
        reName.find(t)?.let {
            val name = it.groupValues[1].trim().trimEnd('.', '!')
            memory.forgetMatching("se llama")
            memory.remember("El usuario se llama $name")
            return BrainReply("Mucho gusto, $name. Lo recordaré.")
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
        return null
    }
}
