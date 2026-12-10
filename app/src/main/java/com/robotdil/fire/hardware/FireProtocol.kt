package com.robotdil.fire.hardware

import com.robotdil.fire.behavior.Emotion
import com.robotdil.fire.behavior.FireMode
import com.robotdil.fire.behavior.TouchGesture
import com.robotdil.fire.behavior.TouchZone

/**
 * Protocolo Fire <-> robot físico (ESP32). Texto ASCII, una línea por mensaje:
 *
 *   NOMBRE[;clave=valor]*\n
 *
 * Android -> ESP32: comandos de estado (FIRE_*).
 * ESP32 -> Android: eventos (EVT_*), p. ej. sensores TTP223.
 * Ver PROTOCOL.md para la especificación y una cabecera C de ejemplo para el firmware.
 */
enum class FireCommand(val wire: String) {
    HAPPY("FIRE_HAPPY"),
    SAD("FIRE_SAD"),
    SURPRISED("FIRE_SURPRISED"),
    CURIOUS("FIRE_CURIOUS"),
    ANGRY("FIRE_ANGRY"),
    SLEEP("FIRE_SLEEP"),
    WAKE("FIRE_WAKE"),
    LISTENING("FIRE_LISTENING"),
    SPEAKING("FIRE_SPEAKING")
}

sealed interface RobotEvent {
    data class Touch(val zone: TouchZone, val gesture: TouchGesture) : RobotEvent
}

object FireProtocol {
    const val VERSION = 1

    fun encode(cmd: FireCommand, params: Map<String, String> = emptyMap()): String = buildString {
        append(cmd.wire)
        params.forEach { (k, v) -> append(';').append(k).append('=').append(v) }
        append('\n')
    }

    fun commandFor(mode: FireMode, emotion: Emotion): FireCommand = when (mode) {
        FireMode.SLEEPING -> FireCommand.SLEEP
        FireMode.LISTENING -> FireCommand.LISTENING
        FireMode.SPEAKING -> FireCommand.SPEAKING
        FireMode.THINKING -> FireCommand.CURIOUS // el protocolo v1 no define "pensando"
        FireMode.AWAKE -> when (emotion) {
            Emotion.HAPPY -> FireCommand.HAPPY
            Emotion.SAD -> FireCommand.SAD
            Emotion.SURPRISED -> FireCommand.SURPRISED
            Emotion.CURIOUS -> FireCommand.CURIOUS
            Emotion.ANGRY -> FireCommand.ANGRY
            Emotion.SLEEPING -> FireCommand.SLEEP
        }
    }

    /** Interpreta una línea recibida del robot. Devuelve null si no la entiende. */
    fun parseEvent(line: String): RobotEvent? {
        val parts = line.trim().split(';')
        if (parts.isEmpty() || parts[0] != "EVT_TOUCH") return null
        val kv = parts.drop(1).mapNotNull {
            val i = it.indexOf('=')
            if (i > 0) it.substring(0, i) to it.substring(i + 1) else null
        }.toMap()
        val zone = when (kv["zone"]) {
            "HEAD" -> TouchZone.HEAD
            "BODY", "LEFT", "RIGHT" -> TouchZone.BODY
            else -> return null
        }
        val gesture = if (kv["kind"] == "LONG") TouchGesture.LONG_PRESS else TouchGesture.TAP
        return RobotEvent.Touch(zone, gesture)
    }
}
