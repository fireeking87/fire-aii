package com.robotdil.fire

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.robotdil.fire.ui.FireApp
import com.robotdil.fire.ui.FireTheme

class MainActivity : ComponentActivity() {
    // El motor vive en la aplicación (no en la pantalla) para que siga funcionando con la app cerrada.
    private val engine: FireViewModel by lazy { (application as FireApplication).engine }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        engine.closeUi = { runOnUiThread { finishAndRemoveTask() } }
        setContent {
            FireTheme { FireApp(engine) }
        }
    }

    override fun onDestroy() {
        engine.closeUi = null
        super.onDestroy()
    }
}
