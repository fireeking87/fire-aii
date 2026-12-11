package com.robotdil.fire

import android.app.Application

/**
 * Mantiene al motor de Fire vivo a nivel de aplicación: así el servicio de escucha en segundo plano
 * y la pantalla comparten el mismo Fire (mismo estado, memoria y voz).
 */
class FireApplication : Application() {
    val engine: FireViewModel by lazy { FireViewModel(this) }
}
