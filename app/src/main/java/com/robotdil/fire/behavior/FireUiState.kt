package com.robotdil.fire.behavior

import com.robotdil.fire.research.Findings

data class FireUiState(
    val mode: FireMode = FireMode.AWAKE,
    val emotion: Emotion = Emotion.HAPPY,
    val bubble: String? = null,
    /** Lo que se está oyendo ahora mismo (subtítulo en vivo). */
    val partial: String = "",
    val micLevel: Float = 0f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val affection: Boolean = false,
    val anim: AnimKind = AnimKind.NONE,
    val animId: Int = 0,
    val notice: String? = null,
    /** El oído manos libres está activo (servicio de escucha en marcha). */
    val hfActive: Boolean = false,
    /** Texto de estado del oído: «Preparando el oído…», «Di «Fire»», etc. */
    val hfStatus: String = "",
    /** Detalle del problema si el oído falló. */
    val hfDetail: String = "",
    /** Instrucción visible durante el aprendizaje del nombre. */
    val hint: String = "",
    /** Lo que se está investigando o se acaba de investigar (imágenes y referencias en el orbe). */
    val research: Findings? = null
)
