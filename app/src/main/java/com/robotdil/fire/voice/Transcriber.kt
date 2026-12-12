package com.robotdil.fire.voice

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Transcripción más precisa con internet: manda el audio de UNA frase (solo cuando se dirigió a AUREX) a Gemini.
 * Si falla o tarda, el motor sigue con el texto del reconocedor local.
 * ESTADO: implementada según el formato compatible con OpenAI de Gemini (input_audio); no probada contra el servicio real.
 */
object Transcriber {

    suspend fun transcribe(pcm: ByteArray, key: String, model: String, vocab: String = ""): String = withContext(Dispatchers.IO) {
        val b64 = Base64.encodeToString(wav(pcm), Base64.NO_WRAP)
        val content = JSONArray()
            .put(
                JSONObject().put("type", "text").put(
                    "text",
                    "Transcribe literalmente este audio en español (puede haber palabras en inglés o nombres de tecnología). " +
                        "El usuario habla con un asistente llamado Aurex: si dice su nombre, escríbelo «Aurex». " +
                        "Escribe exactamente lo que se dijo, sin corregir ni reemplazar palabras por otras parecidas. Vocabulario posible: $vocab. " +
                        "Responde SOLO con la transcripción, sin comillas ni comentarios. Si no hay voz clara, responde vacío."
                )
            )
            .put(JSONObject().put("type", "input_audio").put("input_audio", JSONObject().put("data", b64).put("format", "wav")))
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            .put("max_tokens", 120)
            .put("temperature", 0)
            .toString()
        val c = URL("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 3000
            c.readTimeout = 3500
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Authorization", "Bearer ${key.trim()}")
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            val raw = c.inputStream.bufferedReader().use { it.readText() }
            JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
                .trim('"', '«', '»')
        } finally {
            c.disconnect()
        }
    }

    /** Whisper en Groq: fiel a lo dicho, con vocabulario como pista (nombres de artistas, marcas). */
    suspend fun whisper(pcm: ByteArray, key: String, vocab: String): String = withContext(Dispatchers.IO) {
        val boundary = "----aurex" + System.nanoTime()
        val out = java.io.ByteArrayOutputStream()
        fun field(n: String, v: String) {
            out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$n\"\r\n\r\n$v\r\n".toByteArray())
        }
        field("model", "whisper-large-v3-turbo")
        field("language", "es")
        field("response_format", "text")
        field("temperature", "0")
        field("prompt", "Aurex, " + vocab)
        out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.wav\"\r\nContent-Type: audio/wav\r\n\r\n".toByteArray())
        out.write(wav(pcm))
        out.write("\r\n--$boundary--\r\n".toByteArray())
        val c = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 3000
            c.readTimeout = 3500
            c.doOutput = true
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.setRequestProperty("Authorization", "Bearer ${key.trim()}")
            c.outputStream.use { it.write(out.toByteArray()) }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }.trim()
        } finally {
            c.disconnect()
        }
    }

    private fun wav(pcm: ByteArray): ByteArray {
        val rate = 16000
        val h = ByteArray(44)
        fun i32(o: Int, v: Int) { for (k in 0..3) h[o + k] = ((v shr (8 * k)) and 0xFF).toByte() }
        fun i16(o: Int, v: Int) { for (k in 0..1) h[o + k] = ((v shr (8 * k)) and 0xFF).toByte() }
        "RIFF".toByteArray().copyInto(h, 0); i32(4, 36 + pcm.size)
        "WAVEfmt ".toByteArray().copyInto(h, 8); i32(16, 16); i16(20, 1); i16(22, 1)
        i32(24, rate); i32(28, rate * 2); i16(32, 2); i16(34, 16)
        "data".toByteArray().copyInto(h, 36); i32(40, pcm.size)
        return h + pcm
    }
}
