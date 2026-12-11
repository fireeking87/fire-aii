package com.robotdil.fire.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.robotdil.fire.behavior.AnimKind
import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.behavior.ExpressionParams
import com.robotdil.fire.behavior.FireMode
import com.robotdil.fire.behavior.TouchGesture
import com.robotdil.fire.behavior.TouchZone
import com.robotdil.fire.behavior.mixWith
import com.robotdil.fire.behavior.params
import com.robotdil.fire.sensors.MotionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ---------------------------------------------------------------------------------------------
// Geometría de diseño: todo se mide en "unidades u". El personaje mide 10u de ancho x 13.4u de alto
// y se escala para caber en cualquier tamaño de pantalla.
// ---------------------------------------------------------------------------------------------
private const val DESIGN_W = 10f
private const val DESIGN_H = 13.4f
/** Alto de diseño del modo «solo cara»: de la punta de las alas hasta justo debajo de la cabeza. */
private const val FACE_H = 8.2f
private const val MAX_BODY_TILT_DEG = 10f

private val ShellColor = Color(0xFF0E0818)
private val ScreenBlack = Color(0xFF020104)
private val Reflection = Color(0xFFF3E8FF)

/** Interpola entre la expresión anterior y la nueva; lee `progress` solo en la fase de dibujo. */
private class ExprAnimator(initial: ExpressionParams) {
    var from: ExpressionParams = initial
    var to: ExpressionParams = initial
    val progress = Animatable(1f)

    fun current(): ExpressionParams = from.mixWith(to, progress.value)

    suspend fun go(target: ExpressionParams) {
        from = current()
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
}

private class Scene(
    val u: Float,
    val cx: Float,
    val top: Float,
    val p: ExpressionParams,
    val mode: FireMode,
    val gazeX: Float,
    val gazeY: Float,
    val blink: Float,
    val talk: Float,
    val color: Color,
    val wing: Float,
    val closedUp: Boolean
) {
    fun x(v: Float) = cx + v * u
    fun y(v: Float) = top + v * u
}

private fun zoneAt(o: Offset, w: Float, h: Float, faceOnly: Boolean): TouchZone {
    val designH = if (faceOnly) FACE_H else DESIGN_H
    val u = minOf(w / DESIGN_W, h / designH)
    val cx = w / 2f
    val top = (h - designH * u) / 2f
    val dx = (o.x - cx) / u
    val dy = (o.y - top) / u
    return when {
        dy in 3.1f..6.0f && abs(dx) in 0.2f..2.8f -> TouchZone.EYES
        dy in 5.9f..7.2f && abs(dx) <= 1.5f -> TouchZone.MOUTH
        dy in 0.2f..7.9f && abs(dx) <= 4.9f -> TouchZone.HEAD
        !faceOnly && dy in 7.9f..DESIGN_H && abs(dx) <= 3.4f -> TouchZone.BODY
        else -> TouchZone.NONE
    }
}

@Composable
fun FireCharacter(
    emotion: Emotion,
    mode: FireMode,
    gazeX: Float,
    gazeY: Float,
    affection: Boolean,
    anim: AnimKind,
    animId: Int,
    motion: State<MotionState>,
    modifier: Modifier = Modifier,
    faceOnly: Boolean = false,
    onTouch: (TouchZone, TouchGesture) -> Unit
) {
    val faceOnlyNow by rememberUpdatedState(faceOnly)
    // Expresión objetivo (el modo "afecto" cierra los ojos felices al mantener presionada la cabeza).
    val base = emotion.params()
    val target = if (affection) base.copy(eyeClosed = 1f, cheek = 0f, mouthCurve = 1f, glow = 1.45f) else base
    val animator = remember { ExprAnimator(target) }
    LaunchedEffect(target) { animator.go(target) }

    // Mirada suavizada.
    val gx = animateFloatAsState(gazeX, tween(420), label = "gx")
    val gy = animateFloatAsState(gazeY, tween(420), label = "gy")

    // Inclinación con resorte suave (sensores).
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        snapshotFlow { motion.value.tiltX }.collectLatest { tiltX.animateTo(it, spring(stiffness = 90f)) }
    }
    LaunchedEffect(motion) {
        snapshotFlow { motion.value.tiltY }.collectLatest { tiltY.animateTo(it, spring(stiffness = 90f)) }
    }

