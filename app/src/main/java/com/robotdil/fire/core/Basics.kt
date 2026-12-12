package com.robotdil.fire.core

import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/**
 * Conocimientos básicos que Fire responde SIN internet y sin modelo: hora, fecha y cuentas.
 * Son cálculos reales sobre el reloj del teléfono, no frases prefabricadas.
 */
object Basics {

    private val days = arrayOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val months = arrayOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio",
        "agosto", "septiembre", "octubre", "noviembre", "diciembre"
    )

    fun answer(text: String, now: LocalTime = LocalTime.now(), today: LocalDate = LocalDate.now()): String? {
        val n = normalizeText(text)
        if (!n.contains("manana") && !n.contains("ayer")) {
            if (n.contains("que hora") || n.contains("la hora") || n.contains("hora es")) return timeLine(now)
            if (n.contains("que dia es") || n.contains("que fecha") || n.contains("fecha de hoy") ||
                n.contains("a cuanto estamos") || n.contains("en que dia estamos")
            ) return dateLine(today)
        }
        return math(n)
    }

    fun timeLine(t: LocalTime): String {
        val h = t.hour
        val h12 = if (h % 12 == 0) 12 else h % 12
        val period = when {
            h < 6 -> "de la madrugada"
            h < 12 -> "de la mañana"
            h < 19 -> "de la tarde"
            else -> "de la noche"
        }
        val clock = if (t.minute == 0) "$h12 en punto" else "$h12:${t.minute.toString().padStart(2, '0')}"
        return (if (h12 == 1) "Es la " else "Son las ") + "$clock $period."
    }

    /** «3:30 de la tarde» (para decir una hora, sin «Son las»). */
    fun spoken(t: LocalTime): String {
        val h = t.hour
        val h12 = if (h % 12 == 0) 12 else h % 12
        val period = when { h < 6 -> "de la madrugada"; h < 12 -> "de la mañana"; h < 19 -> "de la tarde"; else -> "de la noche" }
        return (if (t.minute == 0) "$h12 en punto" else "$h12:${t.minute.toString().padStart(2, '0')}") + " $period"
    }

    fun dateLine(d: LocalDate): String =
        "Hoy es ${days[d.dayOfWeek.value - 1]} ${d.dayOfMonth} de ${months[d.monthValue - 1]} de ${d.year}."

    // ---------- Cuentas ----------

    private val units = mapOf(
        "cero" to 0, "un" to 1, "uno" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5,
        "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12,
        "trece" to 13, "catorce" to 14, "quince" to 15, "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18,
        "diecinueve" to 19, "veinte" to 20, "veintiuno" to 21, "veintiun" to 21, "veintidos" to 22,
        "veintitres" to 23, "veinticuatro" to 24, "veinticinco" to 25, "veintiseis" to 26, "veintisiete" to 27,
        "veintiocho" to 28, "veintinueve" to 29,
        "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "setenta" to 70,
        "ochenta" to 80, "noventa" to 90,
        "cien" to 100, "ciento" to 100, "doscientos" to 200, "trescientos" to 300, "cuatrocientos" to 400,
        "quinientos" to 500, "seiscientos" to 600, "setecientos" to 700, "ochocientos" to 800, "novecientos" to 900
    )

    private val trigger = Regex("cuanto (?:es|son|da|seria|sale)|calcula|resuelve|cuanto vale")
    private val token = Regex("\\d+(?:[.,]\\d+)?|[a-z]+|[+\\-*/×÷]")

    private fun math(n: String): String? {
        val hasSymbol = Regex("\\d\\s*[+\\-*/x×÷]\\s*\\d").containsMatchIn(n)
        if (!trigger.containsMatchIn(n) && !hasSymbol) return null
        val tokens = token.findAll(n.replace('x', 'x')).map { it.value }.toList()
        val items = ArrayList<Any>() // Double u Char
        var i = 0
        while (i < tokens.size) {
            val w = tokens[i]
            when {
                w[0].isDigit() -> { items.add(w.replace(',', '.').toDouble()); i++ }
                w == "mil" || w == "millon" || w == "millones" || w in units -> {
                    var j = i
                    val run = ArrayList<String>()
                    while (j < tokens.size) {
                        val t = tokens[j]
                        val isNum = t == "mil" || t == "millon" || t == "millones" || t in units
                        val isY = t == "y" && run.isNotEmpty() && j + 1 < tokens.size && tokens[j + 1] in units
                        if (isNum) run.add(t) else if (!isY) break
                        j++
                    }
                    items.add(wordsToNumber(run).toDouble())
                    i = j
                }
                w == "mas" || w == "+" -> { items.add('+'); i++ }
                w == "menos" || w == "-" -> { items.add('-'); i++ }
                w == "por" || w == "x" || w == "*" || w == "×" -> { items.add('*'); i++ }
                w == "entre" || w == "/" || w == "÷" -> { items.add('/'); i++ }
                w == "multiplicado" || w == "multiplicar" -> {
                    items.add('*'); i++
                    if (i < tokens.size && tokens[i] in setOf("por", "con")) i++
                }
                w == "dividido" || w == "dividir" -> {
                    items.add('/'); i++
                    if (i < tokens.size && tokens[i] in setOf("por", "entre")) i++
                }
                else -> i++ // palabras de relleno («cuanto es», «la», etc.)
            }
        }
        // Debe quedar: número (operador número)+
        if (items.size < 3 || items.size % 2 == 0) return null
        for ((k, it) in items.withIndex()) {
            if ((k % 2 == 0) != (it is Double)) return null
        }
        // Pasada 1: * y /
        val vals = ArrayList<Double>()
        val ops = ArrayList<Char>()
        vals.add(items[0] as Double)
        var k = 1
        while (k < items.size) {
            val op = items[k] as Char
            val v = items[k + 1] as Double
            if (op == '*') vals[vals.size - 1] = vals.last() * v
            else if (op == '/') {
                if (v == 0.0) return "No se puede dividir entre cero."
                vals[vals.size - 1] = vals.last() / v
            } else { ops.add(op); vals.add(v) }
            k += 2
        }
        var r = vals[0]
        for (m in ops.indices) r = if (ops[m] == '+') r + vals[m + 1] else r - vals[m + 1]
        return "Son ${format(r)}."
    }

    private fun wordsToNumber(words: List<String>): Long {
        var total = 0L
        var cur = 0L
        for (w in words) {
            when (w) {
                "mil" -> { total += (if (cur == 0L) 1 else cur) * 1000; cur = 0 }
                "millon", "millones" -> { total += (if (cur == 0L) 1 else cur) * 1_000_000; cur = 0 }
                else -> cur += units[w] ?: 0
            }
        }
        return total + cur
    }

    private fun format(v: Double): String {
        val rounded = Math.round(v)
        if (Math.abs(v - rounded) < 1e-9) return rounded.toString()
        return String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.').replace('.', ',')
    }
}
