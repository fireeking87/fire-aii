package com.robotdil.fire.core

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Servicios REALES del teléfono, sin claves ni cuentas: calendario (el que ya tengas sincronizado, p. ej. Google Calendar),
 * Spotify y otros reproductores (por intents y teclas multimedia), alarmas, temporizadores y borradores de correo.
 * Todo lo que escribe o envía se deja PREPARADO para que el usuario lo confirme en la app correspondiente.
 *
 * Fuera de esto (leer Gmail, listas de Spotify, etc.) hace falta iniciar sesión con Google/Spotify (OAuth): no implementado todavía.
 */
class Tools(private val ctx: Context) {

    fun hasCalendarPermission() =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun launch(i: Intent): Boolean = try {
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }

    // ---------- Música ----------

    /** Busca y reproduce en Spotify si está instalada; si no, en el reproductor que responda. */
    fun playMusic(query: String): String {
        val q = query.trim()
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, q)
        i.setPackage("com.spotify.music")
        if (launch(i)) return "Enseguida, señor: $q en Spotify."
        val generic = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, q)
        return if (launch(generic)) "Enseguida, señor: $q." else "No encontré Spotify ni otro reproductor que pueda hacerlo, señor."
    }

    /** Tecla multimedia para el reproductor activo (Spotify, YouTube Music…). */
    fun mediaKey(code: Int): String {
        return try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            "Hecho, señor."
        } catch (e: Exception) {
            "No pude controlar la música, señor."
        }
    }

    // ---------- Calendario ----------

    /** Eventos de hoy (dayOffset 0) o de mañana (1), leídos del calendario del teléfono. */
    fun agenda(dayOffset: Int): String {
        if (!hasCalendarPermission()) return "Necesito permiso para leer el calendario, señor. Concédalo en Ajustes, sección Servicios."
        val day = LocalDate.now().plusDays(dayOffset.toLong())
        val zone = ZoneId.systemDefault()
        val begin = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val items = ArrayList<Pair<Long, String>>()
        try {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                android.content.ContentUris.appendId(it, begin)
                android.content.ContentUris.appendId(it, end)
            }.build()
            ctx.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
                null, null, CalendarContract.Instances.BEGIN + " ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(0)?.takeIf { it.isNotBlank() } ?: "Evento sin título"
                    val allDay = c.getInt(2) == 1
                    val t = if (allDay) "Todo el día" else
                        "a las " + Basics.spoken(LocalDateTime.ofInstant(Instant.ofEpochMilli(c.getLong(1)), zone).toLocalTime())
                    items.add(c.getLong(1) to "$title, $t")
                }
            }
        } catch (e: Exception) {
            return "No pude leer el calendario, señor: ${e.message ?: e.javaClass.simpleName}."
        }
        val label = if (dayOffset == 0) "hoy" else "mañana"
        if (items.isEmpty()) return "No tiene eventos $label, señor."
        return "Tiene ${items.size} ${if (items.size == 1) "evento" else "eventos"} $label: " + items.joinToString("; ") { it.second } + "."
    }

    /** Abre el calendario con el evento ya rellenado; el usuario lo guarda (confirmación). */
    fun insertEvent(title: String, startMillis: Long, minutes: Int): Boolean = launch(
        Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + minutes * 60_000L)
    )

    // ---------- Alarmas y correo ----------

    fun setAlarm(hour: Int, minute: Int, label: String): Boolean = launch(
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    )

    fun setTimer(seconds: Int, label: String): Boolean = launch(
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    )

    /** Abre Gmail (o tu app de correo) con el borrador listo; tú lo revisas y lo envías. */
    fun composeEmail(to: String, subject: String, body: String): Boolean = launch(
        Intent(Intent.ACTION_SENDTO).setData(Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, if (to.isBlank()) arrayOf() else arrayOf(to.trim()))
            .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
    )

    /** Ejecuta las etiquetas [ALARMA: …], [TEMPORIZADOR: …], [EVENTO: …], [CORREO: …] que escribió el modelo y devuelve el texto limpio. */
    fun runTags(text: String): String {
        val re = Regex("\\[(ALARMA|TEMPORIZADOR|EVENTO|CORREO):([^\\]]*)]", RegexOption.IGNORE_CASE)
        var failed = false
        for (m in re.findAll(text)) {
            val a = m.groupValues[2].split('|').map { it.trim() }
            try {
                val ok = when (m.groupValues[1].uppercase()) {
                    "ALARMA" -> {
                        val t = LocalTime.parse(a[0].padStart(5, '0'))
                        setAlarm(t.hour, t.minute, a.getOrElse(1) { "AUREX" })
                    }
                    "TEMPORIZADOR" -> setTimer(a[0].filter { it.isDigit() }.toInt(), a.getOrElse(1) { "AUREX" })
                    "EVENTO" -> {
                        val start = LocalDateTime.parse(a[1]).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        insertEvent(a[0], start, a.getOrElse(2) { "60" }.filter { it.isDigit() }.ifEmpty { "60" }.toInt())
                    }
                    else -> composeEmail(a.getOrElse(0) { "" }, a.getOrElse(1) { "" }, a.getOrElse(2) { "" })
                }
                if (!ok) failed = true
            } catch (e: Exception) {
                failed = true
            }
        }
        val clean = re.replace(text, "").trim()
        return if (failed) "$clean (No pude completar la acción en el teléfono, señor.)".trim() else clean
    }
}
