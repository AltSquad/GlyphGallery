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

    fun renderBeatFrame(
        device: GlyphDevice,
        theme: BeatTheme,
        phase: Float,
        audioBands: FloatArray? = null,
        audioWaveform: FloatArray? = null,
        audioEnergy: Float = -1f
    ): GlyphFrameData {
        val side = device.side
        val c = (side - 1) / 2f
        val r = side / 2f
        val coords = coordsFor(device)
        val p = IntArray(coords.size)
        val live = audioBands != null && audioBands.isNotEmpty()
        fun bandAt(norm: Float): Float {
            if (!live) {
                return (sin(phase * 2.4f + norm * 5.8f) * 0.5f + 0.5f) * 0.72f +
                    (sin(phase * 4.1f + norm * 9.2f) * 0.5f + 0.5f) * 0.28f
            }
            val pos = norm.coerceIn(0f, 1f) * (audioBands!!.size - 1)
            val lo = pos.toInt()
            val hi = (lo + 1).coerceAtMost(audioBands.lastIndex)
            val frac = pos - lo
            return (audioBands[lo] * (1f - frac) + audioBands[hi] * frac).coerceIn(0f, 1f)
        }
        val bass = if (live) ((audioBands!![0] + audioBands.getOrElse(1) { 0f } + audioBands.getOrElse(2) { 0f }) / 3f).coerceIn(0f, 1f)
        else (sin(phase * 2.2f) * 0.5f + 0.5f)
        val mid = if (live) bandAt(0.45f) else (sin(phase * 3.1f + 1.1f) * 0.5f + 0.5f)
        val high = if (live) bandAt(0.85f) else (sin(phase * 4.7f + 2.3f) * 0.5f + 0.5f)
        val energy = if (audioEnergy >= 0f) audioEnergy.coerceIn(0f, 1f)
        else if (live) ((bass + mid + high) / 3f) else bass

        for (i in coords.indices) {
            val (x, y) = coords[i]
            val dx = x - c
            val dy = y - c
            val dist = kotlin.math.hypot(dx, dy)
            val ang = kotlin.math.atan2(dy, dx)
            val v = when (theme) {
                BeatTheme.EQUALIZER -> {
                    val colNorm = kotlin.math.abs((x - c) / c.coerceAtLeast(1f))
                    val h = (0.06f + bandAt(colNorm) * 0.94f).coerceIn(0f, 1f)
                    val barTop = side - h * side
                    when {
                        y < barTop - 0.5f -> 0
                        y < barTop + 0.9f -> 255 // bright peak cap
                        else -> (135 + ((y - barTop) / side) * 110).toInt()
                    }
                }
                BeatTheme.PULSE -> {
                    val ringR = (0.18f + bass * 0.80f) * r
                    val outerR = (0.30f + mid * 0.68f) * r
                    val coreR = (0.10f + bass * 0.30f) * r
                    val wMain = (1f - kotlin.math.abs(dist - ringR) / 1.15f).coerceIn(0f, 1f)
                    val wOuter = (1f - kotlin.math.abs(dist - outerR) / 0.95f).coerceIn(0f, 1f)
                    val core = if (dist <= coreR) 255 else 0
                    maxOf(core, (wMain * 245).toInt(), (wOuter * 145).toInt())
                }
                BeatTheme.VINYL -> {
                    val normAng = ((ang + Math.PI.toFloat()) / (2f * Math.PI.toFloat()))
                    val radialAmp = bandAt(normAng)
                    val hub = dist < r * (0.18f + bass * 0.14f)
                    val groove = kotlin.math.abs(dist - r * (0.50f + radialAmp * 0.38f)) < 0.85f
                    val strobe = kotlin.math.abs(dist - r * 0.82f) < 0.6f &&
                        kotlin.math.abs(sin((ang - phase * (1.2f + energy * 2.2f)) * 2f)) > (0.72f - high * 0.25f)
                    when {
                        hub -> 255
                        groove -> (150 + radialAmp * 105).toInt()
                        strobe -> 220
                        else -> 0
                    }
                }
                BeatTheme.WAVEFORM -> {
                    val hasWave = audioWaveform != null && audioWaveform.isNotEmpty()
                    val sample = if (hasWave) {
                        val wi = (x.toFloat() / (side - 1).coerceAtLeast(1) * (audioWaveform!!.size - 1)).toInt()
                        audioWaveform[wi].coerceIn(-1f, 1f)
                    } else {
                        sin(x / side.toFloat() * 6.283f + phase * 2.6f) * (0.35f + 0.55f * mid)
                    }
                    val wy = c + sample * (r * 0.88f)
                    val d = kotlin.math.abs(y - wy)
                    when {
                        d < 0.72f -> 255
                        d < 1.55f -> 125
                        else -> 0
                    }
                }
                BeatTheme.SPECTRUM_RING -> {
                    val normAng = ((ang + Math.PI.toFloat()) / (2f * Math.PI.toFloat()))
                    // Mirror spectrum left-right symmetrically around circle
                    val sym = kotlin.math.abs(normAng * 2f - 1f)
                    val bVal = bandAt(sym)
                    val innerR = r * (0.86f - bVal * 0.58f)
                    if (dist >= innerR && dist <= r * 0.98f) (130 + bVal * 125).toInt()
                    else if (dist < r * 0.16f && bass > 0.25f) (150 + bass * 105).toInt()
                    else 0
                }
                BeatTheme.HORIZON -> {
                    val colNorm = kotlin.math.abs((x - c) / c.coerceAtLeast(1f))
                    val bVal = bandAt(colNorm)
                    val amp = (0.5f + bVal * (r * 0.92f))
                    val d = kotlin.math.abs(y - c)
                    when {
                        d <= amp * 0.45f -> 255
                        d <= amp -> 145
                        else -> 0
                    }
                }
                BeatTheme.SPIRAL -> {
                    val twist = 0.55f + mid * 1.15f
                    val arm = sin(ang * 2f + dist * twist - phase * (1.8f + bass * 2.8f))
                    val thresh = (0.58f - energy * 0.36f).coerceIn(0.15f, 0.70f)
                    if (arm > thresh) (125 + ((arm - thresh) / (1f - thresh)) * 130).toInt() else 0
                }
                BeatTheme.DROPS -> {
                    val colNorm = kotlin.math.abs((x - c) / c.coerceAtLeast(1f))
                    val bVal = bandAt(colNorm)
                    val head = (side - 1) - (bVal * (side - 1))
                    val tail = (y - head)
                    when {
                        y >= head && tail < 1.1f -> 255
                        y >= head && tail < 3.6f && bVal > 0.12f -> (185 - tail * 35).toInt()
                        y == side - 1 && bVal > 0.04f -> 95
                        else -> 0
                    }
                }
            }
            p[i] = v.coerceIn(0, 255)
        }
        return GlyphFrameData(p = p.toList(), d = 40)
    }

    fun renderLevelFrame(
        device: GlyphDevice,
        level: Float,
        style: LevelBarStyle = LevelBarStyle.BOTTOM_UP,
        maxBrightness: Int = 255,
        phase: Float = 0f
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
            val valOut: Int = when (style) {
                LevelBarStyle.BOTTOM_UP -> {
                    val top = side - clamped * side
                    when {
                        y >= top + 0.6f -> bright
                        y >= top - 0.3f -> bright
                        else -> dim
                    }
                }
                LevelBarStyle.RING -> {
                    if (dist < r * 0.60f || dist > r * 1.0f) {
                        if (dist < r * 0.56f) 0 else dim
                    } else {
                        val a = ((kotlin.math.atan2(dx, -dy) + 2.0 * Math.PI) % (2.0 * Math.PI)) / (2.0 * Math.PI)
                        if (a <= clamped) bright else dim
                    }
                }
                LevelBarStyle.RADIAL -> {
                    val lim = clamped * r
                    when {
                        dist <= lim - 0.5f -> (bright * 0.85f).toInt()
                        dist <= lim + 0.4f -> bright
                        else -> dim
                    }
                }
                LevelBarStyle.MIRROR -> {
                    val half = side / 2f
                    if (kotlin.math.abs(y - c) <= clamped * half) bright else dim
                }
                LevelBarStyle.DOTS -> {
                    val row = (side - 1) - y
                    if (row < (clamped * side).toInt() && (x % 2 == 0 || y % 2 == 0)) bright else dim
                }
                LevelBarStyle.BATTERY -> {
                    // Horizontal battery outline centered vertically
                    val bx0 = (side * 0.14f).toInt()
                    val bx1 = (side * 0.80f).toInt()
                    val by0 = (side * 0.28f).toInt()
                    val by1 = (side * 0.72f).toInt()
                    val capX = bx1 + 1
                    val capY0 = (side * 0.40f).toInt()
                    val capY1 = (side * 0.60f).toInt()
                    val isBorder = ((x == bx0 || x == bx1) && y in by0..by1) ||
                        ((y == by0 || y == by1) && x in bx0..bx1)
                    val isCap = x == capX && y in capY0..capY1
                    val isInside = x in (bx0 + 1) until bx1 && y in (by0 + 1) until by1
                    val fillW = (bx1 - bx0 - 1).coerceAtLeast(1)
                    val fillEnd = bx0 + 1 + (clamped * fillW).toInt()
                    when {
                        isBorder || isCap -> (bright * 0.72f).toInt()
                        isInside && x < fillEnd -> {
                            val pulse = if (clamped < 0.20f) (0.55f + 0.45f * sin(phase * 6f)) else 1f
                            (bright * pulse).toInt()
                        }
                        else -> 0
                    }
                }
                LevelBarStyle.WAVE -> {
                    val waveOff = sin(x / side.toFloat() * 6.283f + phase * 4.5f) * (side * 0.08f)
                    val top = side - clamped * side + waveOff
                    when {
                        kotlin.math.abs(y - top) < 0.85f -> bright
                        y > top -> (bright * 0.78f).toInt()
                        else -> dim
                    }
                }
                LevelBarStyle.ARC_GAUGE -> {
                    if (dist < r * 0.56f || dist > r * 1.0f) {
                        0
                    } else {
                        // 270-degree bottom-open gauge (-135 deg to +135 deg from top)
                        val deg = Math.toDegrees(kotlin.math.atan2(dx.toDouble(), (-dy).toDouble())) // -180..180, 0 at top
                        if (kotlin.math.abs(deg) > 135.0) {
                            0
                        } else {
                            val norm = ((deg + 135.0) / 270.0).toFloat()
                            when {
                                norm <= clamped - 0.04f -> (bright * 0.82f).toInt()
                                kotlin.math.abs(norm - clamped) <= 0.05f -> bright
                                else -> dim
                            }
                        }
                    }
                }
            }
            p[i] = valOut.coerceIn(0, 255)
        }
        return GlyphFrameData(p = p.toList(), d = 60)
    }
}
