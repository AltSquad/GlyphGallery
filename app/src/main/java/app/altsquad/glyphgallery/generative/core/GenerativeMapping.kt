package app.altsquad.glyphgallery.generative.core

import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Adapter mapping a generative [GlyphMatrix] (`zoneCount = 169` by default, 12-bit `0..4095`)
 * onto GlyphGallery's existing circular device layouts (8-bit `0..255`).
 *
 * To adapt this engine to another device layout:
 * 1. Change `zoneCount` in [GeneratorConfig] (default `169` = 13x13 grid).
 * 2. Update [toSquare13Grid] / [toDeviceFrame] below if the target device uses a non-square
 *    or non-row-major zone index order.
 * 3. Add the corresponding LED mask to [GlyphMatrixMask] and [GlyphDevice].
 */
object GenerativeMapping {

    private const val SCALE_12_TO_8 = 255.0 / GlyphGenerationDefaults.MAX_BRIGHTNESS_12BIT.toDouble()

    fun toDeviceFrames(matrix: GlyphMatrix, device: GlyphDevice): List<GlyphFrameData> {
        val frameDurationMs = (1000.0 / matrix.fps).roundToInt().coerceIn(16, 10000)
        return matrix.frames.map { row ->
            toDeviceFrame(
                row = row,
                zoneCount = matrix.zoneCount,
                device = device,
                durationMs = frameDurationMs
            )
        }
    }

    fun toDeviceFrame(
        row: IntArray,
        zoneCount: Int,
        device: GlyphDevice,
        durationMs: Int
    ): GlyphFrameData {
        val side13Grid = toSquare13Grid(row, zoneCount)
        val base13Frame = GlyphMatrixMask.fromSquareGrid(
            device = GlyphDevice.PHONE_4A_PRO,
            grid = side13Grid,
            durationMs = durationMs
        )
        return if (device == GlyphDevice.PHONE_4A_PRO) {
            base13Frame
        } else {
            GlyphMatrixMask.resample(
                frame = base13Frame,
                from = GlyphDevice.PHONE_4A_PRO,
                to = device
            )
        }
    }

    private fun toSquare13Grid(row: IntArray, zoneCount: Int): IntArray {
        val out = IntArray(13 * 13)
        if (zoneCount == 169 && row.size >= 169) {
            for (i in 0 until 169) {
                out[i] = scale12To8(row[i])
            }
            return out
        }

        val root = sqrt(zoneCount.toDouble()).roundToInt()
        val srcCols = if (root * root == zoneCount) root else ceil(sqrt(zoneCount.toDouble())).toInt().coerceAtLeast(1)
        val srcRows = ceil(zoneCount / srcCols.toDouble()).toInt().coerceAtLeast(1)

        for (dy in 0 until 13) {
            val sy = (dy * srcRows / 13).coerceIn(0, srcRows - 1)
            for (dx in 0 until 13) {
                val sx = (dx * srcCols / 13).coerceIn(0, srcCols - 1)
                val idx = sy * srcCols + sx
                out[dy * 13 + dx] = if (idx in row.indices) scale12To8(row[idx]) else 0
            }
        }
        return out
    }

    fun scale12To8(value12Bit: Int): Int =
        (value12Bit.coerceIn(0, GlyphGenerationDefaults.MAX_BRIGHTNESS_12BIT) * SCALE_12_TO_8)
            .roundToInt()
            .coerceIn(0, 255)
}
