package app.altsquad.glyphgallery.generative.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Clean-room deterministic 60 FPS Glyph matrix generator producing binary 12-bit frames (0 / 4095).
 *
 * Visual profiles:
 * - `engineId == 2` (sharp/diode): angular Manhattan/diamond bursts with staccato cluster resets.
 * - Any other `engineId` (default `1`, soft/chemical): organic Euclidean cluster blooms and waves.
 *
 * The grid layout is derived from `config.zoneCount` (default `169` = 13x13 row-major) so other
 * devices can pass a different zone count without altering the generator core.
 */
object GlyphMatrixGenerator {

    private const val ON = GlyphGenerationDefaults.MAX_BRIGHTNESS_12BIT

    fun generate(config: GeneratorConfig): GlyphMatrix {
        val prng = DeterministicPrng.fromParameters(
            seed = config.seed,
            algoVersion = config.algoVersion,
            engineId = config.engineId,
            mode = config.mode
        )
        val layout = GridLayout.forZoneCount(config.zoneCount)
        val frames = ArrayList<IntArray>(config.frameCount)
        val leadIn = config.leadInFrames.coerceIn(0, config.frameCount)

        // Lead-in silence: strictly all-zero frames before the first lit zone.
        repeat(leadIn) {
            frames.add(IntArray(config.zoneCount))
        }

        val activeFrames = config.frameCount - leadIn
        if (activeFrames <= 0) {
            return GlyphMatrix(fps = config.fps, zoneCount = config.zoneCount, frames = frames)
        }

        val isSharp = config.engineId == GlyphGenerationDefaults.ENGINE_SHARP
        val anchors = pickAnchors(layout, prng, isSharp)

        if (config.mode == GenerationMode.NOTIFICATION) {
            generateNotificationFrames(frames, layout, config, activeFrames, anchors, prng, isSharp)
        } else {
            generateRingtoneFrames(frames, layout, config, activeFrames, anchors, prng, isSharp)
        }

        return GlyphMatrix(
            fps = config.fps,
            zoneCount = config.zoneCount,
            frames = frames
        )
    }

    /**
     * Convenience builder with calibrated defaults for RINGTONE (94..236 frames, default 180)
     * and NOTIFICATION (16..30 frames, default 22), plus lead-in in 2..12 zero frames.
     */
    fun defaultConfig(
        seed: String,
        mode: GenerationMode,
        engineId: Int = GlyphGenerationDefaults.ENGINE_SOFT,
        density: Float = GlyphGenerationDefaults.DEFAULT_DENSITY,
        zoneCount: Int = GlyphGenerationDefaults.DEFAULT_ZONE_COUNT,
        fps: Int = GlyphGenerationDefaults.DEFAULT_FPS,
        algoVersion: String = GlyphGenerationDefaults.DEFAULT_ALGO_VERSION,
        seedSourceText: String? = null
    ): GeneratorConfig {
        val prng = DeterministicPrng.fromParameters(seed, algoVersion, engineId, mode)
        val leadIn = if (mode == GenerationMode.RINGTONE) {
            prng.nextInt(4, 10)
        } else {
            prng.nextInt(2, 6)
        }
        return GeneratorConfig(
            seed = seed,
            algoVersion = algoVersion,
            mode = mode,
            engineId = engineId,
            zoneCount = zoneCount,
            fps = fps,
            frameCount = GeneratorConfig.defaultFrameCountFor(mode),
            density = density.coerceIn(0f, 1f),
            leadInFrames = leadIn,
            seedSourceText = seedSourceText
        )
    }

    private fun pickAnchors(
        layout: GridLayout,
        prng: DeterministicPrng,
        isSharp: Boolean
    ): List<Int> {
        val count = if (layout.zoneCount == 1) 1 else prng.nextInt(1, 2)
        val chosen = ArrayList<Int>(count)
        val cx = (layout.cols - 1) * 0.5
        val cy = (layout.rows - 1) * 0.5
        val maxSpan = maxOf(1.0, minOf(layout.cols, layout.rows) * (if (isSharp) 0.42 else 0.30))

        repeat(count) { idx ->
            val angle = prng.nextDouble() * 2.0 * PI + idx * PI
            val radius = (0.12 + prng.nextDouble() * 0.72) * maxSpan
            val x = (cx + cos(angle) * radius).roundToInt().coerceIn(0, layout.cols - 1)
            val y = (cy + sin(angle) * radius).roundToInt().coerceIn(0, layout.rows - 1)
            var zone = layout.indexOf(x, y)
            if (zone < 0 || zone in chosen) {
                zone = prng.nextInt(layout.zoneCount)
            }
            if (zone !in chosen) chosen.add(zone)
        }
        return chosen
    }

