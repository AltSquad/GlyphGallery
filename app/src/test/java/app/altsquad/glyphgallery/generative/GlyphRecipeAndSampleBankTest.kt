package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.core.AudioMixer
import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GlyphRecipe
import app.altsquad.glyphgallery.generative.core.ProceduralSampleSynth
import app.altsquad.glyphgallery.generative.core.SeedGenerator
import app.altsquad.glyphgallery.generative.core.TriggerFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.abs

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
    fun proceduralSynthMatchesProfileDurationContractsAndCoversAll36Keys() {
        val sampleRate = 16_000
        val chemical = ProceduralSampleSynth.synthesizeBank(engineId = 1, sampleRate = sampleRate)
        val diode = ProceduralSampleSynth.synthesizeBank(engineId = 2, sampleRate = sampleRate)
        assertEquals(36, chemical.size)
        assertEquals(36, diode.size)

        var chemMinMs = Double.MAX_VALUE
        var chemMaxMs = 0.0
        for (key in SeedGenerator.BASE36) {
            val a = chemical.getValue(key)
            val b = diode.getValue(key)
            val chemMs = a.size * 1000.0 / sampleRate
            val diodeMs = b.size * 1000.0 / sampleRate
            chemMinMs = minOf(chemMinMs, chemMs)
            chemMaxMs = maxOf(chemMaxMs, chemMs)

            assertTrue("Chemical '$key' duration $chemMs ms must be in 220..750 ms", chemMs in 219.0..751.0)
            assertTrue("Chemical '$key' must be audible", a.maxOf { abs(it) } > 0.05f)
            assertTrue("Diode '$key' must be audible", b.maxOf { abs(it) } > 0.05f)
            assertFalse("Profiles 1 and 2 must differ for '$key'", a.contentEquals(b))

            when (key) {
                in ProceduralSampleSynth.DIODE_SHORT_KEYS ->
                    assertTrue("Diode short '$key' duration $diodeMs ms must be in 30..120 ms", diodeMs in 29.0..121.0)
                in ProceduralSampleSynth.DIODE_LONG_KEYS ->
                    assertTrue("Diode long '$key' duration $diodeMs ms must be in 450..600 ms", diodeMs in 449.0..601.0)
                else ->
                    assertTrue("Diode medium '$key' duration $diodeMs ms must be in 180..320 ms", diodeMs in 179.0..321.0)
            }
        }
        assertEquals(7, ProceduralSampleSynth.DIODE_SHORT_KEYS.size)
        assertEquals(2, ProceduralSampleSynth.DIODE_LONG_KEYS.size)
        assertTrue("Chemical duration spread should be ~1:3.3, got ${chemMaxMs / chemMinMs}", chemMaxMs / chemMinMs >= 3.0)
        assertFalse("Keys '0' and 'A' must differ", chemical.getValue('0').contentEquals(chemical.getValue('A')))
    }

    @Test
    fun audioMixerAppliesDelayTailPadsShortTracksAndDoesNotClip() {
        val sampleRate = 16_000
        val shortImpulse = FloatArray(800) { i -> if (i < 400) 0.8f else 0.0f } // 50 ms impulse
        val triggers = listOf(
            TriggerFrame(timestampMs = 0, character = 'A', rawVolume = 10.0, normalizedVolume = 1.0)
        )
        val mixed = AudioMixer.mix(
            triggers = triggers,
            sampleRate = sampleRate,
            minDurationMs = 1010,
            padShortToMinDuration = true,
            applyReverbTail = true,
            sampleProvider = { shortImpulse }
        )
        assertTrue(mixed.size >= (sampleRate * 1010) / 1000)
        assertTrue(mixed.all { it in -1f..1f })

        // Verify wet delay tap energy exists well after the 50 ms dry impulse ended (~115 ms -> sample 1840).
        val tailEnergy = mixed.slice(1750..2400).maxOf { abs(it) }
        assertTrue("Expected audible delay/reverb tail after dry impulse, got $tailEnergy", tailEnergy > 0.02f)

        val wav = AudioMixer.encodeWavBytes(mixed, sampleRate = sampleRate)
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
