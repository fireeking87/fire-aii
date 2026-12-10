package com.robotdil.fire

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.robotdil.fire.voice.VoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Orquesta el comportamiento de Fire: estado, emociones, táctil, sensores, voz y cerebro.
 * No contiene nada de dibujo; la UI solo observa [ui] y llama a las funciones públicas.
 */
class FireViewModel(app: Application) : AndroidViewModel(app) {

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
                setMode(FireMode.AWAKE)
                setEmotion(_ui.value.emotion, 3000)
            }
        }
    })

    // ---- Estado interno ----
    private var foreground = false
    private var lastActivity = SystemClock.elapsedRealtime()
    private var animCounter = 0
    private var bubbleJob: Job? = null
    private var revertJob: Job? = null
    private var noticeJob: Job? = null
    private var affectionJob: Job? = null
    private var processJob: Job? = null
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

        // Dormirse por inactividad.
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

    // ---------- Ciclo de vida ----------

    fun onAppResumed() {
        foreground = true
        markActivity()
        if (settingsStore.state.value.sensorsEnabled) motion.start()
    }

    fun onAppPaused() {
        foreground = false
        motion.stop()
        voice.cancelListening()
        voice.stopSpeaking()
        val m = _ui.value.mode
        if (m == FireMode.LISTENING || m == FireMode.SPEAKING) setMode(FireMode.AWAKE)
    }

    override fun onCleared() {
        voice.release()
        motion.stop()
        db.close()
        super.onCleared()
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
                setMode(FireMode.AWAKE)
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
        if (prev == FireMode.SLEEPING && m != FireMode.SLEEPING) publish(FireCommand.WAKE)
        publish(FireProtocol.commandFor(m, _ui.value.emotion))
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
}
