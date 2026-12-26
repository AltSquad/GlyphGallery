package app.altsquad.glyphgallery.hardware

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.altsquad.glyphgallery.data.LocalGlyphStore
import app.altsquad.glyphgallery.generative.audio.GenerativePlayer
import app.altsquad.glyphgallery.github.GitHubCatalogCache
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Intercepts matching notifications and plays the assigned glyph on the rear matrix.
 */
class GlyphNotificationService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        val ws = runCatching { LocalGlyphStore(applicationContext).load() }.getOrNull() ?: return
        val text = sbn.notification?.extras?.getCharSequence("android.text")?.toString().orEmpty()
        val rule = ws.alertRules.firstOrNull { r ->
            r.enabled &&
                (r.packageFilter.isBlank() || r.packageFilter.equals(pkg, ignoreCase = true)) &&
                (r.keyword.isBlank() || text.contains(r.keyword, ignoreCase = true))
        } ?: return

        val recipeQuery = rule.generativeRecipeQuery
        if (!recipeQuery.isNullOrBlank()) {
            GenerativePlayer.playRecipe(
                context = applicationContext,
                recipeQuery = recipeQuery,
                playAudio = rule.playGenerativeAudio,
                useNotificationUsage = true
            )
            return
        }

        val remote = runCatching {
            val f = File(applicationContext.filesDir, "github_catalog_cache.json")
            if (f.exists()) json.decodeFromString<GitHubCatalogCache>(f.readText()).designs else emptyList()
        }.getOrDefault(emptyList())

        val design = ws.drafts.firstOrNull { it.id == rule.designId }
            ?: remote.firstOrNull { it.id == rule.designId }
            ?: return

        scope.launch {
            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
            if (!GlyphMatrixBridge.connectAndWait(applicationContext, device)) return@launch
            val frames = if (design.device == device) design.frames
            else design.frames.map { GlyphMatrixMask.resample(it, design.device, device) }

            repeat(2) {
                for (frame in frames.take(24)) {
                    GlyphMatrixBridge.pushAppFrame(device, frame)
                    delay(frame.d.toLong().coerceIn(40L, 400L))
                }
            }
            GlyphMatrixBridge.turnOff()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            val cn = ComponentName(context, GlyphNotificationService::class.java).flattenToString()
            return flat.contains(cn)
        }
    }
}