    // Parpadeo natural.
    val blink = remember { Animatable(1f) }
    val sleeping = mode == FireMode.SLEEPING
    LaunchedEffect(sleeping) {
        blink.snapTo(1f)
        while (!sleeping) {
            delay(Random.nextLong(2200, 5800))
            blink.animateTo(0f, tween(70))
            blink.animateTo(1f, tween(110))
            if (Random.nextInt(4) == 0) {
                delay(120)
                blink.animateTo(0f, tween(70))
                blink.animateTo(1f, tween(110))
            }
        }
    }

    // Animaciones de acción (se disparan con animId).
    val bounce = remember { Animatable(0f) }
    val wiggle = remember { Animatable(0f) }
    val squish = remember { Animatable(0f) }
    val bigBlink = remember { Animatable(1f) }
    val spin = remember { Animatable(0f) }
    LaunchedEffect(animId) {
        bounce.snapTo(0f); wiggle.snapTo(0f); squish.snapTo(0f); bigBlink.snapTo(1f); spin.snapTo(0f)
        when (anim) {
            AnimKind.BOUNCE -> {
                bounce.animateTo(1f, tween(120, easing = FastOutSlowInEasing))
                bounce.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
            }
            AnimKind.WIGGLE -> {
                repeat(3) { wiggle.animateTo(if (it % 2 == 0) 7f else -7f, tween(90)) }
                wiggle.animateTo(0f, tween(120))
            }
            AnimKind.SHAKE -> {
                repeat(6) { wiggle.animateTo(if (it % 2 == 0) 11f else -11f, tween(60)) }
                wiggle.animateTo(0f, tween(100))
            }
            AnimKind.SQUISH -> {
                squish.animateTo(1f, tween(90))
                squish.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
            }
            AnimKind.BLINK_BIG -> {
                bigBlink.animateTo(0.05f, tween(110))
                delay(140)
                bigBlink.animateTo(1f, tween(160))
            }
            AnimKind.SPIN_EYES -> {
                spin.animateTo(1f, tween(900, easing = LinearEasing))
                spin.snapTo(0f)
            }
            AnimKind.NONE -> Unit
        }
    }

    // Fases continuas: respiración, habla, aleteo y chispas.
    val inf = rememberInfiniteTransition(label = "fire-inf")
    val breathPhase = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "breath")
    val talkPhase = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "talk")
    val flapPhase = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "flap")
    val sparkPhase = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "spark")
    val zzzPhase = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "zzz")

    val textMeasurer = rememberTextMeasurer()
    val touchCb by rememberUpdatedState(onTouch)

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { off -> touchCb(zoneAt(off, size.width.toFloat(), size.height.toFloat(), faceOnlyNow), TouchGesture.TAP) },
                onLongPress = { off -> touchCb(zoneAt(off, size.width.toFloat(), size.height.toFloat(), faceOnlyNow), TouchGesture.LONG_PRESS) }
            )
        }
    ) {
        val p = animator.current()
        val designH = if (faceOnly) FACE_H else DESIGN_H
        val u = minOf(size.width / DESIGN_W, size.height / designH)
        val cx = size.width / 2f
        val top = (size.height - designH * u) / 2f

        val breath = sin(breathPhase.value * 2f * PI.toFloat())
        val m = motion.value
        val tx = tiltX.value
        val ty = tiltY.value

        val spinAngle = spin.value * 2f * PI.toFloat()
        val spinOn = if (spin.value > 0f) 1f else 0f
        val lookX = (gx.value + m.nudgeX * 0.9f + cos(spinAngle) * 0.8f * spinOn).coerceIn(-1f, 1f)
        val lookY = (gy.value + m.nudgeY * 0.9f + sin(spinAngle) * 0.5f * spinOn).coerceIn(-1f, 1f)

        val talk = if (mode == FireMode.SPEAKING) {
            val ph = talkPhase.value * 2f * PI.toFloat()
            abs(sin(ph)) * (0.6f + 0.4f * abs(sin(ph * 3f)))
        } else 0f

        val wingPhase = sin(flapPhase.value * 2f * PI.toFloat())
        val happyColor = lerpColor(FireColors.Violet, Color(0xFFE0309F), p.warm.coerceIn(0f, 1f))
        val sceneColor = lerpColor(happyColor, FireColors.VioletBright, (p.glow - 1f).coerceIn(0f, 0.4f))

        val s = Scene(
            u = u, cx = cx, top = top, p = p, mode = mode,
            gazeX = lookX, gazeY = lookY,
            blink = (blink.value * bigBlink.value).coerceIn(0f, 1f),
            talk = talk, color = sceneColor,
            wing = wingPhase * (3f + 5f * p.wingFlap),
            closedUp = mode != FireMode.SLEEPING
        )

        // Resplandor ambiental violeta.
        val glowCenter = Offset(cx, s.y(if (faceOnly) 4.6f else 6.2f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(sceneColor.copy(alpha = (0.30f * p.glow).coerceIn(0f, 0.55f)), Color.Transparent),
                center = glowCenter, radius = u * 9.5f
            ),
            radius = u * 9.5f, center = glowCenter
        )

        // Transformación global: salto, aplastamiento, inclinación del cuerpo y meneo.
        // En «solo cara» todo gira alrededor del centro de la cabeza; con cuerpo, alrededor de los pies.
        val bodyPivot = Offset(cx, s.y(if (faceOnly) 4.7f else 12.8f))
        val bodyTilt = tx * MAX_BODY_TILT_DEG + wiggle.value
        val breathScale = 1f + 0.012f * breath * p.breathAmp
        withTransform({
            translate(0f, -bounce.value * 0.8f * u)
            scale(1f - squish.value * 0.05f, 1f - squish.value * 0.09f, bodyPivot)
            rotate(bodyTilt, bodyPivot)
            scale(breathScale, breathScale, bodyPivot)
        }) {
            if (!faceOnly) drawBody(s, breath)

            val headDx = tx * 0.35f * u
            val headDy = (-ty * 0.35f + 0.08f * breath * p.breathAmp) * u
            val headRoll = p.headRoll + tx * 4f + (if (mode == FireMode.SLEEPING) 0f else sin(flapPhase.value * 2f * PI.toFloat()) * 0.6f)
            withTransform({
                translate(headDx, headDy)
                rotate(headRoll, Offset(cx, s.y(7.8f)))
            }) {
                drawHead(s, -ty * 0.25f)
            }
        }

        // Efectos: zzz al dormir, chispas de cariño.
        if (mode == FireMode.SLEEPING) drawZzz(s, textMeasurer, zzzPhase.value)
        if (affection) drawSparkles(s, sparkPhase.value)
    }
}

