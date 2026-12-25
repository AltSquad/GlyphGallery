package app.altsquad.glyphgallery.generative.core

import kotlin.math.abs
import kotlin.random.Random

/**
 * Deterministic 7-character Base36 seed hashing and pronounceable random seed generator.
 * Pure Kotlin (no Android/UI dependencies).
 */
object SeedGenerator {
    const val BASE36 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val CONSONANTS = "bcdfghjklmnpqrstvwxyz"
    const val VOWELS = "aeiou"
    const val DEFAULT_SEED_LENGTH = 7

    private const val HASH_MULTIPLIER = 37
    private const val HASH_SHIFT = 3
    private const val GOLDEN_RATIO_32 = 0x9E3779B1L

    /**
     * Computes a deterministic 7-character uppercase Base36 hash matching exact
     * UTF-16 code-unit iteration, signed 32-bit wrap-around, and signed 64-bit
     * overflow arithmetic on `0x9E3779B1L`.
     */
    fun hashString(input: String): String {
        var h = 0
        for (i in 0 until input.length) {
            val charCode = input[i].code
            val value = (h * HASH_MULTIPLIER) + charCode
            h = value xor (h ushr HASH_SHIFT)
        }
        val unsigned32 = h.toLong() and 0xFFFFFFFFL
        val signedProduct = unsigned32 * GOLDEN_RATIO_32
        var num = safeAbs(signedProduct)

        val result = CharArray(DEFAULT_SEED_LENGTH)
        for (i in DEFAULT_SEED_LENGTH - 1 downTo 0) {
            val index = (num % 36L).toInt()
            result[i] = BASE36[index]
            num /= 36L
        }
        return String(result)
    }

    /**
     * Generates a pronounceable random seed alternating consonants (even positions)
     * and vowels (odd positions). Sample lookup uppercases characters when mapping.
     */
    fun randomSeed(length: Int = DEFAULT_SEED_LENGTH): String =
        randomSeed(length = length, random = Random.Default)

    fun randomSeed(length: Int, random: Random): String {
        require(length > 0) { "length must be positive, got $length" }
        val chars = CharArray(length)
        for (i in 0 until length) {
            val alphabet = if (i % 2 == 0) CONSONANTS else VOWELS
            chars[i] = alphabet[random.nextInt(alphabet.length)]
        }
        return String(chars)
    }

    internal fun safeAbs(value: Long): Long =
        if (value == Long.MIN_VALUE) Long.MAX_VALUE else abs(value)
}
