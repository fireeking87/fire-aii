package com.robotdil.fire.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.FireViewModel

private val localeOptions = listOf(
    "es-MX" to "Español (México)",
    "es-ES" to "Español (España)",
    "es-US" to "Español (EE. UU.)",
    "es-419" to "Español (Latinoamérica)"
)

private val sleepOptions = listOf(
    0 to "Nunca",
    60 to "1 minuto",
    120 to "2 minutos",
    300 to "5 minutos",
    600 to "10 minutos"
)

@Composable
fun SettingsScreen(vm: FireViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsState()
    val frames by vm.frames.collectAsState()
    var showLocale by remember { mutableStateOf(false) }
    var showVoice by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    val brain = vm.core.activeBrain()

    ScreenFrame("Configuración", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {

            // ---------------- Sensores ----------------
            Section("Sensores de movimiento")
            SwitchRow("Usar sensores", "Inclinación, movimiento suave y sacudidas.", s.sensorsEnabled) {
                vm.updateSettings { c -> c.copy(sensorsEnabled = it) }
            }
            Text(
                "Acelerómetro: ${if (vm.motion.hasAccelerometer) "disponible" else "NO disponible"} · " +
                    "Giroscopio: ${if (vm.motion.hasGyroscope) "disponible" else "no disponible (se usa el acelerómetro)"}",
                color = FireColors.Muted, fontSize = 12.sp
            )
            SliderRow("Sensibilidad", s.sensitivity, 0.5f, 1.5f, "%.1f×".format(s.sensitivity)) {
                vm.updateSettings { c -> c.copy(sensitivity = it) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.calibrate() }) { Text("Calibrar posición actual") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { vm.resetCalibration() }) { Text("Restablecer") }
            }
            Text(
                "Sostén el teléfono como lo usas normalmente y toca «Calibrar»: esa posición será el centro.",
                color = FireColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )

            // ---------------- Voz ----------------
            Section("Voz")
            SwitchRow("Fire responde en voz alta", null, s.speakReplies) { vm.updateSettings { c -> c.copy(speakReplies = it) } }
            SwitchRow("Reacciones habladas", "También dice en voz alta sus frases al tocarlo.", s.speakReactions) {
                vm.updateSettings { c -> c.copy(speakReactions = it) }
            }
            ClickRow("Idioma de reconocimiento", localeOptions.firstOrNull { it.first == s.recognitionLocale }?.second ?: s.recognitionLocale) {
                showLocale = true
            }
            ClickRow("Voz de Fire", if (s.voiceName.isEmpty()) "Predeterminada del sistema" else s.voiceName) { showVoice = true }
            SliderRow("Velocidad", s.speechRate, 0.6f, 1.6f, "%.1f×".format(s.speechRate)) { vm.updateSettings { c -> c.copy(speechRate = it) } }
            SliderRow("Tono", s.speechPitch, 0.6f, 1.6f, "%.1f".format(s.speechPitch)) { vm.updateSettings { c -> c.copy(speechPitch = it) } }
            OutlinedButton(onClick = { vm.testVoice() }) { Text("Probar voz") }
            Text(
                "El micrófono solo se abre cuando tocas el botón; no escucha en segundo plano. " +
                    "El reconocimiento lo hace el servicio de voz de tu teléfono y puede requerir internet.",
                color = FireColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )

            // ---------------- Comportamiento ----------------
            Section("Comportamiento")
            SwitchRow("Interacciones espontáneas", "Fire dice algo de vez en cuando (con la app abierta).", s.proactive) {
                vm.updateSettings { c -> c.copy(proactive = it) }
            }
            ClickRow("Dormirse por inactividad", sleepOptions.firstOrNull { it.first == s.autoSleepSeconds }?.second ?: "${s.autoSleepSeconds} s") {
                showSleep = true
            }
            SwitchRow("Mantener pantalla encendida", "Mientras la app está abierta.", s.keepScreenOn) {
                vm.updateSettings { c -> c.copy(keepScreenOn = it) }
            }

            // ---------------- Cerebro ----------------
            Section("Cerebro (FIRE CORE)")
            Text("Activo: ${brain.displayName}", color = FireColors.Lavender, fontSize = 14.sp)
            RadioRow("Demo (reglas simples, sin IA)", s.brainId == "demo") { vm.updateSettings { c -> c.copy(brainId = "demo") } }
            RadioRow("API compatible con OpenAI (Ollama, llama.cpp, LM Studio, servicio remoto...)", s.brainId == "openai") {
                vm.updateSettings { c -> c.copy(brainId = "openai") }
            }
            if (s.brainId == "openai") {
                OutlinedTextField(
                    value = s.apiUrl, onValueChange = { v -> vm.updateSettings { c -> c.copy(apiUrl = v) } },
                    label = { Text("URL base (ej. http://192.168.1.10:11434/v1)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp), maxLines = 1
                )
                OutlinedTextField(
                    value = s.apiModel, onValueChange = { v -> vm.updateSettings { c -> c.copy(apiModel = v) } },
                    label = { Text("Modelo") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), maxLines = 1
                )
                OutlinedTextField(
                    value = s.apiKey, onValueChange = { v -> vm.updateSettings { c -> c.copy(apiKey = v) } },
                    label = { Text("Clave API (opcional)") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), maxLines = 1
                )
                Text(
                    "Sin probar contra un servidor real todavía. Al usarlo, lo que conversas y los datos que autorizaste " +
                        "recordar se envían a esa URL. Si falla, Fire lo dice y responde en modo demo.",
                    color = FireColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
                )
            }
            Text(
                "FIRE RESEARCH: sin fuente externa conectada (pendiente). FIRE LEARNING: solo añade a la biblioteca lo que tú enseñas; no entrena modelos.",
                color = FireColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
            )

            // ---------------- Hardware ----------------
            Section("Robot físico (ESP32)")
            Text("Enlace: ${vm.link.name}", color = FireColors.Lavender, fontSize = 14.sp)
            Text(
                "Vista previa del protocolo: estos son los últimos mensajes que se enviarían al robot. " +
                    "NO se enviaron a ningún dispositivo porque todavía no hay conexión BLE/Wi-Fi.",
                color = FireColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp)
            )
            if (frames.isEmpty()) Text("(sin mensajes todavía)", color = FireColors.Muted, fontSize = 12.sp)
            frames.forEach { Text(it, color = FireColors.VioletBright, fontSize = 13.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) }

            HorizontalDivider(Modifier.padding(vertical = 16.dp), color = FireColors.VioletDeep)
            Text("FIRE ANDROID 1.0 · Proyecto Robot D.I.L.", color = FireColors.Muted, fontSize = 12.sp)
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }

    if (showLocale) {
        ChoiceDialog("Idioma de reconocimiento", localeOptions, s.recognitionLocale,
            onSelect = { v -> vm.updateSettings { c -> c.copy(recognitionLocale = v) } }, onDismiss = { showLocale = false })
    }
    if (showSleep) {
        ChoiceDialog("Dormirse por inactividad", sleepOptions, s.autoSleepSeconds,
            onSelect = { v -> vm.updateSettings { c -> c.copy(autoSleepSeconds = v) } }, onDismiss = { showSleep = false })
    }
    if (showVoice) {
        val voices = remember { vm.voices() }
        val options = listOf("" to "Predeterminada del sistema") + voices.map { it.name to it.label }
        ChoiceDialog("Voz de Fire", options, s.voiceName,
            onSelect = { v -> vm.updateSettings { c -> c.copy(voiceName = v) } }, onDismiss = { showVoice = false })
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title, color = FireColors.VioletBright, fontWeight = FontWeight.Bold, fontSize = 16.sp,
        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp)
    )
}

@Composable
private fun SwitchRow(label: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = FireColors.Lavender)
            if (sub != null) Text(sub, color = FireColors.Muted, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(label: String, value: Float, min: Float, max: Float, display: String, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Text("$label: $display", color = FireColors.Lavender)
        Slider(value = value, onValueChange = onChange, valueRange = min..max)
    }
}

@Composable
private fun ClickRow(label: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(label, color = FireColors.Lavender)
        Text(value, color = FireColors.VioletBright, fontSize = 13.sp)
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
    }
}
