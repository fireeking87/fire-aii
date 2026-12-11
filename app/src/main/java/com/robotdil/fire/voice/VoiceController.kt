package com.robotdil.fire.voice

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Voz: reconocimiento (SpeechRecognizer) y síntesis (TextToSpeech) de Android.
 * El micrófono solo se abre cuando el usuario lo pide con el botón (una frase por pulsación).
 * No hay escucha permanente en segundo plano.
 */
class VoiceController(private val context: Context, private val cb: Callbacks) {

    interface Callbacks {
        fun onListening()
        fun onRms(level: Float)
        fun onPartial(text: String)
        fun onResult(text: String)
        fun onRecognitionError(message: String)
        fun onSpeakStart()
        fun onSpeakDone()
    }

    data class VoiceInfo(val name: String, val label: String)

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsLanguageOk = false
    private var utteranceCounter = 0
    private var cancelledByUser = false

    // ---------- Texto a voz ----------

    fun init() {
        if (tts != null) return
        tts = TextToSpeech(context) { status -> main.post { onTtsInit(status) } }
    }

    private fun onTtsInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) return
        setupLanguage(t)
        t.setOnUtteranceProgressListener(utteranceListener)
        ttsReady = true
    }

    private fun setupLanguage(t: TextToSpeech) {
        val candidates = listOf("es-MX", "es-US", "es-ES", "es")
        var ok = false
        for (tag in candidates) {
            val r = t.setLanguage(Locale.forLanguageTag(tag))
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) {
                ok = true
                break
            }
        }
        ttsLanguageOk = ok
    }

    /** Id de la última frase de la respuesta actual: solo al terminarla se avisa de que Fire acabó de hablar. */
    @Volatile private var lastUtteranceId: String? = null

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            main.post { cb.onSpeakStart() }
        }

        override fun onDone(utteranceId: String?) {
            if (utteranceId == lastUtteranceId) main.post { cb.onSpeakDone() }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            main.post { cb.onSpeakDone() }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            main.post { cb.onSpeakDone() }
        }
    }

    /**
     * Devuelve true si el texto quedó en cola para hablarse.
     * Con [voiceName] vacío se elige automáticamente la mejor voz en español instalada.
     * La respuesta se divide en frases con una pequeña pausa entre ellas para sonar menos robótica.
     */
    fun speak(text: String, voiceName: String, rate: Float, pitch: Float): Boolean {
        val t = tts ?: return false
        if (!ttsReady) return false
        val chosen: Voice? = if (voiceName.isNotEmpty()) {
            try { t.voices?.firstOrNull { it.name == voiceName } } catch (e: Exception) { null }
        } else {
            pickBestVoice(t)
        }
        if (chosen != null) {
            t.voice = chosen
        } else {
            setupLanguage(t)
            if (!ttsLanguageOk) return false
        }
        t.setSpeechRate(rate.coerceIn(0.5f, 2f))
        t.setPitch(pitch.coerceIn(0.5f, 2f))

        val parts = splitSentences(cleanForSpeech(text))
        if (parts.isEmpty()) return false
        var ok = true
        parts.forEachIndexed { i, p ->
            val id = "fire-${utteranceCounter++}"
            val last = i == parts.lastIndex
            if (last) lastUtteranceId = id
            val queue = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (t.speak(p, queue, null, id) != TextToSpeech.SUCCESS) ok = false
            if (!last) t.playSilentUtterance(170, TextToSpeech.QUEUE_ADD, "fire-s-${utteranceCounter++}")
        }
        return ok
    }

    private fun cleanForSpeech(text: String): String = text
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("[*_#`~>|\\[\\]{}]"), "")
        .replace(Regex("[\\p{So}\\p{Cs}]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(3000)

    private fun splitSentences(text: String): List<String> =
        Regex("(?<=[.!?…])\\s+").split(text)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .flatMap { if (it.length > 220) it.chunked(220) else listOf(it) }

    private fun isOnline(): Boolean = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (e: Exception) {
        false
    }

    private fun regionScore(l: Locale): Int = when (l.country.uppercase(Locale.ROOT)) {
        "MX", "US" -> 3
        "ES" -> 1
        else -> 2 // es-419 y otros países de Latinoamérica
    }

    /** La voz en español de mayor calidad. Las voces «en línea» solo se usan si hay internet. */
    private fun pickBestVoice(t: TextToSpeech): Voice? {
        val all = try { t.voices.orEmpty() } catch (e: Exception) { emptySet() }
        val spanish = all.filter { it.locale.language == "es" && !it.features.orEmpty().contains("notInstalled") }
        if (spanish.isEmpty()) return null
        val usable = if (isOnline()) spanish else spanish.filter { !it.isNetworkConnectionRequired }.ifEmpty { spanish }
        return usable.maxWithOrNull(
            compareBy<Voice>(
                { it.quality },
                { regionScore(it.locale) },
                { if (it.isNetworkConnectionRequired) 0 else 1 },
                { -it.latency }
            )
        )
    }

    /** Texto para Configuración: qué voz se usa ahora. */
    fun describeCurrentVoice(voiceName: String): String {
        val t = tts
        if (t == null || !ttsReady) return "La voz todavía se está iniciando"
        if (voiceName.isNotEmpty()) return voiceName
        val v = pickBestVoice(t) ?: return "No hay voces en español instaladas"
        return "Automática: ${v.name} (${qualityLabel(v.quality)})"
    }

    private fun qualityLabel(q: Int): String = when {
        q >= Voice.QUALITY_VERY_HIGH -> "calidad muy alta"
        q >= Voice.QUALITY_HIGH -> "calidad alta"
        q >= Voice.QUALITY_NORMAL -> "calidad normal"
        else -> "calidad básica"
    }

    fun stopSpeaking() {
        tts?.stop()
    }

    val isTtsReady: Boolean get() = ttsReady
    val isSpanishVoiceAvailable: Boolean get() = ttsReady && ttsLanguageOk

    fun availableVoices(): List<VoiceInfo> {
        val t = tts ?: return emptyList()
        if (!ttsReady) return emptyList()
        return try {
            t.voices.orEmpty()
                .filter { it.locale.language == "es" }
                .sortedBy { it.name }
                .map {
                    VoiceInfo(
                        it.name,
                        "${it.name} · ${it.locale.displayName} · ${qualityLabel(it.quality)}" +
                            if (it.isNetworkConnectionRequired) " (en línea)" else ""
                    )
                }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ---------- Reconocimiento de voz ----------

    fun isRecognitionAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(localeTag: String) {
        cancelledByUser = false
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = cb.onListening()
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = cb.onRms(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                val ignore = cancelledByUser && error == SpeechRecognizer.ERROR_CLIENT
                releaseRecognizerLater()
                if (!ignore) cb.onRecognitionError(errorMessage(error))
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                releaseRecognizerLater()
                if (text.isNullOrBlank()) cb.onRecognitionError(errorMessage(SpeechRecognizer.ERROR_NO_MATCH))
                else cb.onResult(text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) cb.onPartial(text)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        r.startListening(intent)
    }

    /** Termina de escuchar y entrega lo que haya entendido. */
    fun stopListening() {
        recognizer?.stopListening()
    }

    /** Cancela sin entregar resultado. */
    fun cancelListening() {
        cancelledByUser = true
        recognizer?.cancel()
        releaseRecognizerLater()
    }

    private fun releaseRecognizerLater() {
        main.post {
            recognizer?.destroy()
            recognizer = null
        }
    }

    private fun errorMessage(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "No alcancé a escucharte. Toca el micrófono y prueba de nuevo."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Me falta el permiso del micrófono."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "El reconocimiento de voz de tu teléfono no pudo conectarse. Necesita internet o un paquete de voz sin conexión en español."
        SpeechRecognizer.ERROR_AUDIO -> "Hay un problema con el micrófono."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El reconocimiento de voz está ocupado. Intenta otra vez."
        12, 13 -> "Tu teléfono no tiene el idioma elegido para reconocer voz. Prueba otro en Configuración > Voz."
        else -> "No pude escucharte (código $code)."
    }

    fun release() {
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }
}
