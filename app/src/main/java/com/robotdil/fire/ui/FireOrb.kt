package com.robotdil.fire.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import com.robotdil.fire.behavior.FireMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Paleta AUREX: violetas, púrpuras y azules. Reposo = violeta sereno; activo = más brillante y azulado al escuchar. */
fun orbColor(mode: FireMode): Color = when (mode) {
    FireMode.SLEEPING -> Color(0xFF5B4B8A)
    FireMode.AWAKE -> Color(0xFF8A63FF)
    FireMode.LISTENING -> Color(0xFF5B9BFF)
    FireMode.THINKING -> Color(0xFFA66BFF)
    FireMode.SPEAKING -> Color(0xFFB98CFF)
}

private fun accentColor(mode: FireMode): Color = when (mode) {
    FireMode.SLEEPING -> Color(0xFF3F3A7A)
    FireMode.LISTENING -> Color(0xFFB98CFF)
    else -> Color(0xFF4FA3FF)
}

/**
 * Orbe de AUREX: núcleo luminoso con destello, anillos tipo cometa, partículas en órbita y ondas de energía.
 * Dos estados base: REPOSO (lento, sereno) y ACTIVO (escuchando, pensando, hablando: más rápido, brillante y con ondas).
 */
@Composable
fun FireOrb(
    mode: FireMode,
    animId: Int,
    modifier: Modifier = Modifier,
    onTap: () -> Unit
) {
    val color by animateColorAsState(orbColor(mode), tween(700), label = "orb-color")
    val accent by animateColorAsState(accentColor(mode), tween(700), label = "orb-accent")
    val intensity by animateFloatAsState(
        when (mode) {
            FireMode.SLEEPING -> 0.4f
            FireMode.AWAKE -> 0.85f
            else -> 1f
        },
        tween(600), label = "orb-intensity"
    )
    val speed = when (mode) {
        FireMode.SLEEPING -> 0.3f
        FireMode.AWAKE -> 1f
        FireMode.LISTENING -> 1.6f
        FireMode.THINKING -> 3.2f
        FireMode.SPEAKING -> 1.8f
    }
    val speedState by rememberUpdatedState(speed)
    val active = mode == FireMode.LISTENING || mode == FireMode.THINKING || mode == FireMode.SPEAKING

    val inf = rememberInfiniteTransition(label = "orb")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(18000, easing = LinearEasing)), label = "spin")
    val phase by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "phase")
    val breath by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4600, easing = LinearEasing)), label = "breath")

    val pulse = remember { Animatable(0f) }
    LaunchedEffect(animId) {
        if (animId > 0) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        }
    }
    val tapCb by rememberUpdatedState(onTap)

    Canvas(modifier.pointerInput(Unit) { detectTapGestures(onTap = { tapCb() }) }) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = min(size.width, size.height) * 0.30f
        val a = intensity
        val b = sin(breath * 2f * PI.toFloat())
        val rr = r * (1f + 0.03f * b + 0.12f * pulse.value)
        val rot = spin * speedState
        val st = r * 0.012f
        val tau = 2f * PI.toFloat()

        // 1. Nebulosa de fondo (dos luces desplazadas)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.42f * a), Color.Transparent), center = c, radius = rr * 2.4f), rr * 2.4f, c)
        val c2 = Offset(c.x + rr * 0.55f, c.y - rr * 0.45f)
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.24f * a), Color.Transparent), center = c2, radius = rr * 1.6f), rr * 1.6f, c2)

        // 2. Regla circular con brillo que corre
        for (i in 0 until 120) {
            val ang = Math.toRadians(i * 3.0 + rot * 0.2)
            val long = i % 10 == 0
            val shimmer = 0.5f + 0.5f * sin(phase * tau + i * 0.45f)
            val r0 = rr * (if (long) 1.0f else 1.03f)
            val r1 = rr * 1.07f
            drawLine(
                color.copy(alpha = (if (long) 0.85f else 0.18f + 0.35f * shimmer) * a),
                Offset(c.x + (cos(ang) * r0).toFloat(), c.y + (sin(ang) * r0).toFloat()),
                Offset(c.x + (cos(ang) * r1).toFloat(), c.y + (sin(ang) * r1).toFloat()),
                strokeWidth = st * (if (long) 1.8f else 1f)
            )
        }
        drawCircle(color.copy(alpha = 0.35f * a), rr * 0.97f, c, style = Stroke(st))

        // 3. Anillos tipo cometa (cola degradada + punto en la cabeza)
        fun comet(radiusF: Float, width: Float, speedMul: Float, col: Color, alpha: Float) {
            val deg = rot * speedMul
            rotate(degrees = deg, pivot = c) {
                drawCircle(
                    Brush.sweepGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to col.copy(alpha = alpha * a), center = c),
                    radius = rr * radiusF, center = c, style = Stroke(width, cap = StrokeCap.Round)
                )
            }
            val h = Math.toRadians(deg.toDouble())
            drawCircle(
                Color.White.copy(alpha = 0.9f * a), width * 0.55f,
                Offset(c.x + (cos(h) * rr * radiusF).toFloat(), c.y + (sin(h) * rr * radiusF).toFloat())
            )
        }
        comet(0.86f, st * 4f, 1.0f, color, 1f)
        comet(0.72f, st * 3f, -1.6f, accent, 0.9f)
        comet(0.60f, st * 2.2f, 2.4f, color, 0.7f)

        // 4. Partículas en órbita
        for (i in 0 until 36) {
            val orbit = rr * (1.12f + 0.55f * ((i * 7) % 11) / 10f)
            val dir = if (i % 2 == 0) 1f else -1f
            val ang = Math.toRadians((i * 10.0) + rot * (0.15 + (i % 5) * 0.07) * dir)
            val tw = 0.35f + 0.65f * abs(sin(phase * tau * 0.5f + i))
            drawCircle(
                (if (i % 3 == 0) accent else color).copy(alpha = 0.7f * tw * a),
                r * (0.006f + 0.006f * (i % 4)),
                Offset(c.x + (cos(ang) * orbit).toFloat(), c.y + (sin(ang) * orbit).toFloat())
            )
        }

        // 5. Ondas de energía (solo en estado activo)
        if (active) {
            for (k in 0 until 3) {
                val t = (phase + k / 3f) % 1f
                drawCircle(color.copy(alpha = (1f - t) * 0.4f), rr * (0.5f + 1.2f * t), c, style = Stroke(st * 2f))
            }
        }

        // 6. Hablando: barras alrededor del núcleo
        if (mode == FireMode.SPEAKING) {
            val n = 72
            for (i in 0 until n) {
                val ang = i * 2.0 * PI / n
                val wave = abs(sin(phase * tau * 2f + i * 0.5f)) * (0.5f + 0.5f * abs(sin(i * 1.7f + phase * 9f)))
                val r0 = rr * 0.5f
                val r1 = r0 + rr * (0.04f + 0.2f * wave)
                drawLine(
                    androidx.compose.ui.graphics.lerp(color, Color.White, 0.8f),
                    Offset(c.x + (cos(ang) * r0).toFloat(), c.y + (sin(ang) * r0).toFloat()),
                    Offset(c.x + (cos(ang) * r1).toFloat(), c.y + (sin(ang) * r1).toFloat()),
                    strokeWidth = st * 1.8f, cap = StrokeCap.Round
                )
            }
        }

        // 7. Anillo interior
        drawCircle(color.copy(alpha = 0.75f * a), rr * 0.46f, c, style = Stroke(st * 1.6f))

        // 8. Núcleo: brillo (bloom) + esfera + destello
        val coreScale = 1f + 0.06f * b + (if (mode == FireMode.SPEAKING) 0.07f * abs(sin(phase * tau * 3f)) else 0f)
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.9f * a), color.copy(alpha = 0.25f * a), Color.Transparent), center = c, radius = rr * 0.8f * coreScale),
            rr * 0.8f * coreScale, c, blendMode = BlendMode.Plus
        )
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.97f * a), color.copy(alpha = 0.85f * a), color.copy(alpha = 0.04f)),
                center = c, radius = rr * 0.4f * coreScale
            ),
            rr * 0.4f * coreScale, c
        )
        drawCircle(Color.White.copy(alpha = 0.55f * a), rr * 0.05f, Offset(c.x - rr * 0.11f, c.y - rr * 0.13f))
    }
}


