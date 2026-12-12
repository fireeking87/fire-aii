package com.robotdil.fire.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Detector de dos aplausos (dos golpes fuertes y secos separados 0,15 a 0,8 s). Es un oyente mínimo de nivel de sonido:
 * no reconoce palabras. OJO: usa el micrófono mientras espera, por eso Android mantiene el aviso de micrófono activo.
 * ESTADO: implementado con umbrales estimados; puede necesitar ajuste en un teléfono real.
 */
class ClapDetector(private val onState: (String) -> Unit = {}, private val onDouble: () -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread { loop() }.also { it.isDaemon = true; it.start() }
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        val rate = 16000
        val frame = 512
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // El micrófono puede tardar un momento en quedar libre tras apagar el oído: se reintenta.
        var rec: AudioRecord? = null
        for (attempt in 1..15) {
            if (!running) return
            try {
                val r = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, frame * 4))
                if (r.state == AudioRecord.STATE_INITIALIZED) { rec = r; break }
                r.release()
            } catch (e: Exception) {
                // Reintento.
            }
            try { Thread.sleep(300) } catch (e: InterruptedException) { return }
        }
        if (rec == null) {
            running = false
            onState("No pude abrir el micrófono para los aplausos")
            return
        }
        onState("Esperando 2 aplausos")
        val buf = ShortArray(frame)
        var floor = 300.0
        var first = 0L
        var prevLoud = false
        var cooldown = 0L
        try {
            rec.startRecording()
            while (running) {
                val n = rec.read(buf, 0, frame)
                if (n <= 0) continue
                var sum = 0.0
                var peak = 0
                for (i in 0 until n) {
                    val v = abs(buf[i].toInt())
                    if (v > peak) peak = v
                    sum += v.toDouble() * v
                }
                val rms = sqrt(sum / n)
                val now = SystemClock.elapsedRealtime()
                val loud = peak > 5000 && rms > floor * 4 && rms > 900
                if (loud && !prevLoud && now > cooldown) {
                    if (first != 0L && now - first in 120..1000) {
                        first = 0
                        cooldown = now + 2000
                        onDouble()
                    } else if (first == 0L || now - first > 1000) {
                        first = now
                    }
                }
                prevLoud = loud
                if (!loud) floor = (floor * 0.98 + rms * 0.02).coerceIn(150.0, 3000.0)
            }
        } catch (e: Exception) {
            // Se cierra el oyente.
        } finally {
            try { rec.stop() } catch (e: Exception) { }
            rec.release()
        }
    }
}
