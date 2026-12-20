package app.altsquad.glyphgallery.hardware

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import app.altsquad.glyphgallery.data.LocalGlyphStore
import app.altsquad.glyphgallery.data.SampleCatalog
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.model.ToySlot
import app.altsquad.glyphgallery.model.PlaybackDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * Nothing OS Glyph Toy service.
 * Uses reflection against `com.nothing.ketchum.GlyphToy` constants (`MSG_GLYPH_TOY`,
 * `MSG_GLYPH_TOY_DATA`, `EVENT_AOD`, `EVENT_CHANGE`) and renders the active slot design
 * onto the physical rear matrix on both Phone (3) and Phone (4a) Pro (AOD-only).
 */
open class GlyphToyService(private val fixedSlotIndex: Int = -1) : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var playbackJob: Job? = null
    private var unbindTurnOffRunnable: Runnable? = null

    private var activeSlotIndex: Int = fixedSlotIndex.coerceAtLeast(0)
    private var frameIndex: Int = 0
    private var pingDir: Int = 1
    private var breathePhase: Float = 0f

    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_ON) {
                // Keep state clean on wake without flicker
                cancelPendingTurnOff()
            }
        }
    }

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == resolveMsgGlyphToy()) {
                val dataKey = resolveMsgDataKey()
                val event = msg.data?.getString(dataKey)
                    ?: msg.data?.getString("event")
                    ?: return
                when (event) {
                    resolveEventAod() -> {
                        // Do NOT reset frameIndex on every 1-minute AOD tick
                        cancelPendingTurnOff()
                        ensurePlaying()
                    }
                    resolveEventChange() -> {
                        // Long press cycles between slots on Phone (3)
                        cancelPendingTurnOff()
                        cycleSlot()
                        ensurePlaying(resetFrame = true)
                    }
                    "action_down", "action_up" -> {
                        cancelPendingTurnOff()
                        ensurePlaying()
                    }
                }
            } else {
                super.handleMessage(msg)
            }
        }
    }

    private val messenger = Messenger(handler)

    override fun onCreate() {
        super.onCreate()
        runCatching {
            registerReceiver(screenOnReceiver, IntentFilter(Intent.ACTION_SCREEN_ON))
        }
    }

    override fun onBind(intent: Intent?): IBinder {
        cancelPendingTurnOff()
        val dev = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
        GlyphMatrixBridge.connect(this, dev) {
            ensurePlaying()
        }
        return messenger.binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        // Delay turnOff by 500ms to prevent flicker during quick OS reconnects
        cancelPendingTurnOff()
        val r = Runnable {
            playbackJob?.cancel()
            playbackJob = null
            GlyphMatrixBridge.turnOff()
        }
        unbindTurnOffRunnable = r
        mainHandler.postDelayed(r, 500L)
        return true
    }

    override fun onRebind(intent: Intent?) {
        super.onRebind(intent)
        cancelPendingTurnOff()
        ensurePlaying()
    }

    override fun onDestroy() {
        cancelPendingTurnOff()
        playbackJob?.cancel()
        playbackJob = null
        runCatching { unregisterReceiver(screenOnReceiver) }
        GlyphMatrixBridge.disconnect()
        scope.cancel()
        super.onDestroy()
    }

    private fun cancelPendingTurnOff() {
        unbindTurnOffRunnable?.let { mainHandler.removeCallbacks(it) }
        unbindTurnOffRunnable = null
    }

    private fun cycleSlot() {
        val slots = loadWorkspaceSlots()
        if (slots.isEmpty()) return
        activeSlotIndex = (activeSlotIndex + 1) % slots.size
    }

    private fun loadWorkspaceSlots(): List<ToySlot> = runCatching {
        LocalGlyphStore(applicationContext).load().slots
    }.getOrDefault(emptyList())

    private fun loadActivePair(): Pair<ToySlot?, GlyphDesign?> {
        val store = LocalGlyphStore(applicationContext)
        val ws = runCatching { store.load() }.getOrNull() ?: return null to null
        val slots = ws.slots
        if (slots.isEmpty()) return null to null
        val slot = slots.getOrElse(activeSlotIndex.coerceIn(0, slots.lastIndex)) { slots.first() }
        val remoteDesigns = runCatching {
            val cacheFile = java.io.File(applicationContext.filesDir, "github_catalog_cache.json")
            if (cacheFile.exists()) {
                kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<app.altsquad.glyphgallery.github.GitHubCatalogCache>(cacheFile.readText()).designs
            } else emptyList()
        }.getOrDefault(emptyList())
        val design = ws.drafts.firstOrNull { it.id == slot.designId }
            ?: remoteDesigns.firstOrNull { it.id == slot.designId }
            ?: SampleCatalog.designs.firstOrNull { it.id == slot.designId }
            ?: remoteDesigns.firstOrNull()
            ?: SampleCatalog.designs.firstOrNull()
        return slot to design
    }

    private fun ensurePlaying(resetFrame: Boolean = false) {
        if (resetFrame) {
            frameIndex = 0
            pingDir = 1
            breathePhase = 0f
        }
        if (playbackJob?.isActive == true) return

        val targetDevice = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
        playbackJob = scope.launch {
            if (!GlyphMatrixBridge.isConnected) {
                GlyphMatrixBridge.connect(applicationContext, targetDevice)
            }
            while (isActive) {
                val (slot, design) = loadActivePair()
                if (slot == null || design == null || design.frames.isEmpty()) {
                    delay(800L)
                    continue
                }
                val device = GlyphMatrixBridge.detectDevice() ?: targetDevice
                val frames = if (design.device == device) design.frames
                else design.frames.map { GlyphMatrixMask.resample(it, design.device, device) }

                val idx = frameIndex.coerceIn(0, frames.lastIndex)
                val raw = frames[idx]
                val processed = GlyphMatrixMask.applyEffects(raw, device, slot.effects, breathePhase)
                GlyphMatrixBridge.pushToyFrame(device, processed)

                val waitMs = (raw.d / slot.speed.coerceIn(0.25f, 3f)).roundToInt().coerceIn(25, 4000)
                delay(waitMs.toLong())
                breathePhase += (PI.toFloat() / 10f)

                if (frames.size > 1) {
                    frameIndex = when (slot.direction) {
                        PlaybackDirection.FORWARD -> (idx + 1) % frames.size
                        PlaybackDirection.REVERSE -> if (idx - 1 < 0) frames.lastIndex else idx - 1
                        PlaybackDirection.PING_PONG -> {
                            var next = idx + pingDir
                            if (next >= frames.size) {
                                pingDir = -1
                                (frames.size - 2).coerceAtLeast(0)
                            } else if (next < 0) {
                                pingDir = 1
                                1.coerceAtMost(frames.lastIndex)
                            } else next
                        }
                    }
                }
            }
        }
    }

    private fun resolveMsgGlyphToy(): Int = readStaticInt("MSG_GLYPH_TOY", 1)
    private fun resolveMsgDataKey(): String = readStaticString("MSG_GLYPH_TOY_DATA", "event")
    private fun resolveEventAod(): String = readStaticString("EVENT_AOD", "aod")
    private fun resolveEventChange(): String = readStaticString("EVENT_CHANGE", "change")

    private fun readStaticInt(field: String, fallback: Int): Int = runCatching {
        Class.forName(GLYPH_TOY_CLASS).getField(field).getInt(null)
    }.getOrDefault(fallback)

    private fun readStaticString(field: String, fallback: String): String = runCatching {
        Class.forName(GLYPH_TOY_CLASS).getField(field).get(null) as? String ?: fallback
    }.getOrDefault(fallback)

    companion object {
        private const val GLYPH_TOY_CLASS = "com.nothing.ketchum.GlyphToy"
    }
}
