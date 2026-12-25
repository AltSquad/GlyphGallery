package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.core.GlyphCsvCodec
import app.altsquad.glyphgallery.generative.core.GlyphMatrix
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphCsvCodecTest {

    @Test
    fun roundTripSupportsTrailingCommaTrueAndFalse() {
        val frame0 = IntArray(169) { if (it == 0 || it == 84) 4095 else 0 }
        val frame1 = IntArray(169) { if (it % 13 == 6) 2048 else 0 }
        val matrix = GlyphMatrix(fps = 60, zoneCount = 169, frames = listOf(frame0, frame1))

        val withTrailing = GlyphCsvCodec.encode(matrix, trailingComma = true)
        assertTrue(withTrailing.split('\n').all { it.endsWith(",") })
        val decodedWithTrailing = GlyphCsvCodec.decode(withTrailing, expectedZoneCount = 169, fps = 60)
        assertEquals(matrix, decodedWithTrailing)

        val withoutTrailing = GlyphCsvCodec.encode(matrix, trailingComma = false)
        assertFalse(withoutTrailing.split('\n').any { it.endsWith(",") })
        val decodedWithoutTrailing = GlyphCsvCodec.decode(withoutTrailing, expectedZoneCount = 169, fps = 60)
        assertEquals(matrix, decodedWithoutTrailing)
    }

    @Test
    fun trailingCommaOn169ZonesDoesNotCreate170thColumn() {
        val values = IntArray(169) { 0 }
        val line = values.joinToString(",") + ","
        val decoded = GlyphCsvCodec.decode(line, fps = 60)
        assertEquals(169, decoded.zoneCount)
        assertEquals(1, decoded.frames.size)
        assertEquals(169, decoded.frames[0].size)
        assertEquals(0, decoded.frames[0].count { it != 0 })

        val rawCols = GlyphCsvCodec.parseRawColumns(line)
        assertEquals(1, rawCols.size)
        assertEquals(169, rawCols[0].size)
    }

    @Test
    fun acceptsIntermediateBrightnessAndSkipsBlankLines() {
        val csv = "\n   \n 0 , 1 , 512 , 2048 , 4095 ,\r\n\n 100, 0, 4095, 255, 0 \n"
        val decoded = GlyphCsvCodec.decode(csv, fps = 60)
        assertEquals(5, decoded.zoneCount)
        assertEquals(2, decoded.frames.size)
        assertArrayEquals(intArrayOf(0, 1, 512, 2048, 4095), decoded.frames[0])
        assertArrayEquals(intArrayOf(100, 0, 4095, 255, 0), decoded.frames[1])
    }

    @Test(expected = IllegalArgumentException::class)
    fun strictModeRejectsInvalidToken() {
        GlyphCsvCodec.decode("0,abc,4095,", fps = 60, lenient = false)
    }

    @Test(expected = IllegalArgumentException::class)
    fun strictModeRejectsOutOfRangeValue() {
        GlyphCsvCodec.decode("0,4096,0,", fps = 60, lenient = false)
    }

    @Test
    fun lenientModeSkipsCorruptLines() {
        val csv = "0,100,4095,\n0,bad,4095,\n0,5000,0,\n4095,0,2048,"
        val decoded = GlyphCsvCodec.decode(csv, expectedZoneCount = 3, fps = 60, lenient = true)
        assertEquals(2, decoded.frames.size)
        assertArrayEquals(intArrayOf(0, 100, 4095), decoded.frames[0])
        assertArrayEquals(intArrayOf(4095, 0, 2048), decoded.frames[1])
    }
}
