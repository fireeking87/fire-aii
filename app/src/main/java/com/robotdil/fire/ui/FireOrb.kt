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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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

/**
 * Fire como orbe estilo Jarvis: anillos giratorios y un núcleo luminoso.
 * Escuchando: ondas hacia afuera. Pensando: arcos rápidos. Hablando: barras que laten alrededor del núcleo.
 */
@Composable
fun FireOrb(
    mode: FireMode,
    animId: Int,
    modifier: Modifier = Modifier,
    onTap: () -> Unit
) {
    val color by animateColorAsState(orbColor(mode), tween(600), label = "orb-color")
    val intensity by animateFloatAsState(
        when (mode) {
            FireMode.SLEEPING -> 0.35f
            FireMode.AWAKE -> 0.8f
            else -> 1f
        },
        tween(500), label = "orb-intensity"
    )

    // Reposo: lento. Activo (escuchando, pensando, hablando): el mismo orbe, más rápido e intenso.
    val speed = when (mode) {
        FireMode.SLEEPING -> 0.3f
        FireMode.AWAKE -> 1f
        FireMode.LISTENING -> 1.6f
        FireMode.THINKING -> 3.2f
        FireMode.SPEAKING -> 1.8f
    }
    val speedState by rememberUpdatedState(speed)

    val inf = rememberInfiniteTransition(label = "orb")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "spin")
    val phase by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "phase")
    val breath by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "breath")

    // Pulso al tocar.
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
        val scale = 1f + 0.03f * b + 0.12f * pulse.value
        val rr = r * scale
        val rot = spin * speedState
        val stroke = r * 0.012f

        // Resplandor general
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.38f * a), Color.Transparent), center = c, radius = rr * 1.9f),
            radius = rr * 1.9f, center = c
        )

        // Marcas del anillo exterior (como una regla circular)
        for (i in 0 until 72) {
            val ang = Math.toRadians((i * 5.0 + rot * 0.25))
            val long = i % 6 == 0
            val r0 = rr * (if (long) 0.93f else 0.96f)
            val r1 = rr * 1.0f
            drawLine(
                color.copy(alpha = (if (long) 0.8f else 0.35f) * a),
                Offset(c.x + (cos(ang) * r0).toFloat(), c.y + (sin(ang) * r0).toFloat()),
                Offset(c.x + (cos(ang) * r1).toFloat(), c.y + (sin(ang) * r1).toFloat()),
                strokeWidth = stroke * (if (long) 1.6f else 1f)
            )
        }
        drawCircle(color.copy(alpha = 0.45f * a), rr * 0.9f, c, style = Stroke(stroke))

        // Arcos intermedios (giran en sentido contrario; en «pensando» van rápido)
        val jitter = 0f
        for (i in 0 until 3) {
            val start = -rot * 1.6f + i * 120f
            drawArc(
                color.copy(alpha = 0.9f * a),
                startAngle = start, sweepAngle = 70f, useCenter = false,
                topLeft = Offset(c.x - rr * 0.78f + jitter, c.y - rr * 0.78f),
                size = Size(rr * 1.56f, rr * 1.56f),
                style = Stroke(stroke * 4f, cap = StrokeCap.Round)
            )
        }
        for (i in 0 until 2) {
            val start = rot * 2.2f + i * 180f
            drawArc(
                color.copy(alpha = 0.55f * a),
                startAngle = start, sweepAngle = 40f, useCenter = false,
                topLeft = Offset(c.x - rr * 0.66f, c.y - rr * 0.66f),
                size = Size(rr * 1.32f, rr * 1.32f),
                style = Stroke(stroke * 2.5f, cap = StrokeCap.Round)
            )
        }

        // Escuchando: ondas que se expanden desde el núcleo
        if (mode == FireMode.LISTENING) {
            for (k in 0 until 2) {
                val t = (phase + k * 0.5f) % 1f
                drawCircle(color.copy(alpha = (1f - t) * 0.55f), rr * (0.45f + 0.5f * t), c, style = Stroke(stroke * 2f))
            }
        }

        // Hablando: barras alrededor del núcleo
        if (mode == FireMode.SPEAKING) {
            val n = 56
            for (i in 0 until n) {
                val ang = i * 2.0 * PI / n
                val wave = abs(sin(phase * 2f * PI.toFloat() * 2f + i * 0.55f)) * (0.5f + 0.5f * abs(sin(i * 1.7f + phase * 9f)))
                val r0 = rr * 0.5f
                val r1 = r0 + rr * (0.04f + 0.2f * wave)
                drawLine(
                    color.copy(alpha = 0.95f),
                    Offset(c.x + (cos(ang) * r0).toFloat(), c.y + (sin(ang) * r0).toFloat()),
                    Offset(c.x + (cos(ang) * r1).toFloat(), c.y + (sin(ang) * r1).toFloat()),
                    strokeWidth = stroke * 2.2f, cap = StrokeCap.Round
                )
            }
        }

        // Partículas sutiles en órbita
        for (i in 0 until 18) {
            val ang = Math.toRadians(i * 20.0 + rot * (0.5 + (i % 3) * 0.25) * (if (i % 2 == 0) 1 else -1))
            val rad = rr * (1.05f + 0.1f * ((i * 7) % 5) / 4f + 0.03f * b)
            drawCircle(
                color.copy(alpha = (0.25f + 0.5f * ((i % 4) / 3f)) * a),
                r * (0.008f + 0.006f * (i % 3)),
                Offset(c.x + (cos(ang) * rad).toFloat(), c.y + (sin(ang) * rad).toFloat())
            )
        }

        // Anillo interior y núcleo
        val coreScale = 1f + 0.06f * b + (if (mode == FireMode.SPEAKING) 0.07f * abs(sin(phase * 2f * PI.toFloat() * 3f)) else 0f)
        drawCircle(color.copy(alpha = 0.8f * a), rr * 0.44f, c, style = Stroke(stroke * 2f))
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f * a), color.copy(alpha = 0.85f * a), color.copy(alpha = 0.05f)),
                center = c, radius = rr * 0.4f * coreScale
            ),
            radius = rr * 0.4f * coreScale, center = c
        )
    }
}
