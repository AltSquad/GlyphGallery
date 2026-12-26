package app.altsquad.glyphgallery.hardware

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import app.altsquad.glyphgallery.data.LocalGlyphStore
import app.altsquad.glyphgallery.generative.audio.GenerativePlayer
import app.altsquad.glyphgallery.github.GitHubCatalogCache
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.model.LevelBarConfig
import app.altsquad.glyphgallery.model.LevelBarStyle
import app.altsquad.glyphgallery.model.TriggerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

object GlyphActionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private var registered = false
    private var lastVol = -1
    private var levelJob: Job? = null
    private var timerJob: Job? = null
    @Volatile private var activeLevelTarget: Float = 0f
    @Volatile private var displayedLevel: Float = 0f
    @Volatile private var activeLevelConfig: LevelBarConfig = LevelBarConfig(LevelBarStyle.BOTTOM_UP, 255, 1600)
    @Volatile private var activeLevelDeadlineMs: Long = 0L

    @Volatile
    var volumeBarConfig: LevelBarConfig = LevelBarConfig(LevelBarStyle.BOTTOM_UP, 255, 1600)

    @Volatile
    var chargingBarConfig: LevelBarConfig = LevelBarConfig(LevelBarStyle.BATTERY, 255, 2600)

    @Volatile
    var timerBarConfig: LevelBarConfig = LevelBarConfig(LevelBarStyle.ARC_GAUGE, 255, 10000)

    fun loadConfigs(context: Context) {
        runCatching {
            val ws = LocalGlyphStore(context).load()
            volumeBarConfig = ws.volumeBarConfig
            chargingBarConfig = ws.chargingBarConfig
            timerBarConfig = ws.timerBarConfig
        }
    }

    fun saveConfigs(context: Context) {
        runCatching {
            val store = LocalGlyphStore(context)
            val ws = store.load()
            store.save(
                ws.copy(
                    volumeBarConfig = volumeBarConfig,
                    chargingBarConfig = chargingBarConfig,
                    timerBarConfig = timerBarConfig
                )
            )
        }
    }

    fun start(context: Context) {
        loadConfigs(context)
        if (registered) return
        registered = true
        val app = context.applicationContext

        runCatching {
            val cm = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (enabled) flashTriggerPublic(app, TriggerType.TORCH)
                }
            }, Handler(Looper.getMainLooper()))
        }

        runCatching {
            val rx = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Intent.ACTION_POWER_CONNECTED -> {
                            if (isTriggerEnabled(app, TriggerType.CHARGING)) {
                                val pct = readBatteryPercent(app)
                                showLevelBar(app, pct, chargingBarConfig)
                            }
                        }
                        Intent.ACTION_USER_PRESENT -> flashTriggerPublic(app, TriggerType.UNLOCK)
                        Intent.ACTION_SCREEN_OFF -> flashTriggerPublic(app, TriggerType.LOCK)
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            app.registerReceiver(rx, filter)
        }

        runCatching {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            lastVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    if (cur != lastVol) {
                        lastVol = cur
                        if (isTriggerEnabled(app, TriggerType.VOLUME)) {
                            showLevelBar(app, cur.toFloat() / max.toFloat(), volumeBarConfig)
                        }
                    }
                }
            }
            app.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, obs)
        }
    }

    fun readBatteryPercent(context: Context): Float {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return (bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)) / 100f
    }

    fun showCurrentVolumeBar(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        showLevelBar(context, cur.toFloat() / max.toFloat(), volumeBarConfig)
    }

    fun isTriggerEnabled(context: Context, type: TriggerType): Boolean {
        val ws = runCatching { LocalGlyphStore(context).load() }.getOrNull() ?: return false
        return ws.triggerRules.any { it.enabled && it.type == type }
    }

    fun flashTriggerPublic(context: Context, type: TriggerType) {
        val ws = runCatching { LocalGlyphStore(context).load() }.getOrNull() ?: return
        val trig = ws.triggerRules.firstOrNull { it.enabled && it.type == type } ?: return
        val recipeQuery = trig.generativeRecipeQuery
        if (!recipeQuery.isNullOrBlank()) {
            GenerativePlayer.playRecipe(
                context = context,
                recipeQuery = recipeQuery,
                playAudio = trig.playGenerativeAudio,
                useNotificationUsage = true
            )
            return
        }
        val design = findDesignById(context, ws.drafts, trig.designId) ?: return
        playDesignOnce(context, design)
    }

    fun playDesignOnce(context: Context, design: GlyphDesign, loops: Int = 2) {
        scope.launch {
            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
            if (!GlyphMatrixBridge.connectAndWait(context, device)) return@launch
            val frames = if (design.device == device) design.frames
            else design.frames.map { GlyphMatrixMask.resample(it, design.device, device) }
            repeat(loops.coerceIn(1, 3)) {
                for (frame in frames.take(24)) {
                    GlyphMatrixBridge.pushAppFrame(device, frame)
                    delay(frame.d.toLong().coerceIn(40L, 260L))
                }
            }
            GlyphMatrixBridge.turnOff()
        }
    }

    fun showLevelBar(context: Context, level: Float, config: LevelBarConfig) {
        val app = context.applicationContext
        val target = level.coerceIn(0f, 1f)
        val holdMs = config.durationMs.toLong().coerceIn(700L, 5000L)
        activeLevelTarget = target
        activeLevelConfig = config
        activeLevelDeadlineMs = System.currentTimeMillis() + holdMs
        timerJob?.cancel()

        // Reuse the single active loop so rapid volume presses glide smoothly without jitter
        if (levelJob?.isActive == true) return
        displayedLevel = target
        levelJob = scope.launch {
            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
            if (!GlyphMatrixBridge.connectAndWait(app, device)) return@launch
            var phase = 0f
            while (System.currentTimeMillis() < activeLevelDeadlineMs) {
                val cfg = activeLevelConfig
                val diff = activeLevelTarget - displayedLevel
                displayedLevel = if (kotlin.math.abs(diff) < 0.008f) activeLevelTarget else displayedLevel + diff * 0.45f
                val frame = GlyphMatrixMask.renderLevelFrame(
                    device = device,
                    level = displayedLevel,
                    style = cfg.style,
                    maxBrightness = cfg.maxBrightness,
                    phase = phase
                )
                GlyphMatrixBridge.pushAppFrame(device, frame)
                phase += 0.06f
                // Only animate continuously when style has wave/low-battery pulse, else sleep gently on steady level
                val settled = kotlin.math.abs(activeLevelTarget - displayedLevel) < 0.008f
                val isDynamic = cfg.style == LevelBarStyle.WAVE || (cfg.style == LevelBarStyle.BATTERY && displayedLevel < 0.2f)
                delay(if (settled && !isDynamic) 90L else 48L)
            }
            GlyphMatrixBridge.turnOff()
        }
    }

    fun runTimerPreview(context: Context, seconds: Int, config: LevelBarConfig) {
        levelJob?.cancel()
        timerJob?.cancel()
        timerJob = scope.launch {
            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
            if (!GlyphMatrixBridge.connectAndWait(context, device)) return@launch
            val totalMs = (seconds.coerceIn(3, 60) * 1000L)
            val start = System.currentTimeMillis()
            while (true) {
                val elapsed = System.currentTimeMillis() - start
                val left = (totalMs - elapsed).coerceAtLeast(0L)
                val progress = left.toFloat() / totalMs.toFloat()
                val frame = GlyphMatrixMask.renderLevelFrame(
                    device = device,
                    level = progress,
                    style = config.style,
                    maxBrightness = config.maxBrightness,
                    phase = elapsed / 1000f
                )
                GlyphMatrixBridge.pushAppFrame(device, frame)
                if (left <= 0L) break
                delay(65L)
            }
            // Brief 2-blink finish cue
            repeat(2) {
                GlyphMatrixBridge.pushAppFrame(device, GlyphMatrixMask.renderLevelFrame(device, 1f, config.style, config.maxBrightness, 0f))
                delay(180L)
                GlyphMatrixBridge.turnOff()
                delay(140L)
            }
        }
    }

    private fun findDesignById(context: Context, drafts: List<GlyphDesign>, id: String): GlyphDesign? {
        drafts.firstOrNull { it.id == id }?.let { return it }
        val remote = runCatching {
            val f = File(context.filesDir, "github_catalog_cache.json")
            if (f.exists()) json.decodeFromString<GitHubCatalogCache>(f.readText()).designs else emptyList()
        }.getOrDefault(emptyList())
        return remote.firstOrNull { it.id == id }
    }
}
