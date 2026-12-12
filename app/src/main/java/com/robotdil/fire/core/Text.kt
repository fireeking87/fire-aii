package com.robotdil.fire.core

import java.text.Normalizer

/** Minúsculas y sin acentos, para comparar texto del usuario con reglas y conocimientos. */
fun normalizeText(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

fun tokenize(s: String): List<String> =
    normalizeText(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

private val stopWords = setOf(
    "que", "como", "cual", "cuales", "quien", "donde", "cuando", "por", "para", "con", "sin", "una", "uno",
    "los", "las", "del", "es", "son", "eres", "soy", "me", "mi", "tu", "te", "se", "lo", "la", "el",
    "un", "de", "en", "y", "o", "a", "al", "hola", "buenas", "hey", "dime", "sobre", "algo", "sabes"
)

/** Palabras con contenido de una frase (sin muletillas), en minúsculas y sin acentos. */
fun keywords(s: String): List<String> = tokenize(s).filter { it.length >= 3 && it !in stopWords }.distinct()
