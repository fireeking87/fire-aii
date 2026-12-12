package com.robotdil.fire.research

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import com.robotdil.fire.core.keywords
import com.robotdil.fire.core.tokenize
import java.io.IOException

/** Una fuente consultada: se muestra en pantalla y se puede abrir. */
data class Ref(val title: String, val host: String, val url: String)

/**
 * Lo que AUREX encontró. [evidence] es lo único que el modelo puede usar para responder;
 * [images] y [refs] se muestran en el orbe mientras investiga.
 */
data class Findings(
    val query: String,
    val evidence: String = "",
    val refs: List<Ref> = emptyList(),
    val images: List<String> = emptyList(),
    val searching: Boolean = false
)

/**
 * Investigación: busca el TEMA con las palabras del usuario (sin reescribirlas), consulta Wikipedia, la web y
 * Commons a la vez, descarta lo que no tiene que ver con lo pedido y entrega evidencia + imágenes + referencias.
 * Si nada es relevante devuelve evidencia vacía: jamás se rellena con algo inventado.
 */
class Researcher {

    private val lead = Regex(
        "^(?:aurex[,:]?\\s*)?(?:por favor\\s+)?(?:investiga(?:me)?|busca(?:me)?(?:\\s+en internet)?(?:\\s+informaci[oó]n)?|dime|cu[eé]ntame|expl[ií]came|" +
            "qu[eé] es|qui[eé]n es|qui[eé]n fue|qui[eé]nes son|qu[eé] son|c[oó]mo funciona)\\s+(?:sobre\\s+|acerca de\\s+)?",
        RegexOption.IGNORE_CASE
    )

    /** El tema tal como lo dijo el usuario, sin la muletilla inicial. */
    fun topic(question: String): String {
        val t = question.trim().replace(lead, "").trim().trimEnd('?', '.', '!', ',').trim()
        return t.ifBlank { question.trim() }
    }

    /** Parte de las palabras clave del tema que aparecen en [text] (0..1). Tolera plurales y conjugaciones. */
    private fun relevance(keys: List<String>, text: String): Double {
        if (keys.isEmpty()) return 1.0
        val words = tokenize(text)
        val hit = keys.count { k -> words.any { w -> w.startsWith(k.take(5)) || k.startsWith(w.take(5)) && w.length >= 4 } }
        return hit.toDouble() / keys.size
    }

    suspend fun investigate(question: String, deep: Boolean, onUpdate: (Findings) -> Unit): Findings {
        val topic = topic(question)
        val keys = keywords(topic)
        onUpdate(Findings(topic, searching = true))

        val (wiki, web, photos) = withContext(Dispatchers.IO) {
            coroutineScope {
                val w = async { attempt { Wikipedia.search(topic, if (deep) 1200 else 600, 3) } }
                val d = async { attempt { DuckDuckGo.search(topic, if (deep) 6 else 4) } }
                val c = async { attempt { Commons.images(topic) } }
                Triple(w.await(), d.await(), c.await())
            }
        }
        if (wiki == null && web == null) throw IOException("no hubo respuesta de ningún buscador")

        val pages = (wiki ?: emptyList()).filter { relevance(keys, it.title + " " + it.text) >= 0.5 }.take(if (deep) 2 else 1)
        val hits = (web ?: emptyList()).filter { relevance(keys, it.title + " " + it.text) >= 0.5 }.take(if (deep) 5 else 3)
        val pics = (photos ?: emptyList()).filter { relevance(keys, it.title) >= 0.5 }

        val evidence = (pages.map { "${it.title}: ${it.text}" } + hits.map { "${it.title}: ${it.text}" }).joinToString("\n") { "- $it" }
        val refs = (pages + hits).filter { it.url.isNotBlank() }.map { Ref(it.title, Web.host(it.url), it.url) }.distinctBy { it.url }
        val images = (pages.mapNotNull { it.image } + pics.mapNotNull { it.image }).distinct().take(6)
        return Findings(topic, evidence, refs, images)
    }

    /** Ejecuta una fuente: si falla devuelve null (sin ocultar la cancelación). */
    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
