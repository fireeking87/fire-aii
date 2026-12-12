package com.robotdil.fire.services

import java.net.HttpURLConnection
import java.net.URL

/** Cliente HTTP mínimo para las APIs de los servicios. */
object Http {
    class Res(val code: Int, val body: String)

    fun request(
        method: String, url: String, bearer: String? = null, body: String? = null,
        contentType: String = "application/json", extra: Map<String, String> = emptyMap()
    ): Res {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 6000
            c.readTimeout = 10000
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer $bearer")
            extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", contentType)
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val s = if (code in 200..299) c.inputStream else c.errorStream
            return Res(code, s?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }

    fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { java.net.URLEncoder.encode(it.first, "UTF-8") + "=" + java.net.URLEncoder.encode(it.second, "UTF-8") }
}
