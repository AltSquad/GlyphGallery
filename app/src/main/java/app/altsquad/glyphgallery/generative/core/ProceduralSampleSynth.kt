package app.altsquad.glyphgallery.generative.core

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Clean-room procedural synthesizer producing 36 harmonically cohesive Base36 mono PCM samples
 * (`'0'..'9'`, `'A'..'Z'`) without external assets.
 *
 * Uses a modal pentatonic / quartal tuning so arbitrary 7-character seed cycles never clash.
 *
 * - `engineId == 1` ("chemical"): NO ultra-short clicks. All 36 samples span 220..750 ms
 *   (~1 : 3.4 ratio) — soft plucks, glassy/metallic FM chimes, and muted evolving textures
 *   with smooth attacks and exponential tails.
 * - `engineId == 2` ("diode"): heterogeneous high-contrast kit:
 *   - 7 keys (`D, E, F, N, R, S, T`): ultra-short dry micro-clicks/ticks (30..120 ms)
 *   - 2 keys (`K, X`): longer resonant tails (450..600 ms)
 *   - remaining 27 keys: tight synthetic impulses/pings (180..320 ms)
 */
object ProceduralSampleSynth {

    const val DEFAULT_SAMPLE_RATE = 48_000

    val DIODE_SHORT_KEYS: Set<Char> = setOf('D', 'E', 'F', 'N', 'R', 'S', 'T')
    val DIODE_LONG_KEYS: Set<Char> = setOf('K', 'X')

