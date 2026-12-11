package com.robotdil.fire.behavior

data class FireUiState(
    val mode: FireMode = FireMode.AWAKE,
    val emotion: Emotion = Emotion.HAPPY,
    val bubble: String? = null,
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
    /** Texto de estado del oído: «Di «Fire»», «Preparando el oído…», etc. */
    val hfStatus: String = ""
)