    private fun generateNotificationFrames(
        out: MutableList<IntArray>,
        layout: GridLayout,
        config: GeneratorConfig,
        activeFrames: Int,
        anchors: List<Int>,
        prng: DeterministicPrng,
        isSharp: Boolean
    ) {
        val maxRadius = maxOf(2.0, hypot(layout.cols.toDouble(), layout.rows.toDouble()) * (0.28 + 0.34 * config.density))
        val clusterCount = (2 + (config.density * 3f).roundToInt()).coerceAtLeast(1)
        val cellJitter = DoubleArray(layout.zoneCount) { prng.nextDouble() * 1.15 }

        for (step in 0 until activeFrames) {
            val frame = IntArray(config.zoneCount)
            val t = if (activeFrames <= 1) 0.0 else step.toDouble() / (activeFrames - 1).toDouble()

            if (step == 0) {
                // Start cleanly from 1-2 lit anchor points.
                for (a in anchors) frame[a] = ON
                out.add(frame)
                continue
            }

            if (isSharp) {
                // Crisp diamond expansion with a quick mid-blink split for diode feel.
                val inSecondPulse = t > 0.52 && t < 0.86
                val localRadius = when {
                    t <= 0.42 -> 0.9 + (t / 0.42) * maxRadius * 0.95
                    t <= 0.52 -> 0.0 // brief crisp blackout
                    inSecondPulse -> {
                        val u = (t - 0.52) / 0.34
                        0.8 + (1.0 - abs(u * 2.0 - 1.0)) * maxRadius * 0.72
                    }
                    else -> 0.0
                }
                if (localRadius > 0.0) {
                    val shell = 1.05 + config.density * 1.25
                    for (z in 0 until layout.zoneCount) {
                        val d = minDistance(layout, z, anchors, manhattan = true)
                        val cross = isAxisAligned(layout, z, anchors) && d <= localRadius + 0.6
                        if (abs(d - localRadius) <= shell || cross || d <= 0.6) {
                            if (cellJitter[z] <= 0.45 + config.density * 0.8) {
                                frame[z] = ON
                            }
                        }
                    }
                }
                if (frame.none { it != 0 } && t < 0.9 && !inSecondPulse && t <= 0.42) {
                    for (a in anchors) frame[a] = ON
                }
            } else {
                // Soft/chemical organic bloom from anchor points then gentle concentric decay.
                val envelope = sin(t * PI).coerceIn(0.0, 1.0)
                val radius = 0.7 + envelope * maxRadius
                val coreFloor = if (t < 0.65) 0.4 else 0.0
                var lit = 0
                for (z in 0 until layout.zoneCount) {
                    val d = minDistance(layout, z, anchors, manhattan = false)
                    val organicOffset = (cellJitter[z] - 0.55) * (0.9 + 0.6 * (1.0 - config.density))
                    val target = radius + organicOffset
                    val insideCluster = d <= target && (d >= coreFloor * radius * 0.3 || step <= clusterCount)
                    if (insideCluster && lit < (config.zoneCount * (0.18 + config.density * 0.58)).roundToInt().coerceAtLeast(1)) {
                        frame[z] = ON
                        lit++
                    }
                }
                if (lit == 0 && t < 0.85) {
                    for (a in anchors) frame[a] = ON
                }
            }
            out.add(frame)
        }
    }

