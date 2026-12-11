package com.robotdil.fire

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.robotdil.fire.behavior.AnimKind
import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.behavior.FireMode
import com.robotdil.fire.behavior.FirePersonality
import com.robotdil.fire.behavior.FireUiState
import com.robotdil.fire.behavior.TouchGesture
import com.robotdil.fire.behavior.TouchZone
import com.robotdil.fire.core.BrainReply
import com.robotdil.fire.core.FireCore
import com.robotdil.fire.core.FireKnowledge
import com.robotdil.fire.core.FireLearning
import com.robotdil.fire.core.FireMemory
import com.robotdil.fire.core.FireResearch
import com.robotdil.fire.core.tokenize
import com.robotdil.fire.data.ChatMessage
import com.robotdil.fire.data.Fact
import com.robotdil.fire.data.FireDb
import com.robotdil.fire.data.FireSettings
import com.robotdil.fire.data.KnowledgeEntry
import com.robotdil.fire.data.Role
import com.robotdil.fire.data.SettingsData
import com.robotdil.fire.hardware.FireCommand
import com.robotdil.fire.hardware.FireLink
import com.robotdil.fire.hardware.FireProtocol
import com.robotdil.fire.hardware.NoLink
import com.robotdil.fire.hardware.RobotEvent
import com.robotdil.fire.sensors.MotionController
import com.robotdil.fire.voice.HandsFreeEar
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
import kotlin.random.Random

/**
 * Motor de Fire: orquesta estado, emociones, táctil, sensores, voz, oído manos libres y cerebro.
 * Aunque conserva el nombre FireViewModel, NO es un ViewModel de Android: vive en [FireApplication]
 * para seguir funcionando cuando la pantalla está cerrada (servicio de escucha).
 * No contiene nada de dibujo; la UI solo observa [ui] y llama a sus funciones públicas.
 */
class FireViewModel(private val app: Application) {

    private val viewModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---- Módulos ----
    private val settingsStore = FireSettings(app)
    private val db = FireDb(app)
    private val memory = FireMemory(db)
    private val knowledge = FireKnowledge(db)
    private val learning = FireLearning(knowledge)
    private val research = FireResearch() // sin fuente conectada
    val core = FireCore(memory, knowledge, learning, research) { settingsStore.state.value }
    val link: FireLink = NoLink()

    val settings: StateFlow<SettingsData> = settingsStore.state

    // ---- Estado observable ----
    private val _ui = MutableStateFlow(FireUiState())
    val ui: StateFlow<FireUiState> = _ui.asStateFlow()

    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val facts = MutableStateFlow<List<Fact>>(emptyList())
    val library = MutableStateFlow<List<KnowledgeEntry>>(emptyList())

    /** Últimos frames del protocolo que SE ENVIARÍAN al robot (vista previa; no hay robot conectado). */
    val frames = MutableStateFlow<List<String>>(emptyList())

    /** Últimas frases que el oído manos libres entendió (para ver cómo escribe «Fire» el reconocedor). */
    val heard = MutableStateFlow<List<String>>(emptyList())

    val motion = MotionController(app) { onShake() }

    private val voice = VoiceController(app, object : VoiceController.Callbacks {
        override fun onListening() {
            if (_ui.value.mode == FireMode.LISTENING) mutate { it.copy(partial = "") }
        }

        override fun onRms(level: Float) {
            if (_ui.value.mode == FireMode.LISTENING) mutate { it.copy(micLevel = level) }
        }

        override fun onPartial(text: String) {
            if (_ui.value.mode == FireMode.LISTENING) mutate { it.copy(partial = text) }
        }

        override fun onResult(text: String) {
            sendText(text)
        }

        override fun onRecognitionError(message: String) {
            if (_ui.value.mode == FireMode.LISTENING) {
                setMode(FireMode.AWAKE)
                setEmotion(Emotion.CURIOUS, 2500)
                showBubble(message, 5000)
            }
        }

        override fun onSpeakStart() {
            if (_ui.value.mode != FireMode.SLEEPING && _ui.value.mode != FireMode.LISTENING) setMode(FireMode.SPEAKING)
        }

        override fun onSpeakDone() {
            if (_ui.value.mode == FireMode.SPEAKING) {
                afterSpeech()
                setEmotion(_ui.value.emotion, 3000)
            }
        }
    })

