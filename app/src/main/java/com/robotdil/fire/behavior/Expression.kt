package com.robotdil.fire.behavior

/**
 * Descripción numérica (sin dependencias de UI) de cómo se ve una expresión.
 * El renderizador interpola entre dos de estos conjuntos, por eso las transiciones son suaves
 * y no hay "imágenes" por emoción: todo se dibuja a partir de estos parámetros.
 */
data class ExpressionParams(
    val eyeW: Float,        // escala horizontal de los ojos
    val eyeH: Float,        // escala vertical de los ojos
    val eyeClosed: Float,   // 0 abiertos .. 1 cerrados
    val eyeAsym: Float,     // diferencia de tamaño entre ojos (curioso)
    val eyeOffsetY: Float,  // desplazamiento vertical de los ojos (en unidades de diseño)
    val lidCover: Float,    // cuánto tapa el párpado superior
    val lidTilt: Float,     // +1 enojado (interior más bajo), -1 triste (exterior más bajo)
    val cheek: Float,       // mejillas que "suben" y curvan el ojo (feliz)
    val mouthCurve: Float,  // +1 sonrisa .. -1 gesto triste
    val mouthWidth: Float,
    val mouthOpen: Float,
    val glow: Float,        // intensidad de iluminación violeta
    val warm: Float,        // 0 violeta .. 1 violeta rosado intenso (enojo)
    val breathAmp: Float,   // amplitud de respiración
    val headRoll: Float,    // inclinación de la cabeza en grados
    val wingFlap: Float     // movimiento de las alas
)

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

fun ExpressionParams.mixWith(o: ExpressionParams, t: Float) = ExpressionParams(
    eyeW = mix(eyeW, o.eyeW, t),
    eyeH = mix(eyeH, o.eyeH, t),
    eyeClosed = mix(eyeClosed, o.eyeClosed, t),
    eyeAsym = mix(eyeAsym, o.eyeAsym, t),
    eyeOffsetY = mix(eyeOffsetY, o.eyeOffsetY, t),
    lidCover = mix(lidCover, o.lidCover, t),
    lidTilt = mix(lidTilt, o.lidTilt, t),
    cheek = mix(cheek, o.cheek, t),
    mouthCurve = mix(mouthCurve, o.mouthCurve, t),
    mouthWidth = mix(mouthWidth, o.mouthWidth, t),
    mouthOpen = mix(mouthOpen, o.mouthOpen, t),
    glow = mix(glow, o.glow, t),
    warm = mix(warm, o.warm, t),
    breathAmp = mix(breathAmp, o.breathAmp, t),
    headRoll = mix(headRoll, o.headRoll, t),
    wingFlap = mix(wingFlap, o.wingFlap, t)
)

fun Emotion.params(): ExpressionParams = when (this) {
    Emotion.HAPPY -> ExpressionParams(
        eyeW = 1f, eyeH = 1f, eyeClosed = 0f, eyeAsym = 0f, eyeOffsetY = 0f,
        lidCover = 0f, lidTilt = 0f, cheek = 0.22f,
        mouthCurve = 1f, mouthWidth = 1f, mouthOpen = 0f,
        glow = 1f, warm = 0f, breathAmp = 1f, headRoll = 0f, wingFlap = 1f
    )
    Emotion.SAD -> ExpressionParams(
        eyeW = 0.95f, eyeH = 0.9f, eyeClosed = 0f, eyeAsym = 0f, eyeOffsetY = 0.25f,
        lidCover = 0.38f, lidTilt = -1f, cheek = 0f,
        mouthCurve = -0.85f, mouthWidth = 0.7f, mouthOpen = 0f,
        glow = 0.5f, warm = 0f, breathAmp = 0.7f, headRoll = -4f, wingFlap = 0.15f
    )
    Emotion.SURPRISED -> ExpressionParams(
        eyeW = 1.15f, eyeH = 1.4f, eyeClosed = 0f, eyeAsym = 0f, eyeOffsetY = -0.1f,
        lidCover = 0f, lidTilt = 0f, cheek = 0f,
        mouthCurve = 0f, mouthWidth = 0.45f, mouthOpen = 0.85f,
        glow = 1.35f, warm = 0f, breathAmp = 1.4f, headRoll = 0f, wingFlap = 2f
    )
    Emotion.CURIOUS -> ExpressionParams(
        eyeW = 1f, eyeH = 1.1f, eyeClosed = 0f, eyeAsym = 0.18f, eyeOffsetY = 0f,
        lidCover = 0f, lidTilt = 0f, cheek = 0f,
        mouthCurve = 0.3f, mouthWidth = 0.6f, mouthOpen = 0f,
        glow = 1f, warm = 0f, breathAmp = 1f, headRoll = 6f, wingFlap = 1.3f
    )
    Emotion.ANGRY -> ExpressionParams(
        eyeW = 1f, eyeH = 0.85f, eyeClosed = 0f, eyeAsym = 0f, eyeOffsetY = 0.1f,
        lidCover = 0.5f, lidTilt = 1f, cheek = 0f,
        mouthCurve = -0.55f, mouthWidth = 0.85f, mouthOpen = 0f,
        glow = 1.2f, warm = 0.85f, breathAmp = 1.6f, headRoll = 0f, wingFlap = 1.8f
    )
    Emotion.SLEEPING -> ExpressionParams(
        eyeW = 1f, eyeH = 1f, eyeClosed = 1f, eyeAsym = 0f, eyeOffsetY = 0.15f,
        lidCover = 0f, lidTilt = 0f, cheek = 0f,
        mouthCurve = 0.25f, mouthWidth = 0.4f, mouthOpen = 0f,
        glow = 0.3f, warm = 0f, breathAmp = 2f, headRoll = 5f, wingFlap = 0f
    )
}
