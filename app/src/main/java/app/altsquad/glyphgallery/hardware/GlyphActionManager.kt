package app.altsquad.glyphgallery.hardware

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import app.altsquad.glyphgallery.data.LocalGlyphStore
import app.altsquad.glyphgallery.github.GitHubCatalogCache
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Listens for real device actions (flashlight, charger, low battery, volume changes)
 * and renders either the user-assigned glyph or a live proportional level bar.
 */
object GlyphActionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private var registered = false
    private var torchCallback: CameraManager.TorchCallback? = null
    private var powerReceiver: BroadcastReceiver? = null
    private var volumeObserver: ContentObserver? = null
    private var lastVol = -1

    fun start(context: Context) {
        if (registered) return
        registered = true
        val app = context.applicationContext

        // 1. Flashlight callback
        runCatching {
            val cm = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cb = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (enabled) flashTrigger(app, "torch")
                }
            }
            cm.registerTorchCallback(cb, Handler(Looper.getMainLooper()))
            torchCallback = cb
        }

        // 2. Charging / low battery receiver
        runCatching {
            val rx = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Intent.ACTION_POWER_CONNECTED -> flashTrigger(app, "charging")
                        Intent.ACTION_BATTERY_LOW -> flashTrigger(app, "battery_low")
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_BATTERY_LOW)
            }
            app.registerReceiver(rx, filter)
            powerReceiver = rx
        }

        // 3. Volume level bar observer
        runCatching {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            lastVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    if (cur != lastVol) {
                        lastVol = cur
                        showLevelBar(app, cur.toFloat() / max.toFloat())
                    }
                }
            }
            app.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, obs)
            volumeObserver = obs
        }
    }

    private fun flashTrigger(context: Context, key: String) {
        val ws = runCatching { LocalGlyphStore(context).load() }.getOrNull() ?: return
        val trig = ws.triggerRules.firstOrNull { it.enabled && it.id.contains(key, ignoreCase = true) } ?: return
        val remote = runCatching {
            val f = File(context.filesDir, "github_catalog_cache.json")
            if (f.exists()) json.decodeFromString<GitHubCatalogCache>(f.readText()).designs else emptyList()
        }.getOrDefault(emptyList())
        val design = ws.drafts.firstOrNull { it.id == trig.designId }
            ?: remote.firstOrNull { it.id == trig.designId }
            ?: return

        scope.launch {
            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
            GlyphMatrixBridge.connect(context, device)
            val frames = if (design.device == device) design.frames
            else design.frames.map { GlyphMatrixMask.resample(it, design.device, device) }
            for (frame in frames.take(18)) {
                GlyphMatrixBridge.pushAppFrame(device, frame)
                delay(frame.d.toLong().coerceIn(40L, 250L))
            }
            GlyphMatrixBridge.turnOff()
        }
    }

    fun showLevelBar(context: Context, level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        scope.launch {
            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
            GlyphMatrixBridge.connect(context, device)
            val coords = GlyphMatrixMask.coordsFor(device)
            val side = device.side
            val thresholdY = side - (clamped * side)
            val p = coords.map { (_, y) -> if (y >= thresholdY) 255 else 24 }
            GlyphMatrixBridge.pushAppFrame(device, GlyphFrameData(p = p, d = 120))
            delay(1100L)
            GlyphMatrixBridge.turnOff()
        }
    }
}
