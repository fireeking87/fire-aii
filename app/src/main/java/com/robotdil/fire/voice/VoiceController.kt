package com.robotdil.fire.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            main.post { cb.onSpeakStart() }
        }

        override fun onDone(utteranceId: String?) {
            main.post { cb.onSpeakDone() }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            main.post { cb.onSpeakDone() }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            main.post { cb.onSpeakDone() }
        }
    }

    /** Devuelve true si el texto quedó en cola para hablarse. */
    fun speak(text: String, voiceName: String, rate: Float, pitch: Float): Boolean {
        val t = tts ?: return false
        if (!ttsReady) return false
        if (voiceName.isNotEmpty()) {
            val v = try { t.voices?.firstOrNull { it.name == voiceName } } catch (e: Exception) { null }
            if (v != null) t.voice = v else setupLanguage(t)
        } else {
            setupLanguage(t)
        }
        if (voiceName.isEmpty() && !ttsLanguageOk) return false
        t.setSpeechRate(rate.coerceIn(0.5f, 2f))
        t.setPitch(pitch.coerceIn(0.5f, 2f))
        val id = "fire-${utteranceCounter++}"
        return t.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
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
                        "${it.name} · ${it.locale.displayName}" + if (it.isNetworkConnectionRequired) " (en línea)" else ""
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
