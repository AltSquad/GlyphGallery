package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GeneratorConfig
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.generative.core.GlyphMatrix
import app.altsquad.glyphgallery.generative.core.GlyphMatrixGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class GlyphMatrixGeneratorTest {

    @Test
    fun generationIsDeterministicForSameParameters() {
        val config = GlyphMatrixGenerator.defaultConfig(
            seed = "EDL8PZS",
            mode = GenerationMode.RINGTONE,
            engineId = GlyphGenerationDefaults.ENGINE_SOFT,
            density = 0.5f
        )
        val a = GlyphMatrixGenerator.generate(config)
        val b = GlyphMatrixGenerator.generate(config)
        assertEquals(a, b)
        assertEquals(169, a.zoneCount)
        assertEquals(60, a.fps)
        assertTrue(a.frames.all { it.size == 169 })
    }

    @Test
    fun ringtoneAndNotificationDefaultRangesAndLeadInMatchSpec() {
        val chemRing = GlyphMatrixGenerator.defaultConfig(
            seed = "ABCDE12",
            mode = GenerationMode.RINGTONE,
            engineId = 1
        )
        val chemNotif = GlyphMatrixGenerator.defaultConfig(
            seed = "ABCDE12",
            mode = GenerationMode.NOTIFICATION,
            engineId = 1
        )
        val diodeRing = GlyphMatrixGenerator.defaultConfig(
            seed = "ABCDE12",
            mode = GenerationMode.RINGTONE,
            engineId = 2
        )
        val diodeNotif = GlyphMatrixGenerator.defaultConfig(
            seed = "ABCDE12",
            mode = GenerationMode.NOTIFICATION,
            engineId = 2
        )

        assertTrue(chemRing.frameCount in 94..236)
        assertTrue(chemNotif.frameCount in 16..30)
        assertTrue("chemical lead-in must be 4..10, got ${chemRing.leadInFrames}", chemRing.leadInFrames in 4..10)
        assertTrue("chemical notif lead-in must be 4..10, got ${chemNotif.leadInFrames}", chemNotif.leadInFrames in 4..10)
        assertTrue("diode lead-in must be 2..6, got ${diodeRing.leadInFrames}", diodeRing.leadInFrames in 2..6)
        assertTrue("diode notif lead-in must be 2..6, got ${diodeNotif.leadInFrames}", diodeNotif.leadInFrames in 2..6)

        val ring = GlyphMatrixGenerator.generate(chemRing)
        for (i in 0 until chemRing.leadInFrames) {
            assertTrue("Chemical lead-in frame $i must be zero", ring.frames[i].all { it == 0 })
        }
        val firstActive = ring.frames[chemRing.leadInFrames].count { it == 4095 }
        assertTrue("Expected 1..2 seed points on first active frame, got $firstActive", firstActive in 1..2)
        val peakActive = ring.frames.drop(chemRing.leadInFrames).maxOf { row -> row.count { it > 0 } }
        assertTrue("Expected connected cluster growth (> 15 cells), got $peakActive", peakActive >= 16)
        assertTrue("Chemical final fade frame should collapse to 0", ring.frames.last().all { it == 0 })
    }

    @Test
    fun chemicalEngineEnforcesExactDiagonalSymmetryConnectedClustersAndBinaryValues() {
        val seeds = listOf("EDL8PZS", "O247P7P", "F3CJ9A1", "4ZU4LYB")
        for (seed in seeds) {
            for (mode in GenerationMode.entries) {
                val cfg = GlyphMatrixGenerator.defaultConfig(
                    seed = seed,
                    mode = mode,
                    engineId = GlyphGenerationDefaults.ENGINE_SOFT,
                    density = 0.48f
                )
                val matrix = GlyphMatrixGenerator.generate(cfg)
                assertOnlyBinary(matrix, "chemical/$seed/$mode")
                assertDiagonalSymmetry(matrix, side = 13, label = "chemical/$seed/$mode")

                val activeFrames = matrix.frames.drop(cfg.leadInFrames).filter { f -> f.any { it != 0 } }
                assertTrue("chemical/$seed/$mode must emit active frames", activeFrames.isNotEmpty())

                val peakFrame = activeFrames.maxBy { f -> f.count { it != 0 } }
                val peakCount = peakFrame.count { it != 0 }
                val maxCluster = largestConnectedComponent(peakFrame, side = 13)
                assertTrue(
                    "chemical/$seed/$mode peak must stay reasonable (15..85), got $peakCount",
                    peakCount in 15..85
                )
                assertTrue(
                    "chemical/$seed/$mode must form connected clusters (>= 6 cells), got $maxCluster",
                    maxCluster >= 6
                )
                assertTrue(
                    "chemical/$seed/$mode should not degenerate into H+V mirror on every frame",
                    activeFrames.any { !isFourAxisSymmetric(it, side = 13) }
                )
            }
        }
    }

    @Test
    fun diodeEngineEnforcesExactFourAxisSymmetryOscillationAndBinaryValues() {
        val seeds = listOf("EDL8PZS", "O247P7P", "F3CJ9A1", "4ZU4LYB")
        for (seed in seeds) {
            for (mode in GenerationMode.entries) {
                val cfg = GlyphMatrixGenerator.defaultConfig(
                    seed = seed,
                    mode = mode,
                    engineId = GlyphGenerationDefaults.ENGINE_SHARP,
                    density = 0.45f
                )
                val matrix = GlyphMatrixGenerator.generate(cfg)
                assertOnlyBinary(matrix, "diode/$seed/$mode")
                assertFourAxisSymmetry(matrix, side = 13, label = "diode/$seed/$mode")

                val postLead = matrix.frames.drop(cfg.leadInFrames)
                val nonEmpty = postLead.filter { f -> f.any { it != 0 } }
                assertTrue(
                    "diode/$seed/$mode must not degenerate into empty frames (${nonEmpty.size}/${postLead.size})",
                    nonEmpty.size >= postLead.size / 2
                )

                val firstActive = nonEmpty.first().count { it == 4095 }
                assertTrue("diode/$seed/$mode should start with 1..4 symmetric points, got $firstActive", firstActive in 1..4)

                // Center (6,6) -> index 6*13 + 6 = 84 should oscillate between frames.
                val centerStates = postLead.map { it[84] }
                val transitions = (1 until centerStates.size).count { centerStates[it] != centerStates[it - 1] }
                assertTrue("diode/$seed/$mode should exhibit 2-frame oscillation at center, transitions=$transitions", transitions >= 2)

                // Must NOT impose diagonal transposition symmetry on every active frame.
                assertTrue(
                    "diode/$seed/$mode should not force diagonal transpose symmetry",
                    nonEmpty.any { !isDiagonalSymmetric(it, side = 13) }
                )
            }
        }
    }

    @Test
    fun engineProfilesProduceDistinctMatrices() {
        val softCfg = GeneratorConfig(
            seed = "O247P7P",
            mode = GenerationMode.RINGTONE,
            engineId = 1,
            density = 0.5f,
            frameCount = 120,
            leadInFrames = 5
        )
        val sharpCfg = softCfg.copy(engineId = 2)
        assertNotEquals(GlyphMatrixGenerator.generate(softCfg), GlyphMatrixGenerator.generate(sharpCfg))
    }

    @Test
    fun customSquareZoneCountPreservesSymmetryRules() {
        val chem = GlyphMatrixGenerator.generate(
            GeneratorConfig(seed = "Z99AA00", mode = GenerationMode.NOTIFICATION, engineId = 1, zoneCount = 25, frameCount = 20, leadInFrames = 4)
        )
        assertOnlyBinary(chem, "custom-chem")
        assertDiagonalSymmetry(chem, side = 5, label = "custom-chem")

        val diode = GlyphMatrixGenerator.generate(
            GeneratorConfig(seed = "Z99AA00", mode = GenerationMode.NOTIFICATION, engineId = 2, zoneCount = 25, frameCount = 20, leadInFrames = 2)
        )
        assertOnlyBinary(diode, "custom-diode")
        assertFourAxisSymmetry(diode, side = 5, label = "custom-diode")
    }

    private fun assertOnlyBinary(matrix: GlyphMatrix, label: String) {
        for ((fi, frame) in matrix.frames.withIndex()) {
            for ((zi, v) in frame.withIndex()) {
                assertTrue("$label frame=$fi zone=$zi value=$v must be 0 or 4095", v == 0 || v == 4095)
            }
        }
    }

    private fun assertDiagonalSymmetry(matrix: GlyphMatrix, side: Int, label: String) {
        for ((fi, frame) in matrix.frames.withIndex()) {
            for (r in 0 until side) {
                for (c in 0 until side) {
                    assertEquals(
                        "$label frame=$fi failed diagonal symmetry at ($r,$c)",
                        frame[r * side + c],
                        frame[c * side + r]
                    )
                }
            }
        }
    }

    private fun assertFourAxisSymmetry(matrix: GlyphMatrix, side: Int, label: String) {
        val last = side - 1
        for ((fi, frame) in matrix.frames.withIndex()) {
            for (r in 0 until side) {
                for (c in 0 until side) {
                    val v = frame[r * side + c]
                    assertEquals("$label frame=$fi failed H mirror at ($r,$c)", v, frame[r * side + (last - c)])
                    assertEquals("$label frame=$fi failed V mirror at ($r,$c)", v, frame[(last - r) * side + c])
                    assertEquals("$label frame=$fi failed HV mirror at ($r,$c)", v, frame[(last - r) * side + (last - c)])
                }
            }
        }
    }

    private fun isDiagonalSymmetric(frame: IntArray, side: Int): Boolean {
        for (r in 0 until side) {
            for (c in r + 1 until side) {
                if (frame[r * side + c] != frame[c * side + r]) return false
            }
        }
        return true
    }

    private fun isFourAxisSymmetric(frame: IntArray, side: Int): Boolean {
        val last = side - 1
        for (r in 0 until side) {
            for (c in 0 until side) {
                val v = frame[r * side + c]
                if (v != frame[r * side + (last - c)] ||
                    v != frame[(last - r) * side + c] ||
                    v != frame[(last - r) * side + (last - c)]
                ) {
                    return false
                }
            }
        }
        return true
    }

    private fun largestConnectedComponent(frame: IntArray, side: Int): Int {
        val visited = BooleanArray(frame.size)
        var best = 0
        val queue = ArrayDeque<Int>()
        for (i in frame.indices) {
            if (frame[i] == 0 || visited[i]) continue
            visited[i] = true
            queue.add(i)
            var size = 0
            while (queue.isNotEmpty()) {
                val curr = queue.removeFirst()
                size++
                val r = curr / side
                val c = curr % side
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr
                        val nc = c + dc
                        if (nr in 0 until side && nc in 0 until side) {
                            val nIdx = nr * side + nc
                            if (frame[nIdx] != 0 && !visited[nIdx]) {
                                visited[nIdx] = true
                                queue.add(nIdx)
                            }
                        }
                    }
                }
            }
            if (size > best) best = size
        }
        return best
    }
}
