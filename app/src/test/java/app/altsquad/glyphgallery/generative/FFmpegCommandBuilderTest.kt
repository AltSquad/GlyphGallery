package app.altsquad.glyphgallery.generative

import app.altsquad.glyphgallery.generative.core.FFmpegCommandBuilder
import app.altsquad.glyphgallery.generative.core.TriggerFrame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FFmpegCommandBuilderTest {

    @Test
    fun shortTrackBranchUsesPadDurationLongestAndTrim() {
        val triggers = listOf(
            TriggerFrame(timestampMs = 0, character = 'a', rawVolume = 8.5, normalizedVolume = 0.25),
            TriggerFrame(timestampMs = 1010, character = 'b', rawVolume = 9.25, normalizedVolume = 0.625)
        )
        val cmd = FFmpegCommandBuilder.build(
            triggers = triggers,
            sampleDir = "/samples/pack/",
            outPath = "notif.ogg",
            useStockGain = true
        )

        assertTrue(cmd.usesShortTrackPadding)
        assertTrue(cmd.commandLine.contains("/samples/pack/A.aif"))
        assertTrue(cmd.commandLine.contains("/samples/pack/B.aif"))
        assertTrue(cmd.commandLine.contains("apad=whole_dur=1.01"))
        assertTrue(cmd.commandLine.contains("amix=inputs=2:duration=longest[a]"))
        assertFalse(cmd.commandLine.contains("normalize=0"))
        assertTrue(cmd.commandLine.contains("volume=8.5"))
        assertTrue(cmd.commandLine.contains("volume=9.25"))
        assertTrue(cmd.args.contains("-t"))
        assertTrue(cmd.args.contains("1.01"))
    }

    @Test
    fun longTrackBranchOmitsPadDurationLongestAndTrim() {
        val triggers = listOf(
            TriggerFrame(timestampMs = 0, character = '0', rawVolume = 8.2, normalizedVolume = 0.1),
            TriggerFrame(timestampMs = 1011, character = 'Z', rawVolume = 9.6, normalizedVolume = 0.8)
        )
        val stockCmd = FFmpegCommandBuilder.build(
            triggers = triggers,
            sampleDir = "/samples/pack",
            outPath = "ring.ogg",
            useStockGain = true
        )
        assertFalse(stockCmd.usesShortTrackPadding)
        assertFalse(stockCmd.commandLine.contains("apad=whole_dur=1.01"))
        assertFalse(stockCmd.commandLine.contains("duration=longest"))
        assertFalse(stockCmd.args.contains("-t"))
        assertTrue(stockCmd.commandLine.contains("amix=inputs=2[a]"))
        assertTrue(stockCmd.commandLine.contains("volume=8.2"))

        val normCmd = FFmpegCommandBuilder.build(
            triggers = triggers,
            sampleDir = "/samples/pack",
            outPath = "ring_norm.ogg",
            useStockGain = false
        )
        assertTrue(normCmd.commandLine.contains("amix=inputs=2:normalize=0[a]"))
        assertTrue(normCmd.commandLine.contains("volume=0.1"))
        assertTrue(normCmd.commandLine.contains("volume=0.8"))
    }

    @Test
    fun decimalSeparatorRemainsDotUnderCommaLocale() {
        val prevLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val triggers = listOf(
                TriggerFrame(timestampMs = 0, character = 'A', rawVolume = 8.375, normalizedVolume = 0.1875)
            )
            val cmd = FFmpegCommandBuilder.build(
                triggers = triggers,
                sampleDir = "/s",
                outPath = "out.ogg",
                useStockGain = true
            )
            val filterComplex = cmd.args[cmd.args.indexOf("-filter_complex") + 1]
            assertTrue("Expected dot decimal in '$filterComplex'", filterComplex.contains("volume=8.375"))
            assertTrue("Expected dot decimal in '$filterComplex'", filterComplex.contains("whole_dur=1.01"))
            assertFalse("Unexpected comma decimal in '$filterComplex'", filterComplex.contains("volume=8,375"))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }
}
