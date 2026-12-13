package com.robotdil.fire.core

/**
 * Conocimiento básico incluido en la app para conversar SIN internet: capitales, datos comunes, tecnología y curiosidades.
 * No es un modelo de IA: son respuestas fijas y revisadas. Lo que no está aquí, el modo básico lo dice con honestidad.
 */
object OfflineKnowledge {

    private val capitals = linkedMapOf(
        "el salvador" to "San Salvador", "costa rica" to "San José", "republica dominicana" to "Santo Domingo",
        "estados unidos" to "Washington D. C.", "reino unido" to "Londres", "guatemala" to "Ciudad de Guatemala",
        "honduras" to "Tegucigalpa", "nicaragua" to "Managua", "panama" to "Ciudad de Panamá", "mexico" to "Ciudad de México",
        "colombia" to "Bogotá", "venezuela" to "Caracas", "peru" to "Lima", "chile" to "Santiago", "argentina" to "Buenos Aires",
        "brasil" to "Brasilia", "ecuador" to "Quito", "uruguay" to "Montevideo", "paraguay" to "Asunción", "cuba" to "La Habana",
        "bolivia" to "Sucre, aunque el gobierno despacha en La Paz", "espana" to "Madrid", "francia" to "París", "italia" to "Roma",
        "alemania" to "Berlín", "japon" to "Tokio", "china" to "Pekín", "canada" to "Ottawa", "rusia" to "Moscú"
    )

    /** Pares (patrón sobre texto normalizado → respuesta). Se usa el primero que coincide. */
    private val facts: List<Pair<Regex, String>> = listOf(
        "moneda de el salvador|con que moneda pagan en el salvador" to "En El Salvador se usa el dólar estadounidense.",
        "idioma de el salvador" to "El español.",
        "departamentos tiene el salvador" to "El Salvador tiene 14 departamentos.",
        "independencia de el salvador|independencia de centroamerica" to "El 15 de septiembre de 1821.",
        "cuantos planetas" to "Ocho: Mercurio, Venus, la Tierra, Marte, Júpiter, Saturno, Urano y Neptuno.",
        "planeta mas grande" to "Júpiter.",
        "planeta mas cercano al sol" to "Mercurio.",
        "velocidad de la luz" to "Unos 300 mil kilómetros por segundo.",
        "cuantos dias tiene (?:un |el )?ano" to "365, y 366 en los años bisiestos.",
        "cuantos meses tiene (?:un |el )?ano" to "Doce.",
        "cuantos segundos tiene (?:una |la )?hora" to "3600.",
        "cuantos minutos tiene (?:un |el )?dia" to "1440.",
        "valor de pi|numero pi|cuanto vale pi" to "Pi vale aproximadamente 3.1416.",
        "que es linux" to "Un sistema operativo libre basado en el núcleo Linux. Fedora, Ubuntu y Debian son distribuciones suyas.",
        "que es (?:una |la )?api" to "Una interfaz para que un programa le pida cosas a otro, por ejemplo datos o acciones, mediante peticiones.",
        "que es (?:el |un )?(?:client id|id de cliente|id cliente)" to "Es el identificador público de su aplicación ante un servicio como Spotify o Google. Se crea la app en el panel de desarrolladores del servicio y se copia ahí.",
        "que es (?:la )?(?:ia|inteligencia artificial)" to "Sistemas que aprenden patrones de datos para realizar tareas como entender lenguaje, reconocer imágenes o conversar.",
        "que es (?:la )?ram" to "La memoria temporal donde el equipo guarda lo que está usando ahora mismo. Se borra al apagar.",
        "que es (?:el )?(?:cpu|procesador)" to "El chip que ejecuta las instrucciones de los programas; es el cerebro del equipo.",
        "que es kotlin" to "Un lenguaje de programación moderno que corre sobre la JVM; es el lenguaje oficial para Android.",
        "que es python" to "Un lenguaje de programación sencillo y muy usado en inteligencia artificial, datos y automatización.",
        "que es git" to "Un sistema que guarda el historial de cambios de un proyecto y permite trabajar en equipo sin pisarse.",
        "que es (?:un )?bit" to "La unidad mínima de información: un 0 o un 1. Ocho bits forman un byte.",
        "que es (?:wifi|wi fi)" to "Tecnología para conectarse a una red por ondas de radio, sin cable.",
        "que es (?:un )?algoritmo" to "Una serie de pasos ordenados para resolver un problema.",
        "que es (?:un )?bug" to "Un error en un programa que hace que se comporte distinto de lo esperado.",
        "dias de la semana" to "Lunes, martes, miércoles, jueves, viernes, sábado y domingo.",
        "colores primarios" to "Rojo, azul y amarillo en pintura; rojo, verde y azul en pantallas.",
        "algo interesante|dato curioso|cuentame algo|dime algo" to "Un dato: la miel bien guardada no se echa a perder; se han hallado muestras comestibles de miles de años.",
        "cuantos huesos tiene" to "Un adulto tiene 206 huesos.",
        "punto de ebullicion del agua|a que temperatura hierve" to "El agua hierve a 100 grados Celsius al nivel del mar.",
        "formula del agua" to "H2O: dos átomos de hidrógeno y uno de oxígeno."
    ).map { Regex(it.first) to it.second }

    /** Respuesta local o null si no se sabe. */
    fun answer(text: String): String? {
        val n = normalizeText(text).trim().trim('?', '¿', '.', '!', ',')
        Regex("capital de (?:la |el |los |las )?(.+)").find(n)?.let { m ->
            val c = m.groupValues[1].trim()
            capitals.entries.firstOrNull { c.contains(it.key) }?.let { return "La capital es ${it.value}." }
        }
        return facts.firstOrNull { it.first.containsMatchIn(n) }?.second
    }
}
