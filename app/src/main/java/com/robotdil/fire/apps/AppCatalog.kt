package com.robotdil.fire.apps

/** Permiso extra que una app necesita para ciertas acciones (se concede en Aplicaciones). */
enum class Perm { NONE, CONTACTS, CALENDAR }

/**
 * Una aplicación que AUREX puede controlar. [pkg] es null para funciones del propio sistema.
 * [account]: la app además tiene inicio de sesión propio (Ajustes > Cuentas conectadas).
 * [actions] lista SOLO lo que realmente está implementado.
 */
data class AppDef(
    val id: String,
    val name: String,
    val pkg: String?,
    val description: String,
    val permissions: String,
    val actions: List<String>,
    val aliases: List<String> = listOf(name.lowercase()),
    val perm: Perm = Perm.NONE,
    val account: Boolean = false
)

object AppCatalog {
    val all: List<AppDef> = listOf(
        AppDef("spotify", "Spotify", "com.spotify.music", "Música. Con la cuenta conectada pone exactamente lo que pides.",
            "Inicio de sesión de Spotify (Ajustes). Premium para controlar la reproducción.",
            listOf("«Pon [canción o artista]»", "«¿Qué suena?»", "«Pausa», «siguiente», «anterior»", "«Abre Spotify»"), account = true),
        AppDef("youtube", "YouTube", "com.google.android.youtube", "Busca videos y los abre en la app.",
            "Ninguno.", listOf("«Busca [tema] en YouTube»", "«Abre YouTube»")),
        AppDef("gmail", "Gmail", "com.google.android.gm", "Lee tu bandeja (solo lectura) y prepara borradores.",
            "Inicio de sesión de Google, solo lectura (Ajustes).",
            listOf("«¿Tengo correos nuevos?»", "«Lee mi último correo»", "«Abre Gmail»", "Borradores: «escríbele un correo a…» (tú lo envías)"), account = true),
        AppDef("whatsapp", "WhatsApp", "com.whatsapp", "Abre el chat con un contacto y deja el mensaje escrito. Tú pulsas enviar.",
            "Contactos (para buscar a la persona por nombre).",
            listOf("«Mándale a [contacto] por WhatsApp que [mensaje]»", "«Abre el chat de [contacto]»", "«Abre WhatsApp»"), perm = Perm.CONTACTS),
        AppDef("telegram", "Telegram", "org.telegram.messenger", "Abre el chat de un contacto (si su número está en Telegram).",
            "Contactos (para buscar a la persona por nombre).",
            listOf("«Abre Telegram de [contacto]»", "«Abre Telegram»"), perm = Perm.CONTACTS),
        AppDef("calendar", "Google Calendar", "com.google.android.calendar", "Lee el calendario del teléfono y deja eventos listos para guardar.",
            "Calendario (lectura).",
            listOf("«¿Qué tengo hoy / mañana?»", "«Agéndame [evento] el [día] a las [hora]» (tú lo guardas)", "«Abre el calendario»"),
            aliases = listOf("calendario", "google calendar"), perm = Perm.CALENDAR),
        AppDef("drive", "Google Drive", "com.google.android.apps.docs", "Abre la búsqueda de Drive con lo que pides. No lee tus archivos por su cuenta.",
            "Ninguno.", listOf("«Busca [archivo] en Drive»", "«Abre Drive»"), aliases = listOf("drive", "google drive")),
        AppDef("maps", "Google Maps", "com.google.android.apps.maps", "Navegación y búsqueda de lugares.",
            "Ninguno.", listOf("«Cómo llego a [lugar]»", "«Busca [lugar] en Maps»", "«Dónde queda [lugar]»", "«Abre Maps»"),
            aliases = listOf("maps", "google maps", "mapas")),
        AppDef("photos", "Google Fotos", "com.google.android.apps.photos", "Solo abre la app.",
            "Ninguno.", listOf("«Abre Fotos»"), aliases = listOf("fotos", "google fotos", "galeria")),
        AppDef("discord", "Discord", "com.discord", "Solo abre la app.", "Ninguno.", listOf("«Abre Discord»")),
        AppDef("instagram", "Instagram", "com.instagram.android", "Solo abre la app.", "Ninguno.", listOf("«Abre Instagram»")),
        AppDef("facebook", "Facebook", "com.facebook.katana", "Solo abre la app.", "Ninguno.", listOf("«Abre Facebook»")),
        AppDef("tiktok", "TikTok", "com.zhiliaoapp.musically", "Solo abre la app.", "Ninguno.", listOf("«Abre TikTok»")),
        AppDef("x", "X (Twitter)", "com.twitter.android", "Solo abre la app.", "Ninguno.", listOf("«Abre X»"), aliases = listOf("x", "twitter")),
        AppDef("twitch", "Twitch", "tv.twitch.android.app", "Solo abre la app.", "Ninguno.", listOf("«Abre Twitch»")),
        AppDef("netflix", "Netflix", "com.netflix.mediaclient", "Solo abre la app.", "Ninguno.", listOf("«Abre Netflix»")),
        AppDef("chrome", "Chrome", "com.android.chrome", "Busca en Google y abre páginas web.",
            "Ninguno.", listOf("«Busca en Google [tema]»", "«Abre la página [sitio.com]»", "«Abre Chrome»")),
        AppDef("keep", "Google Keep", "com.google.android.keep", "Crea notas.",
            "Ninguno.", listOf("«Anota [texto]»", "«Abre Keep»"), aliases = listOf("keep", "google keep")),
        AppDef("waze", "Waze", "com.waze", "Navegación con Waze.", "Ninguno.", listOf("«Llévame a [lugar] con Waze»", "«Abre Waze»")),
        AppDef("phone", "Teléfono", null, "Marca a un contacto. Tú pulsas llamar.",
            "Contactos (para buscar a la persona por nombre).", listOf("«Llama a [contacto]»"), aliases = listOf("telefono"), perm = Perm.CONTACTS),
        AppDef("sms", "Mensajes (SMS)", null, "Deja un SMS listo para un contacto. Tú pulsas enviar.",
            "Contactos (para buscar a la persona por nombre).",
            listOf("«Mándale un mensaje a [contacto] que [texto]»"), aliases = listOf("mensajes", "sms"), perm = Perm.CONTACTS),
        AppDef("camera", "Cámara", null, "Abre la cámara.", "Ninguno.", listOf("«Abre la cámara»", "«Toma una foto»"), aliases = listOf("camara")),
        AppDef("flashlight", "Linterna", null, "Enciende y apaga la linterna.", "Ninguno.", listOf("«Enciende la linterna»", "«Apaga la linterna»"), aliases = listOf("linterna")),
        AppDef("calculator", "Calculadora", null, "Abre la calculadora. Las cuentas simples las resuelve AUREX hablando.",
            "Ninguno.", listOf("«Abre la calculadora»"), aliases = listOf("calculadora"))
    )

    fun byId(id: String): AppDef? = all.firstOrNull { it.id == id }
}
