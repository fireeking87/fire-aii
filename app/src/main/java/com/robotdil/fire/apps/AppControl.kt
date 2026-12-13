package com.robotdil.fire.apps

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.robotdil.fire.core.normalizeText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.URLEncoder

/**
 * Control de aplicaciones SIN APIs ni cuentas: intents, enlaces profundos y funciones de Android.
 * Cada app es opcional (se activa en Aplicaciones). Todo lo que envía o llama queda PREPARADO: el último toque es del usuario.
 * Límite real: así solo se puede abrir y preparar; no se pueden leer ni manipular los mensajes de otras apps.
 */
class AppControl(private val ctx: Context) {

    private val prefs = ctx.getSharedPreferences("aurex_apps", Context.MODE_PRIVATE)
    // Lo que ya funcionaba antes de existir este centro queda activado de inicio.
    private val _on = MutableStateFlow(prefs.getStringSet("on", null)?.toSet() ?: setOf("spotify", "gmail", "calendar"))
    val enabled: StateFlow<Set<String>> get() = _on

    fun isOn(id: String) = id in _on.value

    fun set(id: String, on: Boolean) {
        val next = if (on) _on.value + id else _on.value - id
        prefs.edit().putStringSet("on", next).apply()
        _on.value = next
    }

    fun installed(app: AppDef): Boolean = app.pkg == null || ctx.packageManager.getLaunchIntentForPackage(app.pkg) != null

    fun hasContacts() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun launch(i: Intent): Boolean = try {
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }

    private fun view(url: String, pkg: String?): Boolean {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (pkg != null && launch(Intent(i).setPackage(pkg))) return true
        return launch(i)
    }

    // ---------- Contactos ----------

    private class Contact(val name: String, val number: String)

