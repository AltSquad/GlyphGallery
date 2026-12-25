package app.altsquad.glyphgallery.generative.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Clean-room procedural synthesizer for all 36 Base36 keys (`'0'..'9'`, `'A'..'Z'`),
 * mono 48 kHz, every sample peak-normalized to `0.90..1.00`.
 *
 * Profile `engineId = 2` ("diode" — ultra-dry digital ticks + pure glassy high pips):
 * - Every sample's effective duration (-24 dB) is strictly <= 80 ms.
 * - 17 keys (`0..9, C, D, E, F, N, R, T`): ultra-short dry micro-clicks/ticks (0.5..5 ms body,
 *   high crest factor 15..40, 1.4..10 kHz), with 8 paired recipes + 2 DC-asymmetric ~7 kHz clicks.
 * - 14 keys (`A, B, G, H, I, J, K, L, M, O, P, Q, U, X`): ultra-clean glassy sine pips (550..4600 Hz,
 *   flat pitch, no vibrato/noise, 4..50 ms body, `K`/`X` extended to 58..72 ms).
 * - 5 keys (`S, V, W, Y, Z`): contrasting short hits/sweeps (low tom, dull knocks, crisp HF impulse).
 *
 * Profile `engineId = 1` ("chemical" — fast liquid FM blips, soft attacks & bi-directional sweeps):
 * - Effective duration (-24 dB): main mass 15..85 ms, 6 longer accents 95..135 ms.
 * - Rounded soft attacks 6..11 ms on most keys; 6 keys with noticeable swell 22..60 ms.
 * - Body crest factor 4..9 (4 sparkly crystalline highs at crest 11..35).
 * - Wide spectrum 235 Hz..~11 kHz: 8 warm upward-bending low bubbles, 14 mid FM blips,
 *   7 airy/sparkly highs, 7 fast bi-directional sweeps.
 */
object ProceduralSampleSynth {

    const val DEFAULT_SAMPLE_RATE = 48_000
    private const val TARGET_PEAK = 0.94f
    private const val TWO_PI = 2.0 * PI

