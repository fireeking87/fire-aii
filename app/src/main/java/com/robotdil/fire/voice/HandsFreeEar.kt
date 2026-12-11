package com.robotdil.fire.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/**
 * «Oído» manos libres: reconocimiento de voz continuo y SIN internet con Vosk (modelo pequeño en español).
 * El modelo viaja dentro del APK (assets/model-es) y se copia al almacenamiento la primera vez.
 * Solo emite texto; decidir qué hacer con él (palabra «Fire», comandos) es trabajo del motor.
 */
class HandsFreeEar(private val context: Context, private val cb: Callbacks) {

    enum class Status { LOADING, LISTENING, ERROR, STOPPED }

    interface Callbacks {
        fun onStatus(status: Status, detail: String)
        fun onPartial(text: String)
        fun onFinal(text: String)
    }

    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var service: SpeechService? = null
    private var wanted = false
    private var paused = false

    fun start() {
        wanted = true
        if (service != null) return
        val m = model
        if (m != null) {
            begin(m)
            return
        }
        cb.onStatus(Status.LOADING, "")
        try {
            StorageService.unpack(
                context, "model-es", "model",
                { mdl: Model ->
                    model = mdl
                    if (wanted) begin(mdl)
                },
                { e: java.io.IOException ->
                    cb.onStatus(
                        Status.ERROR,
                        "No pude cargar el modelo de voz sin internet (${e.message ?: "falta en el APK"}). " +
                            "Usa el APK de GitHub o ejecuta scripts/download-model.sh antes de compilar."
                    )
                }
            )
        } catch (e: Exception) {
            cb.onStatus(Status.ERROR, "No pude iniciar el oído: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun begin(m: Model) {
        if (service != null) return
        try {
            val rec = Recognizer(m, 16000.0f)
            val s = SpeechService(rec, 16000.0f)
            s.startListening(listener)
            s.setPause(paused)
            service = s
            cb.onStatus(Status.LISTENING, "")
        } catch (e: Exception) {
            cb.onStatus(Status.ERROR, "No pude abrir el micrófono: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Pausa mientras Fire piensa o habla, para que no se escuche a sí mismo. */
    fun setPaused(p: Boolean) {
        paused = p
        try {
            service?.setPause(p)
        } catch (e: Exception) {
            // Sin acción: el siguiente cambio de estado vuelve a intentarlo.
        }
    }

    fun stop() {
        wanted = false
        try {
            service?.stop()
            service?.shutdown()
        } catch (e: Exception) {
            // Ignorado: se está cerrando.
        }
        service = null
        cb.onStatus(Status.STOPPED, "")
    }

    private fun field(json: String?, key: String): String? = try {
        if (json == null) null else JSONObject(json).optString(key).takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        null
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            field(hypothesis, "partial")?.let { t -> main.post { cb.onPartial(t) } }
        }

        override fun onResult(hypothesis: String?) {
            field(hypothesis, "text")?.let { t -> main.post { cb.onFinal(t) } }
        }

        override fun onFinalResult(hypothesis: String?) = Unit

        override fun onError(exception: Exception?) {
            main.post { cb.onStatus(Status.ERROR, "Error del oído: ${exception?.message ?: "desconocido"}") }
        }

        override fun onTimeout() = Unit
    }
}
