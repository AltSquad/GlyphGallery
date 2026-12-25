package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.audio.SampleBank
import app.altsquad.glyphgallery.generative.core.AudioMixer
import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GeneratorConfig
import app.altsquad.glyphgallery.generative.core.GlyphMatrixGenerator
import app.altsquad.glyphgallery.generative.core.GlyphRecipe
import app.altsquad.glyphgallery.generative.core.ProceduralSampleSynth
import app.altsquad.glyphgallery.generative.core.SeedGenerator
import app.altsquad.glyphgallery.generative.core.TriggerExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class GlyphRecipeAndSampleBankTest {

    @Test
    fun recipeJsonAndQueryRoundTripUnderCommaLocale() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            val recipe = GlyphRecipe(
                algoVersion = "v1",
                seed = "EDL8PZS",
                engineId = 2,
                mode = GenerationMode.NOTIFICATION,
                zoneCount = 169,
                frameCount = 22,
                density = 0.625f,
                leadInFrames = 3,
                fps = 60
            )
            val fromJson = GlyphRecipe.fromJson(recipe.toJson())
            assertEquals(recipe, fromJson)

            val query = recipe.toQueryString()
            assertTrue("Expected dot decimal in '$query'", query.contains("d=0.625"))
            val fromQuery = GlyphRecipe.fromQueryString(query)
            assertEquals(recipe, fromQuery)
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun diodeProfileMatchesDryTickAndShortPipAcousticConstraints() {
        val sr = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE
        val diode = ProceduralSampleSynth.synthesizeBank(engineId = 2, sampleRate = sr)
        assertEquals(36, diode.size)

        var shortHighCrestCount = 0
        for (key in SeedGenerator.BASE36) {
            val buf = diode.getValue(key)
            val peak = buf.maxOf { abs(it) }
            val effMs = effectiveDurationMs(buf, sr, thresholdDb = -24.0)
            val crest = crestFactor(buf)

            assertTrue("Diode '$key' must contain only finite samples", buf.all { it.isFinite() })
            assertTrue("Diode '$key' peak $peak must be in 0.90..1.00", peak in 0.90f..1.00f)
            assertTrue("Diode '$key' effectiveDuration=${effMs}ms must be <= 85 ms", effMs <= 85.0)
            if (effMs <= 6.0 && crest >= 12.0) {
                shortHighCrestCount++
            }
        }
        assertTrue(
            "Expected at least 12 diode samples with effDur <= 6 ms and crest >= 12, got $shortHighCrestCount",
            shortHighCrestCount >= 12
        )
        // Confirm rhythmic click reuse pairs (e.g. '0' and '1', '2' and '3').
        assertTrue(diode.getValue('0').contentEquals(diode.getValue('1')))
        assertTrue(diode.getValue('2').contentEquals(diode.getValue('3')))
    }

    @Test
    fun chemicalProfileMatchesDurationSwellAndWideSpectrumConstraints() {
        val sr = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE
        val chem = ProceduralSampleSynth.synthesizeBank(engineId = 1, sampleRate = sr)
        val diode = ProceduralSampleSynth.synthesizeBank(engineId = 2, sampleRate = sr)
        assertEquals(36, chem.size)

        var inBandCount = 0
        var swellCount = 0
        var minDomHz = Double.MAX_VALUE
        var maxDomHz = 0.0

        for (key in SeedGenerator.BASE36) {
            val buf = chem.getValue(key)
            val peak = buf.maxOf { abs(it) }
            val effMs = effectiveDurationMs(buf, sr, thresholdDb = -24.0)
            val atkMs = attackTimeMs(buf, sr)
            val domHz = dominantFrequencyHz(buf, sr)

            assertTrue("Chemical '$key' must contain only finite samples", buf.all { it.isFinite() })
            assertTrue("Chemical '$key' peak $peak must be in 0.90..1.00", peak in 0.90f..1.00f)
            assertFalse("Chemical and diode must differ for '$key'", buf.contentEquals(diode.getValue(key)))

            if (effMs in 12.0..140.0) inBandCount++
            if (atkMs >= 20.0) swellCount++
            if (domHz < minDomHz) minDomHz = domHz
            if (domHz > maxDomHz) maxDomHz = domHz
        }

        assertTrue(
            "Expected majority (>= 30/36) of chemical samples in 12..140 ms, got $inBandCount",
            inBandCount >= 30
        )
        assertTrue(
            "Expected >= 4 chemical swell samples with attack >= 20 ms, got $swellCount",
            swellCount >= 4
        )
        assertTrue("Expected chemical dominant frequency < 500 Hz, got $minDomHz Hz", minDomHz < 500.0)
        assertTrue("Expected chemical dominant frequency > 5000 Hz, got $maxDomHz Hz", maxDomHz > 5000.0)
    }

    @Test
    fun dryMix200FrameRingtoneHasNoNanInfOrHardClipping() {
        val sr = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE
        for (engineId in listOf(1, 2)) {
            val bank = ProceduralSampleSynth.synthesizeBank(engineId = engineId, sampleRate = sr)
            val cfg = GeneratorConfig(
                seed = "EDL8PZS",
                mode = GenerationMode.RINGTONE,
                engineId = engineId,
                frameCount = 200,
                leadInFrames = 5,
                density = 0.55f
            )
            val matrix = GlyphMatrixGenerator.generate(cfg)
            val triggers = TriggerExtractor.extract(matrix, cfg.seed)
            assertTrue("Expected multiple triggers for engine $engineId", triggers.size >= 5)

            val mixed = AudioMixer.mix(
                triggers = triggers,
                sampleRate = sr,
                padShortToMinDuration = true,
                sampleProvider = { bank[it] }
            )
            assertTrue(mixed.isNotEmpty())
            assertTrue("Mix must contain zero NaN/Inf", mixed.all { it.isFinite() })
            val peak = mixed.maxOf { abs(it) }
            assertTrue("Mix peak $peak must be normalized near 0.92..0.95", peak in 0.91f..0.98f)
            assertTrue("Mix must never exceed [-1, 1]", mixed.all { it in -1f..1f })

            val wav = AudioMixer.encodeWavBytes(mixed, sampleRate = sr)
            assertEquals('R'.code.toByte(), wav[0])
            assertEquals('I'.code.toByte(), wav[1])
            assertEquals('F'.code.toByte(), wav[2])
            assertEquals('F'.code.toByte(), wav[3])
            assertEquals('W'.code.toByte(), wav[8])
            assertEquals('A'.code.toByte(), wav[9])
            assertEquals('V'.code.toByte(), wav[10])
            assertEquals('E'.code.toByte(), wav[11])
        }
    }

    @Test
    fun aiffParserSupports96kHz24BitMonoSkippingComtAndChanChunks() {
        val frames = 960 // 10 ms at 96 kHz
        val aiffBytes = buildSyntheticAiff96k24Bit(frames = frames, freqHz = 1000.0)
        val parsed = SampleBank.parseAiff(aiffBytes)
        assertNotNull("AIFF 96kHz/24-bit with COMT+CHAN must parse cleanly", parsed)
        val (pcm, srcRate) = parsed!!
        assertEquals(96_000, srcRate)
        assertEquals(frames, pcm.size)
        assertTrue(pcm.maxOf { abs(it) } in 0.45f..0.55f)

        val resampled = SampleBank.resampleLinear(pcm, srcRate, 48_000)
        assertEquals(frames / 2, resampled.size)
        assertTrue(resampled.all { it.isFinite() && it in -1f..1f })
    }

    private fun buildSyntheticAiff96k24Bit(frames: Int, freqHz: Double): ByteArray {
        val comtPayload = byteArrayOf(0, 0, 1, 2, 3) // odd size (5 bytes) tests pad byte skipping!
        val chanPayload = ByteArray(12) { 0 }

        val comm = ByteBuffer.allocate(18).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(1) // mono
            putInt(frames)
            putShort(24) // 24-bit
            // IEEE 80-bit extended representation of 96000.0: exp=0x400F, hiMant=0xBB800000, loMant=0
            putShort(0x400F.toShort())
            putInt(0xBB800000.toInt())
            putInt(0)
        }.array()

        val ssnd = ByteBuffer.allocate(8 + frames * 3).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0) // offset
            putInt(0) // blockSize
            for (i in 0 until frames) {
                val sample = (0.5 * sin(2.0 * PI * freqHz * i / 96_000.0) * 8_388_607.0).toInt()
                put(((sample ushr 16) and 0xFF).toByte())
                put(((sample ushr 8) and 0xFF).toByte())
                put((sample and 0xFF).toByte())
            }
        }.array()

        val body = ByteArrayOutputStream()
        fun writeChunk(tag: String, payload: ByteArray) {
            body.write(tag.toByteArray(Charsets.US_ASCII))
            val lenBuf = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size).array()
            body.write(lenBuf)
            body.write(payload)
            if ((payload.size and 1) == 1) body.write(0)
        }
        writeChunk("COMT", comtPayload)
        writeChunk("CHAN", chanPayload)
        writeChunk("COMM", comm)
        writeChunk("SSND", ssnd)

        val bodyBytes = body.toByteArray()
        val form = ByteArrayOutputStream()
        form.write("FORM".toByteArray(Charsets.US_ASCII))
        form.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(4 + bodyBytes.size).array())
        form.write("AIFF".toByteArray(Charsets.US_ASCII))
        form.write(bodyBytes)
        return form.toByteArray()
    }

    private fun effectiveDurationMs(samples: FloatArray, sampleRate: Int, thresholdDb: Double): Double {
        val peak = samples.maxOfOrNull { abs(it) } ?: return 0.0
        val thr = peak * 10.0.pow(thresholdDb / 20.0).toFloat()
        val first = samples.indexOfFirst { abs(it) >= thr }
        val last = samples.indexOfLast { abs(it) >= thr }
        if (first < 0 || last < first) return 0.0
        return (last - first + 1) * 1000.0 / sampleRate.toDouble()
    }

    private fun crestFactor(samples: FloatArray): Double {
        val peak = samples.maxOfOrNull { abs(it) }?.toDouble() ?: return 0.0
        var sumSq = 0.0
        for (s in samples) sumSq += s.toDouble() * s.toDouble()
        val rms = sqrt(sumSq / samples.size.coerceAtLeast(1))
        return if (rms > 1e-9) peak / rms else 0.0
    }

    private fun attackTimeMs(samples: FloatArray, sampleRate: Int): Double {
        val peak = samples.maxOfOrNull { abs(it) } ?: return 0.0
        val i0 = samples.indexOfFirst { abs(it) >= peak * 0.05f }.coerceAtLeast(0)
        val i1 = samples.indexOfFirst { abs(it) >= peak * 0.85f }.coerceAtLeast(i0)
        return (i1 - i0) * 1000.0 / sampleRate.toDouble()
    }

    private fun dominantFrequencyHz(samples: FloatArray, sampleRate: Int): Double {
        val n = minOf(samples.size, 2048)
        var bestFreq = 0.0
        var bestPower = -1.0
        var f = 180.0
        while (f <= 12_500.0) {
            val w = 2.0 * PI * f / sampleRate.toDouble()
            val coeff = 2.0 * cos(w)
            var s1 = 0.0
            var s2 = 0.0
            for (i in 0 until n) {
                val s0 = samples[i].toDouble() + coeff * s1 - s2
                s2 = s1
                s1 = s0
            }
            val power = s1 * s1 + s2 * s2 - coeff * s1 * s2
            if (power > bestPower) {
                bestPower = power
                bestFreq = f
            }
            f *= 1.08
        }
        return bestFreq
    }
}