    // Diode key partitions (17 + 14 + 5 = 36).
    val DIODE_TICK_KEYS: Set<Char> = setOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
        'C', 'D', 'E', 'F', 'N', 'R', 'T'
    )
    val DIODE_PIP_KEYS: Set<Char> = setOf(
        'A', 'B', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'O', 'P', 'Q', 'U', 'X'
    )
    val DIODE_HIT_KEYS: Set<Char> = setOf('S', 'V', 'W', 'Y', 'Z')

    // Chemical swell keys (6 keys with attack >= 22 ms).
    val CHEMICAL_SWELL_KEYS: Set<Char> = setOf('3', '6', 'B', 'G', 'K', 'Q')

    // Chemical sparkly high-crest keys (4 keys targeting crest 11..35).
    val CHEMICAL_SPARKLE_KEYS: Set<Char> = setOf('N', 'P', 'R', 'S')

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
        val safeKey = if (upper in SeedGenerator.BASE36) upper else '0'
        val raw = if (engineId == GlyphGenerationDefaults.ENGINE_SHARP) {
            synthesizeDiode(safeKey, sampleRate)
        } else {
            synthesizeChemical(safeKey, sampleRate)
        }
        return peakNormalize(raw, TARGET_PEAK)
    }

    // -------------------------------------------------------------------------
    // engineId = 2 ("diode"): ultra-dry micro-clicks + glassy sine pips + hits
    // -------------------------------------------------------------------------

    private fun synthesizeDiode(key: Char, sampleRate: Int): FloatArray = when (key) {
        // 17 ticks: 8 paired recipes (16 keys) + 1 solo woody tick ('T').
        // DC-asymmetric ~7 kHz crisp click on '0' and '1'.
        '0', '1' -> diodeTick(freqHz = 7000.0, decayMs = 0.50, clipMs = 68.0, noiseMix = 0.12, dcAsymmetric = true, seed = 10L, sr = sampleRate)
        '2', '3' -> diodeTick(freqHz = 1900.0, decayMs = 0.65, clipMs = 74.0, noiseMix = 0.08, dcAsymmetric = false, seed = 20L, sr = sampleRate)
        '4', '5' -> diodeTick(freqHz = 3400.0, decayMs = 0.70, clipMs = 76.0, noiseMix = 0.15, dcAsymmetric = false, seed = 30L, sr = sampleRate)
        '6', '7' -> diodeBandpassTick(centerHz = 5200.0, decayMs = 0.95, clipMs = 82.0, seed = 40L, sr = sampleRate)
        '8', '9' -> diodeTick(freqHz = 2600.0, decayMs = 0.45, clipMs = 66.0, noiseMix = 0.18, dcAsymmetric = false, seed = 50L, sr = sampleRate)
        'C', 'D' -> diodeTick(freqHz = 4100.0, decayMs = 0.80, clipMs = 78.0, noiseMix = 0.10, dcAsymmetric = false, seed = 60L, sr = sampleRate)
        'E', 'F' -> diodeBandpassTick(centerHz = 6300.0, decayMs = 1.05, clipMs = 84.0, seed = 70L, sr = sampleRate)
        'N', 'R' -> diodeTick(freqHz = 8400.0, decayMs = 0.55, clipMs = 72.0, noiseMix = 0.22, dcAsymmetric = false, seed = 80L, sr = sampleRate)
        'T' -> diodeTick(freqHz = 1550.0, decayMs = 1.25, clipMs = 96.0, noiseMix = 0.06, dcAsymmetric = false, seed = 90L, sr = sampleRate)

        // 14 pure glassy sine pips (flat pitch, zero vibrato/noise, 550..4600 Hz).
        'A' -> diodeSinePip(freqHz = 555.0, effMs = 22.0, attackMs = 2.0, sr = sampleRate)
        'B' -> diodeSinePip(freqHz = 590.0, effMs = 16.0, attackMs = 1.4, sr = sampleRate)
        'G' -> diodeSinePip(freqHz = 850.0, effMs = 28.0, attackMs = 2.2, sr = sampleRate)
        'H' -> diodeSinePip(freqHz = 950.0, effMs = 12.0, attackMs = 1.0, sr = sampleRate)
        'I' -> diodeSinePip(freqHz = 1105.0, effMs = 36.0, attackMs = 3.0, sr = sampleRate)
        'J' -> diodeSinePip(freqHz = 1430.0, effMs = 18.0, attackMs = 1.5, sr = sampleRate)
        'K' -> diodeSinePip(freqHz = 1600.0, effMs = 66.0, attackMs = 4.5, sr = sampleRate)
        'L' -> diodeSinePip(freqHz = 1940.0, effMs = 14.0, attackMs = 1.1, sr = sampleRate)
        'M' -> diodeSinePip(freqHz = 2160.0, effMs = 26.0, attackMs = 2.0, sr = sampleRate)
        'O' -> diodeSinePip(freqHz = 2730.0, effMs = 10.0, attackMs = 0.9, sr = sampleRate)
        'P' -> diodeSinePip(freqHz = 3280.0, effMs = 24.0, attackMs = 1.6, sr = sampleRate)
        'Q' -> diodeSinePip(freqHz = 4600.0, effMs = 8.0, attackMs = 0.7, sr = sampleRate)
        'U' -> diodeSinePip(freqHz = 1760.0, effMs = 42.0, attackMs = 3.2, sr = sampleRate)
        'X' -> diodeSinePip(freqHz = 2210.0, effMs = 60.0, attackMs = 4.0, sr = sampleRate)

        // 5 contrasting short hits / sweeps.
        'S' -> diodeSweepHit(startHz = 280.0, endHz = 80.0, effMs = 38.0, attackMs = 0.6, noiseMix = 0.08, seed = 101L, sr = sampleRate)
        'V' -> diodeSweepHit(startHz = 600.0, endHz = 450.0, effMs = 7.0, attackMs = 0.4, noiseMix = 0.14, seed = 102L, sr = sampleRate)
        'W' -> diodeSweepHit(startHz = 820.0, endHz = 330.0, effMs = 9.5, attackMs = 0.4, noiseMix = 0.12, seed = 103L, sr = sampleRate)
        'Y' -> diodeSweepHit(startHz = 5500.0, endHz = 5200.0, effMs = 24.0, attackMs = 0.5, noiseMix = 0.28, seed = 104L, sr = sampleRate)
        else -> diodeSweepHit(startHz = 3900.0, endHz = 3500.0, effMs = 16.0, attackMs = 0.5, noiseMix = 0.20, seed = 105L, sr = sampleRate)
    }

    private fun diodeTick(
        freqHz: Double,
        decayMs: Double,
        clipMs: Double,
        noiseMix: Double,
        dcAsymmetric: Boolean,
        seed: Long,
        sr: Int
    ): FloatArray {
        val totalSamples = (clipMs * sr / 1000.0).roundToInt().coerceAtLeast(16)
        val out = FloatArray(totalSamples)
        val prng = DeterministicPrng(seed * 0x9E3779B97F4A7C15UL.toLong())
        val tau = decayMs / 1000.0
        var lastNoise = 0.0
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sr.toDouble()
            val env = exp(-t / tau)
            val atk = if (t < 0.00014) t / 0.00014 else 1.0
            val rawNoise = prng.nextDouble() * 2.0 - 1.0
            val hpNoise = rawNoise - lastNoise * 0.78
            lastNoise = rawNoise
            val body = if (dcAsymmetric) {
                // Sharp unipolar DC-asymmetric ~7 kHz click transient + short resonant ring.
                exp(-t / 0.00038) * 0.85 + sin(TWO_PI * freqHz * t) * 0.45
            } else {
                sin(TWO_PI * freqHz * t) * (1.0 - noiseMix) + hpNoise * noiseMix
            }
            val tail = if (i > totalSamples - 48) (totalSamples - i) / 48.0 else 1.0
            out[i] = (body * env * atk * tail).toFloat()
        }
        return out
    }

    private fun diodeBandpassTick(
        centerHz: Double,
        decayMs: Double,
        clipMs: Double,
        seed: Long,
        sr: Int
    ): FloatArray {
        val totalSamples = (clipMs * sr / 1000.0).roundToInt().coerceAtLeast(16)
        val out = FloatArray(totalSamples)
        val prng = DeterministicPrng(seed * 0xBF58476D1CE4E5B9UL.toLong())
        val tau = decayMs / 1000.0
        // Simple 2-pole resonant resonator driven by a sharp noise impulse.
        val omega = TWO_PI * centerHz / sr.toDouble()
        val r = 0.88
        val a1 = -2.0 * r * cos(omega)
        val a2 = r * r
        var y1 = 0.0
        var y2 = 0.0
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sr.toDouble()
            val excite = if (i < 10) (prng.nextDouble() * 2.0 - 1.0) * (1.0 - i / 10.0) else 0.0
            val y = excite - a1 * y1 - a2 * y2
            y2 = y1
            y1 = y
            val env = exp(-t / tau)
            val tail = if (i > totalSamples - 48) (totalSamples - i) / 48.0 else 1.0
            out[i] = (y * env * tail).toFloat()
        }
        return out
    }

    private fun diodeSinePip(
        freqHz: Double,
        effMs: Double,
        attackMs: Double,
        sr: Int
    ): FloatArray {
        // -24 dB exponential decay occurs at ~2.763 * tau.
        val atkSec = attackMs / 1000.0
        val tau = ((effMs - attackMs * 0.5).coerceAtLeast(2.0) / 1000.0) / 2.763
        val totalMs = (effMs * 1.32 + 4.0).coerceAtMost(79.0)
        val totalSamples = (totalMs * sr / 1000.0).roundToInt().coerceAtLeast(16)
        val out = FloatArray(totalSamples)
        val releaseSamples = minOf(totalSamples / 5, (0.0025 * sr).roundToInt()).coerceAtLeast(12)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sr.toDouble()
            val atk = if (t < atkSec) 0.5 * (1.0 - cos(PI * t / atkSec)) else 1.0
            val dec = if (t < atkSec) 1.0 else exp(-(t - atkSec) / tau)
            val rel = if (i > totalSamples - releaseSamples) {
                (totalSamples - i).toDouble() / releaseSamples.toDouble()
            } else 1.0
            out[i] = (sin(TWO_PI * freqHz * t) * atk * dec * rel).toFloat()
        }
        return out
    }

    private fun diodeSweepHit(
        startHz: Double,
        endHz: Double,
        effMs: Double,
        attackMs: Double,
        noiseMix: Double,
        seed: Long,
        sr: Int
    ): FloatArray {
        val atkSec = attackMs / 1000.0
        val tau = (effMs / 1000.0) / 2.763
        val totalMs = (effMs * 1.35 + 4.0).coerceAtMost(76.0)
        val totalSamples = (totalMs * sr / 1000.0).roundToInt().coerceAtLeast(16)
        val out = FloatArray(totalSamples)
        val prng = DeterministicPrng(seed * 0x94D049BB133111EBUL.toLong())
        var phase = 0.0
        var lastNoise = 0.0
        val releaseSamples = minOf(totalSamples / 5, (0.003 * sr).roundToInt()).coerceAtLeast(12)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sr.toDouble()
            val u = (t / (effMs / 1000.0)).coerceIn(0.0, 1.0)
            val freq = startHz + (endHz - startHz) * u.pow(0.55)
            val atk = if (t < atkSec) t / atkSec else 1.0
            val dec = exp(-t / tau)
            val rel = if (i > totalSamples - releaseSamples) {
                (totalSamples - i).toDouble() / releaseSamples.toDouble()
            } else 1.0
            val rawNoise = prng.nextDouble() * 2.0 - 1.0
            val hpNoise = (rawNoise - lastNoise * 0.65) * exp(-t / (tau * 0.55))
            lastNoise = rawNoise
            val sig = sin(phase) * (1.0 - noiseMix) + hpNoise * noiseMix
            out[i] = (sig * atk * dec * rel).toFloat()
            phase += TWO_PI * freq / sr.toDouble()
        }
        return out
    }

    // -------------------------------------------------------------------------
    // engineId = 1 ("chemical"): liquid FM blips, soft swells & wide sweeps
    // -------------------------------------------------------------------------

    private fun synthesizeChemical(key: Char, sampleRate: Int): FloatArray = when (key) {
        // 8 warm low bubbles (235..550 Hz, upward pitch bend +25%..+120%).
        '0' -> chemBlip(235.0, 380.0, 56.0, 8.0, fmRatio = 2.0, fmDepth = 0.14, sat = 1.15, sr = sampleRate)
        '1' -> chemBlip(270.0, 490.0, 46.0, 9.0, fmRatio = 2.0, fmDepth = 0.18, sat = 1.10, sr = sampleRate)
        '2' -> chemBlip(310.0, 590.0, 70.0, 10.0, fmRatio = 1.5, fmDepth = 0.22, sat = 1.18, sr = sampleRate)
        '3' -> chemBlip(345.0, 450.0, 108.0, 34.0, fmRatio = 2.0, fmDepth = 0.12, sat = 1.08, sr = sampleRate) // swell accent
        '4' -> chemBlip(390.0, 660.0, 42.0, 7.5, fmRatio = 2.0, fmDepth = 0.16, sat = 1.12, sr = sampleRate)
        '5' -> chemBlip(435.0, 860.0, 62.0, 8.5, fmRatio = 1.5, fmDepth = 0.20, sat = 1.14, sr = sampleRate)
        '6' -> chemBlip(480.0, 640.0, 118.0, 38.0, fmRatio = 2.0, fmDepth = 0.15, sat = 1.10, sr = sampleRate) // swell accent
        '7' -> chemBlip(540.0, 920.0, 50.0, 7.5, fmRatio = 2.0, fmDepth = 0.18, sat = 1.10, sr = sampleRate)

        // 14 mid FM / sine blips (670..2800 Hz, moderate FM, glides +-15..45%, 3 swells).
        '8' -> chemBlip(670.0, 670.0, 54.0, 8.0, fmRatio = 2.0, fmDepth = 0.42, sat = 1.05, sr = sampleRate)
        '9' -> chemBlip(780.0, 980.0, 44.0, 7.0, fmRatio = 1.5, fmDepth = 0.50, sat = 1.05, sr = sampleRate)
        'A' -> chemBlip(910.0, 700.0, 66.0, 9.0, fmRatio = 2.5, fmDepth = 0.46, sat = 1.05, sr = sampleRate)
        'B' -> chemBlip(1040.0, 1040.0, 106.0, 36.0, fmRatio = 2.0, fmDepth = 0.26, sat = 1.00, sr = sampleRate) // swell accent
        'C' -> chemBlip(1180.0, 1520.0, 46.0, 7.0, fmRatio = 3.0, fmDepth = 0.52, sat = 1.02, sr = sampleRate)
        'D' -> chemBlip(1320.0, 990.0, 56.0, 9.0, fmRatio = 1.5, fmDepth = 0.48, sat = 1.04, sr = sampleRate)
        'E' -> chemBlip(1480.0, 1480.0, 36.0, 6.5, fmRatio = 2.0, fmDepth = 0.58, sat = 1.00, sr = sampleRate)
        'F' -> chemBlip(1650.0, 2150.0, 60.0, 8.0, fmRatio = 2.0, fmDepth = 0.40, sat = 1.00, sr = sampleRate)
        'G' -> chemBlip(1820.0, 1410.0, 120.0, 44.0, fmRatio = 1.5, fmDepth = 0.30, sat = 1.00, sr = sampleRate) // swell accent
        'H' -> chemBlip(1990.0, 1990.0, 40.0, 7.0, fmRatio = 3.0, fmDepth = 0.44, sat = 1.00, sr = sampleRate)
        'I' -> chemBlip(2160.0, 2760.0, 52.0, 8.0, fmRatio = 2.0, fmDepth = 0.36, sat = 1.00, sr = sampleRate)
        'J' -> chemBlip(2340.0, 1850.0, 74.0, 10.0, fmRatio = 2.5, fmDepth = 0.42, sat = 1.00, sr = sampleRate)
        'K' -> chemBlip(2560.0, 2560.0, 118.0, 46.0, fmRatio = 2.0, fmDepth = 0.24, sat = 1.00, sr = sampleRate) // swell accent
        'L' -> chemBlip(2780.0, 2200.0, 48.0, 8.0, fmRatio = 1.5, fmDepth = 0.45, sat = 1.00, sr = sampleRate)

        // 7 crystalline / airy highs (3.8..11 kHz), 4 sparkly high-crest keys ('N','P','R','S').
        'M' -> chemBlip(3850.0, 3850.0, 38.0, 7.0, fmRatio = 2.0, fmDepth = 0.35, sat = 1.00, sr = sampleRate)
        'N' -> chemSparkleBurst(centerHz = 4650.0, decayMs = 6.2, clipMs = 240.0, seed = 201L, sr = sampleRate)
        'O' -> chemBlip(5600.0, 5600.0, 48.0, 8.0, fmRatio = 2.0, fmDepth = 0.28, sat = 1.00, sr = sampleRate)
        'P' -> chemSparkleBurst(centerHz = 6800.0, decayMs = 5.8, clipMs = 235.0, seed = 202L, sr = sampleRate)
        'Q' -> chemBlip(8100.0, 8100.0, 102.0, 32.0, fmRatio = 1.5, fmDepth = 0.18, sat = 1.00, sr = sampleRate) // swell accent
        'R' -> chemSparkleBurst(centerHz = 9500.0, decayMs = 5.5, clipMs = 230.0, seed = 203L, sr = sampleRate)
        'S' -> chemSparkleBurst(centerHz = 10800.0, decayMs = 6.8, clipMs = 250.0, seed = 204L, sr = sampleRate)

        // 7 fast expressive bi-directional pitch / FM sweeps.
        'T' -> chemBlip(1050.0, 5000.0, 48.0, 7.0, fmRatio = 2.0, fmDepth = 0.45, sat = 1.00, sr = sampleRate)
        'U' -> chemBlip(1170.0, 7900.0, 56.0, 8.0, fmRatio = 1.5, fmDepth = 0.50, sat = 1.00, sr = sampleRate)
        'V' -> chemBlip(4500.0, 10500.0, 42.0, 7.0, fmRatio = 2.0, fmDepth = 0.35, sat = 1.00, sr = sampleRate)
        'W' -> chemBlip(5100.0, 1160.0, 64.0, 8.5, fmRatio = 2.0, fmDepth = 0.48, sat = 1.00, sr = sampleRate)
        'X' -> chemBlip(8600.0, 3100.0, 52.0, 8.0, fmRatio = 1.5, fmDepth = 0.42, sat = 1.00, sr = sampleRate)
        'Y' -> chemBlip(3500.0, 6150.0, 46.0, 7.0, fmRatio = 2.0, fmDepth = 0.38, sat = 1.00, sr = sampleRate)
        else -> chemBlip(2900.0, 780.0, 68.0, 9.0, fmRatio = 2.0, fmDepth = 0.50, sat = 1.04, sr = sampleRate)
    }

    private fun chemBlip(
        startHz: Double,
        endHz: Double,
        effMs: Double,
        attackMs: Double,
        fmRatio: Double,
        fmDepth: Double,
        sat: Double,
        sr: Int
    ): FloatArray {
        val isSwell = attackMs >= 20.0
        val atkSec = attackMs / 1000.0
        val bodyAfterAtkSec = ((effMs - attackMs * 0.55).coerceAtLeast(8.0)) / 1000.0
        val tau = bodyAfterAtkSec / 2.763
        // Extra quiet tail so body crest sits naturally in 4..9 instead of flat sine (~2.5).
        val totalMs = (effMs * 2.55 + 18.0).coerceAtMost(320.0)
        val totalSamples = (totalMs * sr / 1000.0).roundToInt().coerceAtLeast(32)
        val out = FloatArray(totalSamples)

        val sweepDuration = (effMs / 1000.0).coerceAtLeast(0.015)
        var phase = 0.0
        var modPhase = 0.0
        val releaseSamples = minOf(totalSamples / 5, (0.008 * sr).roundToInt()).coerceAtLeast(16)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sr.toDouble()
            val u = (t / sweepDuration).coerceIn(0.0, 1.0)
            val instFreq = startHz + (endHz - startHz) * (u * u * (3.0 - 2.0 * u))

            val atk = if (t < atkSec) {
                val p = (t / atkSec).coerceIn(0.0, 1.0)
                if (isSwell) p.pow(1.45) else 0.5 * (1.0 - cos(PI * p))
            } else {
                1.0
            }
            val dec = if (t < atkSec) 1.0 else exp(-(t - atkSec) / tau)
            val rel = if (i > totalSamples - releaseSamples) {
                (totalSamples - i).toDouble() / releaseSamples.toDouble()
            } else 1.0

            val mod = sin(modPhase) * fmDepth * exp(-t / (tau * 1.4))
            val raw = sin(phase + mod)
            val shaped = if (sat > 1.01) tanh(raw * sat) else raw
            out[i] = (shaped * atk * dec * rel).toFloat()

            phase += TWO_PI * instFreq / sr.toDouble()
            modPhase += TWO_PI * instFreq * fmRatio / sr.toDouble()
        }
        return out
    }

    private fun chemSparkleBurst(
        centerHz: Double,
        decayMs: Double,
        clipMs: Double,
        seed: Long,
        sr: Int
    ): FloatArray {
        val totalSamples = (clipMs * sr / 1000.0).roundToInt().coerceAtLeast(32)
        val out = FloatArray(totalSamples)
        val prng = DeterministicPrng(seed * 0x517CC1B727220A95UL.toLong())
        val tau = decayMs / 1000.0
        val omega = TWO_PI * centerHz / sr.toDouble()
        val r = 0.90
        val a1 = -2.0 * r * cos(omega)
        val a2 = r * r
        var y1 = 0.0
        var y2 = 0.0
        val atkSec = 0.0012

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sr.toDouble()
            val excite = if (t < 0.002) (prng.nextDouble() * 2.0 - 1.0) * exp(-t / 0.0007) else 0.0
            val y = excite - a1 * y1 - a2 * y2
            y2 = y1
            y1 = y
            val ping = sin(TWO_PI * centerHz * t) * 0.45 * exp(-t / (tau * 1.6))
            val atk = if (t < atkSec) t / atkSec else 1.0
            val env = exp(-t / tau)
            val rel = if (i > totalSamples - 64) (totalSamples - i) / 64.0 else 1.0
            out[i] = ((y * 0.75 + ping) * atk * env * rel).toFloat()
        }
        return out
    }

    private fun peakNormalize(samples: FloatArray, targetPeak: Float): FloatArray {
        var peak = 0f
        for (v in samples) {
            val a = if (v.isFinite()) abs(v) else 0f
            if (a > peak) peak = a
        }
        if (peak < 1e-6f) return samples
        val scale = targetPeak / peak
        for (i in samples.indices) {
            samples[i] = (samples[i] * scale).coerceIn(-1f, 1f)
        }
        return samples
    }
}
