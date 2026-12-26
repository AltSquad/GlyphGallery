package app.altsquad.glyphgallery.generative.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import app.altsquad.glyphgallery.generative.core.AudioMixer
import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GenerativeMapping
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.generative.core.GlyphMatrixGenerator
import app.altsquad.glyphgallery.generative.core.GlyphRecipe
import app.altsquad.glyphgallery.generative.core.ProceduralSampleSynth
import app.altsquad.glyphgallery.generative.core.TriggerExtractor
import app.altsquad.glyphgallery.hardware.GlyphMatrixBridge
import app.altsquad.glyphgallery.model.GlyphDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Shared runner used by Alerts (`GlyphNotificationService`), Triggers (`GlyphActionManager`),
 * and UI test buttons to play a generative recipe directly on the rear Glyph matrix with
 * optional synchronized dry audio.
 */
object GenerativePlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sampleRate = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE

    @Volatile private var activeJob: Job? = null
    @Volatile private var activeTrack: AudioTrack? = null

    fun describeRecipe(recipeQuery: String): String {
        val recipe = runCatching { GlyphRecipe.fromQueryString(recipeQuery) }.getOrNull()
            ?: return "Генер. рецепт"
        val profile = if (recipe.engineId == GlyphGenerationDefaults.ENGINE_SHARP) "Резкий" else "Мягкий"
        val mode = if (recipe.mode == GenerationMode.NOTIFICATION) "Уведомл." else "Рингтон"
        return "Генер. · ${recipe.seed} · $profile · $mode"
    }

    fun playRecipe(
        context: Context,
        recipeQuery: String,
        playAudio: Boolean,
        useNotificationUsage: Boolean = true
    ) {
        val recipe = runCatching { GlyphRecipe.fromQueryString(recipeQuery) }.getOrNull() ?: return
        val appCtx = context.applicationContext
        stop()

        activeJob = scope.launch {
            val config = recipe.toGeneratorConfig()
            val matrix = GlyphMatrixGenerator.generate(config)
            if (matrix.frames.isEmpty()) return@launch

            val device = GlyphMatrixBridge.detectDevice() ?: GlyphDevice.PHONE_4A_PRO
            val deviceFrames = GenerativeMapping.toDeviceFrames(matrix, device)
            val connected = GlyphMatrixBridge.connectAndWait(appCtx, device)

            var track: AudioTrack? = null
            if (playAudio) {
                val triggers = TriggerExtractor.extract(matrix, config.seed)
                if (triggers.isNotEmpty()) {
                    val bank = ProceduralSampleSynth.synthesizeBank(config.engineId, sampleRate)
                    val mixed = AudioMixer.mix(
                        triggers = triggers,
                        sampleRate = sampleRate,
                        padShortToMinDuration = config.mode == GenerationMode.NOTIFICATION,
                        sampleProvider = { ch -> bank[ch] }
                    )
                    val pcm16 = AudioMixer.toPcm16(mixed)
                    if (pcm16.isNotEmpty()) {
                        track = buildStaticTrack(pcm16, useNotificationUsage)
                    }
                }
            }

            try {
                val durationMs = matrix.durationMs.toLong().coerceAtLeast(150L)
                val audioDurationMs = if (track != null) {
                    (track.bufferSizeInFrames.toLong() * 1000L) / sampleRate.toLong()
                } else 0L
                val endMs = maxOf(durationMs, audioDurationMs)

                activeTrack = track
                track?.play()
                val startWall = SystemClock.elapsedRealtime()
                var lastFrameIdx = -1

                while (isActive) {
                    val elapsedWall = SystemClock.elapsedRealtime() - startWall
                    val audioPosMs = track?.let {
                        val head = it.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                        (head * 1000L) / sampleRate.toLong()
                    } ?: 0L
                    val posMs = if (audioPosMs > 0L) audioPosMs else elapsedWall

                    if (connected) {
                        val idx = matrix.frameIndexAt(posMs)
                        if (idx != lastFrameIdx) {
                            lastFrameIdx = idx
                            deviceFrames.getOrNull(idx)?.let { frame ->
                                GlyphMatrixBridge.pushAppFrame(device, frame)
                            }
                        }
                    }

                    if (elapsedWall >= endMs + 40L && (audioPosMs == 0L || audioPosMs >= endMs)) {
                        break
                    }
                    delay(12L)
                }
            } finally {
                if (connected) {
                    runCatching { GlyphMatrixBridge.turnOff() }
                }
                if (track != null) {
                    if (activeTrack === track) activeTrack = null
                    runCatching { track.stop() }
                    runCatching { track.release() }
                }
            }
        }
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun buildStaticTrack(pcm16: ShortArray, useNotificationUsage: Boolean): AudioTrack? {
        return runCatching {
            val usage = if (useNotificationUsage) {
                AudioAttributes.USAGE_NOTIFICATION_EVENT
            } else {
                AudioAttributes.USAGE_MEDIA
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm16.size * 2)
                .build()
            val wrote = track.write(pcm16, 0, pcm16.size)
            if (wrote <= 0) {
                track.release()
                null
            } else {
                track
            }
        }.getOrNull()
    }
}
