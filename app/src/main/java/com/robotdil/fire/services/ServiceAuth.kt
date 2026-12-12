package com.robotdil.fire.services

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class ServiceState(
    val spotifyId: String = "",
    val spotifyConnected: Boolean = false,
    val googleId: String = "",
    val googleSecret: String = "",
    val googleConnected: Boolean = false,
    val status: String = ""
)

/** Credenciales y tokens de los servicios conectados (se guardan en el teléfono, sin cifrar). */
class ServiceAuth(context: Context) {
    val prefs = context.getSharedPreferences("aurex_services", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ServiceState> get() = _state

    private fun load() = ServiceState(
        spotifyId = prefs.getString("sp_id", "") ?: "",
        spotifyConnected = !prefs.getString("sp_refresh", "").isNullOrEmpty(),
        googleId = prefs.getString("g_id", "") ?: "",
        googleSecret = prefs.getString("g_secret", "") ?: "",
        googleConnected = !prefs.getString("g_refresh", "").isNullOrEmpty()
    )

    fun setSpotifyId(v: String) { prefs.edit().putString("sp_id", v.trim()).apply(); _state.value = _state.value.copy(spotifyId = v.trim()) }
    fun setGoogleId(v: String) { prefs.edit().putString("g_id", v.trim()).apply(); _state.value = _state.value.copy(googleId = v.trim()) }
    fun setGoogleSecret(v: String) { prefs.edit().putString("g_secret", v.trim()).apply(); _state.value = _state.value.copy(googleSecret = v.trim()) }
    fun status(msg: String) { _state.value = _state.value.copy(status = msg) }
    fun refreshFlags() { _state.value = load().copy(status = _state.value.status) }

    fun disconnect(prefix: String) {
        prefs.edit().remove("${prefix}_access").remove("${prefix}_refresh").remove("${prefix}_exp").apply()
        refreshFlags()
    }
}
