package app.altsquad.glyphgallery.generative.core

/**
 * Lightweight deterministic SplitMix64 PRNG independent of platform Random implementations.
 */
class DeterministicPrng(seedValue: Long) {
    private var state: Long = seedValue

    fun nextLong(): Long {
        state += 0x9E3779B97F4A7C15UL.toLong()
        var z = state
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
        return z xor (z ushr 31)
    }

    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive, got $bound" }
        val raw = nextLong() ushr 1
        return (raw % bound.toLong()).toInt()
    }

    fun nextInt(min: Int, maxInclusive: Int): Int {
        require(maxInclusive >= min) { "maxInclusive ($maxInclusive) must be >= min ($min)" }
        if (maxInclusive == min) return min
        return min + nextInt(maxInclusive - min + 1)
    }

    fun nextDouble(): Double {
        val bits = nextLong() ushr 11
        return bits.toDouble() / (1L shl 53).toDouble()
    }

    fun nextFloat(): Float = nextDouble().toFloat()

    companion object {
        private const val FNV_OFFSET_BASIS = 0xCBF29CE484222325UL
        private const val FNV_PRIME = 0x100000001B3UL

        /**
         * Derives a stable 64-bit seed from logical generation parameters via FNV-1a over UTF-16 code units.
         */
        fun fromParameters(
            seed: String,
            algoVersion: String,
            engineId: Int,
            mode: GenerationMode
        ): DeterministicPrng {
            val canonical = "$algoVersion|$engineId|${mode.name}|${seed.uppercase()}"
            var hash = FNV_OFFSET_BASIS
            for (i in 0 until canonical.length) {
                val unit = canonical[i].code.toLong()
                hash = (hash xor (unit and 0xFFL).toULong()) * FNV_PRIME
                hash = (hash xor ((unit ushr 8) and 0xFFL).toULong()) * FNV_PRIME
            }
            return DeterministicPrng(hash.toLong())
        }
    }
}
