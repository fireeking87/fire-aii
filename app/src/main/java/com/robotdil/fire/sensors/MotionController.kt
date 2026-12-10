package com.robotdil.fire.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Valores normalizados:
 *  - tiltX: -1 (inclinado a la izquierda) .. +1 (inclinado a la derecha)
 *  - tiltY: -1 (inclinado hacia adelante) .. +1 (inclinado hacia atrás)
 *  - nudgeX/nudgeY: empujón de mirada por movimiento (giroscopio si existe)
 *  - softMotion: 0..1 intensidad de movimiento suave
 */
data class MotionState(
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val nudgeX: Float = 0f,
    val nudgeY: Float = 0f,
    val softMotion: Float = 0f
)

class MotionController(context: Context, private val onShake: () -> Unit) : SensorEventListener {

    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasAccelerometer: Boolean = accel != null
    val hasGyroscope: Boolean = gyro != null

    private val _state = MutableStateFlow(MotionState())
    val state: StateFlow<MotionState> = _state.asStateFlow()

    @Volatile var sensitivity: Float = 1f
    @Volatile var baseX: Float = 0f
    @Volatile var baseY: Float = 0f

    private var running = false
    private var haveAccel = false
    private var fx = 0f
    private var fy = 0f
    private var fz = 9.81f
    private var rawX = 0f
    private var rawY = 0f
    private var nudgeX = 0f
    private var nudgeY = 0f
    private var soft = 0f
    private var lastEmit = 0L
    private var lastPeakMs = 0L
    private var lastShakeMs = 0L
    private val peaks = ArrayDeque<Long>()

    fun start() {
        if (running) return
        running = true
        haveAccel = false
        accel?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        gyro?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
        haveAccel = false
        nudgeX = 0f
        nudgeY = 0f
        soft = 0f
        _state.value = MotionState()
    }

    /** Posición actual en grados (inclinación lateral, inclinación adelante/atrás) para calibrar. Null si no hay datos. */
    fun currentRaw(): Pair<Float, Float>? = if (haveAccel) rawX to rawY else null

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(e: SensorEvent) {
        val nowMs = e.timestamp / 1_000_000L
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> handleAccel(e.values[0], e.values[1], e.values[2], nowMs)
            Sensor.TYPE_GYROSCOPE -> {
                val tx = (e.values[1] * 0.5f).coerceIn(-1f, 1f)
                val ty = (e.values[0] * 0.5f).coerceIn(-1f, 1f)
                nudgeX += 0.2f * (tx - nudgeX)
                nudgeY += 0.2f * (ty - nudgeY)
            }
        }
        emit(nowMs)
    }

    private fun handleAccel(ax: Float, ay: Float, az: Float, nowMs: Long) {
        if (!haveAccel) {
            fx = ax; fy = ay; fz = az
            haveAccel = true
        }
        val prevFx = fx
        fx += 0.15f * (ax - fx)
        fy += 0.15f * (ay - fy)
        fz += 0.15f * (az - fz)

        // Inclinación a partir de la gravedad filtrada.
        // x < 0 cuando el borde derecho baja => positivo = inclinado a la derecha.
        rawX = Math.toDegrees(-asin((fx / G).coerceIn(-1f, 1f)).toDouble()).toFloat()
        // 0 con el teléfono en vertical; positivo = inclinado hacia atrás (pantalla mirando al techo).
        rawY = Math.toDegrees(atan2(fz, fy).toDouble()).toFloat()

        val dev = abs(sqrt(ax * ax + ay * ay + az * az) - G)
        soft += 0.1f * (dev - soft)

        if (gyro == null) {
            val t = (-(fx - prevFx) * 6f).coerceIn(-1f, 1f)
            nudgeX += 0.2f * (t - nudgeX)
        }
        detectShake(dev, nowMs)
    }

    /** Sacudida moderada: dos picos de aceleración en menos de 700 ms. */
    private fun detectShake(dev: Float, nowMs: Long) {
        val threshold = 11f / sensitivity.coerceIn(0.5f, 1.5f)
        if (dev > threshold && nowMs - lastPeakMs > 120) {
            lastPeakMs = nowMs
            peaks.addLast(nowMs)
            while (peaks.isNotEmpty() && nowMs - peaks.first() > 700) peaks.removeFirst()
            if (peaks.size >= 2 && nowMs - lastShakeMs > 1800) {
                lastShakeMs = nowMs
                peaks.clear()
                onShake()
            }
        }
    }

    private fun dead(v: Float, d: Float): Float = when {
        v > d -> v - d
        v < -d -> v + d
        else -> 0f
    }

    private fun emit(nowMs: Long) {
        if (nowMs - lastEmit < 33) return
        lastEmit = nowMs
        val sens = sensitivity.coerceIn(0.5f, 1.5f)
        val tx = (dead(rawX - baseX, 2f) * sens / TILT_RANGE).coerceIn(-1f, 1f)
        val ty = (dead(rawY - baseY, 2f) * sens / TILT_RANGE).coerceIn(-1f, 1f)
        _state.value = MotionState(
            tiltX = tx,
            tiltY = ty,
            nudgeX = nudgeX,
            nudgeY = nudgeY,
            softMotion = ((soft - 0.5f) / 3f).coerceIn(0f, 1f)
        )
    }

    private companion object {
        const val G = 9.81f
        const val TILT_RANGE = 35f // grados que equivalen al máximo (1.0)
    }
}