    private fun generateRingtoneFrames(
        out: MutableList<IntArray>,
        layout: GridLayout,
        config: GeneratorConfig,
        activeFrames: Int,
        initialAnchors: List<Int>,
        prng: DeterministicPrng,
        isSharp: Boolean
    ) {
        val gridDiagonal = maxOf(2.0, hypot(layout.cols.toDouble(), layout.rows.toDouble()))
        val maxLitCap = (layout.zoneCount * (0.12 + config.density * 0.62)).roundToInt().coerceAtLeast(2)
        val cellBias = DoubleArray(layout.zoneCount) { prng.nextDouble() }

        // Build rhythmic cluster phrases (~14..26 frames each) so 60 FPS trigger extraction gets rich beats.
        val phraseLen = if (isSharp) {
            prng.nextInt(12, 18)
        } else {
            prng.nextInt(16, 24)
        }
        val phraseCount = ceil(activeFrames / phraseLen.toDouble()).toInt().coerceAtLeast(1)
        val phraseAnchors = ArrayList<List<Int>>(phraseCount)
        phraseAnchors.add(initialAnchors)
        for (p in 1 until phraseCount) {
            phraseAnchors.add(pickAnchors(layout, prng, isSharp))
        }

        val currentGrid = BooleanArray(layout.zoneCount)
        val nextGrid = BooleanArray(layout.zoneCount)

        for (step in 0 until activeFrames) {
            val frame = IntArray(config.zoneCount)
            val phraseIdx = (step / phraseLen).coerceIn(0, phraseCount - 1)
            val localStep = step % phraseLen
            val u = localStep.toDouble() / maxOf(1, phraseLen - 1).toDouble()
            val anchors = phraseAnchors[phraseIdx]

            if (step == 0) {
                // Guarantee 1-2 initial active seed points before cluster expansion.
                for (a in anchors) {
                    frame[a] = ON
                    currentGrid[a] = true
                }
                out.add(frame)
                continue
            }

            if (isSharp) {
                // Sharp/diode profile: crisp diamond bursts, diagonal spokes, and decisive staccato gaps.
                val gapStart = 0.62 + config.density * 0.14
                if (u >= gapStart && phraseIdx < phraseCount - 1) {
                    // Explicit off-gap between sharp bursts.
                    currentGrid.fill(false)
                    out.add(frame)
                    continue
                }
                val burstProgress = (u / gapStart).coerceIn(0.0, 1.0)
                val diamondRadius = 0.5 + burstProgress * gridDiagonal * (0.34 + 0.30 * config.density)
                val thickness = 0.9 + config.density * 1.1
                val phaseSpin = phraseIdx % 2 == 0
                val candidates = ArrayList<Int>()
                for (z in 0 until layout.zoneCount) {
                    val dMan = minDistance(layout, z, anchors, manhattan = true)
                    val onRing = abs(dMan - diamondRadius) <= thickness
                    val onSpoke = isSpokeCell(layout, z, anchors, diagonal = !phaseSpin) &&
                        dMan <= diamondRadius + 0.5
                    val seedCore = localStep <= 2 && dMan <= 0.6
                    val densityKeep = cellBias[z] <= (0.38 + config.density * 0.62)
                    if (seedCore || ((onRing || onSpoke) && densityKeep)) {
                        candidates.add(z)
                    }
                }
                applyCandidates(candidates, frame, currentGrid, maxLitCap)
            } else {
                // Soft/chemical profile: organic cellular cluster growth & drifting wave ripples.
                if (localStep == 0) {
                    currentGrid.fill(false)
                    for (a in anchors) currentGrid[a] = true
                } else {
                    val waveRadius = 0.8 + sin(u * PI) * gridDiagonal * (0.28 + 0.32 * config.density)
                    val allowGrowth = u < 0.72
                    nextGrid.fill(false)
                    for (z in 0 until layout.zoneCount) {
                        val neighbors = countNeighbors(layout, z, currentGrid)
                        val d = minDistance(layout, z, anchors, manhattan = false)
                        val ripple = sin(d * 0.95 - localStep * 0.42 + phraseIdx * 0.7)
                        val organicProb = 0.25 + config.density * 0.68
                        val stayLit = currentGrid[z] && (neighbors in 1..6 || d <= waveRadius * 0.55) && u < 0.88
                        val ignite = allowGrowth && !currentGrid[z] &&
                            ((neighbors >= 1 && d <= waveRadius + 0.85 && cellBias[z] <= organicProb) ||
                                (abs(d - waveRadius) <= 0.85 && ripple > 0.15 - config.density * 0.35))
                        if (stayLit || ignite) {
                            nextGrid[z] = true
                        }
                    }
                    // Keep anchor gently pulsing during initial expansion.
                    if (localStep <= 4) {
                        for (a in anchors) nextGrid[a] = true
                    }
                    System.arraycopy(nextGrid, 0, currentGrid, 0, config.zoneCount)
                }

                val candidates = ArrayList<Int>()
                for (z in 0 until layout.zoneCount) {
                    if (currentGrid[z]) candidates.add(z)
                }
                if (candidates.isEmpty() && u < 0.78) {
                    candidates.addAll(anchors)
                }
                applyCandidates(candidates, frame, currentGrid, maxLitCap)
            }

            out.add(frame)
        }
    }

