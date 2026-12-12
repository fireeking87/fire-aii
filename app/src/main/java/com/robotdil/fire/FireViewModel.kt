package com.robotdil.fire

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.robotdil.fire.behavior.FireMode
import com.robotdil.fire.behavior.FireUiState
import com.robotdil.fire.core.BrainReply
import com.robotdil.fire.core.FireCore
import com.robotdil.fire.core.FireKnowledge
import com.robotdil.fire.core.FireLearning
import com.robotdil.fire.core.FireMemory
import com.robotdil.fire.core.FireResearch
import com.robotdil.fire.core.WebResearch
import com.robotdil.fire.core.normalizeText
import com.robotdil.fire.core.tokenize
import com.robotdil.fire.data.ChatMessage
import com.robotdil.fire.data.Fact
import com.robotdil.fire.data.FireDb
import com.robotdil.fire.data.FireSettings
import com.robotdil.fire.data.KnowledgeEntry
import com.robotdil.fire.data.Role
import com.robotdil.fire.data.SettingsData
import com.robotdil.fire.voice.ClapDetector
import com.robotdil.fire.voice.HandsFreeEar
import com.robotdil.fire.voice.NaturalVoice
import com.robotdil.fire.voice.Transcriber
import com.robotdil.fire.voice.VoiceController
import com.robotdil.fire.voice.WakeWord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motor de AUREX (el nombre de clase se conserva por compatibilidad): orquesta oído, conversación, voz,
 * memoria y cerebro. NO es un ViewModel de Android: vive en [FireApplication] para seguir funcionando
 * con la pantalla cerrada (servicio de escucha). La UI solo observa [ui] y llama a sus funciones públicas.
 *
 * Conversación: «Aurex» abre una ventana de [CONVERSATION_MS] en la que se habla sin repetir el nombre
 * (como el modo de voz de ChatGPT). «Desactívate» lo duerme: en reposo solo reacciona a su nombre.
 */
class FireViewModel(private val app: Application) {

    private val viewModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    // ---- Módulos ----
    private val settingsStore = FireSettings(app)
    private val db = FireDb(app)
    private val memory = FireMemory(db)
    private val knowledge = FireKnowledge(db)
    private val learning = FireLearning(knowledge)
    private val research = FireResearch(WebResearch())
    val core = FireCore(memory, knowledge, learning, research, { settingsStore.state.value }, { isOnline() })

