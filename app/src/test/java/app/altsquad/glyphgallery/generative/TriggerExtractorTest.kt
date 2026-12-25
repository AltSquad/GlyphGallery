package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.core.GlyphMatrix
import app.altsquad.glyphgallery.generative.core.TriggerExtractor
import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerExtractorTest {

    @Test
    fun triggersOnFrameZeroDebounces100MsAndSkipsBlankUpdates() {
        // 16 frames @ 60 FPS:
        // line 0 -> 0ms (triggers! last=0, idx=0 -> 'A')
        // line 3 -> 50ms (non-zero, debounced: 50-0 < 100)
        // line 6 -> 100ms (all-zero, MUST NOT update lastTriggerTime or triggerIndex)
        // line 7 -> 116ms (non-zero, 116-0 >= 100 -> triggers! last=116, idx=1 -> 'B')
        // line 12 -> 200ms (non-zero, debounced: 200-116 = 84 < 100)
        // line 13 -> 216ms (non-zero, 216-116 = 100 >= 100 -> triggers! last=216, idx=2 -> 'A')
        val frames = List(14) { IntArray(4) }
        frames[0][0] = 4095                // 1/4 = 0.25
        frames[3][0] = 4095                // debounced
        // frames[6] stays all zero
        frames[7][0] = 4095; frames[7][1] = 2048 // 2/4 = 0.50
        frames[12][0] = 4095               // debounced
        frames[13].fill(4095)              // 4/4 = 1.00

        val matrix = GlyphMatrix(fps = 60, zoneCount = 4, frames = frames)
        val triggers = TriggerExtractor.extract(matrix, seed = "ab")

        assertEquals(3, triggers.size)

        assertEquals(0, triggers[0].timestampMs)
        assertEquals('A', triggers[0].character)
        assertEquals(0.85, triggers[0].normalizedVolume, 1e-9)
        assertEquals(8.5, triggers[0].rawVolume, 1e-9)

        assertEquals(116, triggers[1].timestampMs)
        assertEquals('B', triggers[1].character)
        assertEquals(0.90, triggers[1].normalizedVolume, 1e-9)
        assertEquals(9.0, triggers[1].rawVolume, 1e-9)

        assertEquals(216, triggers[2].timestampMs)
        assertEquals('A', triggers[2].character)
        assertEquals(1.0, triggers[2].normalizedVolume, 1e-9)
        assertEquals(10.0, triggers[2].rawVolume, 1e-9)
    }

    @Test
    fun extractFromCsvIgnoresTrailingEmptyToken() {
        val zeros169 = IntArray(169).joinToString(",") + ","
        val triggers = TriggerExtractor.extractFromCsv(zeros169, seed = "ABC", fps = 60)
        assertEquals("Trailing empty token must not trigger audio", 0, triggers.size)
    }
}
