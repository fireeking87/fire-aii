package com.robotdil.fire.services

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.robotdil.fire.core.normalizeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * Spotify real por su Web API (OAuth PKCE). Busca y reproduce EXACTAMENTE lo que se pide y dice qué puso.
 * Requiere: Client ID de tu app de Spotify, Spotify abierta o instalada y cuenta Premium (Spotify lo exige para controlar).
 * ESTADO: implementado según la documentación; no probado contra el servicio real.
 */
class SpotifyService(private val ctx: Context, private val auth: ServiceAuth) {
    companion object {
        const val PORT = 8888
        const val REDIRECT = "http://127.0.0.1:8888/callback"
        private const val SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing"
    }

    val connected: Boolean get() = !auth.prefs.getString("sp_refresh", "").isNullOrEmpty()

    /** Abre el navegador para iniciar sesión y espera el código. Devuelve un mensaje de resultado. */
    suspend fun connect(): String {
        val id = auth.state.value.spotifyId
        if (id.isBlank()) return "Falta el Client ID de Spotify."
        return try {
            val (verifier, challenge) = OAuthLoopback.pkce()
            val state = OAuthLoopback.random(12)
            val url = "https://accounts.spotify.com/authorize?" + Http.form(
                "client_id" to id, "response_type" to "code", "redirect_uri" to REDIRECT, "scope" to SCOPES,
                "state" to state, "code_challenge_method" to "S256", "code_challenge" to challenge
            )
            val code = coroutineScope {
                val d = async { OAuthLoopback.waitForCode(PORT, state) }
                delay(300)
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                d.await()
            }
            val r = withContext(Dispatchers.IO) {
                Http.request(
                    "POST", "https://accounts.spotify.com/api/token",
                    body = Http.form("grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT, "client_id" to id, "code_verifier" to verifier),
                    contentType = "application/x-www-form-urlencoded"
                )
            }
            if (r.code != 200) throw IOException("HTTP ${r.code} ${r.body.take(120)}")
            save(JSONObject(r.body))
            auth.refreshFlags()
            "Spotify conectada."
        } catch (e: Exception) {
            "No pude conectar Spotify: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun save(j: JSONObject) {
        val e = auth.prefs.edit()
        e.putString("sp_access", j.getString("access_token"))
        e.putLong("sp_exp", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000)
        if (j.optString("refresh_token").isNotEmpty()) e.putString("sp_refresh", j.getString("refresh_token"))
        e.apply()
    }

    private suspend fun token(): String? = withContext(Dispatchers.IO) {
        val refresh = auth.prefs.getString("sp_refresh", "") ?: ""
        if (refresh.isEmpty()) return@withContext null
        if (System.currentTimeMillis() < auth.prefs.getLong("sp_exp", 0) - 30_000) return@withContext auth.prefs.getString("sp_access", null)
        val r = Http.request(
            "POST", "https://accounts.spotify.com/api/token",
            body = Http.form("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to auth.state.value.spotifyId),
            contentType = "application/x-www-form-urlencoded"
        )
        if (r.code != 200) return@withContext null
        save(JSONObject(r.body))
        auth.prefs.getString("sp_access", null)
    }

    private fun err(r: Http.Res): String = when (r.code) {
        401 -> "Spotify pide volver a conectarla, señor (Ajustes → Cuentas)."
        403 -> "Spotify no me deja controlar la reproducción, señor; suele exigir cuenta Premium."
        429 -> "Spotify está limitando las peticiones, señor. Espere un momento."
        else -> "Spotify respondió con un error ${r.code}, señor."
    }

    /** Busca [query] y lo reproduce. Dice exactamente qué puso (sin «corregir» lo que usted pidió). */
    suspend fun play(query: String): String = withContext(Dispatchers.IO) {
        val t = token() ?: return@withContext "Spotify no está conectada, señor."
        try {
            val r = Http.request("GET", "https://api.spotify.com/v1/search?q=${URLEncoder.encode(query, "UTF-8")}&type=track,artist&limit=5", bearer = t)
            if (r.code != 200) return@withContext err(r)
            val j = JSONObject(r.body)
            val tracks = j.optJSONObject("tracks")?.optJSONArray("items")
            val artists = j.optJSONObject("artists")?.optJSONArray("items")
            val nq = normalizeText(query).trim()
            var body: String? = null
            var said = ""
            // Si lo pedido es el nombre de un artista, se pone el artista; si no, la canción más parecida.
            val a0 = artists?.optJSONObject(0)
            if (a0 != null && normalizeText(a0.optString("name")).trim() == nq) {
                body = JSONObject().put("context_uri", a0.getString("uri")).toString()
                said = "música de ${a0.optString("name")}"
            } else {
                val t0 = tracks?.optJSONObject(0) ?: return@withContext "No encontré «$query» en Spotify, señor."
                body = JSONObject().put("uris", org.json.JSONArray().put(t0.getString("uri"))).toString()
                said = "${t0.optString("name")}, de ${t0.optJSONArray("artists")?.optJSONObject(0)?.optString("name") ?: "?"}"
            }
            var p = Http.request("PUT", "https://api.spotify.com/v1/me/player/play", bearer = t, body = body)
            if (p.code == 404) { // sin dispositivo activo: se activa uno o se abre la app
                if (!wakeDevice(t)) return@withContext "Abrí Spotify pero aún no hay dispositivo activo, señor. Intente de nuevo en un momento."
                p = Http.request("PUT", "https://api.spotify.com/v1/me/player/play", bearer = t, body = body)
            }
            if (p.code in 200..299) "Enseguida, señor: $said." else err(p)
        } catch (e: Exception) {
            "No pude hablar con Spotify, señor: ${e.message ?: e.javaClass.simpleName}."
        }
    }

    private suspend fun wakeDevice(t: String): Boolean {
        fun devices(): org.json.JSONArray? {
            val d = Http.request("GET", "https://api.spotify.com/v1/me/player/devices", bearer = t)
            return if (d.code == 200) JSONObject(d.body).optJSONArray("devices") else null
        }
        var list = devices()
        if (list == null || list.length() == 0) {
            ctx.packageManager.getLaunchIntentForPackage("com.spotify.music")?.let {
                ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            delay(3500)
            list = devices()
        }
        val dev = list?.optJSONObject(0) ?: return false
        Http.request("PUT", "https://api.spotify.com/v1/me/player", bearer = t, body = JSONObject().put("device_ids", org.json.JSONArray().put(dev.getString("id"))).put("play", false).toString())
        delay(600)
        return true
    }

    suspend fun nowPlaying(): String = withContext(Dispatchers.IO) {
        val t = token() ?: return@withContext "Spotify no está conectada, señor."
        try {
            val r = Http.request("GET", "https://api.spotify.com/v1/me/player/currently-playing", bearer = t)
            if (r.code == 204 || r.body.isBlank()) return@withContext "No suena nada ahora, señor."
            if (r.code != 200) return@withContext err(r)
            val it = JSONObject(r.body).optJSONObject("item") ?: return@withContext "No suena nada ahora, señor."
            "Suena ${it.optString("name")}, de ${it.optJSONArray("artists")?.optJSONObject(0)?.optString("name") ?: "?"}."
        } catch (e: Exception) {
            "No pude consultar Spotify, señor."
        }
    }
}
