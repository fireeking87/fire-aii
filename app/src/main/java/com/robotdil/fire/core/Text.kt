package com.robotdil.fire.core

import java.text.Normalizer

/** Minúsculas y sin acentos, para comparar texto del usuario con reglas y conocimientos. */
fun normalizeText(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

fun tokenize(s: String): List<String> =
    normalizeText(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
