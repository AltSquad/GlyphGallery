package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.core.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SeedGeneratorTest {

    @Test
    fun hashStringMatchesExactReferenceVectors() {
        val cases = mapOf(
            "" to "0000000",
            "Nothing" to "EDL8PZS",
            "Glyph" to "F3CJ9A1",
            "hello world" to "U8UQZ8C",
            "Привет" to "4ZU4LYB",
            "test \uD83D\uDE00" to "FST5UDS", // UTF-16 surrogate pair
            "A" to "79GV375",
            "0123456789" to "8FMVJOE",
            "overflow" to "O247P7P", // triggers signed int64 overflow on 0x9E3779B1L
            "seed-0" to "GXE43FS"    // triggers signed int64 overflow on 0x9E3779B1L
        )

        for ((input, expected) in cases) {
            val actual = SeedGenerator.hashString(input)
            assertEquals("Mismatch for input='$input'", expected, actual)
            assertEquals(7, actual.length)
            assertTrue(
                "Invalid Base36 chars in '$actual'",
                actual.all { it in SeedGenerator.BASE36 }
            )
        }
    }

    @Test
    fun hashStringIsDeterministicForEmojiAndCyrillic() {
        val emoji = "\uD83D\uDE80\uD83C\uDFB5"
        val first = SeedGenerator.hashString(emoji)
        val second = SeedGenerator.hashString(emoji)
        assertEquals(first, second)
        assertEquals(7, first.length)
        assertTrue(first.all { it in SeedGenerator.BASE36 })
    }

    @Test
    fun safeAbsHandlesLongMinValueWithoutNegativeOutput() {
        val safe = SeedGenerator.safeAbs(Long.MIN_VALUE)
        assertTrue("Expected non-negative value, got $safe", safe >= 0L)
        assertEquals(Long.MAX_VALUE, safe)
        assertEquals(42L, SeedGenerator.safeAbs(-42L))
        assertEquals(0L, SeedGenerator.safeAbs(0L))
    }

    @Test
    fun randomSeedAlternatesConsonantsAndVowels() {
        val rng = Random(12345)
        for (len in listOf(1, 7, 12)) {
            val seed = SeedGenerator.randomSeed(length = len, random = rng)
            assertEquals(len, seed.length)
            seed.forEachIndexed { idx, ch ->
                if (idx % 2 == 0) {
                    assertTrue(
                        "Position $idx ('$ch') must be consonant",
                        ch in SeedGenerator.CONSONANTS
                    )
                } else {
                    assertTrue(
                        "Position $idx ('$ch') must be vowel",
                        ch in SeedGenerator.VOWELS
                    )
                }
            }
        }
        assertEquals(7, SeedGenerator.randomSeed().length)
    }
}
