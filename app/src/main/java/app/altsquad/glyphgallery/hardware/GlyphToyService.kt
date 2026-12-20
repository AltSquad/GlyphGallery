package app.altsquad.glyphgallery.hardware

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger

/**
 * Template Nothing OS Glyph Toy service.
 * Handles IPC messages (`MSG_GLYPH_TOY` / `EVENT_AOD` / `EVENT_CHANGE` / `EVENT_ACTION_DOWN` / `UP`)
 * without directly importing proprietary classes so the project compiles standalone.
 */
class GlyphToyService : Service() {

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == MSG_GLYPH_TOY) {
                val event = msg.data?.getString(KEY_TOY_DATA) ?: return
                when (event) {
                    EVENT_AOD, EVENT_CHANGE, EVENT_ACTION_DOWN, EVENT_ACTION_UP -> {
                        // Hook into active slot playback once glyph-matrix-sdk-2.0.aar is added.
                    }
                }
            } else {
                super.handleMessage(msg)
            }
        }
    }

    private val messenger = Messenger(handler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    companion object {
        private const val MSG_GLYPH_TOY = 1
        private const val KEY_TOY_DATA = "event"
        private const val EVENT_AOD = "aod"
        private const val EVENT_CHANGE = "change"
        private const val EVENT_ACTION_DOWN = "action_down"
        private const val EVENT_ACTION_UP = "action_up"
    }
}
