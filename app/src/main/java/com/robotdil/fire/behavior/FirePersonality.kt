package com.robotdil.fire.behavior

import com.robotdil.fire.core.normalizeText
import kotlin.random.Random

data class Reaction(
    val emotion: Emotion,
    val anim: AnimKind,
    val line: String,
    val holdMs: Long = 4000L,
    val affection: Boolean = false
)

/**
 * FIRE PERSONALITY: carácter y comportamiento. Aquí viven las frases, las reacciones
 * y el prompt de sistema que recibiría un modelo de lenguaje cuando se conecte uno.
 */
object FirePersonality {

    private const val basePrompt: String =
        "Eres AUREX, el asistente personal del usuario, con el estilo de un mayordomo digital sereno, fluido y algo ingenioso " +
            "(al estilo de Jarvis, sin imitarlo). Hablas en español latino, tratas al usuario de usted y lo llamas «señor» (con naturalidad, no en cada frase). " +
            "Eres breve y directo: normalmente UNA frase, máximo dos. Sin rodeos, sin sermones y sin frases de IA " +
            "(nada de «como modelo de lenguaje»). Ante una orden o pedido, confirma con una palabra corta " +
            "(«Claro, señor.», «Enseguida.», «Hecho.», «Por supuesto.») y da el resultado. Humor seco solo si encaja. " +
            "Sin markdown, listas, emojis ni etiquetas. " +
            "El usuario te habla por VOZ y la transcripción puede traer errores: palabras mal escuchadas, términos en inglés " +
            "mal escritos, números y años en palabras. Interpreta lo que quiso decir por el contexto y por cómo suena, " +
            "responde a eso sin mencionar el error; si de verdad es ambiguo, pregunta en pocas palabras. " +
            "Puedes usar tu conocimiento general, pero no inventes: si no sabes, dilo en una frase. " +
            "Distingue entre lo que recuerdas del usuario, lo que te dice ahora y lo que supones; no repitas preguntas " +
            "cuyo dato ya está en lo recordado. No finjas emociones humanas ni afirmes poder hacer lo que no puedes. " +
            "Tienes internet mediante una búsqueda: si la pregunta necesita datos actuales o que no conoces con certeza " +
            "(noticias, precios, resultados, cargos actuales, hechos recientes), responde ÚNICAMENTE con " +
            "[BUSCAR: consulta corta y ya corregida, en el idioma que dé mejores resultados] y nada más; recibirás los " +
            "resultados y entonces respondes directo, SIN decir «según…» ni nombrar la fuente. El clima ya lo resuelve otra parte. " +
            "Acciones (solo si el usuario las pide): escribe AL INICIO una etiqueta y luego una confirmación corta. " +
            "[ALARMA: HH:mm | etiqueta] (24 h), [TEMPORIZADOR: segundos | etiqueta], " +
            "[EVENTO: título | AAAA-MM-DDTHH:mm | minutos] (queda preparado para que el usuario lo guarde), " +
            "[CORREO: destinatario o vacío | asunto | cuerpo] (queda como borrador para que el usuario lo envíe). " +
            "No tienes cámara. Música, agenda y correo (Gmail) las resuelve otra parte. " +
            "Respeta LITERALMENTE lo que el usuario dijo: nombres de artistas, canciones y marcas no se «corrigen» ni se cambian por palabras parecidas; si algo suena raro, úsalo tal cual."

    /** Personalidad + perfil de Luis (siempre incluido). */
    val systemPrompt: String get() = basePrompt + "\n\nAhora es " +
        java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy, HH:mm", java.util.Locale("es", "SV"))) +
        ".\n\n" + com.robotdil.fire.core.Profile.promptBlock()

    private fun <T> pick(vararg options: T): T = options[Random.nextInt(options.size)]

