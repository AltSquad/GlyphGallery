package app.altsquad.glyphgallery.generative.core

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Clean-room deterministic 60 FPS Glyph matrix generator producing strictly binary 12-bit frames
 * (`0` or `4095`).
 *
 * Refined symmetry & motion profiles:
 * - `engineId == 1` ("chemical"):
 *   - Strict diagonal/transposed symmetry on EVERY frame: `grid[r][c] == grid[c][r]`.
 *   - Smooth 2D scalar field (2-4 slow sinusoids + Gaussian blobs + interference waves)
 *     symmetrized as `(F(r,c,t) + F(c,r,t)) / 2`, binarized by a dynamic threshold `threshold(t)`.
 *   - Lead-in: 4-10 zero frames; ramp-up over ~6-8 frames from 1-2 points into connected
 *     clusters/rings (~15-50% activity, typically 20-60/169 cells, rare peaks up to ~85);
 *     smooth fade-out over the last ~8-12 frames collapsing to 0.
 *
 * - `engineId == 2` ("diode"):
 *   - Strict 4-axis mirror symmetry on EVERY frame:
 *     `grid[r][c] == grid[r][side-1-c] == grid[side-1-r][c] == grid[side-1-r][side-1-c]`.
 *     Does NOT impose diagonal transposition symmetry.
 *   - Discrete symmetric 2-frame-memory automaton / dual-phase oscillator:
 *     - Lead-in: 2-6 zero frames; starts from 1-4 symmetric points; sparse geometric shapes
 *       (~8-27/169 cells, i.e. ~5-16%); center `(6,6)` and ray subsets oscillate in antiphase;
 *       optional brief dip to 0 mid-pattern.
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

        repeat(leadIn) {
            frames.add(IntArray(config.zoneCount))
        }

        val activeFrames = config.frameCount - leadIn
        if (activeFrames <= 0) {
            return GlyphMatrix(fps = config.fps, zoneCount = config.zoneCount, frames = frames)
        }

        if (config.engineId == GlyphGenerationDefaults.ENGINE_SHARP) {
            generateDiodeFrames(frames, layout, config, activeFrames, prng)
        } else {
            generateChemicalFrames(frames, layout, config, activeFrames, prng)
        }

        return GlyphMatrix(
            fps = config.fps,
            zoneCount = config.zoneCount,
            frames = frames
        )
    }

    /**
     * Convenience builder with calibrated defaults per mode & engine profile:
     * - `RINGTONE`: 94..236 frames (default 180)
     * - `NOTIFICATION`: 16..30 frames (default 22)
     * - `engineId == 1` ("chemical"): `leadInFrames` in 4..10
     * - `engineId == 2` ("diode"): `leadInFrames` in 2..6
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
        val leadIn = if (engineId == GlyphGenerationDefaults.ENGINE_SHARP) {
            prng.nextInt(
                GlyphGenerationDefaults.DIODE_MIN_LEAD_IN,
                GlyphGenerationDefaults.DIODE_MAX_LEAD_IN
            )
        } else {
            prng.nextInt(
                GlyphGenerationDefaults.CHEMICAL_MIN_LEAD_IN,
                GlyphGenerationDefaults.CHEMICAL_MAX_LEAD_IN
            )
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

    // -------------------------------------------------------------------------
    // engineId = 1 ("chemical"): diagonal symmetry grid[r][c] == grid[c][r]
    // -------------------------------------------------------------------------

    private data class WaveComponent(
        val freqR: Double,
        val freqC: Double,
        val phase: Double,
        val driftSpeed: Double,
        val weight: Double
    )

    private data class BlobComponent(
        val baseR: Double,
        val baseC: Double,
        val ampR: Double,
        val ampC: Double,
        val speed: Double,
        val phase: Double,
        val sigma: Double,
        val weight: Double
    )

    private fun generateChemicalFrames(
        out: MutableList<IntArray>,
        layout: GridLayout,
        config: GeneratorConfig,
        activeFrames: Int,
        prng: DeterministicPrng
    ) {
        val isSquare = layout.rows == layout.cols && layout.rows * layout.cols == layout.zoneCount
        val side = layout.cols

        // 2-4 slow 2D sinusoids for smooth organic interference ripples.
        val waveCount = prng.nextInt(2, 4)
        val waves = List(waveCount) {
            val baseFreq = 0.28 + prng.nextDouble() * 0.42
            val angle = prng.nextDouble() * 2.0 * PI
            WaveComponent(
                freqR = cos(angle) * baseFreq,
                freqC = sin(angle) * baseFreq,
                phase = prng.nextDouble() * 2.0 * PI,
                driftSpeed = (if (prng.nextFloat() < 0.5f) -1.0 else 1.0) * (0.04 + prng.nextDouble() * 0.08),
                weight = 0.35 + prng.nextDouble() * 0.45
            )
        }

        // 2-3 drifting off-diagonal Gaussian blobs so clusters stay connected and avoid H+V mirroring.
        val blobCount = prng.nextInt(2, 3)
        val blobs = List(blobCount) { idx ->
            val bias = if (idx == 0) 0.16 else 0.78
            BlobComponent(
                baseR = (side - 1) * (0.18 + bias * 0.62 + (prng.nextDouble() - 0.5) * 0.22),
                baseC = (side - 1) * (0.12 + prng.nextDouble() * 0.76),
                ampR = side * (0.08 + prng.nextDouble() * 0.14),
                ampC = side * (0.08 + prng.nextDouble() * 0.14),
                speed = 0.04 + prng.nextDouble() * 0.07,
                phase = prng.nextDouble() * 2.0 * PI,
                sigma = maxOf(1.6, side * (0.17 + prng.nextDouble() * 0.11)),
                weight = 0.95 + prng.nextDouble() * 0.75
            )
        }

        // Envelope timing: ~6-8 frame ramp-up, ~8-12 frame fade-out (scaled down for short notifications).
        val rampFrames = if (config.mode == GenerationMode.NOTIFICATION) {
            minOf(6, maxOf(3, activeFrames / 4))
        } else {
            minOf(prng.nextInt(6, 8), maxOf(3, activeFrames / 4))
        }
        val fadeFrames = if (config.mode == GenerationMode.NOTIFICATION) {
            minOf(7, maxOf(4, activeFrames / 3))
        } else {
            minOf(prng.nextInt(8, 12), maxOf(4, activeFrames / 3))
        }

        // Target active fraction corridor: 15%..50% (typically 20..60/169, rare peaks up to ~85).
        val minActiveCount = maxOf(1, (layout.zoneCount * 0.14).roundToInt())
        val baseFraction = (0.16 + config.density * 0.24).coerceIn(0.15, 0.42)
        val peakFraction = (baseFraction + 0.10).coerceIn(0.24, 0.50)

        // Precompute canonical upper-triangle pairs for exact diagonal symmetry.
        val canonicalGroups = ArrayList<IntArray>()
        if (isSquare) {
            for (r in 0 until side) {
                for (c in r until side) {
                    val idx1 = r * side + c
                    val idx2 = c * side + r
                    canonicalGroups.add(if (idx1 == idx2) intArrayOf(idx1) else intArrayOf(idx1, idx2))
                }
            }
        } else {
            for (z in 0 until layout.zoneCount) {
                canonicalGroups.add(intArrayOf(z))
            }
        }

        val field = DoubleArray(layout.zoneCount)
        val groupScores = DoubleArray(canonicalGroups.size)

        for (step in 0 until activeFrames) {
            val frame = IntArray(layout.zoneCount)
            val t = step.toDouble()

            // Smooth scalar field F(r, c, t) symmetrized as (F(r,c,t) + F(c,r,t)) / 2.
            if (isSquare) {
                for (r in 0 until side) {
                    for (c in r until side) {
                        val fRC = evalChemicalScalar(r.toDouble(), c.toDouble(), t, waves, blobs)
                        val fCR = evalChemicalScalar(c.toDouble(), r.toDouble(), t, waves, blobs)
                        val sym = 0.5 * (fRC + fCR)
                        field[r * side + c] = sym
                        field[c * side + r] = sym
                    }
                }
            } else {
                for (z in 0 until layout.zoneCount) {
                    val r = layout.yOf(z).toDouble()
                    val c = layout.xOf(z).toDouble()
                    field[z] = evalChemicalScalar(r, c, t, waves, blobs)
                }
            }

            // Compute envelope in [0, 1] for ramp-up, undulating steady state, and fade-out.
            val fadeStart = activeFrames - fadeFrames
            val envelope = when {
                step == 0 -> 0.0
                step < rampFrames -> smoothstep(step.toDouble() / rampFrames.toDouble())
                step >= fadeStart -> {
                    val u = ((activeFrames - 1 - step).toDouble() / maxOf(1, fadeFrames - 1).toDouble())
                        .coerceIn(0.0, 1.0)
                    smoothstep(u)
                }
                else -> {
                    val breath = 0.5 + 0.5 * sin(t * 0.17 + prngSeedOffset(waves))
                    0.78 + 0.22 * breath
                }
            }

            // Collapse cleanly to 0 on the final fade frame(s).
            if (step == activeFrames - 1 && fadeFrames >= 3) {
                out.add(frame)
                continue
            }

            // Derive dynamic target count (strictly starting with 1-2 lit cells on step 0).
            val targetCount = if (step == 0) {
                1
            } else if (step >= fadeStart && envelope < 0.08) {
                0
            } else {
                val frac = if (step < rampFrames) {
                    baseFraction * envelope
                } else if (step >= fadeStart) {
                    baseFraction * envelope
                } else {
                    val pulse = 0.5 + 0.5 * sin(t * 0.22 + waves[0].phase)
                    (baseFraction + (peakFraction - baseFraction) * pulse * 0.85)
                }
                val rareCap = (layout.zoneCount * 0.50).roundToInt().coerceAtLeast(minActiveCount)
                val raw = (layout.zoneCount * frac).roundToInt()
                if (step >= fadeStart || step < rampFrames) {
                    raw.coerceIn(0, rareCap)
                } else {
                    raw.coerceIn(minActiveCount, rareCap)
                }
            }

            if (targetCount == 0) {
                out.add(frame)
                continue
            }

            // Compute threshold(t) directly from sorted symmetric group scores so paired
            // cells (r, c) and (c, r) are ALWAYS toggled together (exact diagonal symmetry).
            for (g in canonicalGroups.indices) {
                groupScores[g] = field[canonicalGroups[g][0]]
            }
            val order = canonicalGroups.indices.sortedByDescending { groupScores[it] }

            // On step 0 prefer a diagonal cell (or top peak pair) so initial count is strictly 1-2.
            if (step == 0) {
                val firstGroup = canonicalGroups[order[0]]
                for (idx in firstGroup) frame[idx] = ON
                out.add(frame)
                continue
            }

            var litCount = 0
            var threshold = Double.POSITIVE_INFINITY
            for (rank in order.indices) {
                val g = order[rank]
                val group = canonicalGroups[g]
                val score = groupScores[g]
                if (litCount + group.size > targetCount && litCount >= 1) {
                    break
                }
                threshold = score
                litCount += group.size
                if (litCount >= targetCount) break
            }

            // Binarize field by threshold(t).
            for (z in 0 until layout.zoneCount) {
                if (field[z] >= threshold) {
                    frame[z] = ON
                }
            }

            out.add(frame)
        }
    }

    private fun evalChemicalScalar(
        r: Double,
        c: Double,
        t: Double,
        waves: List<WaveComponent>,
        blobs: List<BlobComponent>
    ): Double {
        var value = 0.0
        for (w in waves) {
            value += w.weight * sin(r * w.freqR + c * w.freqC + w.phase + t * w.driftSpeed)
        }
        for (b in blobs) {
            val br = b.baseR + sin(t * b.speed + b.phase) * b.ampR
            val bc = b.baseC + cos(t * b.speed * 0.87 + b.phase * 1.3) * b.ampC
            val dr = r - br
            val dc = c - bc
            val distSq = dr * dr + dc * dc
            value += b.weight * exp(-distSq / (2.0 * b.sigma * b.sigma))
        }
        // Subtle radial interference term with slow drift.
        val radial = hypot(r - 3.5, c - 3.5)
        value += 0.28 * cos(radial * 0.72 - t * 0.14)
        return value
    }

    private fun prngSeedOffset(waves: List<WaveComponent>): Double =
        waves.firstOrNull()?.phase ?: 0.0

    // -------------------------------------------------------------------------
    // engineId = 2 ("diode"): 4-axis H+V mirror symmetry + 2-frame memory
    // -------------------------------------------------------------------------

    private fun generateDiodeFrames(
        out: MutableList<IntArray>,
        layout: GridLayout,
        config: GeneratorConfig,
        activeFrames: Int,
        prng: DeterministicPrng
    ) {
        val cols = layout.cols
        val rows = layout.rows
        val halfCols = (cols + 1) / 2
        val halfRows = (rows + 1) / 2
        val centerR = (rows - 1) / 2
        val centerC = (cols - 1) / 2
        val hasExactCenter = (rows % 2 == 1) && (cols % 2 == 1)

        // Sparse geometric target: ~8-27/169 cells (~5%-16%), slightly scaled by density.
        val minLit = maxOf(1, (layout.zoneCount * (0.045 + config.density * 0.035)).roundToInt())
        val maxLit = maxOf(minLit + 2, (layout.zoneCount * (0.10 + config.density * 0.065)).roundToInt())
            .coerceAtMost(maxOf(4, (layout.zoneCount * 0.22).roundToInt()))

        // Mid-pattern crisp blackout dip (characteristic of diode alerts/ringtones).
        val dipStart = if (config.mode == GenerationMode.RINGTONE && activeFrames >= 30) {
            (activeFrames * (0.44 + prng.nextDouble() * 0.10)).roundToInt()
        } else if (config.mode == GenerationMode.NOTIFICATION && activeFrames >= 12) {
            activeFrames / 2
        } else {
            -1
        }
        val dipLength = if (config.mode == GenerationMode.RINGTONE) {
            prng.nextInt(2, 4)
        } else {
            1
        }

        // Track 2-frame memory in the canonical upper-left quadrant [halfRows x halfCols].
        var prev2 = Array(halfRows) { BooleanArray(halfCols) }
        var prev1 = Array(halfRows) { BooleanArray(halfCols) }

        // Choose anisotropic horizontal/vertical ray masks so patterns do NOT collapse to diagonal symmetry.
        val horizRayBias = prng.nextFloat() < 0.5f
        val startMode = prng.nextInt(3) // 0=center(1), 1=axis pair(2), 2=quad(4)
        val startR = prng.nextInt(0, maxOf(0, halfRows - 1))
        val startC = prng.nextInt(0, maxOf(0, halfCols - 1))

        val initial = Array(halfRows) { BooleanArray(halfCols) }
        when {
            startMode == 0 && hasExactCenter -> initial[centerR][centerC] = true
            startMode == 1 && hasExactCenter -> {
                if (horizRayBias) {
                    val off = prng.nextInt(1, maxOf(1, centerC))
                    initial[centerR][centerC - off] = true
                } else {
                    val off = prng.nextInt(1, maxOf(1, centerR))
                    initial[centerR - off][centerC] = true
                }
            }
            else -> {
                // Force off-diagonal starting quad so even frame 0 breaks diagonal symmetry.
                var r = startR
                var c = startC
                if (r == c && halfCols > 1) c = (c + 1) % halfCols
                if (hasExactCenter && r == centerR && c == centerC && halfCols > 1) c = centerC - 1
                initial[r][c] = true
            }
        }

        // Precompute static anisotropic weights for discrete rule transitions.
        val horizWeight = prng.nextInt(1, 2)
        val vertWeight = if (horizRayBias) horizWeight + 1 else maxOf(1, horizWeight - 1)
        val phaseShift = prng.nextInt(0, 1)

        for (step in 0 until activeFrames) {
            if (dipStart >= 0 && step in dipStart until (dipStart + dipLength)) {
                out.add(IntArray(layout.zoneCount))
                prev2 = prev1
                prev1 = Array(halfRows) { BooleanArray(halfCols) }
                continue
            }

            val current = Array(halfRows) { BooleanArray(halfCols) }
            if (step == 0 || (dipStart >= 0 && step == dipStart + dipLength)) {
                for (r in 0 until halfRows) {
                    for (c in 0 until halfCols) {
                        current[r][c] = initial[r][c]
                    }
                }
            } else {
                val evenPhase = ((step + phaseShift) % 2) == 0
                val reach = 1 + (step / 2) % maxOf(2, maxOf(halfRows, halfCols))
                val raySpanH = if (horizRayBias) reach else maxOf(1, reach - 1)
                val raySpanV = if (horizRayBias) maxOf(1, reach - 1) else reach
                val fullPrev1 = expandQuadrant(prev1, rows, cols)

                for (r in 0 until halfRows) {
                    for (c in 0 until halfCols) {
                        val was1 = prev1[r][c]
                        val was2 = prev2[r][c]
                        val dr = centerR - r
                        val dc = centerC - c

                        // 2-frame memory cellular toggle on the mirrored quadrant.
                        val nH = countAxisNeighbors(fullPrev1, rows, cols, r, c, horizontal = true)
                        val nV = countAxisNeighbors(fullPrev1, rows, cols, r, c, horizontal = false)
                        val nDiag = countDiagNeighbors(fullPrev1, rows, cols, r, c)
                        val score = nH * horizWeight + nV * vertWeight + nDiag

                        val isCenter = hasExactCenter && r == centerR && c == centerC
                        val onHorizRay = hasExactCenter && r == centerR && dc in 1..raySpanH
                        val onVertRay = hasExactCenter && c == centerC && dr in 1..raySpanV
                        val onChevron = dc > 0 && dr > 0 && (dc * 2 == dr + (step % 2) || dr == dc + 1)

                        val alive = when {
                            // Center and ray subsets oscillate in antiphase on even/odd frames.
                            isCenter -> evenPhase
                            onHorizRay -> if (evenPhase) (dc % 2 == 0) else (dc % 2 == 1)
                            onVertRay -> if (evenPhase) (dr % 2 == 1) else (dr % 2 == 0)
                            // Discrete 2-frame-memory automaton rule (born from neighbors, decays after 2 frames).
                            !was1 && !was2 && (score in 1..2 || (onChevron && (step % 3 != 2))) -> true
                            was1 && !was2 && score in 1..3 -> (r + c + step) % 2 == 0
                            was1 && was2 -> false
                            else -> false
                        }
                        current[r][c] = alive
                    }
                }
            }

            // Enforce sparse diode activity band [minLit..maxLit] strictly at quadrant-group granularity
            // so 4-axis mirror symmetry is NEVER broken.
            val frame = buildMirroredFrame(layout, current, rows, cols)
            val litNow = frame.count { it != 0 }
            if (litNow == 0) {
                // Re-ignite symmetric anchor pair / center so diode never degenerates into empty loop.
                if (hasExactCenter) current[centerR][centerC] = true
                if (halfCols > 1) current[centerR.coerceAtLeast(0)][(centerC - 1).coerceAtLeast(0)] = true
            } else if (litNow > maxLit && step > 0) {
                trimQuadrantToBudget(current, rows, cols, layout.zoneCount, maxLit, step, horizRayBias)
            } else if (litNow < minLit && step > 0 && step < activeFrames - 2) {
                // Keep subtle symmetric rays active during steady section.
                if (hasExactCenter) {
                    val rayStep = 1 + (step % maxOf(1, halfCols - 1))
                    if (step % 2 == 0 && centerC - rayStep >= 0) {
                        current[centerR][centerC - rayStep] = true
                    } else if (centerR - minOf(rayStep, centerR) >= 0) {
                        current[centerR - minOf(rayStep, centerR)][centerC] = true
                    }
                }
            }

            out.add(buildMirroredFrame(layout, current, rows, cols))
            prev2 = prev1
            prev1 = current
        }
    }

    private fun trimQuadrantToBudget(
        quad: Array<BooleanArray>,
        rows: Int,
        cols: Int,
        zoneCount: Int,
        maxLit: Int,
        step: Int,
        horizRayBias: Boolean
    ) {
        val activeGroups = ArrayList<Triple<Int, Int, Int>>() // (r, c, cellWeight)
        val centerR = (rows - 1) / 2
        val centerC = (cols - 1) / 2
        for (r in quad.indices) {
            for (c in quad[r].indices) {
                if (!quad[r][c]) continue
                val mr = rows - 1 - r
                val mc = cols - 1 - c
                val w = ((if (r == mr) 1 else 2) * (if (c == mc) 1 else 2))
                activeGroups.add(Triple(r, c, w))
            }
        }
        // Prioritize center + anisotropic ray direction so geometry stays crisp & asymmetric on diagonal.
        activeGroups.sortByDescending { (r, c, _) ->
            val isCenter = (r == centerR && c == centerC)
            val isHorizAxis = r == centerR
            val isVertAxis = c == centerC
            val priority = when {
                isCenter -> 100
                horizRayBias && isHorizAxis -> 60
                !horizRayBias && isVertAxis -> 60
                isHorizAxis || isVertAxis -> 40
                else -> 10 + ((r * 3 + c * 7 + step) % 15)
            }
            priority
        }
        for (r in quad.indices) quad[r].fill(false)
        var used = 0
        for ((r, c, weight) in activeGroups) {
            if (used + weight > maxLit && used > 0) continue
            if (r * cols + c >= zoneCount) continue
            quad[r][c] = true
            used += weight
            if (used >= maxLit) break
        }
    }

    private fun buildMirroredFrame(
        layout: GridLayout,
        quad: Array<BooleanArray>,
        rows: Int,
        cols: Int
    ): IntArray {
        val frame = IntArray(layout.zoneCount)
        for (r in quad.indices) {
            for (c in quad[r].indices) {
                if (!quad[r][c]) continue
                val mr = rows - 1 - r
                val mc = cols - 1 - c
                setIfValid(frame, layout, r, c)
                setIfValid(frame, layout, r, mc)
                setIfValid(frame, layout, mr, c)
                setIfValid(frame, layout, mr, mc)
            }
        }
        return frame
    }

    private fun setIfValid(frame: IntArray, layout: GridLayout, r: Int, c: Int) {
        val idx = layout.indexOf(x = c, y = r)
        if (idx >= 0) frame[idx] = ON
    }

    private fun expandQuadrant(quad: Array<BooleanArray>, rows: Int, cols: Int): Array<BooleanArray> {
        val full = Array(rows) { BooleanArray(cols) }
        for (r in quad.indices) {
            for (c in quad[r].indices) {
                if (!quad[r][c]) continue
                val mr = rows - 1 - r
                val mc = cols - 1 - c
                full[r][c] = true
                full[r][mc] = true
                full[mr][c] = true
                full[mr][mc] = true
            }
        }
        return full
    }

    private fun countAxisNeighbors(
        grid: Array<BooleanArray>,
        rows: Int,
        cols: Int,
        r: Int,
        c: Int,
        horizontal: Boolean
    ): Int {
        var count = 0
        if (horizontal) {
            if (c - 1 >= 0 && grid[r][c - 1]) count++
            if (c + 1 < cols && grid[r][c + 1]) count++
        } else {
            if (r - 1 >= 0 && grid[r - 1][c]) count++
            if (r + 1 < rows && grid[r + 1][c]) count++
        }
        return count
    }

    private fun countDiagNeighbors(
        grid: Array<BooleanArray>,
        rows: Int,
        cols: Int,
        r: Int,
        c: Int
    ): Int {
        var count = 0
        for (dr in intArrayOf(-1, 1)) {
            for (dc in intArrayOf(-1, 1)) {
                val nr = r + dr
                val nc = c + dc
                if (nr in 0 until rows && nc in 0 until cols && grid[nr][nc]) count++
            }
        }
        return count
    }

    private fun smoothstep(x: Double): Double {
        val t = x.coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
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