    /** true si el teléfono tiene internet que funciona ahora mismo. */
    fun isOnline(): Boolean = try {
        val cm = app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (e: Exception) {
        true
    }

    val settings: StateFlow<SettingsData> = settingsStore.state

    // ---- Estado observable ----
    private val _ui = MutableStateFlow(FireUiState())
    val ui: StateFlow<FireUiState> = _ui.asStateFlow()

    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val facts = MutableStateFlow<List<Fact>>(emptyList())
    val library = MutableStateFlow<List<KnowledgeEntry>>(emptyList())

    /** Últimas frases que el oído entendió (para ver cómo escribe el reconocedor el nombre). */
    val heard = MutableStateFlow<List<String>>(emptyList())

    /** true mientras la pantalla de la app está abierta (el orbe flotante solo se muestra cuando es false). */
    val inForeground = MutableStateFlow(false)

    /** La actividad principal se registra aquí para poder cerrarla por voz («Aurex cierra»). */
    /** El usuario quitó el orbe flotante deslizándolo hacia abajo; vuelve a salir cuando AUREX se active de nuevo. */
    val orbDismissed = MutableStateFlow(false)

    fun dismissOrb() {
        orbDismissed.value = true
    }

    @Volatile var closeUi: (() -> Unit)? = null

    /** Resultado de la última prueba de cerebro / voz (se muestra en Ajustes). */
    val testResult = MutableStateFlow("")

    /** Último error de la voz natural (se muestra en Ajustes > Voz para poder leerlo con calma). */
    val voiceError = MutableStateFlow("")

    // ---- Voz ----
    private var pendingSpeech = ""
    private var naturalBlockedUntil = 0L
    private var sleepAfterSpeech = false
    private var ignoreUntil = 0L
    private var closed = false
    private val clap = ClapDetector(
        onState = { msg -> mainHandler.post { if (closed) mutate { it.copy(hfStatus = "Cerrado · $msg") } } },
        onDouble = { mainHandler.post { onDoubleClap() } }
    )

    private val voice = VoiceController(app, object : VoiceController.Callbacks {
        override fun onListening() = Unit
        override fun onRms(level: Float) = Unit
        override fun onPartial(text: String) = Unit
        override fun onResult(text: String) = Unit
        override fun onRecognitionError(message: String) = Unit
        override fun onSpeakStart() = speechStarted()
        override fun onSpeakDone() = speechDone()
    })

    private val natural = NaturalVoice(object : NaturalVoice.Callbacks {
        override fun onStart() = speechStarted()
        override fun onDone() = speechDone()
        override fun onFail(message: String) {
            naturalBlockedUntil = SystemClock.elapsedRealtime() + 90_000
            showNotice("Voz natural no disponible ($message). Uso la voz del teléfono.")
            voiceError.value = message
            if (!systemSpeak(pendingSpeech)) speechDone(force = true)
        }
    })

    // ---- Oído ----
    private val ear = HandsFreeEar(app, object : HandsFreeEar.Callbacks {
        override fun onStatus(status: HandsFreeEar.Status, detail: String) {
            val text = when (status) {
                HandsFreeEar.Status.LOADING -> "Preparando el oído…"
                HandsFreeEar.Status.LISTENING -> "Di «Aurex»"
                HandsFreeEar.Status.ERROR -> "El oído tiene un problema"
                HandsFreeEar.Status.STOPPED -> ""
            }
            mutate { it.copy(hfStatus = text, hfDetail = if (status == HandsFreeEar.Status.ERROR) detail else "") }
            if (status == HandsFreeEar.Status.LISTENING) onEarReady()
        }

        override fun onPartial(text: String) = onHeardPartial(text)
        override fun onFinal(text: String, pcm: ByteArray?) = onHeard(text, pcm)
    })

    // ---- Estado interno ----
    private var foreground = false
    private var hfActive = false
    private var conversationUntil = 0L
    private var animCounter = 0
    private var training = false
    private var sttJob: Job? = null
    private var lastSpoken: Set<String> = emptySet()
    private var lastSpeechEnd = 0L
    private var lastGreeting = ""
    private val captures = ArrayList<String>()
    private var bubbleJob: Job? = null
    private var noticeJob: Job? = null
    private var processJob: Job? = null
    private var listenJob: Job? = null
    private var resumeJob: Job? = null
    private var trainingJob: Job? = null

    init {
        voice.init()
        refreshAll()
    }

    // ---------- Ciclo de vida de la pantalla ----------

    fun onAppResumed() {
        foreground = true
        inForeground.value = true
        ensureHandsFreeService()
        // Abrir la app es querer hablar: si el oído ya está activo, la conversación queda abierta sin ruido.
        if (hfActive && _ui.value.mode == FireMode.SLEEPING) setMode(FireMode.AWAKE)
        if (hfActive && _ui.value.mode == FireMode.AWAKE) openWindow()
    }

    fun onAppPaused() {
        foreground = false
        inForeground.value = false
        if (!hfActive) {
            stopSpeech()
            val m = _ui.value.mode
            if (m == FireMode.LISTENING || m == FireMode.SPEAKING) setMode(FireMode.AWAKE)
        }
    }

    fun shutdown() {
        ear.stop()
        stopSpeech()
        voice.release()
        db.close()
    }

    // ---------- Oído manos libres ----------

    fun ensureHandsFreeService() {
        if (!settingsStore.state.value.handsFree) return
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (FireListenService.running) {
            if (closed && !hfActive) wakeFromClosed()
            return
        }
        try {
            ContextCompat.startForegroundService(app, Intent(app, FireListenService::class.java))
        } catch (e: Exception) {
            showNotice("No pude iniciar el oído: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun stopHandsFreeService() {
        try {
            app.stopService(Intent(app, FireListenService::class.java))
        } catch (e: Exception) {
            // Ya detenido.
        }
    }

    /** Lo llama el servicio al crearse. */
    fun startHandsFree() {
        if (hfActive) return
        hfActive = true
        closed = false
        clap.stop()
        mutate { it.copy(hfActive = true, hfStatus = "Preparando el oído…", hfDetail = "") }
        ear.start()
    }

    /** Lo llama el servicio al destruirse. */
    fun stopHandsFree() {
        clap.stop()
        if (!hfActive) return
        hfActive = false
        ear.stop()
        listenJob?.cancel()
        resumeJob?.cancel()
        mutate { it.copy(hfActive = false, hfStatus = "", partial = "") }
        if (_ui.value.mode == FireMode.LISTENING) setMode(FireMode.AWAKE)
    }

    private fun wakeAliases(): Set<String> {
        val learned = settingsStore.state.value.wakeAliases.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return WakeWord.defaultAliases + learned
    }

    private fun onEarReady() {
        if (foreground && _ui.value.mode == FireMode.AWAKE) openWindow()
    }

    /** Aviso visual temprano + subtítulo en vivo + interrupción inmediata («Aurex espera» mientras habla). */
    private fun onHeardPartial(text: String) {
        if (!hfActive) return
        mutate { it.copy(partial = text) }
        val mode = _ui.value.mode
        if (training) return
        if (mode == FireMode.SPEAKING || mode == FireMode.THINKING) {
            val m = WakeWord.detect(text, wakeAliases())
            if (m != null && isInterrupt(m.command)) interrupt()
            return
        }
        if (mode == FireMode.AWAKE && WakeWord.detect(text, wakeAliases()) != null) {
            setMode(FireMode.LISTENING)
            scheduleListenTimeout(6000)
        }
    }

    private fun onHeard(raw: String, pcm: ByteArray?) {
        val t = raw.trim()
        if (t.isEmpty() || !hfActive) return
        heard.update { (it + t).takeLast(6) }
        mutate { it.copy(partial = "") }
        if (training) {
            collectTraining(t)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val match = WakeWord.detect(t, wakeAliases())
        val mode = _ui.value.mode
        // Mientras habla o piensa el oído sigue abierto, pero solo atiende «Aurex espera»: lo demás es su propio eco.
        if (mode == FireMode.SPEAKING || mode == FireMode.THINKING) {
            if (match != null && isInterrupt(match.command)) interrupt()
            return
        }
        if (now < ignoreUntil || isEcho(t, now)) return
        val inConversation = now < conversationUntil && mode != FireMode.SLEEPING
        if (match == null && !inConversation) {
            if (mode == FireMode.LISTENING) setMode(FireMode.AWAKE) // falsa alarma
            return
        }
        // Con internet, la frase dirigida a AUREX se transcribe mejor con Gemini; si tarda o falla, vale el texto local.
        val s = settingsStore.state.value
        if (pcm != null && pcm.size >= 8000 && s.betterListening && s.geminiKey.isNotBlank() && isOnline()) {
            sttJob?.cancel()
            sttJob = viewModelScope.launch {
                val better = try {
                    withTimeoutOrNull(2600) { Transcriber.transcribe(pcm, s.geminiKey, s.geminiModel) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                dispatch(better?.takeIf { it.isNotBlank() } ?: t, match?.command)
            }
        } else {
            dispatch(t, match?.command)
        }
    }

    /** [rawCommand]: lo que el reconocedor local entendió después de «Aurex» (respaldo si la transcripción mejorada no trae el nombre). */
    private fun dispatch(text: String, rawCommand: String?) {
        val m = WakeWord.detect(text, wakeAliases())
        val cmd = (m?.command ?: rawCommand ?: text).trim()
        val mode = _ui.value.mode
        if (mode == FireMode.SPEAKING || mode == FireMode.THINKING) return
        when {
            cmd.isBlank() || isActivation(cmd) -> activate()
            isClose(cmd) -> closeApp()
            isOpen(cmd) -> openApp()
            isDeactivation(cmd) -> deactivate()
            else -> {
                if (mode == FireMode.SLEEPING) setMode(FireMode.AWAKE)
                sendText(cmd)
            }
        }
    }

    /** ¿Lo oído es solo el eco de lo último que dijo AUREX? */
    private fun isEcho(text: String, now: Long): Boolean {
        if (now - lastSpeechEnd > 8000 || lastSpoken.isEmpty()) return false
        val tk = tokenize(text)
        return tk.size >= 2 && tk.all { it in lastSpoken }
    }

    private fun norm(cmd: String) = tokenize(cmd).joinToString(" ")

    private fun matches(cmd: String, words: List<String>): Boolean {
        val n = norm(cmd)
        return words.any { n == it || n.startsWith("$it ") }
    }

    private fun isInterrupt(cmd: String) =
        matches(cmd, listOf("espera", "esperate", "para", "parate", "detente", "alto", "basta", "momento", "un momento", "callate", "silencio"))

    private fun isClose(cmd: String) =
        matches(cmd, listOf("cierra", "cierrate", "salir", "sal", "cierra la app", "cierra la aplicacion"))

    private fun isOpen(cmd: String) = matches(cmd, listOf("abre", "abrete", "abre la app", "abre la aplicacion"))

    /** «Aurex espera»: calla, cancela la respuesta en curso y queda escuchando. */
    private fun interrupt() {
        processJob?.cancel()
        sleepAfterSpeech = false
        stopSpeech()
        ignoreUntil = SystemClock.elapsedRealtime() + 900
        openWindow()
    }

    /**
     * «Aurex cierra»: cierra la pantalla, quita el orbe y apaga el oído. Si «2 aplausos» está activo queda solo un
     * detector de sonido (sigue usando el micrófono); si no, el servicio se detiene por completo y no hay micrófono.
     */
    private fun closeApp() {
        processJob?.cancel()
        listenJob?.cancel()
        stopSpeech()
        closeUi?.invoke()
        sleep()
        closed = true
        val hasMic = ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (settingsStore.state.value.clapWake && hasMic) {
            ear.stop()
            hfActive = false
            mutate { it.copy(hfActive = false, hfStatus = "Cerrado · da 2 aplausos", partial = "") }
            clap.start()
        } else {
            stopHandsFreeService()
        }
    }

    private fun onDoubleClap() {
        if (!closed) return
        wakeFromClosed()
        activate()
    }

    private fun wakeFromClosed() {
        clap.stop()
        closed = false
        startHandsFree()
        if (_ui.value.mode == FireMode.SLEEPING) setMode(FireMode.AWAKE)
    }

    /** «Aurex abre»: trae la app al frente (Android lo permite desde segundo plano con el permiso de superposición). */
    private fun openApp() {
        try {
            app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (e: Exception) {
            showNotice("No pude abrir la app desde aquí. Activa «Orbe flotante» en Ajustes para permitirlo.")
        }
        activate()
    }

    private fun isActivation(cmd: String): Boolean {
        val n = normalizeText(cmd).trim().trim('.', ',', '!', '?')
        return n in setOf(
            "activate", "activarte", "despierta", "despiertate", "escuchame", "estas ahi", "enciendete",
            "habla", "hablame", "hola", "dime", "presente", "aqui estas"
        )
    }

    private fun isDeactivation(cmd: String): Boolean {
        return matches(cmd, listOf("desactivate", "desactivar", "duermete", "apagate", "a dormir", "hasta luego", "adios", "chao", "descansa", "nos vemos"))
    }

    /** Despierta (si dormía) y pregunta qué se necesita; después queda escuchando sin repetir el nombre. */
    private fun activate() {
        if (_ui.value.mode == FireMode.SLEEPING) setMode(FireMode.AWAKE)
        stopSpeech()
        processJob?.cancel()
        orbDismissed.value = false
        triggerPulse()
        openWindow()
        val line = greeting()
        if (!(settingsStore.state.value.speakReplies && speak(line))) chime()
    }

    private fun greeting(): String {
        val options = listOf(
            "¿Qué necesitas?", "Dime.", "Aquí estoy.", "Te escucho.", "¿En qué te ayudo?", "Dime, Luis.",
            "¿Sí, Luis?", "Presente.", "Cuéntame.", "A tus órdenes, Luis."
        ).filter { it != lastGreeting }
        return options.random().also { lastGreeting = it }
    }

    private fun deactivate() {
        conversationUntil = 0L
        listenJob?.cancel()
        processJob?.cancel()
        stopSpeech()
        sleepAfterSpeech = true
        if (!(settingsStore.state.value.speakReplies && speak("Hasta luego."))) sleep()
    }

    private fun openWindow() {
        conversationUntil = SystemClock.elapsedRealtime() + CONVERSATION_MS
        setMode(FireMode.LISTENING)
        scheduleListenTimeout(CONVERSATION_MS)
    }

    private fun scheduleListenTimeout(ms: Long) {
        listenJob?.cancel()
        listenJob = viewModelScope.launch {
            delay(ms)
            if (_ui.value.mode == FireMode.LISTENING) setMode(FireMode.AWAKE)
        }
    }

    private fun chime() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tg.startTone(ToneGenerator.TONE_PROP_ACK, 180)
            mainHandler.postDelayed({ tg.release() }, 400)
        } catch (e: Exception) {
            // Sin tono: no es crítico.
        }
    }

    // ---------- Entrenamiento automático del nombre ----------

    /** Enseña a AUREX cómo «escribe» el reconocedor su nombre: se dice 3 veces y se guardan las variantes que se repiten. */
    fun startNameTraining() {
        if (!hfActive) {
            showNotice("Activa primero el oído (Ajustes).")
            return
        }
        training = true
        captures.clear()
        updateHint()
        trainingJob?.cancel()
        trainingJob = viewModelScope.launch {
            delay(60_000)
            if (training) endTraining(done = false)
        }
    }

    private fun updateHint() {
        mutate { it.copy(hint = if (training) "Di «Aurex» ${3 - captures.size.coerceAtMost(3)} veces" else "") }
    }

    private fun collectTraining(text: String) {
        val blocked = setOf("si", "no", "ya", "hola", "que", "como", "y", "a", "el", "la", "de", "en", "un", "una", "oye", "hey", "eh", "ey", "ok")
        val tokens = tokenize(text)
        if (tokens.isEmpty() || tokens.size > 3) return
        val cand = if (tokens.size == 2 && tokens.all { it.length <= 4 }) tokens.joinToString("") else tokens.last()
        if (cand.length !in 2..12 || cand in blocked) return
        captures.add(cand)
        updateHint()
        if (captures.size >= 3) endTraining(done = true)
    }

    private fun endTraining(done: Boolean) {
        training = false
        trainingJob?.cancel()
        mutate { it.copy(hint = "") }
        if (!done) {
            showNotice("No te oí decir «Aurex». Puedes reentrenarlo en Ajustes.")
            return
        }
        val known = wakeAliases()
        val repeated = captures.groupingBy { it }.eachCount().filter { it.value >= 2 }.keys
        val fresh = repeated.filter { it !in known }
        val current = settingsStore.state.value.wakeAliases.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        settingsStore.update { it.copy(nameTrained = true, wakeAliases = (current + fresh).joinToString(",")) }
        showNotice(
            when {
                fresh.isNotEmpty() -> "Listo. Aprendí cómo te oigo decir «Aurex»: ${fresh.joinToString(", ")}."
                captures.any { it in known } -> "Listo. Ya reconozco tu «Aurex»."
                else -> "No logré captar bien «Aurex». Habla más cerca o reentrena en Ajustes."
            }
        )
        if (foreground) openWindow()
    }

    fun forgetLearnedNames() {
        settingsStore.update { it.copy(wakeAliases = "", nameTrained = false) }
        showNotice("Olvidé los nombres aprendidos.")
    }

    // ---------- Orbe ----------

    fun onOrbTap() {
        when (_ui.value.mode) {
            FireMode.SLEEPING -> activate()
            FireMode.SPEAKING, FireMode.THINKING -> {
                processJob?.cancel()
                sleepAfterSpeech = false
                stopSpeech()
                if (hfActive) openWindow() else setMode(FireMode.AWAKE)
            }
            FireMode.LISTENING -> {
                listenJob?.cancel()
                conversationUntil = 0L
                setMode(FireMode.AWAKE)
            }
            FireMode.AWAKE -> if (hfActive) activate() else showNotice("El oído está apagado. Actívalo en Ajustes o escríbeme en Conversaciones.")
        }
    }

    fun sleep() {
        processJob?.cancel()
        listenJob?.cancel()
        stopSpeech()
        sleepAfterSpeech = false
        conversationUntil = 0L
        mutate { it.copy(bubble = null) }
        setMode(FireMode.SLEEPING)
    }

    // ---------- Conversación ----------

    /** Entrada de texto (voz reconocida o escrita desde Conversaciones). */
    fun sendText(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        listenJob?.cancel()
        stopSpeech()
        showBubble(t, 5000)
        if (_ui.value.mode == FireMode.SLEEPING) setMode(FireMode.AWAKE)
        processJob?.cancel()
        processJob = viewModelScope.launch {
            setMode(FireMode.THINKING)
            val reply: BrainReply = try {
                core.process(t)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BrainReply("Algo falló: ${e.message ?: e.javaClass.simpleName}")
            }
            memory.saveMessage(Role.USER, t)
            memory.saveMessage(Role.FIRE, reply.text)
            refreshAll()
            if (!(settingsStore.state.value.speakReplies && speak(reply.text))) afterSpeech()
        }
    }

    // ---------- Voz ----------

    private fun speak(text: String): Boolean {
        val s = settingsStore.state.value
        pendingSpeech = text
        lastSpoken = tokenize(text).toSet()
        if (s.naturalVoice && isOnline() && SystemClock.elapsedRealtime() >= naturalBlockedUntil) {
            // Si ya pusiste clave y Voice ID de ElevenLabs, esa es tu voz (no hace falta tocar nada más).
            if (s.elevenKey.isNotBlank() && s.elevenVoiceId.isNotBlank()) {
                natural.speak(text, s.elevenKey, s.elevenModel.trim(), s.elevenVoiceId.trim(), eleven = true)
                return true
            }
            if (s.geminiKey.isNotBlank()) {
                natural.speak(text, s.geminiKey.trim(), s.ttsModel.trim(), s.ttsVoice.trim())
                return true
            }
        }
        return systemSpeak(text)
    }

    private fun systemSpeak(text: String): Boolean {
        val s = settingsStore.state.value
        return voice.speak(text, s.voiceName, s.speechRate, s.speechPitch)
    }

    private fun stopSpeech() {
        natural.stop()
        voice.stopSpeaking()
    }

    private fun speechStarted() {
        if (_ui.value.mode != FireMode.SLEEPING) setMode(FireMode.SPEAKING)
    }

    private fun speechDone(force: Boolean = false) {
        if (force || _ui.value.mode == FireMode.SPEAKING) afterSpeech()
    }

    /** Terminó de hablar: si se había pedido dormir, duerme; si hay oído sigue escuchando; si no, descansa. */
    private fun afterSpeech() {
        lastSpeechEnd = SystemClock.elapsedRealtime()
        ignoreUntil = lastSpeechEnd + 450
        when {
            sleepAfterSpeech -> sleep()
            hfActive -> openWindow()
            else -> setMode(FireMode.AWAKE)
        }
    }

    fun voices(): List<VoiceController.VoiceInfo> = voice.availableVoices()

    fun currentVoiceDescription(): String = voice.describeCurrentVoice(settingsStore.state.value.voiceName)

    fun testVoice() {
        voiceError.value = ""
        naturalBlockedUntil = 0L
        val ok = speak("Hola, soy Aurex. Así sueno con esta voz.")
        if (!ok) showNotice("No hay una voz en español disponible. Instálala en Ajustes de Android > Texto a voz.")
    }

    fun testBrain() {
        testResult.value = "Probando…"
        viewModelScope.launch { testResult.value = core.test() }
    }

    // ---------- Datos ----------

    fun updateSettings(block: (SettingsData) -> SettingsData) = settingsStore.update(block)

    fun clearHistory() {
        viewModelScope.launch {
            memory.clearMessages()
            refreshAll()
        }
    }

    fun addFact(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            memory.remember(text)
            refreshAll()
        }
    }

    fun deleteFact(id: Long) {
        viewModelScope.launch {
            memory.forget(id)
            refreshAll()
        }
    }

    fun clearFacts() {
        viewModelScope.launch {
            memory.forgetAll()
            refreshAll()
        }
    }

    fun addKnowledge(title: String, content: String) {
        if (title.isBlank() || content.isBlank()) return
        viewModelScope.launch {
            learning.teach(title, content)
            refreshAll()
        }
    }

    fun deleteKnowledge(id: Long) {
        viewModelScope.launch {
            knowledge.delete(id)
            refreshAll()
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            messages.value = memory.history(1000)
            facts.value = memory.facts()
            library.value = knowledge.all()
        }
    }

    fun showNotice(text: String) {
        noticeJob?.cancel()
        mutate { it.copy(notice = text) }
        noticeJob = viewModelScope.launch {
            delay(7000)
            mutate { it.copy(notice = null) }
        }
    }

    // ---------- Núcleo de estado ----------

    private fun mutate(f: (FireUiState) -> FireUiState) {
        _ui.update(f)
    }

    private fun triggerPulse() {
        animCounter++
        mutate { it.copy(animId = animCounter) }
    }

    private fun showBubble(text: String, ms: Long = 4000L) {
        bubbleJob?.cancel()
        mutate { it.copy(bubble = text.ifEmpty { null }) }
        if (text.isEmpty()) return
        bubbleJob = viewModelScope.launch {
            delay(ms)
            mutate { it.copy(bubble = null) }
        }
    }

    private fun setMode(m: FireMode) {
        mutate { it.copy(mode = m) }
    }

    private companion object {
        /** Tras «Aurex» (o tras cada respuesta) se sigue escuchando sin repetir el nombre este tiempo. */
        const val CONVERSATION_MS = 45_000L
    }
}
