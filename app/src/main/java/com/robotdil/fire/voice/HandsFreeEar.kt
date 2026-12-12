package com.robotdil.fire.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

/**
 * «Oído» manos libres: reconocimiento continuo y SIN internet con Vosk (modelo pequeño en español).
 * Captura el micrófono por su cuenta para poder:
 *  - subir el volumen automáticamente (para que te oiga aunque hables de lejos o bajito), y
 *  - entregar también el audio de cada frase, por si hay internet y se quiere una transcripción mejor.
 */
class HandsFreeEar(private val context: Context, private val cb: Callbacks) {

    enum class Status { LOADING, LISTENING, ERROR, STOPPED }

    interface Callbacks {
        fun onStatus(status: Status, detail: String)
        fun onPartial(text: String)

        /** [pcm]: audio de la frase (16 kHz, 16 bits, mono, ya amplificado), o null. */
        fun onFinal(text: String, pcm: ByteArray?)
    }

    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var thread: Thread? = null
    @Volatile private var wanted = false
    @Volatile private var paused = false
    @Volatile private var loopId = 0

    fun start() {
        wanted = true
        if (thread != null) return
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
                        "No pude cargar el modelo de voz sin internet (${e.message ?: "falta en el APK"})."
                    )
                }
            )
        } catch (e: Exception) {
            cb.onStatus(Status.ERROR, "No pude iniciar el oído: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun begin(m: Model) {
        if (thread != null) return
        val id = ++loopId
        val t = Thread { loop(m, id) }
        t.isDaemon = true
        thread = t
        t.start()
    }

    fun setPaused(p: Boolean) {
        paused = p
    }

    fun stop() {
        wanted = false
        loopId++
        val t = thread
        thread = null
        try {
            t?.join(900)
        } catch (e: Exception) {
            // Se está cerrando.
        }
        cb.onStatus(Status.STOPPED, "")
    }

    private fun json(s: String?, key: String): String =
        try { if (s == null) "" else JSONObject(s).optString(key) } catch (e: Exception) { "" }

    @SuppressLint("MissingPermission")
    private fun loop(m: Model, id: Int) {
        val rate = 16000
        val chunk = 1600 // 100 ms
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        var ar: AudioRecord? = null
        var rec: Recognizer? = null
        try {
            ar = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, chunk * 8)
            )
            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                main.post { cb.onStatus(Status.ERROR, "No pude abrir el micrófono (¿otra app lo está usando?).") }
                return
            }
            rec = Recognizer(m, rate.toFloat())
            ar.startRecording()
            main.post { if (id == loopId) cb.onStatus(Status.LISTENING, "") }

            val raw = ShortArray(chunk)
            val out = ShortArray(chunk)
            val utter = ByteArrayOutputStream()
            var lastPartial = ""
            var floor = 200.0   // ruido de fondo
            var level = 1500.0  // nivel típico de tu voz (sube la ganancia si hablas bajito o lejos)
            var quietMs = 0     // silencio acumulado con una frase a medias

            while (wanted && id == loopId) {
                val n = ar.read(raw, 0, chunk)
                if (n <= 0 || paused) continue

                var sum = 0.0
                for (i in 0 until n) sum += raw[i].toDouble() * raw[i]
                val rms = sqrt(sum / n)
                if (rms < floor * 1.6) {
                    floor = (floor * 0.95 + rms * 0.05).coerceIn(60.0, 2500.0)
                    level += (1500.0 - level) * 0.01
                } else {
                    level = level * 0.9 + rms * 0.1
                }
                val gain = (3500.0 / level).coerceIn(2.0, 12.0)

                for (i in 0 until n) {
                    val v = (raw[i] * gain).toInt()
                    out[i] = (if (v > 32767) 32767 else if (v < -32768) -32768 else v).toShort()
                    utter.write(out[i].toInt() and 0xFF)
                    utter.write((out[i].toInt() shr 8) and 0xFF)
                }

                // Corte propio: si hay texto a medias y ~0,4 s de silencio, la frase se da por terminada (más rápido que el del modelo).
                val quiet = rms < floor * 1.8
                quietMs = if (quiet && lastPartial.isNotBlank()) quietMs + 100 else 0
                val forced = quietMs >= 400
                if (forced || rec.acceptWaveForm(out, n)) {
                    val text = json(if (forced) rec.finalResult else rec.result, "text")
                    if (forced) rec.reset()
                    quietMs = 0
                    val pcm = utter.toByteArray()
                    utter.reset()
                    lastPartial = ""
                    if (text.isNotBlank()) main.post { if (id == loopId) cb.onFinal(text, pcm) }
                } else {
                    val part = json(rec.partialResult, "partial")
                    if (part != lastPartial) {
                        lastPartial = part
                        if (part.isNotBlank()) main.post { if (id == loopId) cb.onPartial(part) }
                    }
                    // En silencio solo se guarda 1 s de «pre-audio» para no perder el inicio de la frase.
                    if (part.isBlank() && utter.size() > 64000) {
                        val keep = utter.toByteArray().takeLast(32000).toByteArray()
                        utter.reset()
                        utter.write(keep)
                    } else if (utter.size() > 480000) {
                        utter.reset() // frase de más de 15 s: se descarta el audio (queda solo el texto)
                    }
                }
            }
        } catch (e: Exception) {
            if (id == loopId) main.post { cb.onStatus(Status.ERROR, "Error del oído: ${e.message ?: e.javaClass.simpleName}") }
        } finally {
            try { ar?.stop() } catch (e: Exception) { }
            try { ar?.release() } catch (e: Exception) { }
            try { rec?.close() } catch (e: Exception) { }
        }
    }
}
