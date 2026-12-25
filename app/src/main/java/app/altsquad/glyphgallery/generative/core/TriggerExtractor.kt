package app.altsquad.glyphgallery.generative.core

/**
 * Single audio trigger extracted from a 60 FPS Glyph matrix frame.
 */
data class TriggerFrame(
    val timestampMs: Int,
    val character: Char,
    val rawVolume: Double,
    val normalizedVolume: Double
)

/**
 * Converts a 60 FPS Glyph matrix (or raw CSV rows) into debounced audio triggers.
 *
 * Exact timing & gain contract:
 * - `lastTriggerTimeMs = -100` so frame 0 can trigger immediately.
 * - `currentTimeMs = (lineIndex * (1000.0 / fps)).toInt()`
 * - 100 ms debounce (`currentTimeMs - lastTriggerTimeMs < 100` skips the frame).
 * - Empty frames (`nonZeroCount == 0`) do NOT update `lastTriggerTimeMs` or `triggerIndex`.
 * - `rawVolume = ratio * 2.0 + 8.0` (stock FFmpeg range `(8.0, 10.0]`).
 * - `normalizedVolume = 0.8 + 0.2 * ratio` (even PCM mixer and `normalize=0` FFmpeg range `(0.8, 1.0]`).
 */
object TriggerExtractor {

    const val DEBOUNCE_MS = 100

    fun extract(matrix: GlyphMatrix, seed: String): List<TriggerFrame> {
        require(seed.isNotBlank()) { "seed must not be blank" }
        require(matrix.fps >= 1) { "fps must be >= 1, got ${matrix.fps}" }

        val frameDurationMs = 1000.0 / matrix.fps.toDouble()
        val triggers = ArrayList<TriggerFrame>()
        var lastTriggerTimeMs = -DEBOUNCE_MS
        var triggerIndex = 0

        for ((lineIndex, columns) in matrix.frames.withIndex()) {
            if (columns.isEmpty()) continue
            val currentTimeMs = (lineIndex * frameDurationMs).toInt()
            if (currentTimeMs - lastTriggerTimeMs < DEBOUNCE_MS) continue

            var nonZeroCount = 0
            for (value in columns) {
                if (value != 0) nonZeroCount++
            }
            if (nonZeroCount > 0) {
                val ratio = nonZeroCount.toDouble() / columns.size.toDouble()
                val rawVolume = ratio * 2.0 + 8.0
                val normalizedVolume = 0.8 + 0.2 * ratio
                val character = seed[triggerIndex % seed.length].uppercaseChar()
                triggers.add(
                    TriggerFrame(
                        timestampMs = currentTimeMs,
                        character = character,
                        rawVolume = rawVolume,
                        normalizedVolume = normalizedVolume
                    )
                )
                triggerIndex++
                lastTriggerTimeMs = currentTimeMs
            }
        }
        return triggers
    }

    /**
     * Extracts triggers directly from CSV text, using string trimming (`col.trim() != "0"`)
     * after stripping trailing empty tokens.
     */
    fun extractFromCsv(
        csv: String,
        seed: String,
        fps: Int = GlyphGenerationDefaults.DEFAULT_FPS
    ): List<TriggerFrame> {
        val matrix = GlyphCsvCodec.decode(csv = csv, fps = fps, lenient = false)
        return extract(matrix, seed)
    }
}
