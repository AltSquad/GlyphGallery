package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GeneratorConfig
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.generative.core.GlyphMatrixGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphMatrixGeneratorTest {

    @Test
    fun generationIsDeterministicForSameParameters() {
        val config = GlyphMatrixGenerator.defaultConfig(
            seed = "EDL8PZS",
            mode = GenerationMode.RINGTONE,
            engineId = GlyphGenerationDefaults.ENGINE_SOFT,
            density = 0.5f
        )
        val a = GlyphMatrixGenerator.generate(config)
        val b = GlyphMatrixGenerator.generate(config)
        assertEquals(a, b)
        assertEquals(169, a.zoneCount)
        assertEquals(60, a.fps)
        assertTrue(a.frames.all { it.size == 169 })
    }

    @Test
    fun ringtoneAndNotificationDefaultRangesAndLeadInMatchSpec() {
        val ringCfg = GlyphMatrixGenerator.defaultConfig(
            seed = "ABCDE12",
            mode = GenerationMode.RINGTONE,
            engineId = 1
        )
        val notifCfg = GlyphMatrixGenerator.defaultConfig(
            seed = "ABCDE12",
            mode = GenerationMode.NOTIFICATION,
            engineId = 1
        )

        assertTrue(ringCfg.frameCount in 94..236)
        assertTrue(notifCfg.frameCount in 16..30)
        assertTrue(ringCfg.leadInFrames in 2..12)
        assertTrue(notifCfg.leadInFrames in 2..12)

        val ring = GlyphMatrixGenerator.generate(ringCfg)
        val notif = GlyphMatrixGenerator.generate(notifCfg)

        // Lead-in frames must be strictly all zeros.
        for (i in 0 until ringCfg.leadInFrames) {
            assertTrue("Ringtone lead-in frame $i must be zero", ring.frames[i].all { it == 0 })
        }
        for (i in 0 until notifCfg.leadInFrames) {
            assertTrue("Notification lead-in frame $i must be zero", notif.frames[i].all { it == 0 })
        }

        // First active frame starts with 1..2 lit points (4095) and grows.
        val firstActive = ring.frames[ringCfg.leadInFrames].count { it == 4095 }
        assertTrue("Expected 1..2 seed points, got $firstActive", firstActive in 1..2)
        val peakActive = ring.frames.drop(ringCfg.leadInFrames).maxOf { row -> row.count { it > 0 } }
        assertTrue("Expected organic cluster growth (> $firstActive), got $peakActive", peakActive > firstActive + 2)
    }

    @Test
    fun allValuesStayWithin12BitRangeAndBinaryDefaults() {
        val cfg = GeneratorConfig(
            seed = "F3CJ9A1",
            mode = GenerationMode.RINGTONE,
            engineId = 2,
            density = 0.65f,
            frameCount = 150,
            leadInFrames = 5
        )
        val matrix = GlyphMatrixGenerator.generate(cfg)
        for (frame in matrix.frames) {
            for (v in frame) {
                assertTrue("Value $v out of 0..4095", v in 0..4095)
                assertTrue("Default generator should emit 0 or 4095, got $v", v == 0 || v == 4095)
            }
        }
    }

    @Test
    fun engineProfilesProduceDistinctMatrices() {
        val softCfg = GeneratorConfig(
            seed = "O247P7P",
            mode = GenerationMode.RINGTONE,
            engineId = 1,
            density = 0.5f,
            frameCount = 120,
            leadInFrames = 4
        )
        val sharpCfg = softCfg.copy(engineId = 2)

        val soft = GlyphMatrixGenerator.generate(softCfg)
        val sharp = GlyphMatrixGenerator.generate(sharpCfg)
        assertNotEquals("engineId 1 and 2 must differ", soft, sharp)

        val notifSoft = GlyphMatrixGenerator.generate(softCfg.copy(mode = GenerationMode.NOTIFICATION, frameCount = 22, leadInFrames = 3))
        val notifSharp = GlyphMatrixGenerator.generate(sharpCfg.copy(mode = GenerationMode.NOTIFICATION, frameCount = 22, leadInFrames = 3))
        assertNotEquals("engineId 1 and 2 notifications must differ", notifSoft, notifSharp)
    }

    @Test
    fun customZoneCountIsSupported() {
        val cfg = GeneratorConfig(
            seed = "Z99AA00",
            mode = GenerationMode.NOTIFICATION,
            zoneCount = 25,
            frameCount = 20,
            leadInFrames = 2
        )
        val matrix = GlyphMatrixGenerator.generate(cfg)
        assertEquals(25, matrix.zoneCount)
        assertTrue(matrix.frames.all { it.size == 25 })
    }
}
