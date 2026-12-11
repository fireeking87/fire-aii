package com.robotdil.fire.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.FireViewModel
import com.robotdil.fire.behavior.FireMode
import com.robotdil.fire.behavior.FireUiState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun MainScreen(vm: FireViewModel, onNavigate: (Screen) -> Unit, onMic: () -> Unit) {
    val ui by vm.ui.collectAsState()
    val settings by vm.settings.collectAsState()
    val motion = vm.motion.state.collectAsState()
    val lastBubble = remember { mutableStateOf("") }
    ui.bubble?.let { lastBubble.value = it }
    val bubbleAlpha by animateFloatAsState(if (ui.bubble != null) 1f else 0f, tween(250), label = "bubble-alpha")

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(FireColors.Black, Color(0xFF12061F), FireColors.Black)))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(10.dp))
            Text(
                "FIRE",
                color = FireColors.Lavender,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 10.sp
            )
            StatusChip(ui)

            Box(Modifier.weight(1f).fillMaxWidth()) {
                FireCharacter(
                    emotion = ui.emotion,
                    mode = ui.mode,
                    gazeX = ui.gazeX,
                    gazeY = ui.gazeY,
                    affection = ui.affection,
                    anim = ui.anim,
                    animId = ui.animId,
                    motion = motion,
                    faceOnly = settings.faceOnly,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp),
                    onTouch = { zone, gesture -> vm.onTouch(zone, gesture) }
                )
                if (bubbleAlpha > 0.01f) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 4.dp, start = 24.dp, end = 24.dp)
                            .graphicsLayer {
                                alpha = bubbleAlpha
                                scaleX = 0.92f + 0.08f * bubbleAlpha
                                scaleY = 0.92f + 0.08f * bubbleAlpha
                            }
                    ) {
                        SpeechBubble(lastBubble.value)
                    }
                }
            }

            if (ui.mode == FireMode.LISTENING && ui.partial.isNotEmpty()) {
                Text(
                    ui.partial,
                    color = FireColors.VioletBright,
                    fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                )
            }
            StatusIndicator(ui.mode, ui.micLevel)
            ui.notice?.let {
                Text(
                    it,
                    color = FireColors.Muted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                )
            }
            BottomBar(ui, onNavigate, onMic, onToggleSleep = { vm.toggleSleep() })
        }
    }
}

@Composable
private fun StatusChip(ui: FireUiState) {
    val text = when {
        ui.mode == FireMode.AWAKE && ui.hfActive && ui.hfStatus.isNotEmpty() -> "${ui.mode.label} · ${ui.hfStatus}"
        ui.mode == FireMode.AWAKE -> "${ui.mode.label} · ${ui.emotion.label}"
        else -> ui.mode.label
    }
    Box(
        Modifier
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(50))
            .border(1.dp, FireColors.VioletDeep, RoundedCornerShape(50))
            .background(FireColors.Panel.copy(alpha = 0.7f))
            .padding(horizontal = 14.dp, vertical = 4.dp)
    ) {
        Text(text, color = FireColors.VioletBright, fontSize = 13.sp)
    }
}

@Composable
private fun SpeechBubble(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, FireColors.Violet.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .background(FireColors.Panel.copy(alpha = 0.92f))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(text, color = FireColors.Lavender, fontSize = 15.sp, textAlign = TextAlign.Center)
    }
}

/** Indicadores visuales: escuchando (barras según volumen), pensando (puntos), hablando (ondas). */
@Composable
private fun StatusIndicator(mode: FireMode, micLevel: Float) {
    val inf = rememberInfiniteTransition(label = "indicator")
    val t = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "t")
    Canvas(Modifier.height(30.dp).width(120.dp)) {
        val cy = size.height / 2f
        when (mode) {
            FireMode.LISTENING -> {
                for (i in 0 until 5) {
                    val wobble = 0.5f + 0.5f * sin((t.value + i * 0.2f) * 2f * PI.toFloat())
                    val h = size.height * (0.2f + 0.8f * (0.25f + micLevel * 0.75f) * wobble)
                    val x = size.width / 2f + (i - 2) * 22f
                    drawRoundRect(
                        FireColors.VioletBright,
                        Offset(x - 5f, cy - h / 2f), Size(10f, h),
                        androidx.compose.ui.geometry.CornerRadius(5f)
                    )
                }
            }
            FireMode.THINKING -> {
                for (i in 0 until 3) {
                    val phase = (t.value + i * 0.2f) % 1f
                    val lift = abs(sin(phase * PI.toFloat())) * 10f
                    drawCircle(FireColors.Violet, 7f, Offset(size.width / 2f + (i - 1) * 24f, cy - lift))
                }
            }
            FireMode.SPEAKING -> {
                for (i in 0 until 5) {
                    val wobble = abs(sin((t.value * 2f + i * 0.17f) * PI.toFloat()))
                    val h = size.height * (0.2f + 0.7f * wobble)
                    val x = size.width / 2f + (i - 2) * 22f
                    drawRoundRect(
                        FireColors.Violet,
                        Offset(x - 5f, cy - h / 2f), Size(10f, h),
                        androidx.compose.ui.geometry.CornerRadius(5f)
                    )
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun BottomBar(ui: FireUiState, onNavigate: (Screen) -> Unit, onMic: () -> Unit, onToggleSleep: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { onNavigate(Screen.CHAT) }) {
            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Conversaciones", tint = FireColors.Lavender)
        }
        IconButton(onClick = { onNavigate(Screen.MEMORY) }) {
            Icon(Icons.Filled.Memory, contentDescription = "Memoria", tint = FireColors.Lavender)
        }
        MicButton(ui.mode, ui.micLevel, onMic)
        IconButton(onClick = onToggleSleep) {
            Icon(
                if (ui.mode == FireMode.SLEEPING) Icons.Filled.WbSunny else Icons.Filled.Bedtime,
                contentDescription = if (ui.mode == FireMode.SLEEPING) "Despertar" else "Dormir",
                tint = FireColors.Lavender
            )
        }
        IconButton(onClick = { onNavigate(Screen.SETTINGS) }) {
            Icon(Icons.Filled.Settings, contentDescription = "Configuración", tint = FireColors.Lavender)
        }
    }
}

@Composable
private fun MicButton(mode: FireMode, level: Float, onClick: () -> Unit) {
    val listening = mode == FireMode.LISTENING
    val scale by animateFloatAsState(if (listening) 1f + level * 0.35f else 1f, tween(120), label = "mic-scale")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(78.dp)) {
        Box(
            Modifier
                .size(64.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .background(if (listening) FireColors.VioletBright else FireColors.Violet)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            when (mode) {
                FireMode.THINKING -> CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 3.dp)
                FireMode.LISTENING, FireMode.SPEAKING ->
                    Icon(Icons.Filled.Stop, contentDescription = "Detener", tint = Color.White, modifier = Modifier.size(30.dp))
                else ->
                    Icon(Icons.Filled.Mic, contentDescription = "Hablar con Fire", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
    }
}