// ---------------------------------------------------------------------------------------------
// Dibujo
// ---------------------------------------------------------------------------------------------

private fun DrawScope.neonRoundRect(
    s: Scene, l: Float, t: Float, r: Float, b: Float, radius: Float,
    fill: Color, stroke: Float, glow: Float
) {
    val tl = Offset(s.x(l), s.y(t))
    val sz = Size((r - l) * s.u, (b - t) * s.u)
    val cr = CornerRadius(radius * s.u)
    drawRoundRect(fill, tl, sz, cr)
    if (glow > 0f) {
        drawRoundRect(s.color.copy(alpha = (0.22f * glow).coerceIn(0f, 0.5f)), tl, sz, cr, style = Stroke(width = stroke * s.u * 2.6f))
    }
    drawRoundRect(s.color, tl, sz, cr, style = Stroke(width = stroke * s.u))
}

private fun DrawScope.neonCircle(s: Scene, cxu: Float, cyu: Float, ru: Float, fill: Color, stroke: Float) {
    val c = Offset(s.x(cxu), s.y(cyu))
    drawCircle(fill, ru * s.u, c)
    drawCircle(s.color.copy(alpha = 0.22f * s.p.glow.coerceIn(0f, 1.4f)), ru * s.u, c, style = Stroke(width = stroke * s.u * 2.6f))
    drawCircle(s.color, ru * s.u, c, style = Stroke(width = stroke * s.u))
}

private fun DrawScope.drawBody(s: Scene, breath: Float) {
    val u = s.u
    // Cuello
    neonRoundRect(s, -0.9f, 7.5f, 0.9f, 8.6f, 0.3f, ShellColor, 0.12f, 0.4f)
    // Brazos
    neonRoundRect(s, -3.15f, 8.9f, -2.2f, 11.0f, 0.45f, ShellColor, 0.14f, 0.5f)
    neonRoundRect(s, 2.2f, 8.9f, 3.15f, 11.0f, 0.45f, ShellColor, 0.14f, 0.5f)
    // Pies
    neonRoundRect(s, -1.9f, 12.3f, -0.4f, 13.1f, 0.35f, ShellColor, 0.14f, 0.5f)
    neonRoundRect(s, 0.4f, 12.3f, 1.9f, 13.1f, 0.35f, ShellColor, 0.14f, 0.5f)
    // Torso
    neonRoundRect(s, -2.4f, 8.3f, 2.4f, 12.6f, 1.3f, ShellColor, 0.2f, 1f)
    // Panel del pecho con "núcleo" que respira
    neonRoundRect(s, -1.2f, 9.0f, 1.2f, 11.2f, 0.5f, ScreenBlack, 0.08f, 0f)
    val core = Offset(s.x(0f), s.y(10.1f))
    val pulse = 0.55f + 0.08f * breath * s.p.breathAmp
    drawCircle(
        brush = Brush.radialGradient(
            listOf(s.color.copy(alpha = 0.5f * s.p.glow.coerceIn(0.2f, 1.2f)), Color.Transparent),
            center = core, radius = u * 1.4f
        ),
        radius = u * 1.4f, center = core
    )
    drawCircle(s.color, u * pulse, core, style = Stroke(width = 0.1f * u))
    drawCircle(FireColors.VioletBright, u * 0.22f, core)
}

