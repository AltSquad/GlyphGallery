package app.altsquad.glyphgallery.generative.core

import java.util.Locale

data class FFmpegCommand(
    val args: List<String>,
    val commandLine: String,
    val usesShortTrackPadding: Boolean
)

/**
 * Pure adapter building exact FFmpeg filter_complex commands for `.ogg` (Vorbis) rendering.
 *
 * Uses `Locale.US` unconditionally so decimals always use `.` regardless of system locale.
 */
object FFmpegCommandBuilder {

    const val SHORT_TRACK_THRESHOLD_MS = 1010
    const val SHORT_TRACK_PAD_SECONDS = "1.01"

    fun build(
        triggers: List<TriggerFrame>,
        sampleDir: String,
        outPath: String,
        useStockGain: Boolean = true,
        sampleExtension: (Char) -> String = { "aif" },
        ffmpegBinary: String = "ffmpeg"
    ): FFmpegCommand {
        require(triggers.isNotEmpty()) { "triggers must not be empty" }
        require(sampleDir.isNotBlank()) { "sampleDir must not be blank" }
        require(outPath.isNotBlank()) { "outPath must not be blank" }

        val cleanDir = sampleDir.trimEnd('/', '\\')
        val lastTimestampMs = triggers.last().timestampMs
        val isShortTrack = lastTimestampMs <= SHORT_TRACK_THRESHOLD_MS

        val args = ArrayList<String>(triggers.size * 2 + 12)
        args.add(ffmpegBinary)

        val filterBuilder = StringBuilder()
        val delayedLabels = StringBuilder()

        triggers.forEachIndexed { index, trigger ->
            val key = trigger.character.uppercaseChar()
            val ext = sampleExtension(key).trim().removePrefix(".")
            args.add("-i")
            args.add("$cleanDir/$key.$ext")

            val volume = if (useStockGain) trigger.rawVolume else trigger.normalizedVolume
            val volumeFormatted = formatDecimal(volume)
            val delay = trigger.timestampMs

            filterBuilder.append('[').append(index).append(":a]")
            filterBuilder.append("aresample=async=1,adelay=").append(delay).append('|').append(delay)
            if (isShortTrack) {
                filterBuilder.append(",apad=whole_dur=").append(SHORT_TRACK_PAD_SECONDS)
            }
            filterBuilder.append(",volume=").append(volumeFormatted)
            filterBuilder.append("[delayed").append(index).append("];")
            delayedLabels.append("[delayed").append(index).append(']')
        }

        val mixOptions = buildString {
            append("inputs=").append(triggers.size)
            if (isShortTrack) append(":duration=longest")
            if (!useStockGain) append(":normalize=0")
        }
        val filterComplex = "$filterBuilder${delayedLabels}amix=$mixOptions[a]"

        args.add("-filter_complex")
        args.add(filterComplex)
        args.add("-map")
        args.add("[a]")
        args.add("-c:a")
        args.add("libvorbis")
        if (isShortTrack) {
            args.add("-t")
            args.add(SHORT_TRACK_PAD_SECONDS)
        }
        args.add(outPath)

        val commandLine = args.joinToString(" ") { shellQuoteIfNeeded(it) }
        return FFmpegCommand(
            args = args,
            commandLine = commandLine,
            usesShortTrackPadding = isShortTrack
        )
    }

    private fun formatDecimal(value: Double): String {
        val raw = String.format(Locale.US, "%.4f", value)
        return raw.trimEnd('0').trimEnd('.').ifEmpty { "0" }
    }

    private fun shellQuoteIfNeeded(arg: String): String {
        if (arg.isEmpty()) return "\"\""
        val needsQuote = arg.any { it.isWhitespace() || it == ';' || it == '|' || it == '[' || it == ']' }
        return if (needsQuote) {
            val escaped = arg.replace("\\", "\\\\").replace("\"", "\\\"")
            "\"$escaped\""
        } else {
            arg
        }
    }
}
