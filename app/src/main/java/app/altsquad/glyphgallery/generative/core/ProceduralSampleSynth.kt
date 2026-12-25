package app.altsquad.glyphgallery.generative.core

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Clean-room procedural synthesizer producing 36 distinct Base36 mono PCM fallback samples
 * (`'0'..'9'`, `'A'..'Z'`) for both engine profiles without any external audio assets.
 *
 * - `engineId == 1` (soft/chemical): mellow harmonic tones, warm plucks, resonant chimes.
 * - `engineId == 2` (sharp/diode): crisp clicks, percussive impulses, punchy diode blips.
 */
object ProceduralSampleSynth {

    const val DEFAULT_SAMPLE_RATE = 48_000

    private val SOFT_INTERVALS_SEMITONES = intArrayOf(0, 2, 4, 7, 9, 12, 14, 16, 19, 21, 24)
    private val SHARP_RATIOS = doubleArrayOf(1.0, 1.18, 1.33, 1.5, 1.78, 2.0, 2.37, 2.66, 3.0)

    fun synthesizeBank(
        engineId: Int,
        sampleRate: Int = DEFAULT_SAMPLE_RATE
    ): Map<Char, FloatArray> {
        val bank = LinkedHashMap<Char, FloatArray>(SeedGenerator.BASE36.length)
        for (ch in SeedGenerator.BASE36) {
            bank[ch] = synthesizeSample(ch, engineId, sampleRate)
        }
        return bank
    }

    fun synthesizeSample(
        key: Char,
        engineId: Int,
        sampleRate: Int = DEFAULT_SAMPLE_RATE
    ): FloatArray {
        val upper = key.uppercaseChar()
        val index = SeedGenerator.BASE36.indexOf(upper).let { if (it >= 0) it else 0 }
        return if (engineId == GlyphGenerationDefaults.ENGINE_SHARP) {
            synthesizeSharpDiode(index, sampleRate)
        } else {
            synthesizeSoftChemical(index, sampleRate)
        }
    }

    private fun synthesizeSoftChemical(index: Int, sampleRate: Int): FloatArray {
        val semi = SOFT_INTERVALS_SEMITONES[index % SOFT_INTERVALS_SEMITONES.size] + (index / SOFT_INTERVALS_SEMITONES.size) * 3
        val baseFreq = 261.63 * 2.0.pow(semi / 12.0) // C4 upward
        val durationSec = 0.16 + (index % 6) * 0.025
        val totalSamples = (durationSec * sampleRate).roundToInt().coerceAtLeast(1)
        val out = FloatArray(totalSamples)

        val attackSec = 0.006 + (index % 4) * 0.0025
        val decayRate = 8.0 + (index % 5) * 1.9
        val harmonicMix = 0.18 + (index % 7) * 0.045
        val shimmerRatio = 2.0 + (index % 3) * 0.5
        val fmDepth = 0.25 + (index % 4) * 0.18

        var phase = 0.0
        var phaseMod = 0.0
        val twoPi = 2.0 * PI

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate.toDouble()
            val attack = if (t < attackSec) t / attackSec else 1.0
            val env = attack * exp(-t * decayRate)
            val tailFade = if (i > totalSamples - 180) (totalSamples - i) / 180.0 else 1.0

            val mod = sin(phaseMod) * fmDepth * exp(-t * (decayRate * 1.7))
            val body = sin(phase + mod)
            val overtone = sin(phase * 2.0) * harmonicMix * exp(-t * 14.0)
            val chime = sin(phase * shimmerRatio) * (harmonicMix * 0.45) * exp(-t * 22.0)

            out[i] = (tanh((body + overtone + chime) * 0.92) * env * tailFade * 0.85).toFloat()

            phase += twoPi * baseFreq / sampleRate
            phaseMod += twoPi * baseFreq * (1.5 + (index % 2) * 0.5) / sampleRate
        }
        return out
    }

    private fun synthesizeSharpDiode(index: Int, sampleRate: Int): FloatArray {
        val prng = DeterministicPrng((index + 1).toLong() * 0x517CC1B727220A95L)
        val ratio = SHARP_RATIOS[index % SHARP_RATIOS.size]
        val octaveMul = 1.0 + (index / SHARP_RATIOS.size) * 0.45
        val baseFreq = 520.0 * ratio * octaveMul
        val durationSec = 0.055 + (index % 5) * 0.015
        val totalSamples = (durationSec * sampleRate).roundToInt().coerceAtLeast(1)
        val out = FloatArray(totalSamples)

        val clickDecay = 180.0 + (index % 6) * 45.0
        val toneDecay = 28.0 + (index % 5) * 7.5
        val sweepHz = baseFreq * (1.9 + (index % 3) * 0.45)
        val twoPi = 2.0 * PI
        var phase = 0.0
        var lastNoise = 0.0

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate.toDouble()
            // Instant sharp attack (< 0.4 ms)
            val attack = if (t < 0.0004) t / 0.0004 else 1.0
            val tailFade = if (i > totalSamples - 64) (totalSamples - i) / 64.0 else 1.0

            val instFreq = baseFreq + (sweepHz - baseFreq) * exp(-t * 90.0)
            val rawNoise = prng.nextDouble() * 2.0 - 1.0
            // High-passed click transient
            val click = (rawNoise - lastNoise * 0.65) * exp(-t * clickDecay) * 0.62
            lastNoise = rawNoise

            val pulse = sin(phase) + 0.35 * sin(phase * 3.0)
            val tone = pulse * exp(-t * toneDecay) * 0.72
            out[i] = (tanh((tone + click) * 1.15) * attack * tailFade * 0.90).toFloat()

            phase += twoPi * instFreq / sampleRate
        }
        return out
    }
}
