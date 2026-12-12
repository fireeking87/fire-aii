package com.robotdil.fire.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Clima real y rápido con Open-Meteo (gratis, sin clave): una búsqueda de la ciudad y una consulta del pronóstico.
 * ESTADO: implementado; no probado contra el servicio real desde el entorno de desarrollo.
 */
object Weather {
    private val trigger = Regex("clima|temperatura|llover|lluvia|pronostico|hace (?:frio|calor)")
    private val skip = Regex("^(hoy|manana|ahora|esta|este|el dia|la semana|por favor)\\b")

    fun isWeather(text: String) = trigger.containsMatchIn(normalizeText(text))

    /** Ciudad dicha en la frase («clima en San Salvador»), o null si no dijo ninguna. */
    fun cityIn(text: String): String? {
        val n = normalizeText(text)
        val m = Regex("(?:clima|tiempo|temperatura|pronostico|lluvia|llover)\\s+(?:de hoy\\s+|de manana\\s+|ahora\\s+)?(?:en|de|para)\\s+(?:la ciudad de\\s+)?([a-z ]{3,40})").find(n)
            ?: return null
        val c = m.groupValues[1].trim().replace(Regex("\\s+(hoy|ahora|manana|por favor)$"), "").trim()
        return if (c.isEmpty() || skip.containsMatchIn(c)) null else c
    }

    suspend fun report(city: String): String = withContext(Dispatchers.IO) {
        val geo = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?name=" + URLEncoder.encode(city, "UTF-8") + "&count=1&language=es&format=json"))
        val r = geo.optJSONArray("results")?.optJSONObject(0) ?: throw IOException("no encontré la ciudad «$city»")
        val name = r.optString("name", city)
        val f = JSONObject(
            get(
                "https://api.open-meteo.com/v1/forecast?latitude=${r.getDouble("latitude")}&longitude=${r.getDouble("longitude")}" +
                    "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1"
            )
        )
        val cur = f.getJSONObject("current")
        val d = f.getJSONObject("daily")
        val now = Math.round(cur.getDouble("temperature_2m"))
        val feels = Math.round(cur.getDouble("apparent_temperature"))
        val max = Math.round(d.getJSONArray("temperature_2m_max").getDouble(0))
        val min = Math.round(d.getJSONArray("temperature_2m_min").getDouble(0))
        val rain = d.getJSONArray("precipitation_probability_max").optInt(0, 0)
        "En $name hay $now grados, ${describe(cur.getInt("weather_code"))}; sensación de $feels. " +
            "Hoy: máxima $max, mínima $min y $rain % de probabilidad de lluvia."
    }

    private fun describe(code: Int) = when (code) {
        0 -> "despejado"
        1 -> "mayormente despejado"
        2 -> "parcialmente nublado"
        3 -> "nublado"
        45, 48 -> "con niebla"
        in 51..57 -> "con llovizna"
        in 61..67 -> "con lluvia"
        in 71..77 -> "con nieve"
        in 80..82 -> "con chubascos"
        in 95..99 -> "con tormenta"
        else -> "variable"
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 2500
            c.readTimeout = 3000
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
