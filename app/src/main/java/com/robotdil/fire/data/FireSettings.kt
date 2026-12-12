package com.robotdil.fire.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SettingsData(
    // Aspecto y oído
    val style: String = "ORB",
    val handsFree: Boolean = true,
    val nameTrained: Boolean = false,
    val wakeAliases: String = "",
    // Sensores (solo se notan en Cara y Robot)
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
    val naturalVoice: Boolean = true,
    val ttsModel: String = "gemini-3.8-flash-tts",
    val ttsVoice: String = "Charon",
    // Voz natural: gemini | eleven (voz propia de ElevenLabs)
    val voiceProvider: String = "gemini",
    val elevenKey: String = "",
    val elevenVoiceId: String = "",
    val elevenModel: String = "eleven_flash_v2_5",
    // Comportamiento
    val proactive: Boolean = false,
    val autoSleepSeconds: Int = 0,
    val keepScreenOn: Boolean = true,
    val floatingOrb: Boolean = true,
    val clapWake: Boolean = true,
    val betterListening: Boolean = true,
    val groqSttKey: String = "",
    val vocabulary: String = "Aurex, Duki, Spotify, Gmail, SeñasSV, LESSA, Linux, Fedora, ESFE Ágape, Robot D.I.L., Fire",
    // Cerebro: demo | gemini | groq | openai (URL propia)
    val brainId: String = "demo",
    val geminiKey: String = "",
    val geminiModel: String = "gemini-3.8-flash",
    val apiUrl: String = "http://192.168.1.10:11434/v1",
    val apiKey: String = "",
    val apiModel: String = "llama-3.3-70b-versatile"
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
            style = prefs.getString("style", d.style) ?: d.style,
            handsFree = prefs.getBoolean("handsFree", d.handsFree),
            nameTrained = prefs.getBoolean("nameTrained", d.nameTrained),
            wakeAliases = prefs.getString("wakeAliases", d.wakeAliases) ?: d.wakeAliases,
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
            naturalVoice = prefs.getBoolean("naturalVoice", d.naturalVoice),
            ttsModel = prefs.getString("ttsModel", d.ttsModel) ?: d.ttsModel,
            ttsVoice = prefs.getString("ttsVoice", d.ttsVoice) ?: d.ttsVoice,
            voiceProvider = prefs.getString("voiceProvider", d.voiceProvider) ?: d.voiceProvider,
            elevenKey = prefs.getString("elevenKey", d.elevenKey) ?: d.elevenKey,
            elevenVoiceId = prefs.getString("elevenVoiceId", d.elevenVoiceId) ?: d.elevenVoiceId,
            elevenModel = prefs.getString("elevenModel2", d.elevenModel) ?: d.elevenModel,
            proactive = prefs.getBoolean("proactive", d.proactive),
            autoSleepSeconds = prefs.getInt("autoSleepSeconds", d.autoSleepSeconds),
            keepScreenOn = prefs.getBoolean("keepScreenOn", d.keepScreenOn),
            floatingOrb = prefs.getBoolean("floatingOrb", d.floatingOrb),
            clapWake = prefs.getBoolean("clapWake", d.clapWake),
            betterListening = prefs.getBoolean("betterListening3", d.betterListening),
            groqSttKey = prefs.getString("groqSttKey", d.groqSttKey) ?: d.groqSttKey,
            vocabulary = prefs.getString("vocabulary", d.vocabulary) ?: d.vocabulary,
            brainId = prefs.getString("brainId", d.brainId) ?: d.brainId,
            geminiKey = prefs.getString("geminiKey", d.geminiKey) ?: d.geminiKey,
            geminiModel = prefs.getString("geminiModel", d.geminiModel) ?: d.geminiModel,
            apiUrl = prefs.getString("apiUrl", d.apiUrl) ?: d.apiUrl,
            apiKey = prefs.getString("apiKey", d.apiKey) ?: d.apiKey,
            apiModel = prefs.getString("apiModel", d.apiModel) ?: d.apiModel
        )
    }

    private fun save(s: SettingsData) {
        prefs.edit()
            .putString("style", s.style)
            .putBoolean("handsFree", s.handsFree)
            .putBoolean("nameTrained", s.nameTrained)
            .putString("wakeAliases", s.wakeAliases)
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
            .putBoolean("naturalVoice", s.naturalVoice)
            .putString("ttsModel", s.ttsModel)
            .putString("ttsVoice", s.ttsVoice)
            .putString("voiceProvider", s.voiceProvider)
            .putString("elevenKey", s.elevenKey)
            .putString("elevenVoiceId", s.elevenVoiceId)
            .putString("elevenModel2", s.elevenModel)
            .putBoolean("proactive", s.proactive)
            .putInt("autoSleepSeconds", s.autoSleepSeconds)
            .putBoolean("keepScreenOn", s.keepScreenOn)
            .putBoolean("floatingOrb", s.floatingOrb)
            .putBoolean("clapWake", s.clapWake)
            .putBoolean("betterListening3", s.betterListening)
            .putString("groqSttKey", s.groqSttKey)
            .putString("vocabulary", s.vocabulary)
            .putString("brainId", s.brainId)
            .putString("geminiKey", s.geminiKey)
            .putString("geminiModel", s.geminiModel)
            .putString("apiUrl", s.apiUrl)
            .putString("apiKey", s.apiKey)
            .putString("apiModel", s.apiModel)
            .apply()
    }
}
