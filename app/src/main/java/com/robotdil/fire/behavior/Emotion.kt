package com.robotdil.fire.behavior

/** Las seis expresiones base de Fire. */
enum class Emotion(val label: String) {
    HAPPY("Feliz"),
    SAD("Triste"),
    SURPRISED("Sorprendido"),
    CURIOUS("Curioso"),
    ANGRY("Enojado"),
    SLEEPING("Dormido")
}

/** Estado general de Fire (independiente de la emoción). */
enum class FireMode(val label: String) {
    AWAKE("Despierto"),
    SLEEPING("Durmiendo"),
    LISTENING("Escuchando"),
    THINKING("Pensando"),
    SPEAKING("Hablando")
}

enum class TouchZone { HEAD, EYES, MOUTH, BODY, NONE }

enum class TouchGesture { TAP, LONG_PRESS }

/** Pequeñas animaciones de acción que se superponen a la expresión. */
enum class AnimKind { NONE, BOUNCE, WIGGLE, SQUISH, BLINK_BIG, SPIN_EYES, SHAKE }
