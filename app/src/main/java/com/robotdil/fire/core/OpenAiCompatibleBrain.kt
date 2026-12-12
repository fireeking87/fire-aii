package com.robotdil.fire.core

import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.data.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cerebro por API compatible con "chat/completions" (formato OpenAI).
 * Sirve tanto para un servidor local en tu red (Ollama, llama.cpp server, LM Studio...) como para un servicio remoto.
 *
 * ESTADO: implementado pero NO probado contra ningún servidor real todavía.
 * Privacidad: al usarlo, el texto de la conversación y los datos autorizados se envían a la URL configurada.
 */
class OpenAiCompatibleBrain(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    private val label: String = "API compatible"
) : BrainProvider {

    override val id = "openai"
    override val displayName = "$label ($model)"
    override val isDemo = false

    override suspend fun reply(req: BrainRequest): BrainReply = withContext(Dispatchers.IO) {
        val endpoint = baseUrl.trim().trimEnd('/').let {
            if (it.endsWith("/chat/completions")) it else "$it/chat/completions"
        }

        val system = buildString {
            append(req.systemPrompt)
            if (req.facts.isNotEmpty()) {
                append("\n\nDatos que el usuario autorizó recordar:\n")
                req.facts.forEach { append("- ").append(it).append('\n') }
            }
            if (req.web.isNotBlank()) {
                append("\nDatos que acabas de encontrar en internet. Responde SOLO con ellos, directo y fácil de entender; ")
                append("NO digas «según…» ni nombres la fuente y NO agregues nada que no esté aquí. ")
                append("Si no contestan lo que se preguntó, dilo en una frase. Ya buscaste: NO escribas [BUSCAR].\n").append(req.web).append('\n')
            }
            if (req.knowledge.isNotEmpty()) {
                append("\nConocimientos de tu biblioteca relevantes (úsalos solo si ayudan):\n")
                req.knowledge.forEach { append("- ").append(it.title).append(": ").append(it.content).append('\n') }
            }
        }

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", system))
        req.history.forEach {
            messages.put(
                JSONObject()
                    .put("role", if (it.role == Role.USER) "user" else "assistant")
                    .put("content", it.text)
            )
        }
        messages.put(JSONObject().put("role", "user").put("content", req.userText))

        val baseJson = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("stream", false)
            .put("max_tokens", 120)
            .put("temperature", 0.7)

        fun post(body: String): BrainReply {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 60_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            if (apiKey.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val detail = try {
                    val j = JSONObject(text)
                    val err = j.opt("error") ?: (if (j.length() > 0) null else null)
                    when (err) {
                        is JSONObject -> err.optString("message")
                        is String -> err
                        else -> ""
                    }
                } catch (e: Exception) {
                    ""
                }
                val hint = when (code) {
                    401, 403 -> "revisa la clave API"
                    404 -> "revisa el nombre del modelo"
                    429 -> "límite de uso alcanzado, espera un momento"
                    else -> ""
                }
                throw IOException("HTTP $code" + (if (hint.isNotEmpty()) " ($hint)" else "") + (if (detail.isNotBlank()) ": ${detail.take(140)}" else ""))
            }

            val content = JSONObject(text)
                .getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
            return parseEmotionTag(content)
        } finally {
            conn.disconnect()
        }
        }

        // Gemini: sin «razonamiento» para responder más rápido; si el modelo no admite ese parámetro, se reintenta sin él.
        if (label == "Gemini") {
            try {
                post(JSONObject(baseJson.toString()).put("reasoning_effort", "none").toString())
            } catch (e: IOException) {
                if (e.message?.startsWith("HTTP 400") == true) post(baseJson.toString()) else throw e
            }
        } else post(baseJson.toString())
    }

    private fun parseEmotionTag(raw: String): BrainReply {
        val m = Regex("^\\s*\\[(feliz|triste|sorprendido|curioso|enojado)]\\s*", RegexOption.IGNORE_CASE).find(raw)
        if (m == null) return BrainReply(raw.trim(), null)
        val emotion = when (m.groupValues[1].lowercase()) {
            "feliz" -> Emotion.HAPPY
            "triste" -> Emotion.SAD
            "sorprendido" -> Emotion.SURPRISED
            "curioso" -> Emotion.CURIOUS
            "enojado" -> Emotion.ANGRY
            else -> null
        }
        return BrainReply(raw.removeRange(m.range).trim(), emotion)
    }
}