    private val ear = HandsFreeEar(app, object : HandsFreeEar.Callbacks {
        override fun onStatus(status: HandsFreeEar.Status, detail: String) {
            val text = when (status) {
                HandsFreeEar.Status.LOADING -> "Preparando el oído…"
                HandsFreeEar.Status.LISTENING -> "Di «Fire»"
                HandsFreeEar.Status.ERROR -> "El oído tiene un problema"
                HandsFreeEar.Status.STOPPED -> ""
            }
            mutate { it.copy(hfStatus = text) }
            if (status == HandsFreeEar.Status.ERROR) showNotice(detail)
        }

        override fun onPartial(text: String) = onHeardPartial(text)

        override fun onFinal(text: String) = onHeard(text)
    })

    // ---- Estado interno ----
    private var foreground = false
    private var hfActive = false
    private var lastActivity = SystemClock.elapsedRealtime()
    private var animCounter = 0
    private var conversationUntil = 0L
    private var training = false
    private var trainingCount = 0
    private var bubbleJob: Job? = null
    private var revertJob: Job? = null
    private var noticeJob: Job? = null
    private var affectionJob: Job? = null
    private var processJob: Job? = null
    private var listenJob: Job? = null
    private var resumeJob: Job? = null
    private var trainingJob: Job? = null
    private var lastSoftReact = 0L
    private val recentTaps = ArrayDeque<Long>()
    private val recentShakes = ArrayDeque<Long>()

    init {
        voice.init()
        refreshAll()

        viewModelScope.launch {
            settingsStore.state.collect { s ->
                motion.sensitivity = s.sensitivity
                motion.baseX = s.tiltBaseX
                motion.baseY = s.tiltBaseY
                if (foreground) {
                    if (s.sensorsEnabled) motion.start() else motion.stop()
                }
            }
        }

        // Movimiento suave sostenido -> Fire se pone curioso.
        viewModelScope.launch {
            motion.state.collect { m ->
                val now = SystemClock.elapsedRealtime()
                if (m.softMotion > 0.6f && _ui.value.mode == FireMode.AWAKE && now - lastSoftReact > 5000) {
                    lastSoftReact = now
                    setEmotion(Emotion.CURIOUS, 2200)
                }
            }
        }

        // Miradas laterales / movimiento de ojos en reposo.
        viewModelScope.launch {
            while (true) {
                delay(Random.nextLong(2200, 5200))
                val s = _ui.value
                if (s.mode == FireMode.AWAKE || s.mode == FireMode.SPEAKING) {
                    val centered = Random.nextInt(100) < 30
                    mutate {
                        it.copy(
                            gazeX = if (centered) 0f else Random.nextFloat() * 1.6f - 0.8f,
                            gazeY = if (centered) 0f else Random.nextFloat() * 0.8f - 0.4f
                        )
                    }
                }
            }
        }

        // Dormirse por inactividad (solo con la pantalla abierta).
        viewModelScope.launch {
            while (true) {
                delay(5000)
                val secs = settingsStore.state.value.autoSleepSeconds
                if (secs > 0 && foreground && _ui.value.mode == FireMode.AWAKE &&
                    SystemClock.elapsedRealtime() - lastActivity > secs * 1000L
                ) {
                    sleep()
                }
            }
        }

        // Pequeñas interacciones espontáneas (poco frecuentes, solo con la app abierta).
        viewModelScope.launch {
            while (true) {
                delay(Random.nextLong(50_000, 100_000))
                val set = settingsStore.state.value
                if (set.proactive && foreground && _ui.value.mode == FireMode.AWAKE &&
                    SystemClock.elapsedRealtime() - lastActivity > 20_000
                ) {
                    val line = FirePersonality.proactiveLine()
                    setEmotion(Emotion.CURIOUS, 3000)
                    triggerAnim(AnimKind.WIGGLE)
                    showBubble(line, 4500)
                    if (set.speakReactions) speak(line)
                }
            }
        }
    }

    // ---------- Ciclo de vida de la pantalla ----------

    fun onAppResumed() {
        foreground = true
        markActivity()
        if (settingsStore.state.value.sensorsEnabled) motion.start()
        ensureHandsFreeService()
    }

    fun onAppPaused() {
        foreground = false
        motion.stop()
        voice.cancelListening()
        // Con el oído manos libres activo, Fire sigue hablando y escuchando aunque cierres la pantalla.
        if (!hfActive) {
            voice.stopSpeaking()
            val m = _ui.value.mode
            if (m == FireMode.LISTENING || m == FireMode.SPEAKING) setMode(FireMode.AWAKE)
        }
    }

