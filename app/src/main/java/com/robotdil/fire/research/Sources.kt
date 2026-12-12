package com.robotdil.fire.research

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

/** HTTP corto para investigar (timeouts cortos: una búsqueda lenta es una búsqueda inútil). */
internal object Web {
    const val AGENT = "AUREX/1.8 (asistente personal; github.com/fireeking87/fire-aii)"

    fun get(url: String, post: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 2500
            c.readTimeout = 3000
            c.setRequestProperty("User-Agent", AGENT)
            c.setRequestProperty("Accept-Language", "es")
            if (post != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write(post.toByteArray()) }
            }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun host(url: String): String = try {
        URL(url).host.removePrefix("www.")
    } catch (e: Exception) {
        url
    }
}

/** Un resultado de texto: título, extracto, enlace y (si hay) una imagen. */
internal class Hit(val title: String, val text: String, val url: String, val image: String? = null)

/** Wikipedia en español: artículos con extracto e imagen principal. */
internal object Wikipedia {
    fun search(topic: String, chars: Int, limit: Int): List<Hit> {
        val url = "https://es.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${Web.enc(topic)}&gsrlimit=$limit" +
            "&prop=extracts%7Cpageimages%7Cinfo&exintro=1&explaintext=1&exchars=$chars&exlimit=max" +
            "&piprop=thumbnail&pithumbsize=480&inprop=url&redirects=1&format=json"
        val pages = JSONObject(Web.get(url)).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        return pages.keys().asSequence().map { pages.getJSONObject(it) }
            .sortedBy { it.optInt("index", 99) }
            .mapNotNull { p ->
                val text = p.optString("extract").trim()
                if (text.isEmpty()) null
                else Hit(p.optString("title"), text, p.optString("fullurl"), p.optJSONObject("thumbnail")?.optString("source"))
            }.toList()
    }
}

/** Wikimedia Commons: fotos libres relacionadas con el tema. */
internal object Commons {
    private val okExt = listOf(".jpg", ".jpeg", ".png", ".webp")

    fun images(topic: String, limit: Int = 6): List<Hit> {
        val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=${Web.enc(topic)}" +
            "&gsrlimit=$limit&prop=imageinfo&iiprop=url&iiurlwidth=480&format=json"
        val pages = JSONObject(Web.get(url)).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        return pages.keys().asSequence().map { pages.getJSONObject(it) }
            .sortedBy { it.optInt("index", 99) }
            .mapNotNull { p ->
                val title = p.optString("title").removePrefix("File:")
                val info = p.optJSONArray("imageinfo")?.optJSONObject(0)
                val thumb = info?.optString("thumburl").orEmpty()
                if (thumb.isEmpty() || okExt.none { title.lowercase().endsWith(it) }) null
                else Hit(title.substringBeforeLast('.'), "", info?.optString("descriptionurl").orEmpty(), thumb)
            }.toList()
    }
}

/** DuckDuckGo (versión HTML): resultados web con su extracto. */
internal object DuckDuckGo {
    private val link = Regex("<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
    private val snippet = Regex("<a[^>]*class=\"result__snippet\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)

    fun search(query: String, limit: Int): List<Hit> {
        val html = Web.get("https://html.duckduckgo.com/html/", "q=${Web.enc(query)}&kl=es-es")
        val links = link.findAll(html).toList()
        val snips = snippet.findAll(html).toList()
        return links.mapIndexedNotNull { i, m ->
            val text = snips.getOrNull(i)?.groupValues?.get(1)?.let(::clean).orEmpty()
            if (text.isBlank()) null else Hit(clean(m.groupValues[2]), text.take(320), realUrl(m.groupValues[1]))
        }.take(limit)
    }

    private fun realUrl(href: String): String =
        Regex("uddg=([^&]+)").find(href)?.let { URLDecoder.decode(it.groupValues[1], "UTF-8") } ?: href

    private fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#x27;", "'").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim()
}
