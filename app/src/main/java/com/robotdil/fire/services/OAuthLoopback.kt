package com.robotdil.fire.services

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Inicio de sesión OAuth con PKCE sin servidor propio: el navegador del teléfono vuelve a http://127.0.0.1:PUERTO
 * y la app, que está escuchando ahí, recibe el código. Nada pasa por terceros.
 */
object OAuthLoopback {

    fun random(n: Int = 32): String {
        val b = ByteArray(n)
        SecureRandom().nextBytes(b)
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    /** (verifier, challenge) de PKCE con SHA-256. */
    fun pkce(): Pair<String, String> {
        val v = random(48)
        val ch = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(v.toByteArray()), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        return v to ch
    }

    /** Espera (hasta [timeoutMs]) la redirección con ?code=…&state=…; verifica el state y devuelve el código. */
    suspend fun waitForCode(port: Int, state: String, timeoutMs: Int = 180_000): String = withContext(Dispatchers.IO) {
        val server = ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))
        try {
            server.soTimeout = timeoutMs
            while (true) {
                val s = server.accept()
                s.use { sock ->
                    val line = sock.getInputStream().bufferedReader().readLine() ?: ""
                    val q = line.substringAfter('?', "").substringBefore(' ')
                    val params = q.split('&').filter { it.contains('=') }
                        .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
                    val ok = params["code"] != null && params["state"] == state
                    val html = if (ok) "Listo. Ya puede volver a AUREX." else "Algo no salió bien. Vuelva a AUREX e intente de nuevo."
                    sock.getOutputStream().write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nConnection: close\r\n\r\n" +
                            "<html><body style='font-family:sans-serif;background:#0a0620;color:#f1e6ff;text-align:center;padding-top:30vh'>" +
                            "<h2>AUREX</h2><p>$html</p></body></html>").toByteArray()
                    )
                    if (ok) return@withContext params["code"]!!
                    if (params["error"] != null) throw IOException("el servicio devolvió: ${params["error"]}")
                }
            }
            @Suppress("UNREACHABLE_CODE")
            ""
        } catch (e: java.net.SocketTimeoutException) {
            throw IOException("se acabó el tiempo esperando el inicio de sesión")
        } finally {
            server.close()
        }
    }
}
