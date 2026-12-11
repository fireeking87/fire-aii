package com.robotdil.fire.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.robotdil.fire.FireViewModel

@Composable
fun FireApp(vm: FireViewModel) {
    var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val owner = LocalLifecycleOwner.current

    // Los sensores y la voz solo funcionan con la app visible.
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> vm.onAppResumed()
                Lifecycle.Event.ON_PAUSE -> vm.onAppPaused()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(settings.keepScreenOn) {
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = screen != Screen.MAIN) { screen = Screen.MAIN }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.onMicPressed()
        else vm.showNotice("Sin el permiso del micrófono no puedo escucharte. Puedes activarlo en los ajustes de Android o escribirme en Conversaciones.")
    }
    // Manos libres: pide micrófono (y notificaciones, que Android exige para el aviso fijo) y arranca el servicio.
    val handsFreePermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micOk) {
            vm.ensureHandsFreeService()
        } else {
            vm.updateSettings { s -> s.copy(handsFree = false) }
            vm.showNotice("Sin el permiso del micrófono no puedo escuchar «Fire». Puedes activarlo después en Configuración > Manos libres.")
        }
    }
    LaunchedEffect(settings.handsFree) {
        if (settings.handsFree) {
            val missing = buildList {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.RECORD_AUDIO)
                }
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (missing.isEmpty()) vm.ensureHandsFreeService() else handsFreePermissions.launch(missing.toTypedArray())
        } else {
            vm.stopHandsFreeService()
        }
    }

    val onMic = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) vm.onMicPressed() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    when (screen) {
        Screen.MAIN -> MainScreen(vm, onNavigate = { screen = it }, onMic = onMic)
        Screen.CHAT -> ChatScreen(vm, onBack = { screen = Screen.MAIN })
        Screen.MEMORY -> MemoryScreen(vm, onBack = { screen = Screen.MAIN })
        Screen.SETTINGS -> SettingsScreen(vm, onBack = { screen = Screen.MAIN })
    }
}
