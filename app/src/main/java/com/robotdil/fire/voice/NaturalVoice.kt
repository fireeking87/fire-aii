package com.robotdil.fire.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Voz natural: síntesis neuronal de Gemini (requiere internet y clave de Gemini).
 * Para bajar la espera, la primera frase se pide sola y se reproduce mientras se pide el resto.
 * Si falla (sin internet, cuota, modelo mal escrito), avisa con [Callbacks.onFail] antes de sonar nada
 * y el motor usa la voz del teléfono.
 *
 * ESTADO: implementada según la documentación de Gemini, NO probada contra el servicio real.
 */
class NaturalVoice(private val cb: Callbacks) {

    interface Callbacks {
        fun onStart()
        fun onDone()
        fun onFail(message: String)
    }

    private class Chunk(val pcm: ByteArray, val rate: Int)

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var generation = 0
    @Volatile private var track: AudioTrack? = null
    private val end = Chunk(ByteArray(0), 0)
    /** Frases cortas repetidas (ej. «¿Qué necesitas?») se piden una sola vez: la segunda vez suenan al instante. */
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Chunk>()

    fun speak(text: String, key: String, model: String, voice: String, eleven: Boolean = false) {
        val gen = ++generation
        releaseTrack()
        val parts = if (eleven) listOf(cleanText(text)).filter { it.isNotEmpty() } else groupForRequests(text)
        if (parts.isEmpty()) {
            main.post { if (gen == generation) cb.onDone() }
            return
        }
        val queue = LinkedBlockingQueue<Chunk>()
        val started = AtomicBoolean(false)
        Thread {
            var failure: String? = null
            for (p in parts) {
                if (gen != generation) return@Thread
                try {
                    val ck = "$eleven|$model|$voice|$p"
                    val hit = if (p.length <= 40) cache[ck] else null
                    if (hit != null) {
                        queue.put(hit)
                    } else if (eleven) {
                        val whole = streamEleven(p, key, model, voice, queue, gen)
                        if (whole != null && p.length <= 40) cache[ck] = whole
                    } else {
                        val chunk = fetch(p, key, model, voice)
                        if (p.length <= 40) cache[ck] = chunk
                        queue.put(chunk)
                    }
                } catch (e: Exception) {
                    failure = e.message ?: e.javaClass.simpleName
                    break
                }
            }
            if (failure != null && !started.get() && gen == generation) {
                main.post { if (gen == generation) cb.onFail(failure) }
            }
            queue.put(end)
        }.start()
        Thread { play(gen, queue, started) }.start()
    }

    fun stop() {
        generation++
        releaseTrack()
    }

    private fun releaseTrack() {
        val t = track
        track = null
        try {
            t?.pause()
            t?.flush()
            t?.release()
        } catch (e: Exception) {
            // Ya liberado.
        }
    }

    private fun play(gen: Int, queue: LinkedBlockingQueue<Chunk>, started: AtomicBoolean) {
        var at: AudioTrack? = null
        var frames = 0L
        try {
            while (gen == generation) {
                val c = queue.take()
                if (c === end) break
                if (at == null) {
                    at = buildTrack(c.rate)
                    track = at
                    at.play()
                    started.set(true)
                    main.post { if (gen == generation) cb.onStart() }
                }
                at.write(c.pcm, 0, c.pcm.size)
                frames += c.pcm.size / 2
            }
            if (at != null && gen == generation) {
                // Esperar a que termine de sonar lo que quedó en el búfer.
                val limit = System.currentTimeMillis() + 4000
                while (gen == generation && at.playbackHeadPosition < frames && System.currentTimeMillis() < limit) {
                    Thread.sleep(30)
                }
            }
        } catch (e: Exception) {
            // Reproducción cancelada o error de audio: se cierra igual.
        } finally {
            if (gen == generation) {
                releaseTrack()
                if (started.get()) main.post { if (gen == generation) cb.onDone() }
            }
        }
    }

