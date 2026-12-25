package app.altsquad.glyphgallery.generative.core

/**
 * 60 FPS Glyph matrix CSV codec.
 *
 * Format: one frame per line, comma-separated integers in `0..4095`, no header.
 * Supports optional trailing comma for stock compatibility (`0,4095,...,0,`).
 */
object GlyphCsvCodec {

    private const val MIN_BRIGHTNESS = 0
    private const val MAX_BRIGHTNESS = GlyphGenerationDefaults.MAX_BRIGHTNESS_12BIT

    fun encode(matrix: GlyphMatrix, trailingComma: Boolean = true): String {
        if (matrix.frames.isEmpty()) return ""
        val sb = StringBuilder(matrix.frames.size * matrix.zoneCount * 3)
        matrix.frames.forEachIndexed { rowIdx, row ->
            require(row.size == matrix.zoneCount) {
                "Frame $rowIdx has ${row.size} columns, expected ${matrix.zoneCount}"
            }
            for (colIdx in row.indices) {
                val value = row[colIdx]
                require(value in MIN_BRIGHTNESS..MAX_BRIGHTNESS) {
                    "Frame $rowIdx column $colIdx value $value out of range $MIN_BRIGHTNESS..$MAX_BRIGHTNESS"
                }
                if (colIdx > 0) sb.append(',')
                sb.append(value)
            }
            if (trailingComma) sb.append(',')
            if (rowIdx < matrix.frames.lastIndex) sb.append('\n')
        }
        return sb.toString()
    }

    /**
     * Parses CSV lines into a [GlyphMatrix].
     *
     * Critically drops trailing empty token(s) after a trailing comma (matching Java `String.split(",")`)
     * so 169 integers followed by a trailing comma parse to exactly 169 columns, not 170.
     */
    fun decode(
        csv: String,
        expectedZoneCount: Int? = null,
        fps: Int = GlyphGenerationDefaults.DEFAULT_FPS,
        lenient: Boolean = false
    ): GlyphMatrix {
        require(fps >= 1) { "fps must be >= 1, got $fps" }
        val lines = csv.split('\n')
        val frames = ArrayList<IntArray>()
        var detectedZoneCount = expectedZoneCount

        for ((rawIdx, rawLine) in lines.withIndex()) {
            val lineNumber = rawIdx + 1
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue

            val rawTokens = line.split(',').toMutableList()
            // Drop trailing empty tokens after trailing comma so `a,b,c,` yields exactly 3 columns.
            while (rawTokens.isNotEmpty() && rawTokens.last().trim().isEmpty()) {
                rawTokens.removeAt(rawTokens.lastIndex)
            }
            if (rawTokens.isEmpty()) continue

            val parsedRow = parseRow(
                rawTokens = rawTokens,
                lineNumber = lineNumber,
                lenient = lenient
            ) ?: continue

            if (detectedZoneCount == null) {
                detectedZoneCount = parsedRow.size
            } else if (parsedRow.size != detectedZoneCount) {
                if (lenient) continue
                throw IllegalArgumentException(
                    "CSV line $lineNumber has ${parsedRow.size} columns, expected $detectedZoneCount"
                )
            }
            frames.add(parsedRow)
        }

        val zoneCount = detectedZoneCount
            ?: expectedZoneCount
            ?: throw IllegalArgumentException("CSV contains no valid frame rows")

        if (frames.isEmpty() && !lenient) {
            throw IllegalArgumentException("CSV contains no valid frame rows")
        }

        return GlyphMatrix(
            fps = fps,
            zoneCount = zoneCount,
            frames = frames
        )
    }

    /**
     * Parses raw CSV rows into trimmed string columns with trailing empty tokens removed.
     * Useful when callers inspect raw string tokens directly (e.g., `col.trim() != "0"`).
     */
    fun parseRawColumns(csv: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        for (rawLine in csv.split('\n')) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val tokens = line.split(',').toMutableList()
            while (tokens.isNotEmpty() && tokens.last().trim().isEmpty()) {
                tokens.removeAt(tokens.lastIndex)
            }
            if (tokens.isNotEmpty()) {
                rows.add(tokens.map { it.trim() })
            }
        }
        return rows
    }

    private fun parseRow(
        rawTokens: List<String>,
        lineNumber: Int,
        lenient: Boolean
    ): IntArray? {
        val row = IntArray(rawTokens.size)
        for (colIdx in rawTokens.indices) {
            val token = rawTokens[colIdx].trim()
            if (token.isEmpty()) {
                if (lenient) return null
                throw IllegalArgumentException(
                    "CSV line $lineNumber column ${colIdx + 1} is empty"
                )
            }
            val value = token.toIntOrNull()
            if (value == null) {
                if (lenient) return null
                throw IllegalArgumentException(
                    "CSV line $lineNumber column ${colIdx + 1} has invalid integer '$token'"
                )
            }
            if (value !in MIN_BRIGHTNESS..MAX_BRIGHTNESS) {
                if (lenient) return null
                throw IllegalArgumentException(
                    "CSV line $lineNumber column ${colIdx + 1} value $value out of range $MIN_BRIGHTNESS..$MAX_BRIGHTNESS"
                )
            }
            row[colIdx] = value
        }
        return row
    }
}