    private fun applyCandidates(
        candidates: List<Int>,
        frame: IntArray,
        state: BooleanArray,
        maxLit: Int
    ) {
        if (candidates.size <= maxLit) {
            state.fill(false)
            for (idx in candidates) {
                frame[idx] = ON
                state[idx] = true
            }
            return
        }
        // Deterministically thin oversized sets evenly across indices.
        state.fill(false)
        val stride = candidates.size.toDouble() / maxLit.toDouble()
        for (i in 0 until maxLit) {
            val pick = candidates[(i * stride).toInt().coerceIn(0, candidates.lastIndex)]
            frame[pick] = ON
            state[pick] = true
        }
    }

    private fun minDistance(
        layout: GridLayout,
        zone: Int,
        anchors: List<Int>,
        manhattan: Boolean
    ): Double {
        val x = layout.xOf(zone)
        val y = layout.yOf(zone)
        var best = Double.MAX_VALUE
        for (a in anchors) {
            val dx = abs(x - layout.xOf(a)).toDouble()
            val dy = abs(y - layout.yOf(a)).toDouble()
            val d = if (manhattan) dx + dy else hypot(dx, dy)
            if (d < best) best = d
        }
        return best
    }

    private fun isAxisAligned(layout: GridLayout, zone: Int, anchors: List<Int>): Boolean {
        val x = layout.xOf(zone)
        val y = layout.yOf(zone)
        return anchors.any { a -> x == layout.xOf(a) || y == layout.yOf(a) }
    }

    private fun isSpokeCell(
        layout: GridLayout,
        zone: Int,
        anchors: List<Int>,
        diagonal: Boolean
    ): Boolean {
        val x = layout.xOf(zone)
        val y = layout.yOf(zone)
        return anchors.any { a ->
            val dx = abs(x - layout.xOf(a))
            val dy = abs(y - layout.yOf(a))
            if (diagonal) dx == dy else (dx == 0 || dy == 0)
        }
    }

    private fun countNeighbors(layout: GridLayout, zone: Int, grid: BooleanArray): Int {
        val x = layout.xOf(zone)
        val y = layout.yOf(zone)
        var count = 0
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val n = layout.indexOf(x + dx, y + dy)
                if (n >= 0 && grid[n]) count++
            }
        }
        return count
    }

    internal data class GridLayout(
        val zoneCount: Int,
        val cols: Int,
        val rows: Int
    ) {
        fun xOf(zone: Int): Int = zone % cols
        fun yOf(zone: Int): Int = zone / cols

        fun indexOf(x: Int, y: Int): Int {
            if (x !in 0 until cols || y !in 0 until rows) return -1
            val idx = y * cols + x
            return if (idx in 0 until zoneCount) idx else -1
        }

        companion object {
            fun forZoneCount(zoneCount: Int): GridLayout {
                val root = sqrt(zoneCount.toDouble()).roundToInt()
                return if (root * root == zoneCount) {
                    GridLayout(zoneCount = zoneCount, cols = root, rows = root)
                } else {
                    val cols = ceil(sqrt(zoneCount.toDouble())).toInt().coerceAtLeast(1)
                    val rows = ceil(zoneCount / cols.toDouble()).toInt().coerceAtLeast(1)
                    GridLayout(zoneCount = zoneCount, cols = cols, rows = rows)
                }
            }
        }
    }
}
