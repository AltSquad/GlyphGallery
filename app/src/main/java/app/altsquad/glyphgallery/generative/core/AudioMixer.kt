package app.altsquad.glyphgallery.generative.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Pure-Kotlin PCM mixer for instant preview and lossless WAV serialization.
 *
 * Applies:
 * - balanced trigger gain (`normalizedVolume`, calibrated to `0.8..1.0`),
 * - subtle 3-tap stereo-like mono delay/reverb send so 100 ms triggers glue into one cohesive texture,
 * - peak normalization + soft `tanh` limiter so output never clips beyond `[-1f, 1f]`.
 */
object AudioMixer {

    private val DELAY_TAPS_MS = intArrayOf(115, 215, 340)
    private val DELAY_GAINS = floatArrayOf(0.14f, 0.09f, 0.055f)
    private const val DELAY_TAIL_EXTRA_MS = 380

    fun mix(
        triggers: List<TriggerFrame>,
        sampleRate: Int = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE,
        minDurationMs: Int = 1010,
        padShortToMinDuration: Boolean = true,
        applyReverbTail: Boolean = true,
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
        if (applyReverbTail && maxEndSample > 0) {
            maxEndSample += ((DELAY_TAIL_EXTRA_MS.toLong() * sampleRate) / 1000L).toInt()
        }

        val lastTimestampMs = triggers.last().timestampMs
        val targetLength = if (padShortToMinDuration && lastTimestampMs <= FFmpegCommandBuilder.SHORT_TRACK_THRESHOLD_MS) {
            maxOf(maxEndSample, ((minDurationMs.toLong() * sampleRate) / 1000L).toInt())
        } else {
            maxEndSample
        }
        if (targetLength <= 0) return FloatArray(0)

        val dryBuffer = FloatArray(targetLength)
        for (trigger in triggers) {
            val sample = sampleProvider(trigger.character.uppercaseChar()) ?: continue
            val gain = trigger.normalizedVolume.toFloat().coerceIn(0f, 1.5f)
            val start = ((trigger.timestampMs.toLong() * sampleRate) / 1000L).toInt().coerceAtLeast(0)
            for (i in sample.indices) {
                val dst = start + i
                if (dst >= dryBuffer.size) break
                dryBuffer[dst] += sample[i] * gain
            }
        }

        val mixBuffer = if (applyReverbTail) applySubtleDelayReverb(dryBuffer, sampleRate) else dryBuffer

        // Peak normalization + soft limiter (tanh) so output stays punchy and never clips.
        var peak = 0f
        for (v in mixBuffer) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        val drive = when {
            peak < 0.0001f -> 1.0f
            peak > 0.98f -> 0.92f / peak
            peak < 0.65f -> (0.86f / peak).coerceAtMost(2.8f)
            else -> 1.0f
        }
        for (i in mixBuffer.indices) {
            mixBuffer[i] = tanh((mixBuffer[i] * drive).toDouble()).toFloat().coerceIn(-1f, 1f)
        }
        return mixBuffer
    }

    /**
     * 3-line damped delay/reverb send with light feedback (~0.24) to soften 100 ms trigger transitions.
     */
    private fun applySubtleDelayReverb(dry: FloatArray, sampleRate: Int): FloatArray {
        val out = dry.copyOf()
        val line1 = FloatArray(((DELAY_TAPS_MS[0].toLong() * sampleRate) / 1000L).toInt().coerceAtLeast(1))
        val line2 = FloatArray(((DELAY_TAPS_MS[1].toLong() * sampleRate) / 1000L).toInt().coerceAtLeast(1))
        val line3 = FloatArray(((DELAY_TAPS_MS[2].toLong() * sampleRate) / 1000L).toInt().coerceAtLeast(1))
        var idx1 = 0
        var idx2 = 0
        var idx3 = 0
        var damp1 = 0f
        var damp2 = 0f
        var damp3 = 0f

        for (i in dry.indices) {
            val x = dry[i]
            val d1 = line1[idx1]
            val d2 = line2[idx2]
            val d3 = line3[idx3]

            // One-pole low-pass damping inside feedback path for warm tail.
            damp1 += 0.35f * (d1 - damp1)
            damp2 += 0.30f * (d2 - damp2)
            damp3 += 0.25f * (d3 - damp3)

            line1[idx1] = x + damp1 * 0.22f
            line2[idx2] = x + damp2 * 0.20f + damp1 * 0.08f
            line3[idx3] = x + damp3 * 0.18f + damp2 * 0.06f

            out[i] = x + d1 * DELAY_GAINS[0] + d2 * DELAY_GAINS[1] + d3 * DELAY_GAINS[2]

            idx1 = if (idx1 + 1 >= line1.size) 0 else idx1 + 1
            idx2 = if (idx2 + 1 >= line2.size) 0 else idx2 + 1
            idx3 = if (idx3 + 1 >= line3.size) 0 else idx3 + 1
        }
        return out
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
