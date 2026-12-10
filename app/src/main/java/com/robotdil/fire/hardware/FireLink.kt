package com.robotdil.fire.hardware

/**
 * Transporte hacia el robot físico (BLE o Wi-Fi). Todavía no existe ninguna implementación real:
 * [NoLink] declara honestamente que no hay robot conectado. Cuando se implemente BLE/Wi-Fi,
 * se crea otra clase que implemente [FireLink] y se cambia en FireViewModel.
 */
interface FireLink {
    val name: String
    val isConnected: Boolean
    fun send(frame: String)
}

class NoLink : FireLink {
    override val name = "Sin robot físico (pendiente)"
    override val isConnected = false
    override fun send(frame: String) {
        // Intencionalmente vacío: no hay transporte. No se simula ninguna conexión.
    }
}
