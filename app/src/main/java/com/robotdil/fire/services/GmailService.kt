package com.robotdil.fire.services

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

/**
 * Gmail real (solo LECTURA) por su API con OAuth PKCE. Usa un cliente OAuth tipo «Aplicación de escritorio» de TU proyecto
 * de Google Cloud (Client ID + secreto). Escribe correos por otra vía (borrador en Gmail que tú envías).
 * Ojo: si el proyecto está en modo «Prueba», Google caduca el permiso a los 7 días y hay que volver a conectar.
 * ESTADO: implementado según la documentación; no probado contra el servicio real.
 */
class GmailService(private val ctx: Context, private val auth: ServiceAuth) {
    companion object {
        const val PORT = 8765
        private const val REDIRECT = "http://127.0.0.1:8765"
        private const val SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
    }

    val connected: Boolean get() = !auth.prefs.getString("g_refresh", "").isNullOrEmpty()

    suspend fun connect(): String {
        val s = auth.state.value
        if (s.googleId.isBlank() || s.googleSecret.isBlank()) return "Faltan el Client ID y el secreto de Google."
        return try {
            val (verifier, challenge) = OAuthLoopback.pkce()
            val state = OAuthLoopback.random(12)
            val url = "https://accounts.google.com/o/oauth2/v2/auth?" + Http.form(
                "client_id" to s.googleId, "redirect_uri" to REDIRECT, "response_type" to "code", "scope" to SCOPE,
                "state" to state, "code_challenge_method" to "S256", "code_challenge" to challenge,
                "access_type" to "offline", "prompt" to "consent"
            )
            val code = coroutineScope {
                val d = async { OAuthLoopback.waitForCode(PORT, state) }
                delay(300)
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                d.await()
            }
            val r = withContext(Dispatchers.IO) {
                Http.request(
                    "POST", "https://oauth2.googleapis.com/token",
                    body = Http.form(
                        "grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT,
                        "client_id" to s.googleId, "client_secret" to s.googleSecret, "code_verifier" to verifier
                    ),
                    contentType = "application/x-www-form-urlencoded"
                )
            }
            if (r.code != 200) throw IOException("HTTP ${r.code} ${r.body.take(140)}")
            save(JSONObject(r.body))
            auth.refreshFlags()
            "Gmail conectado."
        } catch (e: Exception) {
            "No pude conectar Gmail: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun save(j: JSONObject) {
        val e = auth.prefs.edit()
        e.putString("g_access", j.getString("access_token"))
        e.putLong("g_exp", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000)
        if (j.optString("refresh_token").isNotEmpty()) e.putString("g_refresh", j.getString("refresh_token"))
        e.apply()
    }

    private suspend fun token(): String? = withContext(Dispatchers.IO) {
        val refresh = auth.prefs.getString("g_refresh", "") ?: ""
        if (refresh.isEmpty()) return@withContext null
        if (System.currentTimeMillis() < auth.prefs.getLong("g_exp", 0) - 30_000) return@withContext auth.prefs.getString("g_access", null)
        val s = auth.state.value
        val r = Http.request(
            "POST", "https://oauth2.googleapis.com/token",
            body = Http.form("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to s.googleId, "client_secret" to s.googleSecret),
            contentType = "application/x-www-form-urlencoded"
        )
        if (r.code != 200) return@withContext null
        save(JSONObject(r.body))
        auth.prefs.getString("g_access", null)
    }

    private fun sender(from: String): String = from.substringBefore('<').trim().trim('"').ifEmpty { from.trim('<', '>') }

    private class Mail(val from: String, val subject: String, val snippet: String)

    private suspend fun fetch(t: String, max: Int, query: String): Pair<Int, List<Mail>> = coroutineScope {
        val list = Http.request("GET", "https://gmail.googleapis.com/v1/users/me/messages?maxResults=$max&q=${java.net.URLEncoder.encode(query, "UTF-8")}", bearer = t)
        if (list.code != 200) throw IOException(if (list.code == 401) "Gmail pide volver a conectarlo (Ajustes → Cuentas)" else "error ${list.code}")
        val ids = JSONObject(list.body).optJSONArray("messages")
        val total = JSONObject(list.body).optInt("resultSizeEstimate", 0)
        val mails = (0 until (ids?.length() ?: 0)).map { i ->
            async(Dispatchers.IO) {
                val m = Http.request(
                    "GET",
                    "https://gmail.googleapis.com/v1/users/me/messages/${ids!!.getJSONObject(i).getString("id")}?format=metadata&metadataHeaders=From&metadataHeaders=Subject",
                    bearer = t
                )
                val j = JSONObject(m.body)
                val hs = j.optJSONObject("payload")?.optJSONArray("headers")
                var from = ""; var subj = ""
                for (k in 0 until (hs?.length() ?: 0)) {
                    val h = hs!!.getJSONObject(k)
                    if (h.optString("name").equals("From", true)) from = h.optString("value")
                    if (h.optString("name").equals("Subject", true)) subj = h.optString("value")
                }
                Mail(sender(from), subj.ifBlank { "sin asunto" }, j.optString("snippet"))
            }
        }.awaitAll()
        total to mails
    }

    /** Resumen hablado de los correos sin leer de la bandeja de entrada. */
    suspend fun unread(): String = withContext(Dispatchers.IO) {
        val t = token() ?: return@withContext "Gmail no está conectado, señor."
        try {
            val (total, mails) = fetch(t, 4, "is:unread in:inbox")
            if (mails.isEmpty()) return@withContext "No tiene correos sin leer, señor."
            val head = if (total > mails.size) "Tiene unos $total correos sin leer, señor. Los más recientes: " else "Tiene ${mails.size} ${if (mails.size == 1) "correo" else "correos"} sin leer, señor: "
            head + mails.joinToString("; ") { "de ${it.from}, ${it.subject}" } + "."
        } catch (e: Exception) {
            "No pude revisar Gmail, señor: ${e.message ?: e.javaClass.simpleName}."
        }
    }

    /** Lee el último correo recibido (remitente, asunto y el inicio del mensaje). */
    suspend fun latest(): String = withContext(Dispatchers.IO) {
        val t = token() ?: return@withContext "Gmail no está conectado, señor."
        try {
            val (_, mails) = fetch(t, 1, "in:inbox")
            val m = mails.firstOrNull() ?: return@withContext "No encontré correos, señor."
            "El último es de ${m.from}, asunto: ${m.subject}. Dice: ${m.snippet.take(280)}"
        } catch (e: Exception) {
            "No pude leer Gmail, señor: ${e.message ?: e.javaClass.simpleName}."
        }
    }
}