private fun DrawScope.drawHead(s: Scene, eyeShiftY: Float) {
    val u = s.u
    val p = s.p

    // Alas / antenas (detrás de la cabeza)
    for (side in intArrayOf(-1, 1)) {
        val pivot = Offset(s.x(side * 2.5f), s.y(2.1f))
        rotate(side * 28f + side * s.wing, pivot) {
            val tl = Offset(pivot.x - 0.55f * u, s.y(0.0f))
            val sz = Size(1.1f * u, 2.4f * u)
            drawRoundRect(ShellColor, tl, sz, CornerRadius(0.55f * u))
            drawRoundRect(s.color.copy(alpha = 0.2f * p.glow.coerceIn(0f, 1f)), tl, sz, CornerRadius(0.55f * u), style = Stroke(width = 0.4f * u))
            drawRoundRect(s.color, tl, sz, CornerRadius(0.55f * u), style = Stroke(width = 0.14f * u))
        }
    }

    // Círculos laterales (auriculares / orejas)
    for (side in intArrayOf(-1, 1)) {
        neonCircle(s, side * 3.85f, 4.7f, 0.95f, ShellColor, 0.2f)
        drawCircle(s.color.copy(alpha = 0.85f), 0.36f * u, Offset(s.x(side * 3.85f), s.y(4.7f)))
    }

    // Carcasa y pantalla facial
    neonRoundRect(s, -3.7f, 1.6f, 3.7f, 7.8f, 1.6f, ShellColor, 0.26f, 1f)
    val scrTl = Offset(s.x(-3.15f), s.y(2.15f))
    val scrSz = Size(6.3f * u, 5.1f * u)
    drawRoundRect(ScreenBlack, scrTl, scrSz, CornerRadius(1.15f * u))
    drawRoundRect(s.color.copy(alpha = 0.35f), scrTl, scrSz, CornerRadius(1.15f * u), style = Stroke(width = 0.05f * u))

    // Ojos
    val eyeOpen = ((1f - p.eyeClosed) * s.blink).coerceIn(0f, 1f)
    for (side in intArrayOf(-1, 1)) {
        val asym = if (side == 1) 1f + p.eyeAsym else 1f - p.eyeAsym * 0.4f
        val w = 1.55f * u * p.eyeW * asym
        val fullH = 2.3f * u * p.eyeH * asym
        val h = fullH * maxOf(eyeOpen, 0.0f)
        val ex = s.x(side * 1.5f) + s.gazeX * 0.45f * u
        val ey = s.y(4.55f + p.eyeOffsetY + eyeShiftY) + s.gazeY * 0.3f * u

        // Resplandor del ojo
        drawCircle(
            brush = Brush.radialGradient(
                listOf(s.color.copy(alpha = (0.35f * p.glow).coerceIn(0f, 0.6f)), Color.Transparent),
                center = Offset(ex, ey), radius = 1.9f * u
            ),
            radius = 1.9f * u, center = Offset(ex, ey)
        )

        if (eyeOpen < 0.15f) {
            // Ojo cerrado: línea curva (∪ al dormir/parpadear, ∩ cuando está contento)
            val happyClosed = s.closedUp && p.eyeClosed > 0.5f && p.mouthCurve > 0.5f
            val ctrlY = if (happyClosed) ey - 0.5f * u else ey + 0.45f * u
            val path = Path().apply {
                moveTo(ex - w * 0.5f, ey)
                quadraticBezierTo(ex, ctrlY, ex + w * 0.5f, ey)
            }
            drawPath(path, s.color.copy(alpha = 0.25f * p.glow.coerceIn(0f, 1f)), style = Stroke(0.5f * u, cap = StrokeCap.Round))
            drawPath(path, s.color, style = Stroke(0.22f * u, cap = StrokeCap.Round))
            continue
        }

        val topY = ey - h / 2f
        val eyeBrush = Brush.verticalGradient(
            listOf(FireColors.VioletBright.copy(alpha = 0.95f), s.color),
            startY = topY, endY = ey + h / 2f
        )
        drawOval(eyeBrush, Offset(ex - w / 2f, topY), Size(w, h))

        // Mejillas (ojo feliz en media luna)
        if (p.cheek > 0.01f) {
            drawOval(
                ScreenBlack,
                Offset(ex - w * 0.9f, ey + h * (0.5f - p.cheek)),
                Size(w * 1.8f, h * 0.9f)
            )
        }
        // Párpado (enojado: interior más bajo; triste: exterior más bajo)
        if (p.lidCover > 0.01f) {
            val inner = ex - side * w * 0.62f
            val outer = ex + side * w * 0.62f
            val coverIn = (p.lidCover * (1f + p.lidTilt * 0.9f)).coerceIn(0f, 1.1f)
            val coverOut = (p.lidCover * (1f - p.lidTilt * 0.9f)).coerceIn(0f, 1.1f)
            val lid = Path().apply {
                moveTo(inner, topY - 0.6f * u)
                lineTo(outer, topY - 0.6f * u)
                lineTo(outer, topY + h * coverOut)
                lineTo(inner, topY + h * coverIn)
                close()
            }
            drawPath(lid, ScreenBlack)
        }
        // Reflejos
        if (eyeOpen > 0.35f) {
            drawCircle(Reflection.copy(alpha = 0.95f), 0.22f * u, Offset(ex - w * 0.18f, topY + h * 0.24f))
            drawCircle(Reflection.copy(alpha = 0.7f), 0.1f * u, Offset(ex + w * 0.16f, ey + h * 0.18f))
        }
    }

    // Boca
    val my = s.y(6.5f)
    val hw = 0.95f * u * p.mouthWidth
    val curve = if (s.mode == FireMode.SPEAKING) maxOf(p.mouthCurve, 0.3f) else p.mouthCurve
    val open = (p.mouthOpen + s.talk * 0.6f).coerceIn(0f, 1.2f)
    val ctrlTop = my + curve * u * 1.6f
    val mouth = Path().apply {
        moveTo(s.cx - hw, my)
        quadraticBezierTo(s.cx, ctrlTop, s.cx + hw, my)
    }
    if (open > 0.03f) {
        val filled = Path().apply {
            moveTo(s.cx - hw, my)
            quadraticBezierTo(s.cx, ctrlTop, s.cx + hw, my)
            quadraticBezierTo(s.cx, ctrlTop + open * u * 2.6f, s.cx - hw, my)
            close()
        }
        drawPath(filled, s.color.copy(alpha = 0.25f * p.glow.coerceIn(0f, 1f)), style = Stroke(0.5f * u))
        drawPath(filled, s.color)
    } else {
        drawPath(mouth, s.color.copy(alpha = 0.25f * p.glow.coerceIn(0f, 1f)), style = Stroke(0.5f * u, cap = StrokeCap.Round))
        drawPath(mouth, s.color, style = Stroke(0.24f * u, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawZzz(s: Scene, tm: androidx.compose.ui.text.TextMeasurer, phase: Float) {
    for (k in 0 until 3) {
        val t = (phase + k / 3f) % 1f
        val alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f) * 0.9f
        val size = (0.7f + 0.35f * k) * s.u
        drawText(
            textMeasurer = tm,
            text = "z",
            topLeft = Offset(s.x(3.4f + t * 1.2f + k * 0.2f), s.y(1.6f - t * 1.6f)),
            style = TextStyle(
                color = FireColors.VioletBright.copy(alpha = alpha),
                fontSize = size.toSp(),
                fontWeight = FontWeight.Bold
            )
        )
    }
}

private fun DrawScope.drawSparkles(s: Scene, phase: Float) {
    for (k in 0 until 6) {
        val t = (phase + k / 6f) % 1f
        val alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f)
        val px = s.x(sin(k * 2.1f) * 3.2f)
        val py = s.y(7.5f - t * 8f)
        val r = (0.14f + 0.06f * (k % 3)) * s.u
        drawCircle(s.color.copy(alpha = 0.35f * alpha), r * 2.6f, Offset(px, py))
        drawCircle(FireColors.Lavender.copy(alpha = alpha), r, Offset(px, py))
    }
}
