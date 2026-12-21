package app.altsquad.glyphgallery.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object GlyphMatrixMask {

    // Verified row widths summing to 489 LEDs (Phone (3)) and 137 LEDs (Phone (4a) Pro)
    val ROW_WIDTHS_25 = intArrayOf(
        7, 11, 15, 17, 19, 21, 21, 23, 23,
        25, 25, 25, 25, 25, 25, 25,
        23, 23, 21, 21, 19, 17, 15, 11, 7
    )

    val ROW_WIDTHS_13 = intArrayOf(
        5, 9, 11, 11,
        13, 13, 13, 13, 13,
        11, 11, 9, 5
    )

    private val gridToLed25: IntArray
    private val gridToLed13: IntArray
    val ledCoords25: List<Pair<Int, Int>>
    val ledCoords13: List<Pair<Int, Int>>

    init {
        val (map25, coords25) = buildMask(25, ROW_WIDTHS_25)
        gridToLed25 = map25
        ledCoords25 = coords25
        val (map13, coords13) = buildMask(13, ROW_WIDTHS_13)
        gridToLed13 = map13
        ledCoords13 = coords13
    }

    private fun buildMask(side: Int, widths: IntArray): Pair<IntArray, List<Pair<Int, Int>>> {
        val map = IntArray(side * side) { -1 }
        val coords = ArrayList<Pair<Int, Int>>()
        var idx = 0
        for (y in 0 until side) {
            val w = widths[y]
            val startX = (side - w) / 2
            for (x in startX until startX + w) {
                map[y * side + x] = idx
                coords.add(x to y)
                idx++
            }
        }
        return map to coords
    }

    fun ledIndex(device: GlyphDevice, x: Int, y: Int): Int {
        val side = device.side
        if (x !in 0 until side || y !in 0 until side) return -1
        return if (device == GlyphDevice.PHONE_3) {
            gridToLed25[y * 25 + x]
        } else {
            gridToLed13[y * 13 + x]
        }
    }

    fun coordsFor(device: GlyphDevice): List<Pair<Int, Int>> =
        if (device == GlyphDevice.PHONE_3) ledCoords25 else ledCoords13

    fun blankFrame(device: GlyphDevice, durationMs: Int = 120): GlyphFrameData =
        GlyphFrameData(p = List(device.ledCount) { 0 }, d = durationMs)

    fun toSquareGrid(device: GlyphDevice, frame: GlyphFrameData): IntArray {
        val side = device.side
        val out = IntArray(side * side)
        val coords = coordsFor(device)
        val limit = minOf(coords.size, frame.p.size)
        for (i in 0 until limit) {
            val (x, y) = coords[i]
            out[y * side + x] = frame.p[i].coerceIn(0, 255)
        }
        return out
    }

    fun fromSquareGrid(device: GlyphDevice, grid: IntArray, durationMs: Int): GlyphFrameData {
        val side = device.side
        val coords = coordsFor(device)
        val pixels = MutableList(coords.size) { 0 }
        for (i in coords.indices) {
            val (x, y) = coords[i]
            pixels[i] = grid[y * side + x].coerceIn(0, 255)
        }
        return GlyphFrameData(p = pixels, d = durationMs.coerceIn(16, 10000))
    }

    /** Bidirectional resampling between 25x25 (489 LEDs) and 13x13 (137 LEDs). */
    fun resample(
        frame: GlyphFrameData,
        from: GlyphDevice,
        to: GlyphDevice
    ): GlyphFrameData {
        if (from == to && frame.p.size == to.ledCount) return frame
        val src = toSquareGrid(from, frame)
        val sSide = from.side
        val dSide = to.side
        val dst = IntArray(dSide * dSide)
        for (dy in 0 until dSide) {
            for (dx in 0 until dSide) {
                if (ledIndex(to, dx, dy) < 0) continue
                val sy0 = (dy * sSide.toFloat() / dSide).toInt().coerceIn(0, sSide - 1)
                val sx0 = (dx * sSide.toFloat() / dSide).toInt().coerceIn(0, sSide - 1)
                val sy1 = (((dy + 1) * sSide.toFloat() / dSide).toInt()).coerceIn(sy0 + 1, sSide)
                val sx1 = (((dx + 1) * sSide.toFloat() / dSide).toInt()).coerceIn(sx0 + 1, sSide)
                var sum = 0
                var cnt = 0
                var peak = 0
                for (sy in sy0 until sy1) {
                    for (sx in sx0 until sx1) {
                        if (ledIndex(from, sx, sy) < 0) continue
                        val v = src[sy * sSide + sx]
                        sum += v
                        if (v > peak) peak = v
                        cnt++
                    }
                }
                dst[dy * dSide + dx] = if (cnt == 0) 0 else ((sum / cnt) * 0.65f + peak * 0.35f).roundToInt().coerceIn(0, 255)
            }
        }
        return fromSquareGrid(to, dst, frame.d)
    }

    /** Applies live visual effects (mirror, rotate, outline, invert, contrast, brightness, breathe). */
    fun applyEffects(
        frame: GlyphFrameData,
        device: GlyphDevice,
        effects: EffectsConfig,
        breathePhase: Float = 0f
    ): GlyphFrameData {
        val side = device.side
        var grid = toSquareGrid(device, frame)

        if (effects.mirrorX) {
            val copy = IntArray(side * side)
            for (y in 0 until side) {
                for (x in 0 until side) {
                    copy[y * side + (side - 1 - x)] = grid[y * side + x]
                }
            }
            grid = copy
        }

        val rot = ((effects.rotationSteps % 4) + 4) % 4
        if (rot != 0) {
            val copy = IntArray(side * side)
            for (y in 0 until side) {
                for (x in 0 until side) {
                    val (nx, ny) = when (rot) {
                        1 -> (side - 1 - y) to x
                        2 -> (side - 1 - x) to (side - 1 - y)
                        else -> y to (side - 1 - x)
                    }
                    copy[ny * side + nx] = grid[y * side + x]
                }
            }
            grid = copy
        }

        if (effects.outline) {
            val copy = IntArray(side * side)
            for (y in 0 until side) {
                for (x in 0 until side) {
                    val v = grid[y * side + x]
                    if (v > 40) {
                        val edge = (x == 0 || y == 0 || x == side - 1 || y == side - 1 ||
                            grid[y * side + (x - 1)] <= 40 ||
                            grid[y * side + (x + 1)] <= 40 ||
                            grid[(y - 1) * side + x] <= 40 ||
                            grid[(y + 1) * side + x] <= 40)
                        copy[y * side + x] = if (edge) v else 0
                    }
                }
            }
            grid = copy
        }

        val breatheMul = if (effects.breathe) {
            0.35f + 0.65f * ((sin(breathePhase) + 1f) * 0.5f)
        } else 1f

        val out = IntArray(side * side)
        for (i in out.indices) {
            var v = grid[i] / 255f
            if (effects.invert) v = 1f - v
            v = ((v - 0.5f) * effects.contrast + 0.5f) * effects.brightness * breatheMul
            out[i] = (v * 255f).roundToInt().coerceIn(0, 255)
        }
        return fromSquareGrid(device, out, frame.d)
    }

    /** Draws a circle / ring / point helper for procedural catalog designs. */
    fun buildFrame(
        device: GlyphDevice,
        durationMs: Int = 90,
        shader: (x: Int, y: Int, cx: Float, cy: Float, maxR: Float) -> Int
    ): GlyphFrameData {
        val side = device.side
        val cx = (side - 1) / 2f
        val cy = (side - 1) / 2f
        val maxR = side / 2f
        val coords = coordsFor(device)
        val pixels = coords.map { (x, y) -> shader(x, y, cx, cy, maxR).coerceIn(0, 255) }
        return GlyphFrameData(p = pixels, d = durationMs)
    }

    fun floodFill(
        device: GlyphDevice,
        frame: GlyphFrameData,
        startX: Int,
        startY: Int,
        newValue: Int
    ): GlyphFrameData {
        val startIdx = ledIndex(device, startX, startY)
        if (startIdx < 0) return frame
        val target = frame.p.getOrNull(startIdx) ?: return frame
        val fillVal = newValue.coerceIn(0, 255)
        if (target == fillVal) return frame
        val pixels = frame.p.toMutableList()
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.add(startX to startY)
        while (stack.isNotEmpty()) {
            val (x, y) = stack.removeLast()
            val idx = ledIndex(device, x, y)
            if (idx < 0 || pixels[idx] != target) continue
            pixels[idx] = fillVal
            stack.add((x + 1) to y)
            stack.add((x - 1) to y)
            stack.add(x to (y + 1))
            stack.add(x to (y - 1))
        }
        return frame.copy(p = pixels)
    }

    // Minimal crisp 3x5 bitmap font supporting ASCII uppercase, digits, and punctuation
    private val FONT_3X5: Map<Char, IntArray> = mapOf(
        'A' to intArrayOf(0b010, 0b101, 0b111, 0b101, 0b101),
        'B' to intArrayOf(0b110, 0b101, 0b110, 0b101, 0b110),
        'C' to intArrayOf(0b011, 0b100, 0b100, 0b100, 0b011),
        'D' to intArrayOf(0b110, 0b101, 0b101, 0b101, 0b110),
        'E' to intArrayOf(0b111, 0b100, 0b110, 0b100, 0b111),
        'F' to intArrayOf(0b111, 0b100, 0b110, 0b100, 0b100),
        'G' to intArrayOf(0b011, 0b100, 0b101, 0b101, 0b011),
        'H' to intArrayOf(0b101, 0b101, 0b111, 0b101, 0b101),
        'I' to intArrayOf(0b111, 0b010, 0b010, 0b010, 0b111),
        'J' to intArrayOf(0b001, 0b001, 0b001, 0b101, 0b010),
        'K' to intArrayOf(0b101, 0b101, 0b110, 0b101, 0b101),
        'L' to intArrayOf(0b100, 0b100, 0b100, 0b100, 0b111),
        'M' to intArrayOf(0b101, 0b111, 0b111, 0b101, 0b101),
        'N' to intArrayOf(0b110, 0b101, 0b101, 0b101, 0b101),
        'O' to intArrayOf(0b010, 0b101, 0b101, 0b101, 0b010),
        'P' to intArrayOf(0b110, 0b101, 0b110, 0b100, 0b100),
        'Q' to intArrayOf(0b010, 0b101, 0b101, 0b111, 0b011),
        'R' to intArrayOf(0b110, 0b101, 0b110, 0b101, 0b101),
        'S' to intArrayOf(0b011, 0b100, 0b010, 0b001, 0b110),
        'T' to intArrayOf(0b111, 0b010, 0b010, 0b010, 0b010),
        'U' to intArrayOf(0b101, 0b101, 0b101, 0b101, 0b111),
        'V' to intArrayOf(0b101, 0b101, 0b101, 0b101, 0b010),
        'W' to intArrayOf(0b101, 0b101, 0b111, 0b111, 0b101),
        'X' to intArrayOf(0b101, 0b101, 0b010, 0b101, 0b101),
        'Y' to intArrayOf(0b101, 0b101, 0b010, 0b010, 0b010),
        'Z' to intArrayOf(0b111, 0b001, 0b010, 0b100, 0b111),
        '0' to intArrayOf(0b111, 0b101, 0b101, 0b101, 0b111),
        '1' to intArrayOf(0b010, 0b110, 0b010, 0b010, 0b111),
        '2' to intArrayOf(0b111, 0b001, 0b111, 0b100, 0b111),
        '3' to intArrayOf(0b111, 0b001, 0b111, 0b001, 0b111),
        '4' to intArrayOf(0b101, 0b101, 0b111, 0b001, 0b001),
        '5' to intArrayOf(0b111, 0b100, 0b111, 0b001, 0b111),
        '6' to intArrayOf(0b111, 0b100, 0b111, 0b101, 0b111),
        '7' to intArrayOf(0b111, 0b001, 0b001, 0b010, 0b010),
        '8' to intArrayOf(0b111, 0b101, 0b111, 0b101, 0b111),
        '9' to intArrayOf(0b111, 0b101, 0b111, 0b001, 0b111),
        ':' to intArrayOf(0b000, 0b010, 0b000, 0b010, 0b000),
        '-' to intArrayOf(0b000, 0b000, 0b111, 0b000, 0b000),
        '+' to intArrayOf(0b000, 0b010, 0b111, 0b010, 0b000),
        '!' to intArrayOf(0b010, 0b010, 0b010, 0b000, 0b010),
        '.' to intArrayOf(0b000, 0b000, 0b000, 0b000, 0b010),
        ' ' to intArrayOf(0b000, 0b000, 0b000, 0b000, 0b000)
    )

    fun renderTextFrame(
        device: GlyphDevice,
        text: String,
        scrollOffset: Int = 0,
        brightness: Int = 255,
        durationMs: Int = 110
    ): GlyphFrameData {
        val clean = text.uppercase().ifBlank { "HI" }
        val scale = if (device == GlyphDevice.PHONE_3) 2 else 1
        val glyphW = 4 * scale
        val glyphH = 5 * scale
        val startY = (device.side - glyphH) / 2
        val totalW = clean.length * glyphW - scale
        val baseX = if (scrollOffset == 0 && totalW <= device.side) {
            (device.side - totalW) / 2
        } else {
            device.side - scrollOffset
        }
        val grid = IntArray(device.side * device.side)
        clean.forEachIndexed { idx, ch ->
            val rows = FONT_3X5[ch] ?: FONT_3X5[' ']!!
            val ox = baseX + idx * glyphW
            for (ry in 0 until 5) {
                val bits = rows[ry]
                for (rx in 0 until 3) {
                    if ((bits shr (2 - rx)) and 1 == 1) {
                        for (sy in 0 until scale) {
                            for (sx in 0 until scale) {
                                val gx = ox + rx * scale + sx
                                val gy = startY + ry * scale + sy
                                if (gx in 0 until device.side && gy in 0 until device.side) {
                                    grid[gy * device.side + gx] = brightness.coerceIn(0, 255)
                                }
                            }
                        }
                    }
                }
            }
        }
        return fromSquareGrid(device, grid, durationMs)
    }

    fun generateTextScrollFrames(device: GlyphDevice, text: String): List<GlyphFrameData> {
        val clean = text.uppercase().ifBlank { "GLYPH" }
        val scale = if (device == GlyphDevice.PHONE_3) 2 else 1
        val totalW = clean.length * 4 * scale
        if (totalW <= device.side - 2) {
            return listOf(renderTextFrame(device, clean, scrollOffset = 0, durationMs = 200))
        }
        val step = if (device == GlyphDevice.PHONE_3) 2 else 1
        val frames = ArrayList<GlyphFrameData>()
        val maxOffset = totalW + device.side
        var offset = 0
        while (offset <= maxOffset && frames.size < 40) {
            frames.add(renderTextFrame(device, clean, scrollOffset = offset, durationMs = 95))
            offset += step
        }
        return frames.ifEmpty { listOf(blankFrame(device)) }
    }

    fun renderBeatFrame(device: GlyphDevice, theme: BeatTheme, phase: Float): GlyphFrameData {
        val side = device.side
        val c = (side - 1) / 2f
        val r = side / 2f
        val coords = coordsFor(device)
        val p = IntArray(coords.size)
        val beat = (sin(phase * 2.2f) * 0.5f + 0.5f)
        for (i in coords.indices) {
            val (x, y) = coords[i]
            val dx = x - c
            val dy = y - c
            val dist = kotlin.math.hypot(dx, dy)
            val ang = kotlin.math.atan2(dy, dx)
            val v = when (theme) {
                BeatTheme.EQUALIZER -> {
                    val colPhase = phase * 2.1f + x * 0.85f
                    val h = (sin(colPhase) * 0.5f + 0.5f) * 0.72f + (sin(phase * 3.7f + x * 1.4f) * 0.5f + 0.5f) * 0.28f
                    val barY = side - h * side
                    if (y >= barY) (160 + (y - barY) / side * 95).toInt() else 0
                }
                BeatTheme.PULSE -> {
                    val r1 = (phase * 1.4f) % 1f
                    val r2 = ((phase * 1.4f) + 0.5f) % 1f
                    val w1 = (1f - kotlin.math.abs(dist - r1 * r) / 1.4f).coerceIn(0f, 1f)
                    val w2 = (1f - kotlin.math.abs(dist - r2 * r) / 1.2f).coerceIn(0f, 1f)
                    val core = if (dist < 1.1f) (180 + beat * 75).toInt() else 0
                    maxOf((maxOf(w1, w2) * 255).toInt(), core)
                }
                BeatTheme.VINYL -> {
                    when {
                        dist < r * 0.24f -> 255
                        kotlin.math.abs(dist - r * 0.58f) < 0.55f || kotlin.math.abs(dist - r * 0.86f) < 0.55f -> {
                            if (kotlin.math.abs(sin((ang - phase * 1.8f) * 2f)) > 0.65f) 245 else 95
                        }
                        else -> 0
                    }
                }
                BeatTheme.WAVEFORM -> {
                    val wy = c + sin(x / side.toFloat() * 6.283f + phase * 2.2f) * (r * 0.52f * (0.6f + 0.4f * beat))
                    val d = kotlin.math.abs(y - wy)
                    when {
                        d < 0.7f -> 255
                        d < 1.45f -> 125
                        else -> 0
                    }
                }
                BeatTheme.SPECTRUM_RING -> {
                    val normAng = ((ang + Math.PI.toFloat()) / (2f * Math.PI.toFloat()))
                    val ringLevel = (sin(normAng * 18.85f + phase * 2.8f) * 0.5f + 0.5f) * 0.65f + beat * 0.35f
                    if (dist >= r * (0.62f - ringLevel * 0.28f) && dist <= r * 0.96f) (110 + ringLevel * 145).toInt() else 0
                }
                BeatTheme.HORIZON -> {
                    val amp = (sin(phase * 2.5f + x * 0.9f) * 0.5f + 0.5f) * (r * 0.75f)
                    val d = kotlin.math.abs(y - c)
                    when {
                        d <= amp * 0.45f -> 255
                        d <= amp -> 140
                        else -> 0
                    }
                }
                BeatTheme.SPIRAL -> {
                    val arm = sin(ang * 2f + dist * 0.9f - phase * 2.6f)
                    if (arm > 0.42f) (120 + (arm - 0.42f) * 230).toInt() else 0
                }
                BeatTheme.DROPS -> {
                    val seed = (x * 7 + 3) % side
                    val drop = (seed + phase * 5.2f) % (side + 3f)
                    val dy = drop - y
                    when {
                        dy in 0f..0.9f -> 255
                        dy in 0.9f..2.1f -> 145
                        dy in 2.1f..3.2f -> 65
                        else -> 0
                    }
                }
            }
            p[i] = v.coerceIn(0, 255)
        }
        return GlyphFrameData(p = p.toList(), d = 48)
    }

    fun renderLevelFrame(
        device: GlyphDevice,
        level: Float,
        style: LevelBarStyle = LevelBarStyle.BOTTOM_UP,
        maxBrightness: Int = 255
    ): GlyphFrameData {
        val clamped = level.coerceIn(0f, 1f)
        val bright = maxBrightness.coerceIn(40, 255)
        val dim = (bright * 0.10f).toInt().coerceAtLeast(10)
        val side = device.side
        val c = (side - 1) / 2f
        val r = side / 2f
        val coords = coordsFor(device)
        val p = IntArray(coords.size) { dim }
        for (i in coords.indices) {
            val (x, y) = coords[i]
            val dx = x - c
            val dy = y - c
            val dist = kotlin.math.hypot(dx, dy)
            val on = when (style) {
                LevelBarStyle.BOTTOM_UP -> y >= side - clamped * side
                LevelBarStyle.RING -> {
                    if (dist < r * 0.62f || dist > r * 1.0f) false
                    else {
                        // Top-clockwise angle 0..1
                        val a = ((kotlin.math.atan2(dx, -dy) + 2.0 * Math.PI) % (2.0 * Math.PI)) / (2.0 * Math.PI)
                        a <= clamped
                    }
                }
                LevelBarStyle.RADIAL -> dist <= clamped * r
                LevelBarStyle.MIRROR -> {
                    val half = side / 2f
                    kotlin.math.abs(y - c) <= clamped * half
                }
                LevelBarStyle.DOTS -> {
                    val row = (side - 1) - y
                    row < (clamped * side).toInt() && (x % 2 == 0 || y % 2 == 0)
                }
            }
            p[i] = if (on) bright else if (style == LevelBarStyle.RING && dist < r * 0.62f) 0 else dim
        }
        return GlyphFrameData(p = p.toList(), d = 120)
    }
}
