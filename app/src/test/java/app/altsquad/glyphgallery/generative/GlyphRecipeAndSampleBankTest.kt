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
    fun proceduralSynthCoversAll36KeysAndBothProfilesDiffer() {
        val soft = ProceduralSampleSynth.synthesizeBank(engineId = 1, sampleRate = 16_000)
        val sharp = ProceduralSampleSynth.synthesizeBank(engineId = 2, sampleRate = 16_000)
        assertEquals(36, soft.size)
        assertEquals(36, sharp.size)

        for (key in SeedGenerator.BASE36) {
            val a = soft.getValue(key)
            val b = sharp.getValue(key)
            assertTrue("Soft sample '$key' must be non-empty", a.isNotEmpty())
            assertTrue("Sharp sample '$key' must be non-empty", b.isNotEmpty())
            assertTrue("Soft sample '$key' must be audible", a.maxOf { abs(it) } > 0.05f)
            assertTrue("Sharp sample '$key' must be audible", b.maxOf { abs(it) } > 0.05f)
            assertFalse("Profiles 1 and 2 must differ for '$key'", a.contentEquals(b))
        }
        assertFalse("Keys '0' and 'A' must differ", soft.getValue('0').contentEquals(soft.getValue('A')))
    }

    @Test
    fun audioMixerPadsShortTracksDoesNotClipAndWritesValidWavHeader() {
        val bank = ProceduralSampleSynth.synthesizeBank(engineId = 1, sampleRate = 16_000)
        val triggers = listOf(
            TriggerFrame(timestampMs = 0, character = 'A', rawVolume = 10.0, normalizedVolume = 1.0),
            TriggerFrame(timestampMs = 200, character = 'B', rawVolume = 10.0, normalizedVolume = 1.0)
        )
        val mixed = AudioMixer.mix(
            triggers = triggers,
            sampleRate = 16_000,
            minDurationMs = 1010,
            padShortToMinDuration = true,
            sampleProvider = { bank[it] }
        )
        assertTrue(mixed.size >= (16_000 * 1010) / 1000)
        assertTrue(mixed.all { it in -1f..1f })

        val wav = AudioMixer.encodeWavBytes(mixed, sampleRate = 16_000)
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
