package com.robotdil.fire.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.FireViewModel
import com.robotdil.fire.apps.AppCatalog
import com.robotdil.fire.apps.AppDef
import com.robotdil.fire.apps.Perm

/** Centro de aplicaciones: cada app se conecta y desconecta por separado y muestra qué permisos usa y qué puede hacer AUREX con ella. */
@Composable
fun AppsScreen(vm: FireViewModel, onBack: () -> Unit, onSettings: () -> Unit) {
    val on by vm.apps.enabled.collectAsState()
    val sv by vm.auth.state.collectAsState()
    // Se incrementa al volver de un permiso para que la pantalla se vuelva a pintar.
    var refresh by remember { mutableIntStateOf(0) }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    ScreenFrame("Aplicaciones", onBack) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(
                    "AUREX controla estas apps por voz o texto con intents y funciones de Android, sin claves. Cada una es opcional: " +
                        "solo actúa si la conectas aquí. Lo que envía o llama queda preparado y tú pulsas el último botón.",
                    color = FireColors.Muted, fontSize = 12.sp
                )
            }
            items(AppCatalog.all, key = { it.id }) { app ->
                key(refresh) {
                AppCard(
                    app = app,
                    connected = app.id in on,
                    installed = vm.apps.installed(app),
                    accountOk = when (app.id) { "spotify" -> sv.spotifyConnected; "gmail" -> sv.googleConnected; else -> true },
                    contactsOk = vm.apps.hasContacts(),
                    calendarOk = vm.tools.hasCalendarPermission(),
                    onToggle = { vm.apps.set(app.id, it) },
                    onContacts = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                    onCalendar = { calendarLauncher.launch(Manifest.permission.READ_CALENDAR) },
                    onSettings = onSettings
                )
                }
            }
            item { Text(" ", fontSize = 24.sp) }
        }
    }
}

@Composable
private fun AppCard(
    app: AppDef, connected: Boolean, installed: Boolean, accountOk: Boolean, contactsOk: Boolean, calendarOk: Boolean,
    onToggle: (Boolean) -> Unit, onContacts: () -> Unit, onCalendar: () -> Unit, onSettings: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(FireColors.Panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(app.name, color = FireColors.Lavender, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        !installed -> "No instalada en este teléfono"
                        connected -> "Conectada"
                        else -> "Desconectada"
                    },
                    color = if (connected && installed) FireColors.VioletBright else FireColors.Muted, fontSize = 12.sp
                )
            }
            Switch(checked = connected, onCheckedChange = onToggle)
        }
        Text(app.description, color = FireColors.Lavender, fontSize = 13.sp)
        Text("Permisos: ${app.permissions}", color = FireColors.Muted, fontSize = 12.sp)
        Text("AUREX puede:", color = FireColors.Muted, fontSize = 12.sp)
        app.actions.forEach { Text("• $it", color = FireColors.Lavender, fontSize = 12.sp) }
        if (connected) {
            if (app.perm == Perm.CONTACTS && !contactsOk) Button(onClick = onContacts) { Text("Dar permiso de contactos") }
            if (app.perm == Perm.CALENDAR && !calendarOk) Button(onClick = onCalendar) { Text("Dar permiso de calendario") }
            if (app.account && !accountOk) OutlinedButton(onClick = onSettings) { Text("Iniciar sesión en Ajustes") }
        }
    }
}
