package com.robotdil.fire.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.FireViewModel
import com.robotdil.fire.behavior.FireMode

/** Pantalla principal de AUREX: el orbe, lo que dice, lo que oye y una línea de estado. Sin botón de micrófono. */
@Composable
fun MainScreen(vm: FireViewModel, onNavigate: (Screen) -> Unit) {
    val ui by vm.ui.collectAsState()

    val status = when {
        !ui.hfActive -> "Oído apagado"
        ui.hfDetail.isNotEmpty() -> ui.hfDetail
        ui.mode == FireMode.SLEEPING -> "En reposo · di «Aurex»"
        ui.mode == FireMode.LISTENING -> "Escuchando"
        ui.mode == FireMode.THINKING -> "Pensando"
        ui.mode == FireMode.SPEAKING -> "Hablando"
        else -> ui.hfStatus.ifEmpty { "Di «Aurex»" }
    }
    val statusColor = if (ui.hfDetail.isNotEmpty() && ui.hfActive) Color(0xFFFF8A9B) else FireColors.Muted

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF05020A), Color(0xFF0A0620), Color(0xFF05020A))))
    ) {
        FireOrb(
            mode = ui.mode, animId = ui.animId, onTap = vm::onOrbTap,
            modifier = Modifier.fillMaxSize().alpha(if (ui.research != null) 0.3f else 1f)
        )
        ui.research?.let {
            ResearchPanel(it, onClose = vm::clearResearch, modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp).fillMaxWidth())
        }

        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ui.notice?.let {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(FireColors.Panel.copy(alpha = 0.92f)).padding(12.dp)
                ) { Text(it, color = FireColors.Lavender, fontSize = 13.sp) }
            }

            Spacer(Modifier.weight(1f))

            if (ui.hint.isNotEmpty()) {
                Text(ui.hint, color = FireColors.VioletBright, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
            }
            ui.bubble?.let {
                Text(it, color = FireColors.Lavender, fontSize = 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center, lineHeight = 26.sp)
                Spacer(Modifier.height(8.dp))
            }
            if (ui.partial.isNotEmpty()) {
                Text("“${ui.partial}”", color = FireColors.Muted, fontSize = 14.sp, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
            }
            Text(status, color = statusColor, fontSize = 12.sp, textAlign = TextAlign.Center)

            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = { onNavigate(Screen.CHAT) }) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Conversaciones", tint = FireColors.Muted)
                }
                IconButton(onClick = { onNavigate(Screen.MEMORY) }) {
                    Icon(Icons.Filled.Memory, contentDescription = "Memoria", tint = FireColors.Muted)
                }
                IconButton(onClick = { onNavigate(Screen.APPS) }) {
                    Icon(Icons.Filled.Apps, contentDescription = "Aplicaciones", tint = FireColors.Muted)
                }
                IconButton(onClick = { onNavigate(Screen.SETTINGS) }) {
                    Icon(Icons.Filled.Settings, contentDescription = "Ajustes", tint = FireColors.Muted)
                }
            }
        }
    }
}