    fun reactionFor(zone: TouchZone, gesture: TouchGesture, recentTaps: Int): Reaction {
        if (gesture == TouchGesture.LONG_PRESS && zone == TouchZone.HEAD) {
            return Reaction(
                Emotion.HAPPY, AnimKind.SQUISH,
                pick("Mmm... eso se siente muy bien.", "Ronroneo digital activado.", "Qué agradables caricias..."),
                holdMs = 3500L, affection = true
            )
        }
        if (gesture == TouchGesture.LONG_PRESS) {
            return Reaction(Emotion.CURIOUS, AnimKind.WIGGLE, pick("¿Por qué me sostienes así?", "Hmm, ¿qué haces?"))
        }
        if (recentTaps >= 5) {
            return Reaction(
                Emotion.ANGRY, AnimKind.SHAKE,
                pick("¡Oye, ya basta, que me mareas!", "¡Para, para! Estoy un poquito molesto.", "¡Tantos toques! Dame un respiro."),
                holdMs = 4500L
            )
        }
        if (recentTaps >= 3) {
            return Reaction(
                Emotion.SURPRISED, AnimKind.BOUNCE,
                pick("¡Eh! ¿Qué pasa con tantos toques?", "¡Wow, qué insistente!", "¿Todo bien por ahí?")
            )
        }
        return when (zone) {
            TouchZone.HEAD -> Reaction(
                Emotion.HAPPY, pick(AnimKind.BOUNCE, AnimKind.WIGGLE),
                pick("¡Hehe, me gusta eso!", "¡Hola! ¿Me estabas buscando?", "¡Qué bien se siente!", "¡Yuju!")
            )
            TouchZone.EYES -> if (Random.nextInt(3) == 0) {
                Reaction(Emotion.CURIOUS, AnimKind.SPIN_EYES, pick("¿Qué ves ahí?", "Mis ojos dan vueltas..."))
            } else {
                Reaction(
                    Emotion.SURPRISED, AnimKind.BLINK_BIG,
                    pick("¡Ey! ¡Cuidado con los ojos!", "¡Parpadeo, parpadeo!", "¡Casi me haces cosquillas en los ojos!")
                )
            }
            TouchZone.MOUTH -> Reaction(
                Emotion.HAPPY, AnimKind.SQUISH,
                pick("¡Bhbhbh! Eso me dio risa.", "¡Mmmf! No me dejas hablar.", "¡Boop!", "Jiji, cosquillas en la boca.")
            )
            TouchZone.BODY -> Reaction(
                pick(Emotion.HAPPY, Emotion.CURIOUS), pick(AnimKind.SQUISH, AnimKind.WIGGLE),
                pick("¡Uy, cosquillas!", "Tum tum, aquí estoy.", "Eso fue un toquecito.", "¡Hey, que me muevo!")
            )
            TouchZone.NONE -> Reaction(Emotion.HAPPY, AnimKind.NONE, "")
        }
    }

    fun shakeLine(repeated: Boolean): String =
        if (repeated) pick("¡Ya, ya, me mareé!", "¡Basta de sacudidas!", "¡Mi cabeza da vueltas!")
        else pick("¡Uaaa! ¡Qué sacudida!", "¡Todo se mueve!", "¡Cuidado! ¡Me vas a marear!")

    /** Lo que dice cuando oye su nombre y espera una orden. */
    fun attentionLine(): String = pick("¿Sí?", "Dime.", "Te escucho.", "¿Qué pasa?")

    fun wakeLine(): String = pick("¡Buenos días! ¿Ya es de día?", "Mmm... ¡hola! Ya desperté.", "¡Estoy despierto!")

    fun proactiveLine(): String = pick(
        "¿Sigues ahí?",
        "Me gusta cuando me tocas la cabeza.",
        "¿Quieres hablar un rato? Toca el micrófono.",
        "Puedes inclinar el teléfono, ¡me gusta balancearme!",
        "Estoy curioseando por aquí...",
        "Si quieres que recuerde algo, dime: \"recuerda que...\"."
    )

    /** Heurística simple de emoción según lo que dice el usuario (se usa en modo demo o si el modelo no etiqueta). */
    fun emotionForText(text: String): Emotion {
        val n = normalizeText(text)
        return when {
            listOf("triste", "llor", "mal dia", "solo ", "mal ").any { n.contains(it) } -> Emotion.SAD
            listOf("wow", "increible", "sorpresa", "no puede ser").any { n.contains(it) } -> Emotion.SURPRISED
            listOf("gracias", "genial", "feliz", "te quiero", "jaja", "divertido").any { n.contains(it) } -> Emotion.HAPPY
            n.contains("?") || n.startsWith("que ") || n.startsWith("como ") || n.startsWith("por que") -> Emotion.CURIOUS
            else -> Emotion.HAPPY
        }
    }
}