    fun shutdown() {
        ear.stop()
        voice.release()
        motion.stop()
        db.close()
    }

    // ---------- Oído manos libres ----------

    /** Arranca el servicio de escucha (si el ajuste está activo y hay permiso de micrófono). */
    fun ensureHandsFreeService() {
        if (!settingsStore.state.value.handsFree) return
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (FireListenService.running) return
        try {
            ContextCompat.startForegroundService(app, Intent(app, FireListenService::class.java))
        } catch (e: Exception) {
            showNotice("No pude iniciar el modo manos libres: ${e.message ?: e.javaClass.simpleName}")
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
        mutate { it.copy(hfActive = true, hfStatus = "Preparando el oído…") }
        ear.start()
    }

    /** Lo llama el servicio al destruirse. */
    fun stopHandsFree() {
        if (!hfActive) return
        hfActive = false
        ear.stop()
        listenJob?.cancel()
        resumeJob?.cancel()
        mutate { it.copy(hfActive = false, hfStatus = "") }
        if (_ui.value.mode == FireMode.LISTENING) setMode(FireMode.AWAKE)
    }

    private fun wakeAliases(): Set<String> {
        val learned = settingsStore.state.value.wakeAliases.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return WakeWord.defaultAliases + learned
    }

    /** Aviso visual temprano: si ya se oye «Fire» a medias, Fire pone cara de escuchar. */
    private fun onHeardPartial(text: String) {
        if (!hfActive || training) return
        val s = _ui.value
        if (s.mode == FireMode.AWAKE && WakeWord.detect(text, wakeAliases()) != null) {
            markActivity()
            setMode(FireMode.LISTENING)
            scheduleListenTimeout(6000)
        }
        if (_ui.value.mode == FireMode.LISTENING) mutate { it.copy(partial = text) }
    }

    private fun onHeard(raw: String) {
        val t = raw.trim()
        if (t.isEmpty() || !hfActive) return
        heard.update { (it + t).takeLast(6) }
        if (training) {
            learnAlias(t)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val match = WakeWord.detect(t, wakeAliases())
        val mode = _ui.value.mode
        when {
            match != null && match.command.isNotBlank() -> {
                conversationUntil = now + FOLLOW_UP_MS
                sendText(match.command)
            }
            match != null -> activateListening()
            now < conversationUntil && (mode == FireMode.AWAKE || mode == FireMode.LISTENING) -> sendText(t)
            mode == FireMode.LISTENING && now >= conversationUntil -> {
                // Falsa alarma: se oyó algo parecido a «Fire» pero no era para mí.
                setMode(FireMode.AWAKE)
                setEmotion(Emotion.HAPPY, 0)
            }
            else -> Unit // Conversación ajena: se ignora.
        }
    }

    /** «Fire» a secas: responde y queda escuchando la orden. */
    private fun activateListening() {
        markActivity()
        if (_ui.value.mode == FireMode.SLEEPING) wake()
        conversationUntil = SystemClock.elapsedRealtime() + FOLLOW_UP_MS
        val line = FirePersonality.attentionLine()
        showBubble(line, 2500)
        triggerAnim(AnimKind.BOUNCE)
        val spoke = settingsStore.state.value.speakReplies && speak(line)
        if (spoke) {
            setMode(FireMode.SPEAKING)
        } else {
            setMode(FireMode.LISTENING)
            scheduleListenTimeout(FOLLOW_UP_MS)
        }
    }

    private fun openListenWindow() {
        conversationUntil = SystemClock.elapsedRealtime() + FOLLOW_UP_MS
        setMode(FireMode.LISTENING)
        scheduleListenTimeout(FOLLOW_UP_MS)
    }

    private fun scheduleListenTimeout(ms: Long) {
        listenJob?.cancel()
        listenJob = viewModelScope.launch {
            delay(ms)
            if (_ui.value.mode == FireMode.LISTENING && hfActive) {
                setMode(FireMode.AWAKE)
                setEmotion(Emotion.HAPPY, 0)
            }
        }
    }

    /** Después de hablar: con manos libres vuelve a escuchar (ventana de seguimiento); si no, descansa. */
    private fun afterSpeech() {
        if (hfActive) {
            conversationUntil = SystemClock.elapsedRealtime() + FOLLOW_UP_MS
            setMode(FireMode.LISTENING)
            scheduleListenTimeout(FOLLOW_UP_MS)
        } else {
            setMode(FireMode.AWAKE)
        }
    }

    /** Enseña a Fire cómo «escribe» el reconocedor su nombre: se dice «Fire» varias veces y se guardan las variantes. */
    fun startNameTraining() {
        if (!hfActive) {
            showNotice("Activa primero el oído manos libres (Configuración > Manos libres).")
            return
        }
        training = true
        trainingCount = 0
        trainingJob?.cancel()
        showNotice("Di «Fire» en voz alta, una vez cada vez (3 veces).")
        trainingJob = viewModelScope.launch {
            delay(30_000)
            endTraining()
        }
    }

    private fun endTraining() {
        training = false
        trainingJob?.cancel()
    }

    private fun learnAlias(text: String) {
        val blocked = setOf(
            "si", "no", "ya", "hola", "que", "como", "y", "a", "el", "la", "de", "en", "un", "una", "fue", "dire", "tire",
            "ok", "mi", "tu", "se", "lo", "me", "te", "es", "muy", "bien", "hey", "oye", "eh", "ey"
        )
        val word = tokenize(text).filter { it.length in 2..9 && it !in blocked }.lastOrNull()
        if (word == null) {
            showNotice("No entendí una palabra clara. Di «Fire» otra vez.")
            return
        }
        trainingCount++
        if (word in wakeAliases()) {
            showNotice("Te oí «$word»: ya lo conocía ($trainingCount/3).")
        } else {
            val current = settingsStore.state.value.wakeAliases.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            settingsStore.update { it.copy(wakeAliases = (current + word).joinToString(",")) }
            showNotice("Aprendí: cuando oiga «$word» entenderé «Fire» ($trainingCount/3).")
        }
        if (trainingCount >= 3) endTraining()
    }

    fun forgetLearnedNames() {
        settingsStore.update { it.copy(wakeAliases = "") }
        showNotice("Olvidé los nombres aprendidos.")
    }

    // ---------- Táctil ----------

    fun onTouch(rawZone: TouchZone, gesture: TouchGesture) {
        if (rawZone == TouchZone.NONE) return
        // Mantener presionado sobre ojos o boca también cuenta como caricia en la cabeza.
        val zone = if (gesture == TouchGesture.LONG_PRESS && (rawZone == TouchZone.EYES || rawZone == TouchZone.MOUTH)) {
            TouchZone.HEAD
        } else {
            rawZone
        }
        markActivity()
        val mode = _ui.value.mode
        if (mode == FireMode.SLEEPING) {
            wake()
            return
        }
        if (mode != FireMode.AWAKE) {
            triggerAnim(AnimKind.WIGGLE)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (gesture == TouchGesture.TAP) {
            recentTaps.addLast(now)
            while (recentTaps.isNotEmpty() && now - recentTaps.first() > 2500) recentTaps.removeFirst()
        }
        val r = FirePersonality.reactionFor(zone, gesture, recentTaps.size)
        setEmotion(r.emotion, r.holdMs)
        triggerAnim(r.anim)
        showBubble(r.line)
        if (r.affection) {
            mutate { it.copy(affection = true) }
            affectionJob?.cancel()
            affectionJob = viewModelScope.launch {
                delay(3200)
                mutate { it.copy(affection = false) }
            }
        }
        if (settingsStore.state.value.speakReactions && r.line.isNotEmpty()) speak(r.line)
    }

    /** Evento recibido del robot físico (cuando exista el enlace BLE/Wi-Fi). */
    fun onRobotLine(line: String) {
        val ev = FireProtocol.parseEvent(line) ?: return
        if (ev is RobotEvent.Touch) onTouch(ev.zone, ev.gesture)
    }

    // ---------- Movimiento ----------

    private fun onShake() {
        markActivity()
        val mode = _ui.value.mode
        if (mode == FireMode.SLEEPING) {
            wake()
            return
        }
        if (mode != FireMode.AWAKE) {
            triggerAnim(AnimKind.SHAKE)
            return
        }
        val now = SystemClock.elapsedRealtime()
        recentShakes.addLast(now)
        while (recentShakes.isNotEmpty() && now - recentShakes.first() > 6000) recentShakes.removeFirst()
        val repeated = recentShakes.size >= 3
        setEmotion(if (repeated) Emotion.ANGRY else Emotion.SURPRISED, 3500)
        triggerAnim(AnimKind.SHAKE)
        showBubble(FirePersonality.shakeLine(repeated))
    }

    fun calibrate() {
        val raw = motion.currentRaw()
        if (raw == null) {
            showNotice("No tengo datos del acelerómetro todavía. Activa los sensores y vuelve a intentar.")
            return
        }
        settingsStore.update { it.copy(tiltBaseX = raw.first, tiltBaseY = raw.second) }
        showNotice("Calibrado: la posición actual del teléfono es ahora el centro.")
    }

    fun resetCalibration() {
        settingsStore.update { it.copy(tiltBaseX = 0f, tiltBaseY = 0f) }
        showNotice("Calibración restablecida.")
    }

    // ---------- Sueño / despertar ----------

    fun wake() {
        markActivity()
        if (_ui.value.mode != FireMode.SLEEPING) return
        setMode(FireMode.AWAKE)
        setEmotion(Emotion.SURPRISED, 1200)
        triggerAnim(AnimKind.BOUNCE)
        showBubble(FirePersonality.wakeLine())
    }

    fun sleep() {
        processJob?.cancel()
        listenJob?.cancel()
        voice.cancelListening()
        voice.stopSpeaking()
        bubbleJob?.cancel()
        mutate { it.copy(bubble = null) }
        setMode(FireMode.SLEEPING)
    }

    fun toggleSleep() {
        if (_ui.value.mode == FireMode.SLEEPING) wake() else sleep()
    }

    // ---------- Voz y conversación ----------

    fun onMicPressed() {
        markActivity()
        if (hfActive) {
            micPressedHandsFree()
            return
        }
        when (_ui.value.mode) {
            FireMode.SLEEPING -> {
                wake()
                startListening()
            }
            FireMode.LISTENING -> voice.stopListening()
            FireMode.SPEAKING -> {
                voice.stopSpeaking()
                setMode(FireMode.AWAKE)
            }
            FireMode.THINKING -> Unit
            FireMode.AWAKE -> startListening()
        }
    }

    /** Con el oído manos libres el botón solo abre/cierra la ventana de escucha (el micrófono ya está abierto). */
    private fun micPressedHandsFree() {
        when (_ui.value.mode) {
            FireMode.SLEEPING -> {
                wake()
                openListenWindow()
            }
            FireMode.LISTENING -> {
                listenJob?.cancel()
                conversationUntil = 0L
                setMode(FireMode.AWAKE)
                setEmotion(Emotion.HAPPY, 0)
            }
            FireMode.SPEAKING -> {
                voice.stopSpeaking()
                setMode(FireMode.AWAKE)
            }
            FireMode.THINKING -> Unit
            FireMode.AWAKE -> openListenWindow()
        }
    }

    private fun startListening() {
        if (!voice.isRecognitionAvailable()) {
            showNotice("Este teléfono no tiene reconocimiento de voz disponible. Puedes escribirme desde Conversaciones.")
            return
        }
        voice.stopSpeaking()
        setMode(FireMode.LISTENING)
        try {
            voice.startListening(settingsStore.state.value.recognitionLocale)
        } catch (e: Exception) {
            setMode(FireMode.AWAKE)
            showNotice("No pude iniciar el micrófono: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Entrada de texto (voz reconocida o escrita desde Conversaciones). */
    fun sendText(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        markActivity()
        listenJob?.cancel()
        if (_ui.value.mode == FireMode.SLEEPING) wake()
        processJob?.cancel()
        processJob = viewModelScope.launch {
            setMode(FireMode.THINKING)
            val reply: BrainReply = try {
                core.process(t)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BrainReply("Algo falló dentro de mi cerebro: ${e.message ?: e.javaClass.simpleName}", Emotion.SAD)
            }
            memory.saveMessage(Role.USER, t)
            memory.saveMessage(Role.FIRE, reply.text, reply.emotion)
            refreshAll()

            val emo = reply.emotion ?: FirePersonality.emotionForText(t)
            showBubble(reply.text, 5000L + reply.text.length * 40L)
            setEmotion(emo, 0)
            if (settingsStore.state.value.speakReplies && speak(reply.text)) {
                setMode(FireMode.SPEAKING)
            } else {
                afterSpeech()
                setEmotion(emo, 5000)
            }
        }
    }

    fun voices(): List<VoiceController.VoiceInfo> = voice.availableVoices()

    fun testVoice() {
        if (!speak("Hola, soy Fire. Así sueno con esta voz.")) {
            showNotice(
                if (!voice.isTtsReady) "La voz todavía se está iniciando. Intenta en unos segundos."
                else "No hay una voz en español disponible en este teléfono. Instálala en Ajustes de Android > Texto a voz."
            )
        }
    }

    /** Nombre de la voz que se usa ahora mismo (para mostrarlo en Configuración). */
    fun currentVoiceDescription(): String = voice.describeCurrentVoice(settingsStore.state.value.voiceName)

    private fun speak(text: String): Boolean {
        val s = settingsStore.state.value
        return voice.speak(text, s.voiceName, s.speechRate, s.speechPitch)
    }

    // ---------- Acciones de pantallas ----------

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
            messages.value = memory.history(200)
            facts.value = memory.facts()
            library.value = knowledge.all()
        }
    }

    fun showNotice(text: String) {
        noticeJob?.cancel()
        mutate { it.copy(notice = text) }
        noticeJob = viewModelScope.launch {
            delay(6000)
            mutate { it.copy(notice = null) }
        }
    }

    // ---------- Núcleo de estado ----------

    private fun mutate(f: (FireUiState) -> FireUiState) {
        _ui.update(f)
    }

    private fun markActivity() {
        lastActivity = SystemClock.elapsedRealtime()
    }

    private fun triggerAnim(kind: AnimKind) {
        if (kind == AnimKind.NONE) return
        animCounter++
        mutate { it.copy(anim = kind, animId = animCounter) }
    }

    private fun showBubble(text: String, ms: Long = 3800L) {
        bubbleJob?.cancel()
        if (text.isEmpty()) {
            mutate { it.copy(bubble = null) }
            return
        }
        mutate { it.copy(bubble = text) }
        bubbleJob = viewModelScope.launch {
            delay(ms)
            mutate { it.copy(bubble = null) }
        }
    }

    private fun setMode(m: FireMode) {
        val prev = _ui.value.mode
        mutate { s ->
            val emo = when (m) {
                FireMode.SLEEPING -> Emotion.SLEEPING
                FireMode.LISTENING, FireMode.THINKING -> Emotion.CURIOUS
                FireMode.AWAKE, FireMode.SPEAKING -> if (s.emotion == Emotion.SLEEPING) Emotion.HAPPY else s.emotion
            }
            s.copy(
                mode = m,
                emotion = emo,
                gazeX = if (m == FireMode.SLEEPING || m == FireMode.LISTENING) 0f else s.gazeX,
                gazeY = when (m) {
                    FireMode.THINKING -> -0.7f
                    FireMode.LISTENING, FireMode.SLEEPING -> 0f
                    else -> s.gazeY
                },
                micLevel = if (m == FireMode.LISTENING) s.micLevel else 0f,
                partial = if (m == FireMode.LISTENING) s.partial else ""
            )
        }
        if (hfActive) updateEarPause(prev, m)
        if (prev == FireMode.SLEEPING && m != FireMode.SLEEPING) publish(FireCommand.WAKE)
        publish(FireProtocol.commandFor(m, _ui.value.emotion))
    }

    /** El oído se pausa mientras Fire piensa o habla (para no oírse a sí mismo) y vuelve poco después. */
    private fun updateEarPause(prev: FireMode, m: FireMode) {
        resumeJob?.cancel()
        if (m == FireMode.SPEAKING || m == FireMode.THINKING) {
            ear.setPaused(true)
        } else {
            val wait = if (prev == FireMode.SPEAKING) 700L else 0L
            resumeJob = viewModelScope.launch {
                if (wait > 0) delay(wait)
                ear.setPaused(false)
            }
        }
    }

    /** Cambia la emoción; si [holdMs] > 0 vuelve a feliz (estado base) pasado ese tiempo. */
    private fun setEmotion(e: Emotion, holdMs: Long) {
        if (_ui.value.mode == FireMode.SLEEPING) return
        revertJob?.cancel()
        mutate { it.copy(emotion = e) }
        publish(FireProtocol.commandFor(_ui.value.mode, e))
        if (holdMs > 0 && e != Emotion.HAPPY) {
            revertJob = viewModelScope.launch {
                delay(holdMs)
                if (_ui.value.mode == FireMode.AWAKE) {
                    mutate { it.copy(emotion = Emotion.HAPPY) }
                    publish(FireProtocol.commandFor(FireMode.AWAKE, Emotion.HAPPY))
                }
            }
        }
    }

    private fun publish(cmd: FireCommand) {
        val frame = FireProtocol.encode(cmd)
        frames.update { (it + frame.trim()).takeLast(8) }
        if (link.isConnected) link.send(frame)
    }

    private companion object {
        /** Tiempo tras «Fire» (o tras una respuesta) en que Fire sigue escuchando sin repetir su nombre. */
        const val FOLLOW_UP_MS = 8000L
    }
}
