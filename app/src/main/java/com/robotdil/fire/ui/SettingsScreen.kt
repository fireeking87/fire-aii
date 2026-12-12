package com.robotdil.fire.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.FireViewModel

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(18.dp))
    Text(title, color = FireColors.VioletBright, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = FireColors.Lavender, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
    )
}

@Composable
private fun Note(text: String) = Text(text, color = FireColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))

@Composable
fun SettingsScreen(vm: FireViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsState()
    val ui by vm.ui.collectAsState()
    val heard by vm.heard.collectAsState()
    val testResult by vm.testResult.collectAsState()
    val voiceError by vm.voiceError.collectAsState()
    val context = LocalContext.current
    var brainDialog by remember { mutableStateOf(false) }
    var voiceDialog by remember { mutableStateOf(false) }

    val brains = listOf(
        "demo" to "Sin modelo (básico)",
        "gemini" to "Gemini",
        "groq" to "Groq",
        "openai" to "Otro (compatible con OpenAI)"
    )

    ScreenFrame("Ajustes", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {

            Section("Oído")
            SwitchRow("Escuchar siempre (di «Aurex»)", s.handsFree) { v -> vm.updateSettings { it.copy(handsFree = v) } }
            Note(
                (if (ui.hfDetail.isNotEmpty()) ui.hfDetail else ui.hfStatus.ifEmpty { "Apagado" }) +
                    "\nLo último que escuché: " + (if (heard.isEmpty()) "nada todavía" else heard.joinToString(" | ") { "«$it»" })
            )
            Note("Para activarlo: «Aurex». Para dormirlo: «desactívate». El oído funciona sin internet.")
            Row {
                OutlinedButton(onClick = { vm.startNameTraining(); onBack() }) { Text("Reentrenar «Aurex»") }
                Spacer(Modifier.padding(4.dp))
                OutlinedButton(onClick = { vm.forgetLearnedNames() }) { Text("Olvidar aprendido") }
            }
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
                modifier = Modifier.padding(top = 6.dp)
            ) { Text("Ajustes de Android (batería sin restricciones)") }

            SwitchRow("Escucha mejorada con internet (más lenta)", s.betterListening) { v -> vm.updateSettings { it.copy(betterListening = v) } }
            Note("Transcribe lo que dices TAL CUAL (nombres como Duki), sin corregirlo. Usa Whisper de Groq si pones su clave aquí (o si tu cerebro es Groq); si no, Gemini. Se envía solo el audio de esa frase. Añade ~1 s.")
            Field("Clave de Groq para oír (opcional)", s.groqSttKey, secret = true) { v -> vm.updateSettings { it.copy(groqSttKey = v.trim()) } }
            Field("Vocabulario (artistas, marcas, nombres)", s.vocabulary) { v -> vm.updateSettings { it.copy(vocabulary = v) } }

            Section("Cerebro")
            OutlinedButton(onClick = { brainDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text(brains.firstOrNull { it.first == s.brainId }?.second ?: "Sin modelo")
            }
            when (s.brainId) {
                "gemini" -> {
                    Field("Clave de Gemini", s.geminiKey, secret = true) { v -> vm.updateSettings { it.copy(geminiKey = v.trim()) } }
                    Field("Modelo", s.geminiModel) { v -> vm.updateSettings { it.copy(geminiModel = v.trim()) } }
                    Note("Clave gratis en aistudio.google.com/apikey")
                }
                "groq" -> {
                    Field("Clave de Groq", s.apiKey, secret = true) { v -> vm.updateSettings { it.copy(apiKey = v.trim()) } }
                    Field("Modelo", s.apiModel) { v -> vm.updateSettings { it.copy(apiModel = v.trim()) } }
                    Note("Clave en console.groq.com/keys")
                }
                "openai" -> {
                    Field("URL base", s.apiUrl) { v -> vm.updateSettings { it.copy(apiUrl = v.trim()) } }
                    Field("Clave (opcional)", s.apiKey, secret = true) { v -> vm.updateSettings { it.copy(apiKey = v.trim()) } }
                    Field("Modelo", s.apiModel) { v -> vm.updateSettings { it.copy(apiModel = v.trim()) } }
                }
                else -> Note("Sin modelo solo sé la hora, la fecha, hacer cuentas y recordar. Para conversar de todo, conecta uno.")
            }
            if (s.brainId != "demo") {
                Button(onClick = { vm.testBrain() }, modifier = Modifier.padding(top = 4.dp)) { Text("Probar cerebro") }
                if (testResult.isNotEmpty()) Note(testResult)
            }
            Note("Las claves se guardan en este teléfono sin cifrar. No las compartas ni las subas a GitHub.")

            Section("Voz")
            SwitchRow("Responder en voz alta", s.speakReplies) { v -> vm.updateSettings { it.copy(speakReplies = v) } }
            SwitchRow("Voz natural (requiere internet)", s.naturalVoice) { v -> vm.updateSettings { it.copy(naturalVoice = v) } }
            if (s.naturalVoice) {
                Row {
                    OutlinedButton(onClick = { vm.updateSettings { it.copy(voiceProvider = "gemini") } }) {
                        Text((if (s.voiceProvider != "eleven") "● " else "") + "Gemini")
                    }
                    Spacer(Modifier.padding(4.dp))
                    OutlinedButton(onClick = { vm.updateSettings { it.copy(voiceProvider = "eleven") } }) {
                        Text((if (s.voiceProvider == "eleven") "● " else "") + "ElevenLabs (mi voz)")
                    }
                }
                if (s.voiceProvider == "eleven") {
                    Field("Clave de ElevenLabs", s.elevenKey, secret = true) { v -> vm.updateSettings { it.copy(elevenKey = v.trim()) } }
                    Field("ID de mi voz (Voice ID)", s.elevenVoiceId) { v -> vm.updateSettings { it.copy(elevenVoiceId = v.trim()) } }
                    Field("Modelo", s.elevenModel) { v -> vm.updateSettings { it.copy(elevenModel = v.trim()) } }
                    Note("Con la clave y el Voice ID puestos, ElevenLabs es tu voz automáticamente. Clave: perfil > API Keys (con permiso de Text to Speech). Voice ID: Voices > tu voz. Se guardan aunque actualices la app. Si falla, el error sale abajo y usa la voz del teléfono.")
                } else {
                    if (s.brainId != "gemini") {
                        Field("Clave de Gemini (para la voz)", s.geminiKey, secret = true) { v -> vm.updateSettings { it.copy(geminiKey = v.trim()) } }
                    }
                    Field("Voz (ej. Charon, Orus, Puck)", s.ttsVoice) { v -> vm.updateSettings { it.copy(ttsVoice = v.trim()) } }
                    Field("Modelo de voz", s.ttsModel) { v -> vm.updateSettings { it.copy(ttsModel = v.trim()) } }
                    Note("Si falla o no hay clave, usa la voz del teléfono.")
                }
            }
            OutlinedButton(onClick = { voiceDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Voz del teléfono: " + vm.currentVoiceDescription())
            }
            Button(onClick = { vm.testVoice() }, modifier = Modifier.padding(top = 4.dp)) { Text("Probar voz") }
            if (voiceError.isNotEmpty()) Note("Error de la voz natural: $voiceError")

            Section("Orbe flotante")
            SwitchRow("Mostrar el orbe sobre otras apps", s.floatingOrb) { v -> vm.updateSettings { it.copy(floatingOrb = v) } }
            val canOverlay = Settings.canDrawOverlays(context)
            Note(
                if (canOverlay) "Permiso concedido. Aparece cuando AUREX está despierto y la app está cerrada; arrástralo o tócalo."
                else "Falta el permiso «Mostrar sobre otras apps». También permite que «Aurex abre» traiga la app al frente."
            )
            if (!canOverlay) {
                Button(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text("Dar permiso") }
            }
            Note("Desliza el orbe flotante hacia abajo para quitarlo; vuelve cuando digas «Aurex».")
            Note("Voz: «Aurex espera» lo calla; «Aurex cierra» apaga todo (sin micrófono); «Aurex abre» la abre; «desactívate» o «no, nada más» lo duermen.")

            Section("Servicios")
            val calLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
            ) { granted -> vm.showNotice(if (granted) "Calendario conectado." else "Sin permiso no puedo leer el calendario.") }
            Note("Calendario: lee el calendario de tu teléfono (el de Google, si lo tienes sincronizado). «¿Qué tengo hoy?», «¿qué tengo mañana?». «Agéndame…» abre el calendario con el evento listo para que lo guardes.")
            if (!vm.tools.hasCalendarPermission()) {
                Button(onClick = { calLauncher.launch(android.Manifest.permission.READ_CALENDAR) }) { Text("Conectar calendario") }
            } else Note("Calendario: conectado.")
            Note("Música: «Pon [canción o artista]», «pausa», «siguiente», «anterior». Con Spotify conectado abajo, pone exactamente lo que dices y te dice qué puso.")
            Note("Alarmas y temporizadores: «ponme una alarma a las 6», «temporizador de 10 minutos». «Escríbele un correo a…» deja el borrador listo en Gmail.")

            Section("Cuentas conectadas")
            val sv by vm.auth.state.collectAsState()
            Note("Las claves se escriben solo aquí, nunca en un chat. Guía paso a paso: SERVICIOS.md en el repositorio.")
            Field("Spotify: Client ID", sv.spotifyId) { v -> vm.auth.setSpotifyId(v) }
            Note("En el panel de Spotify añade el Redirect URI exacto: http://127.0.0.1:8888/callback")
            if (sv.spotifyConnected) {
                Note("Spotify: conectado.")
                OutlinedButton(onClick = { vm.disconnectService("sp") }) { Text("Desconectar Spotify") }
            } else Button(onClick = { vm.connectSpotify() }) { Text("Conectar Spotify") }
            Field("Google: Client ID", sv.googleId) { v -> vm.auth.setGoogleId(v) }
            Field("Google: Client secret", sv.googleSecret, secret = true) { v -> vm.auth.setGoogleSecret(v) }
            if (sv.googleConnected) {
                Note("Gmail: conectado (solo lectura). Pregunta «¿tengo correos nuevos?» o «lee mi último correo».")
                OutlinedButton(onClick = { vm.disconnectService("g") }) { Text("Desconectar Gmail") }
            } else Button(onClick = { vm.connectGmail() }) { Text("Conectar Gmail") }
            if (sv.status.isNotBlank()) Note(sv.status)

            Section("Pantalla")
            SwitchRow("Mantener la pantalla encendida", s.keepScreenOn) { v -> vm.updateSettings { it.copy(keepScreenOn = v) } }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (brainDialog) {
        ChoiceDialog("Cerebro", brains, s.brainId, onSelect = { id ->
            vm.updateSettings {
                it.copy(
                    brainId = id,
                    apiModel = if (id == "groq" && it.apiModel.isBlank()) "llama-3.3-70b-versatile" else it.apiModel
                )
            }
            if (id == "groq") vm.updateSettings { it.copy(apiModel = if (it.apiModel.startsWith("llama") || it.apiModel.startsWith("mixtral")) it.apiModel else "llama-3.3-70b-versatile") }
        }, onDismiss = { brainDialog = false })
    }
    if (voiceDialog) {
        ChoiceDialog(
            "Voz del teléfono",
            listOf("" to "Automática (la mejor en español)") + vm.voices().map { it.name to it.label },
            s.voiceName,
            onSelect = { n -> vm.updateSettings { it.copy(voiceName = n) } },
            onDismiss = { voiceDialog = false }
        )
    }
}
