package app.altsquad.glyphgallery.generative.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import app.altsquad.glyphgallery.generative.core.AudioMixer
import app.altsquad.glyphgallery.generative.core.GlyphCsvCodec
import app.altsquad.glyphgallery.generative.core.GlyphMatrix
import app.altsquad.glyphgallery.generative.core.ProceduralSampleSynth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Platform audio playback & export adapter.
 *
 * - Instant preview uses `AudioTrack` (`MODE_STATIC`, 48 kHz mono 16-bit PCM) and reports
 *   exact playback time in milliseconds so `GlyphMatrixCanvas` stays synced at 60 FPS.
 * - On-device `.ogg` export uses Android's built-in `MediaCodec` (`audio/opus`) +
 *   `MediaMuxer(MUXER_OUTPUT_OGG)` — zero proprietary native blobs, 100% playable `.ogg`.
 *   For exact `-c:a libvorbis` Ogg Vorbis rendering, use `FFmpegCommandBuilder`.
 */
class AudioRenderer(
    val sampleRate: Int = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE
) {
    private var activeTrack: AudioTrack? = null
    private var monitorJob: Job? = null

    fun playPreview(
        scope: CoroutineScope,
        samples: FloatArray,
        matrixDurationMs: Int,
        onPositionMs: (Long) -> Unit,
        onFinished: () -> Unit
    ) {
        stopPreview()
        val pcm16 = AudioMixer.toPcm16(samples)
        if (pcm16.isEmpty()) {
            onFinished()
            return
        }

        val byteCount = pcm16.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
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
            .setBufferSizeInBytes(byteCount)
            .build()

        val wrote = track.write(pcm16, 0, pcm16.size)
        if (wrote <= 0) {
            track.release()
            onFinished()
            return
        }

        activeTrack = track
        val totalAudioMs = (pcm16.size.toLong() * 1000L) / sampleRate.toLong()
        val stopAtMs = maxOf(totalAudioMs, matrixDurationMs.toLong())

        track.play()
        monitorJob = scope.launch(Dispatchers.Main.immediate) {
            val startWallMs = System.currentTimeMillis()
            while (isActive && activeTrack === track) {
                val headFrames = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                val audioPosMs = (headFrames * 1000L) / sampleRate.toLong()
                val wallPosMs = System.currentTimeMillis() - startWallMs
                val effectivePosMs = if (audioPosMs > 0L) audioPosMs else wallPosMs

                onPositionMs(effectivePosMs)
                if (effectivePosMs >= stopAtMs + 40L || headFrames >= pcm16.size.toLong() && wallPosMs >= stopAtMs) {
                    break
                }
                delay(12L)
            }
            if (activeTrack === track) {
                stopPreview()
                onFinished()
            }
        }
    }

    fun stopPreview() {
        monitorJob?.cancel()
        monitorJob = null
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    suspend fun exportCsv(
        context: Context,
        uri: Uri,
        matrix: GlyphMatrix,
        trailingComma: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val csv = GlyphCsvCodec.encode(matrix, trailingComma = trailingComma)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(csv.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            } ?: throw IllegalStateException("Не удалось открыть файл для записи CSV")
        }
    }

    suspend fun exportWav(
        context: Context,
        uri: Uri,
        samples: FloatArray
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val wavBytes = AudioMixer.encodeWavBytes(samples, sampleRate)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(wavBytes)
                out.flush()
            } ?: throw IllegalStateException("Не удалось открыть файл для записи WAV")
        }
    }

    /**
     * Exports a spec-compliant `.ogg` file (Ogg Opus via Android `MediaCodec` + `MediaMuxer`).
     * Writes to a seekable temp file in `cacheDir` before streaming to the SAF destination URI.
     */
    suspend fun exportOggOpus(
        context: Context,
        uri: Uri,
        samples: FloatArray,
        bitrateBps: Int = 64_000
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pcm16 = AudioMixer.toPcm16(samples)
            if (pcm16.isEmpty()) {
                throw IllegalStateException("Нет аудиоданных для экспорта")
            }

            val pcmBytes = ByteArray(pcm16.size * 2)
            ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm16)

            val tmpFile = File.createTempFile("gg_export_", ".ogg", context.cacheDir)
            try {
                val format = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_OPUS,
                    sampleRate,
                    1
                ).apply {
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                }

                val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
                val muxer = MediaMuxer(tmpFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
                var trackIndex = -1
                var muxerStarted = false
                val bufferInfo = MediaCodec.BufferInfo()
                var offset = 0
                var framesFed = 0L
                var inputDone = false
                var outputDone = false

                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
                try {
                    while (!outputDone) {
                        if (!inputDone) {
                            val inIdx = codec.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val inBuf = codec.getInputBuffer(inIdx) ?: continue
                                inBuf.clear()
                                val remaining = pcmBytes.size - offset
                                if (remaining <= 1) {
                                    val ptsUs = (framesFed * 1_000_000L) / sampleRate.toLong()
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        ptsUs,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val toCopy = minOf(inBuf.capacity(), remaining)
                                    // Keep sample alignment (2 bytes per mono PCM16 sample).
                                    val aligned = toCopy - (toCopy and 1)
                                    if (aligned > 0) {
                                        inBuf.put(pcmBytes, offset, aligned)
                                        val ptsUs = (framesFed * 1_000_000L) / sampleRate.toLong()
                                        codec.queueInputBuffer(inIdx, 0, aligned, ptsUs, 0)
                                        offset += aligned
                                        framesFed += (aligned / 2).toLong()
                                    }
                                }
                            }
                        }

                        val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                        when {
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                if (muxerStarted) {
                                    throw IllegalStateException("Формат кодека изменился повторно")
                                }
                                trackIndex = muxer.addTrack(codec.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                            outIdx >= 0 -> {
                                val outBuf = codec.getOutputBuffer(outIdx)
                                val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                if (!isCodecConfig && outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                                }
                                codec.releaseOutputBuffer(outIdx, false)
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    outputDone = true
                                }
                            }
                        }
                    }
                } finally {
                    runCatching { codec.stop() }
                    runCatching { codec.release() }
                    if (muxerStarted) {
                        runCatching { muxer.stop() }
                    }
                    runCatching { muxer.release() }
                }

                if (!tmpFile.exists() || tmpFile.length() == 0L) {
                    throw IllegalStateException("Кодек вернул пустой Ogg-файл")
                }

                context.contentResolver.openOutputStream(uri)?.use { out ->
                    tmpFile.inputStream().use { input -> input.copyTo(out) }
                    out.flush()
                } ?: throw IllegalStateException("Не удалось открыть файл для записи OGG")

                "Ogg Opus (.ogg, ${tmpFile.length() / 1024} КБ)"
            } finally {
                tmpFile.delete()
            }
        }
    }
}
