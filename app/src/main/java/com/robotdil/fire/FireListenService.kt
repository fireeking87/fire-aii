package com.robotdil.fire

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import android.provider.Settings
import com.robotdil.fire.behavior.FireMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano que mantiene el «oído» de AUREX abierto con la app cerrada.
 * Android obliga a mostrar una notificación fija mientras el micrófono está en uso: es la garantía
 * de que siempre sabes cuándo Fire está escuchando. Se detiene desde la notificación o desde Configuración.
 */
class FireListenService : Service() {

    companion object {
        @Volatile var running = false
        const val ACTION_STOP = "com.robotdil.fire.STOP_EAR"
        private const val CHANNEL = "fire_ear"
        private const val NOTIF_ID = 17
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var scope: CoroutineScope? = null
    private var overlay: OrbOverlay? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
        } catch (e: Exception) {
            stopSelf()
            return
        }
        running = true
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fire:ear").apply {
            setReferenceCounted(false)
            acquire()
        }
        val engine = (application as FireApplication).engine
        engine.startHandsFree()

        // Orbe flotante: visible con la app cerrada mientras AUREX esté despierto (no en reposo).
        val ov = OrbOverlay(this, engine)
        overlay = ov
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = sc
        sc.launch {
            combine(engine.ui, engine.inForeground, engine.settings, engine.orbDismissed) { ui, fg, st, dis -> listOf(ui.mode, fg, st.floatingOrb && !dis) }
                .collect { v ->
                    val mode = v[0] as FireMode
                    val fg = v[1] as Boolean
                    val enabled = v[2] as Boolean
                    if (enabled && !fg && mode != FireMode.SLEEPING && Settings.canDrawOverlays(this@FireListenService)) ov.show(mode)
                    else ov.hide()
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            (application as FireApplication).engine.updateSettings { it.copy(handsFree = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        overlay?.hide()
        scope?.cancel()
        (application as FireApplication).engine.stopHandsFree()
        try {
            wakeLock?.release()
        } catch (e: Exception) {
            // Ya liberado.
        }
        wakeLock = null
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL, "AUREX escuchando", NotificationManager.IMPORTANCE_LOW)
        ch.description = "Aviso permanente mientras AUREX tiene el micrófono abierto"
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, FireListenService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_fire)
            .setContentTitle("AUREX te está escuchando")
            .setContentText("Di «Aurex» para hablarle. El oído funciona sin internet, dentro del teléfono.")
            .setContentIntent(open)
            .addAction(0, "Dejar de escuchar", stop)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
