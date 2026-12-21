package app.altsquad.glyphgallery.hardware

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.altsquad.glyphgallery.data.LocalGlyphStore
import app.altsquad.glyphgallery.github.GitHubCatalogCache
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.model.LevelBarConfig
import app.altsquad.glyphgallery.model.LevelBarStyle
import app.altsquad.glyphgallery.model.TriggerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Exported BroadcastReceiver for Tasker, MacroDroid and ADB automation.
 * Supported actions:
 * - app.altsquad.glyphgallery.RUN     (extras: "design" = id or title, "loops" = int 1..3)
 * - app.altsquad.glyphgallery.SHOW    (extras: "text" = string, OR "level" = float 0..1, "style" = LevelBarStyle name)
 * - app.altsquad.glyphgallery.TRIGGER (extras: "type" = TriggerType name)
 * - app.altsquad.glyphgallery.OFF     (turns off matrix)
 */
class GlyphAutomationReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_RUN = "app.altsquad.glyphgallery.RUN"
        const val ACTION_SHOW = "app.altsquad.glyphgallery.SHOW"
        const val ACTION_TRIGGER = "app.altsquad.glyphgallery.TRIGGER"
        const val ACTION_OFF = "app.altsquad.glyphgallery.OFF"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val json = Json { ignoreUnknownKeys = true }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val action = intent.action ?: return
        val pending = goAsync()
        scope.launch {
            try {
                when (action) {
                    ACTION_OFF -> {
                        GlyphMatrixBridge.turnOff()
                    }
                    ACTION_TRIGGER -> {
                        val rawType = intent.getStringExtra("type")?.uppercase()?.trim().orEmpty()
                        val type = TriggerType.entries.firstOrNull { it.name == rawType }
                        if (type != null) {
                            when (type) {
                                TriggerType.CHARGING -> {
                                    GlyphActionManager.showLevelBar(
                                        app,
                                        GlyphActionManager.readBatteryPercent(app),
                                        GlyphActionManager.chargingBarConfig
                                    )
                                }
                                TriggerType.VOLUME -> {
                                    GlyphActionManager.showCurrentVolumeBar(app)
                                }
                                else -> GlyphActionManager.flashTriggerPublic(app, type)
                            }
                        }
                    }
                    ACTION_SHOW -> {
                        val text = intent.getStringExtra("text")
                        if (!text.isNullOrBlank()) {
                            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
                            if (GlyphMatrixBridge.connectAndWait(app, device)) {
                                val frames = GlyphMatrixMask.generateTextScrollFrames(device, text.take(48))
                                for (frame in frames) {
                                    GlyphMatrixBridge.pushAppFrame(device, frame)
                                    delay(frame.d.toLong().coerceIn(50L, 260L))
                                }
                                GlyphMatrixBridge.turnOff()
                            }
                        } else if (intent.hasExtra("level")) {
                            val lvl = when (val raw = intent.extras?.get("level")) {
                                is Float -> raw
                                is Double -> raw.toFloat()
                                is Int -> if (raw > 1) raw / 100f else raw.toFloat()
                                is String -> raw.toFloatOrNull()?.let { if (it > 1f) it / 100f else it } ?: 0.5f
                                else -> 0.5f
                            }.coerceIn(0f, 1f)
                            val styleName = intent.getStringExtra("style")?.uppercase()?.trim()
                            val style = LevelBarStyle.entries.firstOrNull { it.name == styleName }
                                ?: GlyphActionManager.volumeBarConfig.style
                            val bright = intent.getIntExtra("brightness", GlyphActionManager.volumeBarConfig.maxBrightness)
                                .coerceIn(40, 255)
                            val dur = intent.getIntExtra("duration_ms", 1800).coerceIn(400, 10000)
                            GlyphActionManager.showLevelBar(app, lvl, LevelBarConfig(style, bright, dur))
                        }
                    }
                    ACTION_RUN -> {
                        val query = intent.getStringExtra("design")?.trim().orEmpty()
                        val loops = intent.getIntExtra("loops", 2).coerceIn(1, 3)
                        if (query.isNotBlank()) {
                            val ws = runCatching { LocalGlyphStore(app).load() }.getOrNull()
                            val remote = runCatching {
                                val f = File(app.filesDir, "github_catalog_cache.json")
                                if (f.exists()) json.decodeFromString<GitHubCatalogCache>(f.readText()).designs else emptyList()
                            }.getOrDefault(emptyList())
                            val all: List<GlyphDesign> = (ws?.drafts.orEmpty() + remote)
                            val match = all.firstOrNull { it.id == query }
                                ?: all.firstOrNull { it.title.equals(query, ignoreCase = true) }
                                ?: all.firstOrNull { it.title.contains(query, ignoreCase = true) }
                            if (match != null) {
                                GlyphActionManager.playDesignOnce(app, match, loops)
                            }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
