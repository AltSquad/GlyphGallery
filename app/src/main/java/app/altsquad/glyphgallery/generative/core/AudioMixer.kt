package app.altsquad.glyphgallery.generative.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Pure-Kotlin dry PCM mixer for instant preview and lossless WAV serialization.
 *
 * - Strictly dry summation (zero reverb, zero delay/echo).
 * - Preserves trigger timing (`timestampMs`) and balanced per-event gain (`normalizedVolume = 0.8..1.0`).
 * - Normalizes the full mix peak linearly to `~0.94` (0.92..0.95 target) without pumping or attack distortion.
 * - Soft `tanh` safety ceiling engages ONLY above `0.98` so peaks never clip beyond `[-1f, 1f]`.
 */
object AudioMixer {

    const val TARGET_MIX_PEAK = 0.94f
    const val SAFETY_CEILING = 0.98f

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
                val contribution = sample[i] * gain
                if (contribution.isFinite()) {
                    mixBuffer[dst] += contribution
                }
            }
        }

        // Linear peak normalization of the full mix to ~0.94 (no pumping, untouched transients).
        var peak = 0f
        for (v in mixBuffer) {
            val a = if (v.isFinite()) abs(v) else 0f
            if (a > peak) peak = a
        }
        if (peak > 0.0001f) {
            val scale = TARGET_MIX_PEAK / peak
            for (i in mixBuffer.indices) {
                val scaled = if (mixBuffer[i].isFinite()) mixBuffer[i] * scale else 0f
                mixBuffer[i] = applySafetyCeiling(scaled)
            }
        }
        return mixBuffer
    }

    /**
     * Leaves all samples with `|x| <= 0.98` strictly linear and untouched.
     * Gently soft-limits only rare overshoots above `0.98` into `[-1f, 1f]`.
     */
    internal fun applySafetyCeiling(x: Float): Float {
        if (!x.isFinite()) return 0f
        val ax = abs(x)
        if (ax <= SAFETY_CEILING) return x
        val headroom = 1.0f - SAFETY_CEILING
        val excess = (ax - SAFETY_CEILING) / headroom
        val limited = SAFETY_CEILING + headroom * tanh(excess.toDouble()).toFloat()
        return if (x < 0f) -limited else limited
    }

    fun toPcm16(samples: FloatArray): ShortArray {
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val v = if (samples[i].isFinite()) samples[i].coerceIn(-1f, 1f) else 0f
            out[i] = (v * Short.MAX_VALUE).roundToInt()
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
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)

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
