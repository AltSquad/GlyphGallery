package app.altsquad.glyphgallery.hardware

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.altsquad.glyphgallery.R
import app.altsquad.glyphgallery.model.TriggerType
import kotlin.math.sqrt

/**
 * Keeps Glyph hardware triggers (torch, charging, unlock, lock, volume, shake) alive in background.
 */
class GlyphBackgroundService : Service(), SensorEventListener {

    private var sensorManager: SensorManager? = null
    private var lastShakeMs = 0L

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Glyph Gallery")
            .setContentText("Фоновые триггеры активны")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .build()
        startForeground(NOTIF_ID, notif)

        GlyphActionManager.start(this)
        runCatching {
            val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (accel != null) {
                sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
                sensorManager = sm
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        GlyphActionManager.start(this)
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val v = event?.values ?: return
        val g = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) / SensorManager.GRAVITY_EARTH
        val now = System.currentTimeMillis()
        if (g > 2.65f && now - lastShakeMs > 1800L) {
            lastShakeMs = now
            GlyphActionManager.flashTriggerPublic(this, TriggerType.SHAKE)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        runCatching { sensorManager?.unregisterListener(this) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Фоновые триггеры Glyph",
                NotificationManager.IMPORTANCE_MIN
            )
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
    }

    companion object {
        private const val CHANNEL_ID = "glyph_bg_service"
        private const val NOTIF_ID = 4401
        const val ACTION_STOP = "app.altsquad.glyphgallery.STOP_BG"

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, GlyphBackgroundService::class.java)
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, GlyphBackgroundService::class.java))
            }
        }
    }
}