    private fun buildTrack(rate: Int): AudioTrack {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(min, rate))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun cleanText(text: String): String = text
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("[*_#`~>|\\[\\]{}]"), "")
        .replace(Regex("[\\p{So}\\p{Cs}]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(1500)

    /** Primera frase sola (para empezar rápido) y el resto junto: así cada respuesta cuesta como mucho 2 peticiones. */
    private fun groupForRequests(text: String): List<String> {
        val clean = text
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_#`~>|\\[\\]{}]"), "")
            .replace(Regex("[\\p{So}\\p{Cs}]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1500)
        if (clean.isEmpty()) return emptyList()
        val sentences = Regex("(?<=[.!?…])\\s+").split(clean).map { it.trim() }.filter { it.isNotEmpty() }
        if (sentences.size <= 1) return listOf(clean)
        return listOf(sentences.first(), sentences.drop(1).joinToString(" "))
    }

    private fun fetch(text: String, key: String, model: String, voice: String): Chunk {
        val body = JSONObject()
            .put("model", model)
            .put(
                "input",
                JSONArray().put(
                    JSONObject()
                        .put("type", "user_input")
                        .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
                )
            )
            .put("response_format", JSONObject().put("type", "audio"))
            .put(
                "generation_config",
                JSONObject().put("speech_config", JSONArray().put(JSONObject().put("voice", voice)))
            )
            .toString()

        val conn = URL("https://generativelanguage.googleapis.com/v1beta/interactions").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key.trim())
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException("HTTP $code ${errorMessage(raw)}".trim())
            val b64 = findAudio(JSONObject(raw)) ?: throw IOException("la respuesta no trajo audio")
            return decode(Base64.decode(b64, Base64.DEFAULT))
        } finally {
            conn.disconnect()
        }
    }

    /**
     * ElevenLabs en STREAMING: el audio empieza a sonar con el primer trozo que llega (no espera a la frase completa).
     * Pide PCM crudo; si el plan no permite un formato, prueba el siguiente. Devuelve el audio completo (para guardar en caché).
     */
    private fun streamEleven(text: String, key: String, model: String, voiceId: String, queue: LinkedBlockingQueue<Chunk>, gen: Int): Chunk? {
        val body = JSONObject().put("text", text).put("model_id", model.ifBlank { "eleven_flash_v2_5" }).toString()
        var last = IOException("ElevenLabs no respondió")
        for ((format, rate) in listOf("pcm_24000" to 24000, "pcm_22050" to 22050, "pcm_16000" to 16000)) {
            val conn = URL(
                "https://api.elevenlabs.io/v1/text-to-speech/${voiceId.trim()}/stream?output_format=$format"
            ).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.connectTimeout = 8_000
                conn.readTimeout = 20_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("xi-api-key", key.trim())
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code in 200..299) {
                    val all = java.io.ByteArrayOutputStream()
                    var carry = -1
                    val buf = ByteArray(4800)
                    conn.inputStream.use { input ->
                        while (gen == generation) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n == 0) continue
                            var bytes = buf.copyOf(n)
                            if (carry >= 0) bytes = byteArrayOf(carry.toByte()) + bytes
                            carry = -1
                            if (bytes.size % 2 == 1) {
                                carry = bytes.last().toInt() and 0xFF
                                bytes = bytes.copyOf(bytes.size - 1)
                            }
                            if (bytes.isNotEmpty()) {
                                all.write(bytes)
                                queue.put(Chunk(bytes, rate))
                            }
                        }
                    }
                    if (all.size() == 0) throw IOException("ElevenLabs no devolvió audio")
                    return Chunk(all.toByteArray(), rate)
                }
                val raw = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val msg = try {
                    val d = JSONObject(raw).opt("detail")
                    if (d is JSONObject) d.optString("message").ifBlank { d.optString("status") } else d?.toString().orEmpty()
                } catch (e: Exception) {
                    raw
                }
                val hint = when (code) {
                    401 -> " (clave incorrecta o sin permiso de Text to Speech)"
                    404 -> " (Voice ID no encontrado)"
                    402 -> " (tu plan no permite esto)"
                    429 -> " (límite de uso)"
                    else -> ""
                }
                last = IOException("ElevenLabs HTTP $code$hint ${msg.take(120)}".trim())
                if (code == 401 || code == 404 || code == 429) throw last
            } finally {
                conn.disconnect()
            }
        }
        throw last
    }

    private fun errorMessage(raw: String): String = try {
        JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty().take(140)
    } catch (e: Exception) {
        raw.take(100)
    }

    /** Busca en el JSON el último bloque de tipo audio con datos en base64. */
    private fun findAudio(node: Any?): String? {
        var found: String? = null
        when (node) {
            is JSONObject -> {
                val data = node.optString("data")
                if (node.optString("type") == "audio" && data.isNotEmpty()) found = data
                val it = node.keys()
                while (it.hasNext()) findAudio(node.opt(it.next()))?.let { f -> found = f }
            }
            is JSONArray -> for (i in 0 until node.length()) findAudio(node.opt(i))?.let { f -> found = f }
        }
        return found
    }

    /** Acepta WAV (con cabecera) o PCM crudo de 16 bits a 24 kHz. */
    private fun decode(bytes: ByteArray): Chunk {
        if (bytes.size > 44 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) {
            val rate = (bytes[24].toInt() and 0xFF) or ((bytes[25].toInt() and 0xFF) shl 8) or
                ((bytes[26].toInt() and 0xFF) shl 16) or ((bytes[27].toInt() and 0xFF) shl 24)
            var i = 12
            while (i + 8 <= bytes.size) {
                val id = String(bytes, i, 4, Charsets.US_ASCII)
                val size = (bytes[i + 4].toInt() and 0xFF) or ((bytes[i + 5].toInt() and 0xFF) shl 8) or
                    ((bytes[i + 6].toInt() and 0xFF) shl 16) or ((bytes[i + 7].toInt() and 0xFF) shl 24)
                if (id == "data") {
                    val start = i + 8
                    val len = if (size <= 0 || start + size > bytes.size) bytes.size - start else size
                    return Chunk(bytes.copyOfRange(start, start + len), if (rate in 8000..48000) rate else 24000)
                }
                i += 8 + maxOf(size, 0)
            }
            return Chunk(bytes.copyOfRange(44, bytes.size), if (rate in 8000..48000) rate else 24000)
        }
        return Chunk(bytes, 24000)
    }
}