    /** Busca por nombre sin importar acentos ni mayúsculas. Un número de 8 dígitos se toma como de El Salvador (+503). */
    private fun contact(name: String): Contact? {
        val want = normalizeText(name).trim()
        if (want.isEmpty()) return null
        var best: Contact? = null
        var rank = 0
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val n = normalizeText(c.getString(0) ?: continue)
                val r = when {
                    n == want -> 3
                    n.startsWith(want) -> 2
                    n.contains(want) -> 1
                    else -> 0
                }
                if (r > rank) {
                    val digits = (c.getString(1) ?: "").filter { it.isDigit() }
                    if (digits.isNotEmpty()) {
                        best = Contact(c.getString(0), if (digits.length == 8) "503$digits" else digits)
                        rank = r
                    }
                }
            }
        }
        return best
    }

    /** Resuelve [name] y ejecuta [block]; explica con claridad si falta el permiso o el contacto. */
    private fun withContact(name: String, block: (Contact) -> String): String {
        val raw = name.trim()
        if (!hasContacts()) return "Necesito permiso de contactos, señor. Concédalo en Aplicaciones."
        val c = try { contact(raw) } catch (e: Exception) { null }
            ?: return "No encontré a $raw en sus contactos, señor."
        return block(c)
    }

    // ---------- Reglas de voz ----------

    private class Rule(val app: String, val regex: Regex, val run: (MatchResult) -> String)

    private fun rx(p: String) = Regex(p)

    private val verbSend = "(?:manda|mandale|envia|enviale|escribe|escribele)"

    private val rules: List<Rule> = listOf(
        Rule("youtube", rx("^(?:busca|pon|reproduce|muestrame)\\s+(.+?)\\s+en youtube$")) { m -> youtube(m.groupValues[1]) },
        Rule("youtube", rx("^busca en youtube\\s+(.+)$")) { m -> youtube(m.groupValues[1]) },
        Rule("maps", rx("^(?:como llego a|navega a|navegame a|llevame a|ruta a|ruta hacia)\\s+(.+)$")) { m ->
            val q = m.groupValues[1]
            if (launch(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${enc(q)}")).setPackage("com.google.android.apps.maps")))
                "Abriendo la ruta a $q, señor." else "No pude abrir Maps, señor."
        },
        Rule("maps", rx("^(?:busca|muestrame)\\s+(.+?)\\s+en (?:google )?maps$")) { m -> mapSearch(m.groupValues[1]) },
        Rule("maps", rx("^donde queda\\s+(.+)$")) { m -> mapSearch(m.groupValues[1]) },
        Rule("waze", rx("^(?:navega|ruta|llevame)\\s+(?:a\\s+)?(.+?)\\s+(?:con|en) waze$")) { m ->
            if (launch(Intent(Intent.ACTION_VIEW, Uri.parse("waze://?q=${enc(m.groupValues[1])}&navigate=yes"))))
                "Abriendo Waze hacia ${m.groupValues[1]}, señor." else "No pude abrir Waze, señor."
        },
        Rule("whatsapp", rx("^$verbSend\\s+(?:un\\s+)?(?:mensaje\\s+|whatsapp\\s+)?(?:a|para)\\s+(.+?)\\s+(?:por|en|con)\\s+whatsapp(?:\\s+(?:que\\s+|diciendo\\s+)?(.+))?$")) { m ->
            whatsapp(m.groupValues[1], m.groupValues[2])
        },
        Rule("whatsapp", rx("^abre(?:me)?\\s+(?:el\\s+)?(?:chat|whatsapp)\\s+(?:de|con)\\s+(.+)$")) { m -> whatsapp(m.groupValues[1], "") },
        Rule("telegram", rx("^(?:abre(?:me)?\\s+(?:el\\s+)?(?:chat|telegram)\\s+(?:de|con)\\s+(.+)|$verbSend\\s+(?:un\\s+)?(?:mensaje\\s+)?(?:a|para)\\s+(.+?)\\s+(?:por|en|con)\\s+telegram.*)$")) { m ->
            withContact(m.groupValues[1].ifEmpty { m.groupValues[2] }) { c ->
                if (launch(Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?phone=${c.number}")).setPackage("org.telegram.messenger")))
                    "Abro el chat de ${c.name} en Telegram, señor. El mensaje lo escribe usted." else "No pude abrir Telegram, señor."
            }
        },
        Rule("phone", rx("^(?:llama|llamale|marca)\\s+(?:a\\s+)?(.+)$")) { m ->
            val who = m.groupValues[1]
            if (who.all { it.isDigit() || it == ' ' || it == '+' }) dial(who.filter { it.isDigit() || it == '+' }, who)
            else withContact(who) { c -> dial("+" + c.number, c.name) }
        },
        Rule("sms", rx("^(?!.*(?:whatsapp|telegram))$verbSend\\s+(?:un\\s+)?(?:mensaje(?:\\s+de texto)?|sms)\\s+(?:a|para)\\s+(.+?)(?:\\s+(?:que|diciendo)\\s+(.+))?$")) { m ->
            withContact(m.groupValues[1]) { c ->
                val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+${c.number}")).putExtra("sms_body", m.groupValues[2])
                if (launch(i)) "Dejo el mensaje listo para ${c.name}, señor. Usted lo envía." else "No pude abrir los mensajes, señor."
            }
        },
        Rule("keep", rx("^(?:anota|apunta|toma nota|guarda una nota)\\s+(?:en keep\\s+)?(?:que\\s+)?(.+)$")) { m ->
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m.groupValues[1]).setPackage("com.google.android.keep")
            if (launch(i)) "Nota lista en Keep, señor." else "No pude abrir Keep, señor."
        },
        Rule("drive", rx("^busca\\s+(.+?)\\s+en (?:mi )?(?:google )?drive$")) { m ->
            if (view("https://drive.google.com/drive/search?q=${enc(m.groupValues[1])}", "com.google.android.apps.docs"))
                "Busco ${m.groupValues[1]} en Drive, señor." else "No pude abrir Drive, señor."
        },
        Rule("chrome", rx("^(?:busca|buscame)\\s+en google\\s+(.+)$")) { m ->
            if (view("https://www.google.com/search?q=${enc(m.groupValues[1])}", "com.android.chrome")) "Buscando en Google, señor." else "No pude abrir el navegador, señor."
        },
        Rule("chrome", rx("^abre\\s+(?:la pagina |el sitio |la web )?((?:[a-z0-9-]+\\.)+(?:com|net|org|io|sv|dev|app|es|edu|gob))$")) { m ->
            if (view("https://${m.groupValues[1]}", "com.android.chrome")) "Abriendo ${m.groupValues[1]}, señor." else "No pude abrir el navegador, señor."
        },
        Rule("flashlight", rx("^(enciende|prende|apaga)\\s+(?:la\\s+)?linterna$")) { m -> torch(m.groupValues[1] != "apaga") },
        Rule("camera", rx("^(?:toma|tomame|sacame)\\s+una foto$")) { _ -> camera() }
    )

    private val openRe = rx("^(?:abre|abreme|abrir|inicia|lanza)\\s+(?:la app de |la aplicacion de |la app |el |la )?(.+)$")

    /** Responde si [text] es una orden para una app; null si no lo es (sigue el flujo normal). */
    fun handle(text: String): String? {
        val n = normalizeText(text).trim().trim('.', '!', '?', ',')
        for (r in rules) {
            val m = r.regex.find(n) ?: continue
            return guard(r.app) { r.run(m) }
        }
        openRe.find(n)?.let { m ->
            val target = m.groupValues[1].trim()
            val app = AppCatalog.all.firstOrNull { a -> a.aliases.any { it == target } } ?: return null
            return guard(app.id) { open(app) }
        }
        return null
    }

    /** Solo ejecuta si la app está activada y existe en el teléfono. */
    private fun guard(id: String, block: () -> String): String {
        val app = AppCatalog.byId(id) ?: return block()
        if (!isOn(id)) return "${app.name} no está activada, señor. Actívela en Aplicaciones."
        if (!installed(app)) return "No tengo ${app.name} instalada, señor."
        return try { block() } catch (e: Exception) { "No pude con ${app.name}, señor: ${e.message ?: e.javaClass.simpleName}." }
    }

    // ---------- Acciones ----------

    private fun open(app: AppDef): String {
        val ok = when (app.id) {
            "camera" -> launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            "calculator" -> launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
            "flashlight" -> return torch(true)
            "phone" -> launch(Intent(Intent.ACTION_DIAL))
            "sms" -> launch(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
            else -> app.pkg?.let { p -> ctx.packageManager.getLaunchIntentForPackage(p)?.let { launch(it) } } ?: false
        }
        return if (ok) "Abriendo ${app.name}, señor." else "No pude abrir ${app.name}, señor."
    }

    private fun youtube(q: String): String {
        val i = Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", q)
        return if (launch(i) || view("https://www.youtube.com/results?search_query=${enc(q)}", null)) "Buscando $q en YouTube, señor."
        else "No pude abrir YouTube, señor."
    }

    private fun mapSearch(q: String): String =
        if (launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${enc(q)}")).setPackage("com.google.android.apps.maps")))
            "Mostrando $q en Maps, señor." else "No pude abrir Maps, señor."

    private fun whatsapp(name: String, message: String): String = withContact(name) { c ->
        val url = "https://wa.me/${c.number}" + if (message.isNotBlank()) "?text=${enc(message.trim())}" else ""
        if (view(url, "com.whatsapp"))
            if (message.isBlank()) "Abro el chat de ${c.name}, señor." else "Dejo el mensaje listo para ${c.name} en WhatsApp, señor. Usted pulsa enviar."
        else "No pude abrir WhatsApp, señor."
    }

    private fun dial(number: String, label: String): String =
        if (launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))) "Marcando a $label, señor. Usted pulsa llamar." else "No pude abrir el teléfono, señor."

    private fun camera(): String =
        if (launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))) "Cámara lista, señor." else "No pude abrir la cámara, señor."

    private fun torch(on: Boolean): String = try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        if (id == null) "Este teléfono no tiene linterna accesible, señor." else {
            cm.setTorchMode(id, on)
            if (on) "Linterna encendida, señor." else "Linterna apagada, señor."
        }
    } catch (e: Exception) {
        "No pude controlar la linterna, señor."
    }
}
