package com.robotdil.fire.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SettingsData(
    // Sensores
    val sensorsEnabled: Boolean = true,
    val sensitivity: Float = 1f,
    val tiltBaseX: Float = 0f,
    val tiltBaseY: Float = 0f,
    // Voz
    val speakReplies: Boolean = true,
    val speakReactions: Boolean = false,
    val recognitionLocale: String = "es-MX",
    val voiceName: String = "",
    val speechRate: Float = 1f,
    val speechPitch: Float = 1f,
    // Manos libres y aspecto
    val handsFree: Boolean = true,
    val faceOnly: Boolean = true,
    val wakeAliases: String = "",
    // Comportamiento
    val proactive: Boolean = true,
    val autoSleepSeconds: Int = 120,
    val keepScreenOn: Boolean = true,
    // Cerebro
    val brainId: String = "demo",
    val apiUrl: String = "http://192.168.1.10:11434/v1",
    val apiKey: String = "",
    val apiModel: String = "llama3.2"
)

class FireSettings(context: Context) {
    private val prefs = context.getSharedPreferences("fire_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsData> get() = _state

    fun update(block: (SettingsData) -> SettingsData) {
        val next = block(_state.value)
        _state.value = next
        save(next)
    }

    private fun load(): SettingsData {
        val d = SettingsData()
        return SettingsData(
            sensorsEnabled = prefs.getBoolean("sensorsEnabled", d.sensorsEnabled),
            sensitivity = prefs.getFloat("sensitivity", d.sensitivity),
            tiltBaseX = prefs.getFloat("tiltBaseX", d.tiltBaseX),
            tiltBaseY = prefs.getFloat("tiltBaseY", d.tiltBaseY),
            speakReplies = prefs.getBoolean("speakReplies", d.speakReplies),
            speakReactions = prefs.getBoolean("speakReactions", d.speakReactions),
            recognitionLocale = prefs.getString("recognitionLocale", d.recognitionLocale) ?: d.recognitionLocale,
            voiceName = prefs.getString("voiceName", d.voiceName) ?: d.voiceName,
            speechRate = prefs.getFloat("speechRate", d.speechRate),
            speechPitch = prefs.getFloat("speechPitch", d.speechPitch),
            handsFree = prefs.getBoolean("handsFree", d.handsFree),
            faceOnly = prefs.getBoolean("faceOnly", d.faceOnly),
            wakeAliases = prefs.getString("wakeAliases", d.wakeAliases) ?: d.wakeAliases,
            proactive = prefs.getBoolean("proactive", d.proactive),
            autoSleepSeconds = prefs.getInt("autoSleepSeconds", d.autoSleepSeconds),
            keepScreenOn = prefs.getBoolean("keepScreenOn", d.keepScreenOn),
            brainId = prefs.getString("brainId", d.brainId) ?: d.brainId,
            apiUrl = prefs.getString("apiUrl", d.apiUrl) ?: d.apiUrl,
            apiKey = prefs.getString("apiKey", d.apiKey) ?: d.apiKey,
            apiModel = prefs.getString("apiModel", d.apiModel) ?: d.apiModel
        )
    }

    private fun save(s: SettingsData) {
        prefs.edit()
            .putBoolean("sensorsEnabled", s.sensorsEnabled)
            .putFloat("sensitivity", s.sensitivity)
            .putFloat("tiltBaseX", s.tiltBaseX)
            .putFloat("tiltBaseY", s.tiltBaseY)
            .putBoolean("speakReplies", s.speakReplies)
            .putBoolean("speakReactions", s.speakReactions)
            .putString("recognitionLocale", s.recognitionLocale)
            .putString("voiceName", s.voiceName)
            .putFloat("speechRate", s.speechRate)
            .putFloat("speechPitch", s.speechPitch)
            .putBoolean("handsFree", s.handsFree)
            .putBoolean("faceOnly", s.faceOnly)
            .putString("wakeAliases", s.wakeAliases)
            .putBoolean("proactive", s.proactive)
            .putInt("autoSleepSeconds", s.autoSleepSeconds)
            .putBoolean("keepScreenOn", s.keepScreenOn)
            .putString("brainId", s.brainId)
            .putString("apiUrl", s.apiUrl)
            .putString("apiKey", s.apiKey)
            .putString("apiModel", s.apiModel)
            .apply()
    }
}