    // D minor pentatonic / quartal voicing across octaves for musical 7-char loops.
    private val MODAL_INTERVALS_SEMITONES = intArrayOf(0, 3, 5, 7, 10, 12, 15, 17, 19, 22, 24, 27)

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
            synthesizeDiode(upper, index, sampleRate)
        } else {
            synthesizeChemical(index, sampleRate)
        }
    }

    private fun synthesizeChemical(index: Int, sampleRate: Int): FloatArray {
        val rootHz = 293.66 // D4 modal root
        val octaveShift = (index / 12) * 12
        val semi = MODAL_INTERVALS_SEMITONES[index % MODAL_INTERVALS_SEMITONES.size] + (octaveShift % 24)
        val baseFreq = rootHz * 2.0.pow((semi - 12) / 12.0) // warm D3..F5 range

        // Span 220..750 ms smoothly (~1 : 3.4 ratio, zero ultra-short clicks).
        val normIdx = index.toDouble() / 35.0
        val durationSec = 0.22 + ((normIdx * 0.65 + (index % 5) * 0.0875).coerceIn(0.0, 1.0)) * 0.53
        val totalSamples = (durationSec * sampleRate).roundToInt().coerceAtLeast(1)
        val out = FloatArray(totalSamples)

        // Smooth attack (10..28 ms) and gentle exponential tail matched to duration.
        val attackSec = 0.010 + (index % 4) * 0.006
        val decayRate = (3.4 / durationSec).coerceIn(4.2, 14.5)
        val timbre = index % 3 // 0 = soft pluck, 1 = glassy FM chime, 2 = muted texture
        val fmRatio = when (timbre) {
            1 -> if (index % 2 == 0) 2.0 else 3.0 // glassy / bell harmonic
            2 -> 1.5 // warm quartal fifth texture
            else -> 2.0
        }
        val fmDepth = when (timbre) {
            1 -> 0.55 + (index % 4) * 0.14
            2 -> 0.22 + (index % 3) * 0.08
            else -> 0.36
        }

        val twoPi = 2.0 * PI
        var phase = 0.0
        var modPhase = 0.0
        var lpState = 0.0
        val fadeOutSamples = minOf(totalSamples / 5, (0.018 * sampleRate).roundToInt()).coerceAtLeast(16)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate.toDouble()
            val attack = if (t < attackSec) 0.5 * (1.0 - kotlin.math.cos(PI * t / attackSec)) else 1.0
            val env = attack * exp(-t * decayRate)
            val tailFade = if (i > totalSamples - fadeOutSamples) {
                (totalSamples - i).toDouble() / fadeOutSamples.toDouble()
            } else 1.0

            val mod = sin(modPhase) * fmDepth * exp(-t * (decayRate * 1.9))
            val raw = when (timbre) {
                0 -> sin(phase + mod) * 0.80 + sin(phase * 2.0) * 0.16 * exp(-t * 9.0)
                1 -> sin(phase + mod) * 0.65 + sin(phase * fmRatio) * 0.28 * exp(-t * (decayRate * 1.4))
                else -> sin(phase + mod) * 0.68 + sin(phase * 0.5) * 0.26 * exp(-t * (decayRate * 0.7))
            }

            // Gentle one-pole smoothing for muted velvet texture.
            val alpha = if (timbre == 2) 0.16 else 0.42
            lpState += alpha * (raw - lpState)
            out[i] = (tanh(lpState * 0.95) * env * tailFade * 0.84).toFloat()

            phase += twoPi * baseFreq / sampleRate
            modPhase += twoPi * baseFreq * fmRatio / sampleRate
        }
        return out
    }

    private fun synthesizeDiode(key: Char, index: Int, sampleRate: Int): FloatArray {
        val prng = DeterministicPrng((index + 1).toLong() * 0x517CC1B727220A95L)
        val rootHz = 293.66 // Same D modal center for harmonic consistency
        val semi = MODAL_INTERVALS_SEMITONES[index % MODAL_INTERVALS_SEMITONES.size]
        val baseFreq = rootHz * 2.0.pow(semi / 12.0) // bright D4..F6 range
        val twoPi = 2.0 * PI

        return when (key) {
            in DIODE_SHORT_KEYS -> {
                // 7 ultra-short dry micro-clicks / ticks: 30..120 ms
                val sortedShort = DIODE_SHORT_KEYS.sorted()
                val slot = sortedShort.indexOf(key).coerceAtLeast(0)
                val durationSec = 0.032 + (slot / 6.0) * 0.086 // 32..118 ms
                val totalSamples = (durationSec * sampleRate).roundToInt().coerceAtLeast(1)
                val out = FloatArray(totalSamples)
                val clickDecay = (4.8 / durationSec).coerceIn(45.0, 170.0)
                val bodyFreq = baseFreq * (1.8 + (slot % 3) * 0.35)
                var phase = 0.0
                var lastNoise = 0.0
                val tailLen = minOf(totalSamples / 4, 96).coerceAtLeast(8)

                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sampleRate.toDouble()
                    val attack = if (t < 0.0005) t / 0.0005 else 1.0
                    val tailFade = if (i > totalSamples - tailLen) {
                        (totalSamples - i).toDouble() / tailLen.toDouble()
                    } else 1.0
                    val noise = prng.nextDouble() * 2.0 - 1.0
                    val hpClick = (noise - lastNoise * 0.72) * exp(-t * clickDecay * 1.45) * 0.65
                    lastNoise = noise
                    val tick = sin(phase) * exp(-t * clickDecay) * 0.62
                    out[i] = (tanh((hpClick + tick) * 1.1) * attack * tailFade * 0.88).toFloat()
                    phase += twoPi * (bodyFreq + bodyFreq * 0.85 * exp(-t * 140.0)) / sampleRate
                }
                out
            }

            in DIODE_LONG_KEYS -> {
                // 2 longer resonant tails: 450..600 ms
                val durationSec = if (key == 'K') 0.47 else 0.58
                val totalSamples = (durationSec * sampleRate).roundToInt().coerceAtLeast(1)
                val out = FloatArray(totalSamples)
                val decayRate = 4.6 / durationSec
                var phase = 0.0
                var phaseFifth = 0.0
                val tailLen = minOf(totalSamples / 6, (0.025 * sampleRate).roundToInt()).coerceAtLeast(32)

                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sampleRate.toDouble()
                    val attack = if (t < 0.003) t / 0.003 else 1.0
                    val tailFade = if (i > totalSamples - tailLen) {
                        (totalSamples - i).toDouble() / tailLen.toDouble()
                    } else 1.0
                    val shimmer = 1.0 + 0.14 * sin(twoPi * 6.5 * t)
                    val tone = sin(phase) * 0.62 + sin(phaseFifth) * 0.28 * exp(-t * 5.2) +
                        sin(phase * 2.0) * 0.18 * exp(-t * 10.5)
                    val ping = sin(phase * 3.0) * exp(-t * 36.0) * 0.25
                    out[i] = (tanh((tone * shimmer + ping) * 0.95) * attack * exp(-t * decayRate) * tailFade * 0.86).toFloat()
                    phase += twoPi * baseFreq / sampleRate
                    phaseFifth += twoPi * baseFreq * 1.4983 / sampleRate // tempered fifth
                }
                out
            }

            else -> {
                // 27 focused synthetic impulses / pings: 180..320 ms
                val durationSec = 0.185 + ((index % 10) / 9.0) * 0.130 // 185..315 ms
                val totalSamples = (durationSec * sampleRate).roundToInt().coerceAtLeast(1)
                val out = FloatArray(totalSamples)
                val decayRate = 4.4 / durationSec
                val sweep = 1.35 + (index % 3) * 0.25
                var phase = 0.0
                var lastNoise = 0.0
                val tailLen = minOf(totalSamples / 5, (0.012 * sampleRate).roundToInt()).coerceAtLeast(16)

                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sampleRate.toDouble()
                    val attack = if (t < 0.0012) t / 0.0012 else 1.0
                    val tailFade = if (i > totalSamples - tailLen) {
                        (totalSamples - i).toDouble() / tailLen.toDouble()
                    } else 1.0
                    val instFreq = baseFreq + baseFreq * (sweep - 1.0) * exp(-t * 75.0)
                    val noise = prng.nextDouble() * 2.0 - 1.0
                    val transient = (noise - lastNoise * 0.65) * exp(-t * 165.0) * 0.28
                    lastNoise = noise
                    val ping = sin(phase) * 0.72 + sin(phase * 2.0) * 0.22 * exp(-t * 24.0)
                    out[i] = (tanh((ping + transient) * 1.02) * attack * exp(-t * decayRate) * tailFade * 0.85).toFloat()
                    phase += twoPi * instFreq / sampleRate
                }
                out
            }
        }
    }
}
