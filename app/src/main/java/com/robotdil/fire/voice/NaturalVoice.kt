package com.robotdil.fire.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tu voz de ElevenLabs. Cada frase que suena se guarda en el teléfono: la segunda vez suena al instante y SIN internet.
 * [prewarm] descarga de antemano las frases fijas (saludos, «¿Necesita algo más, señor?»…) cuando hay internet.
 * Lo que nunca se ha dicho y no hay internet lo dice la voz del teléfono (no se puede inventar tu voz sin conexión).
 * Si ElevenLabs falla, avisa con [Callbacks.onFail] antes de sonar nada y el motor usa la voz del teléfono.
 *
 * ESTADO: implementada según la documentación de ElevenLabs; no probada contra el servicio real.
 */
class NaturalVoice(private val dir: File, private val cb: Callbacks) {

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

    // ---- Caché en disco ----

    private fun fileFor(text: String, model: String, voiceId: String): File {
        val h = MessageDigest.getInstance("SHA-1").digest("${voiceId.trim()}|${model.trim()}|$text".toByteArray())
        return File(dir, h.joinToString("") { "%02x".format(it) } + ".pcm")
    }

    private fun readCached(f: File): Chunk? = try {
        if (!f.exists()) null else {
            val b = f.readBytes()
            val rate = ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
            f.setLastModified(System.currentTimeMillis())
            Chunk(b.copyOfRange(2, b.size), rate)
        }
    } catch (e: Exception) {
        null
    }

    private fun writeCached(f: File, c: Chunk) {
        try {
            dir.mkdirs()
            val tmp = File(dir, f.name + ".tmp")
            tmp.writeBytes(byteArrayOf((c.rate shr 8).toByte(), c.rate.toByte()) + c.pcm)
            tmp.renameTo(f)
            trim()
        } catch (e: Exception) {
            // Sin espacio o sin permiso: simplemente no se guarda.
        }
    }

    /** Mantiene la caché por debajo de ~120 MB borrando lo más antiguo. */
    private fun trim() {
        val files = dir.listFiles()?.filter { it.name.endsWith(".pcm") }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        if (total <= 150_000_000L) return
        for (f in files) {
            if (total <= 120_000_000L) break
            total -= f.length()
            f.delete()
        }
    }

    /** true si todas las frases ya están guardadas (suenan sin internet). */
    fun isCached(parts: List<String>, model: String, voiceId: String): Boolean =
        parts.map(::cleanText).filter { it.isNotEmpty() }.all { fileFor(it, model, voiceId).exists() }

    /** Descarga y guarda las frases que falten (en segundo plano, una por una). */
    fun prewarm(phrases: List<String>, key: String, model: String, voiceId: String) {
        Thread {
            for (raw in phrases) {
                val t = cleanText(raw)
                val f = fileFor(t, model, voiceId)
                if (t.isEmpty() || f.exists()) continue
                try {
                    fetchEleven(t, key, model, voiceId, null) { true }?.let { writeCached(f, it) }
                } catch (e: Exception) {
                    return@Thread // sin internet o clave mala: se intentará otro día
                }
            }
        }.start()
    }

    // ---- Reproducción ----

    /** Dice las frases en orden; cada una se guarda aparte para poder reutilizarla. */
    fun speak(parts: List<String>, key: String, model: String, voiceId: String) {
        val gen = ++generation
        releaseTrack()
        val texts = parts.map(::cleanText).filter { it.isNotEmpty() }
        if (texts.isEmpty()) {
            main.post { if (gen == generation) cb.onDone() }
            return
        }
        val queue = LinkedBlockingQueue<Chunk>()
        val started = AtomicBoolean(false)
        Thread {
            var failure: String? = null
            for (t in texts) {
                if (gen != generation) return@Thread
                try {
                    val f = fileFor(t, model, voiceId)
                    val hit = readCached(f)
                    if (hit != null) queue.put(hit)
                    else fetchEleven(t, key, model, voiceId, queue) { gen == generation }?.let { writeCached(f, it) }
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

    /**
     * ElevenLabs en STREAMING: el audio empieza a sonar con el primer trozo que llega (no espera a la frase completa).
     * Pide PCM crudo; si el plan no permite un formato, prueba el siguiente. Devuelve el audio completo (para guardar en disco).
     */
    private fun fetchEleven(text: String, key: String, model: String, voiceId: String, queue: LinkedBlockingQueue<Chunk>?, alive: () -> Boolean): Chunk? {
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
                        while (alive()) {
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
                                queue?.put(Chunk(bytes, rate))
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
}
