package com.robotdil.fire.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Búsqueda real en internet, sin claves: DuckDuckGo (resultados con extracto) y Wikipedia en español.
 * Devuelve texto con la fuente de cada dato. Si no hay conexión o nadie responde, lanza un error:
 * nunca se inventa un resultado.
 *
 * ESTADO: implementada; no probada contra los servicios reales desde el entorno de desarrollo.
 */
class WebResearch : ResearchSource {
    override val name = "DuckDuckGo y Wikipedia"

    private data class Hit(val title: String, val snippet: String, val url: String)

    override suspend fun research(query: String): ResearchResult = withContext(Dispatchers.IO) {
        val errors = ArrayList<String>()
        // DuckDuckGo y Wikipedia a la vez: la búsqueda tarda lo que tarde la más lenta (máx. ~3 s).
        val ddg = async { try { duck(query).take(3) } catch (e: Exception) { errors.add("DuckDuckGo: ${e.message}"); emptyList() } }
        val wk = async { try { wiki(query) } catch (e: Exception) { errors.add("Wikipedia: ${e.message}"); null } }
        val lines = ArrayList<String>()
        val sources = ArrayList<String>()
        for (h in ddg.await()) {
            lines.add("- ${h.title}: ${h.snippet} (fuente: ${host(h.url)})")
            sources.add(h.url)
        }
        wk.await()?.let { (title, extract) ->
            lines.add("- Wikipedia, «$title»: ${extract.take(400)} (fuente: es.wikipedia.org)")
            sources.add("https://es.wikipedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8"))
        }
        if (lines.isEmpty()) throw IOException(if (errors.isNotEmpty()) errors.joinToString("; ") else "sin resultados")
        ResearchResult(lines.joinToString("\n"), sources)
    }

    private fun open(url: String, post: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 2500
            c.readTimeout = 3000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AUREX/1.3")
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

    private fun duck(q: String): List<Hit> {
        val html = open("https://html.duckduckgo.com/html/", "q=" + URLEncoder.encode(q, "UTF-8") + "&kl=es-es")
        val link = Regex("<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
        val snip = Regex("<a[^>]*class=\"result__snippet\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
        val links = link.findAll(html).toList()
        val snips = snip.findAll(html).toList()
        val out = ArrayList<Hit>()
        for ((i, m) in links.withIndex()) {
            val s = snips.getOrNull(i)?.groupValues?.get(1)?.let { clean(it) } ?: ""
            if (s.isBlank()) continue
            out.add(Hit(clean(m.groupValues[2]), s.take(320), realUrl(m.groupValues[1])))
        }
        return out
    }

    private fun wiki(q: String): Pair<String, String>? {
        val url = "https://es.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=" +
            URLEncoder.encode(q, "UTF-8") +
            "&gsrlimit=1&prop=extracts&exintro=1&explaintext=1&exchars=450&redirects=1&format=json"
        val pages = JSONObject(open(url)).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val key = pages.keys().asSequence().firstOrNull() ?: return null
        val p = pages.getJSONObject(key)
        val extract = p.optString("extract").trim()
        if (extract.isEmpty()) return null
        return p.optString("title") to extract
    }

    private fun realUrl(href: String): String {
        val m = Regex("uddg=([^&]+)").find(href)
        return if (m != null) URLDecoder.decode(m.groupValues[1], "UTF-8") else href
    }

    private fun host(url: String): String = try {
        URL(url).host.removePrefix("www.")
    } catch (e: Exception) {
        url
    }

    private fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#x27;", "'").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim()
}
