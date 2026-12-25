package app.altsquad.glyphgallery.generative.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Pure-Kotlin PCM mixer for instant preview and lossless WAV serialization.
 * Uses `normalizedVolume` per trigger and a soft `tanh` limiter so overlapping triggers never clip.
 */
object AudioMixer {

    fun mix(
        triggers: List<TriggerFrame>,
        sampleRate: Int = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE,
        minDurationMs: Int = 1010,
        padShortToMinDuration: Boolean = true,
        sampleProvider: (Char) -> FloatArray?
    ): FloatArray {
        require(sampleRate > 0) { "sampleRate must be positive, got $sampleRate" }
        if (triggers.isEmpty()) return FloatArray(0)

        var maxEndSample = 0
        for (trigger in triggers) {
            val sample = sampleProvider(trigger.character.uppercaseChar()) ?: continue
            val start = ((trigger.timestampMs.toLong() * sampleRate) / 1000L).toInt().coerceAtLeast(0)
            val end = start + sample.size
            if (end > maxEndSample) maxEndSample = end
        }

        val lastTimestampMs = triggers.last().timestampMs
        val targetLength = if (padShortToMinDuration && lastTimestampMs <= FFmpegCommandBuilder.SHORT_TRACK_THRESHOLD_MS) {
            maxOf(maxEndSample, ((minDurationMs.toLong() * sampleRate) / 1000L).toInt())
        } else {
            maxEndSample
        }
        if (targetLength <= 0) return FloatArray(0)

        val mixBuffer = FloatArray(targetLength)
        for (trigger in triggers) {
            val sample = sampleProvider(trigger.character.uppercaseChar()) ?: continue
            val gain = trigger.normalizedVolume.toFloat().coerceIn(0f, 1.5f)
            val start = ((trigger.timestampMs.toLong() * sampleRate) / 1000L).toInt().coerceAtLeast(0)
            for (i in sample.indices) {
                val dst = start + i
                if (dst >= mixBuffer.size) break
                mixBuffer[dst] += sample[i] * gain
            }
        }

        // Apply gentle makeup gain + soft limiter (tanh) and peak guard.
        var peak = 0f
        for (v in mixBuffer) {
            val a = kotlin.math.abs(v)
            if (a > peak) peak = a
        }
        val drive = if (peak in 0.0001f..0.45f) (0.78f / peak).coerceAtMost(3.2f) else 1.0f
        for (i in mixBuffer.indices) {
            mixBuffer[i] = tanh((mixBuffer[i] * drive).toDouble()).toFloat().coerceIn(-1f, 1f)
        }
        return mixBuffer
    }

    fun toPcm16(samples: FloatArray): ShortArray {
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val clamped = samples[i].coerceIn(-1f, 1f)
            out[i] = (clamped * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    fun encodeWavBytes(
        samples: FloatArray,
        sampleRate: Int = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE
    ): ByteArray {
        val pcm16 = toPcm16(samples)
        val dataSize = pcm16.size * 2
        val totalSize = 44 + dataSize
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        buf.put('R'.code.toByte())
        buf.put('I'.code.toByte())
        buf.put('F'.code.toByte())
        buf.put('F'.code.toByte())
        buf.putInt(36 + dataSize)
        buf.put('W'.code.toByte())
        buf.put('A'.code.toByte())
        buf.put('V'.code.toByte())
        buf.put('E'.code.toByte())

        buf.put('f'.code.toByte())
        buf.put('m'.code.toByte())
        buf.put('t'.code.toByte())
        buf.put(' '.code.toByte())
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // PCM format
        buf.putShort(1) // mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2) // byte rate
        buf.putShort(2) // block align
        buf.putShort(16) // bits per sample

        buf.put('d'.code.toByte())
        buf.put('a'.code.toByte())
        buf.put('t'.code.toByte())
        buf.put('a'.code.toByte())
        buf.putInt(dataSize)
        for (s in pcm16) {
            buf.putShort(s)
        }
        return buf.array()
    }
}
