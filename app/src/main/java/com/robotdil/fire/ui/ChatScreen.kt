package com.robotdil.fire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.FireViewModel
import com.robotdil.fire.data.Role

@Composable
fun ChatScreen(vm: FireViewModel, onBack: () -> Unit) {
    val messages by vm.messages.collectAsState()
    val settings by vm.settings.collectAsState()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val brain = vm.core.activeBrain()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    ScreenFrame("Conversaciones", onBack) {
        Column(Modifier.fillMaxSize().imePadding()) {
            // Aviso claro del estado del cerebro
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (brain.isDemo) FireColors.VioletDeep.copy(alpha = 0.55f) else FireColors.Panel)
                    .padding(10.dp)
            ) {
                Text(
                    if (brain.isDemo) "Sin modelo conectado: solo hora, fecha, cuentas y memoria. Conecta uno en Ajustes."
                    else "Cerebro: ${brain.displayName}",
                    color = FireColors.Lavender,
                    fontSize = 13.sp
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Text(
                            "Aún no hay mensajes. Escríbeme algo, o usa el micrófono en la pantalla principal.",
                            color = FireColors.Muted,
                            modifier = Modifier.padding(top = 24.dp)
                        )
                    }
                }
                items(messages, key = { it.id }) { m ->
                    val mine = m.role == Role.USER
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Box(
                            Modifier
                                .widthIn(max = 420.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (mine) FireColors.Violet.copy(alpha = 0.85f) else FireColors.Panel)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(m.text, color = FireColors.Lavender, fontSize = 15.sp)
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.clearHistory() }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Borrar historial", tint = FireColors.Muted)
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Escribe a AUREX...") },
                    maxLines = 3
                )
                IconButton(onClick = {
                    vm.sendText(input)
                    input = ""
                }) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar", tint = FireColors.VioletBright)
                }
            }
            if (settings.speakReplies) {
                Text(
                    "AUREX responde en voz alta (se puede cambiar en Configuración > Voz).",
                    color = FireColors.Muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }
        }
    }
}
