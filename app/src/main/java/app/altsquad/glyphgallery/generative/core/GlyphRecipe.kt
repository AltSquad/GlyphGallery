package app.altsquad.glyphgallery.generative.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.roundToInt

@Serializable
enum class GenerationMode(val id: String, val label: String) {
    RINGTONE("ringtone", "Рингтон"),
    NOTIFICATION("notification", "Уведомление");

    companion object {
        fun fromId(raw: String): GenerationMode = when (raw.trim().lowercase(Locale.US)) {
            "notification", "notif", "1" -> NOTIFICATION
            "ringtone", "ring", "0" -> RINGTONE
            else -> throw IllegalArgumentException("Unknown generation mode: '$raw'")
        }
    }
}

object GlyphGenerationDefaults {
    const val DEFAULT_ALGO_VERSION = "v1"
    const val DEFAULT_ZONE_COUNT = 169 // 13x13 grid; change here or in GeneratorConfig for other layouts
    const val DEFAULT_FPS = 60
    const val MAX_BRIGHTNESS_12BIT = 4095

    const val ENGINE_SOFT = 1
    const val ENGINE_SHARP = 2

    const val RINGTONE_MIN_FRAMES = 94
    const val RINGTONE_MAX_FRAMES = 236
    const val RINGTONE_DEFAULT_FRAMES = 180

    const val NOTIFICATION_MIN_FRAMES = 16
    const val NOTIFICATION_MAX_FRAMES = 30
    const val NOTIFICATION_DEFAULT_FRAMES = 22

    const val MIN_LEAD_IN_FRAMES = 2
    const val MAX_LEAD_IN_FRAMES = 12
    const val CHEMICAL_MIN_LEAD_IN = 4
    const val CHEMICAL_MAX_LEAD_IN = 10
    const val DIODE_MIN_LEAD_IN = 2
    const val DIODE_MAX_LEAD_IN = 6
    const val DEFAULT_RINGTONE_LEAD_IN = 6
    const val DEFAULT_NOTIFICATION_LEAD_IN = 3
    const val DEFAULT_DENSITY = 0.45f
}

/**
 * Pure logical parameter contract for clean-room generative Glyph matrices.
 */
@Serializable
data class GeneratorConfig(
    val seed: String,
    val algoVersion: String = GlyphGenerationDefaults.DEFAULT_ALGO_VERSION,
    val mode: GenerationMode = GenerationMode.RINGTONE,
    val engineId: Int = GlyphGenerationDefaults.ENGINE_SOFT,
    val zoneCount: Int = GlyphGenerationDefaults.DEFAULT_ZONE_COUNT,
    val fps: Int = GlyphGenerationDefaults.DEFAULT_FPS,
    val frameCount: Int = defaultFrameCountFor(mode),
    val density: Float = GlyphGenerationDefaults.DEFAULT_DENSITY,
    val leadInFrames: Int = defaultLeadInFor(mode),
    val seedSourceText: String? = null
) {
    init {
        require(seed.isNotBlank()) { "seed must not be blank" }
        require(algoVersion.isNotBlank()) { "algoVersion must not be blank" }
        require(zoneCount >= 1) { "zoneCount must be >= 1, got $zoneCount" }
        require(fps >= 1) { "fps must be >= 1, got $fps" }
        require(frameCount >= 1) { "frameCount must be >= 1, got $frameCount" }
        require(density in 0f..1f) { "density must be in 0..1, got $density" }
        require(leadInFrames in 0..frameCount) {
            "leadInFrames ($leadInFrames) must be in 0..$frameCount"
        }
    }

    companion object {
        fun defaultFrameCountFor(mode: GenerationMode): Int = when (mode) {
            GenerationMode.RINGTONE -> GlyphGenerationDefaults.RINGTONE_DEFAULT_FRAMES
            GenerationMode.NOTIFICATION -> GlyphGenerationDefaults.NOTIFICATION_DEFAULT_FRAMES
        }

        fun frameRangeFor(mode: GenerationMode): IntRange = when (mode) {
            GenerationMode.RINGTONE ->
                GlyphGenerationDefaults.RINGTONE_MIN_FRAMES..GlyphGenerationDefaults.RINGTONE_MAX_FRAMES
            GenerationMode.NOTIFICATION ->
                GlyphGenerationDefaults.NOTIFICATION_MIN_FRAMES..GlyphGenerationDefaults.NOTIFICATION_MAX_FRAMES
        }

        fun defaultLeadInFor(mode: GenerationMode): Int = when (mode) {
            GenerationMode.RINGTONE -> GlyphGenerationDefaults.DEFAULT_RINGTONE_LEAD_IN
            GenerationMode.NOTIFICATION -> GlyphGenerationDefaults.DEFAULT_NOTIFICATION_LEAD_IN
        }

        fun durationMsToFrames(
            durationMs: Int,
            fps: Int = GlyphGenerationDefaults.DEFAULT_FPS
        ): Int {
            require(durationMs >= 0) { "durationMs must be >= 0" }
            require(fps >= 1) { "fps must be >= 1" }
            return (durationMs * fps / 1000.0).roundToInt().coerceAtLeast(1)
        }

        fun framesToDurationMs(
            frames: Int,
            fps: Int = GlyphGenerationDefaults.DEFAULT_FPS
        ): Int {
            require(frames >= 0) { "frames must be >= 0" }
            require(fps >= 1) { "fps must be >= 1" }
            return (frames * 1000.0 / fps).roundToInt()
        }
    }
}

/**
 * 60 FPS (or arbitrary FPS) 12-bit Glyph matrix with [zoneCount] values (0..4095) per frame.
 */
data class GlyphMatrix(
    val fps: Int,
    val zoneCount: Int,
    val frames: List<IntArray>
) {
    init {
        require(fps >= 1) { "fps must be >= 1, got $fps" }
        require(zoneCount >= 1) { "zoneCount must be >= 1, got $zoneCount" }
    }

    val frameCount: Int get() = frames.size

    val durationMs: Int
        get() = if (frames.isEmpty()) 0 else GeneratorConfig.framesToDurationMs(frames.size, fps)

    fun frameIndexAt(positionMs: Long): Int {
        if (frames.isEmpty()) return 0
        val stepMs = 1000.0 / fps
        val idx = (positionMs.coerceAtLeast(0L) / stepMs).toInt()
        return idx.coerceIn(0, frames.lastIndex)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GlyphMatrix) return false
        if (fps != other.fps || zoneCount != other.zoneCount || frames.size != other.frames.size) return false
        for (i in frames.indices) {
            if (!frames[i].contentEquals(other.frames[i])) return false
        }
        return true
    }

    override fun hashCode(): Int {
        var result = fps
        result = 31 * result + zoneCount
        for (frame in frames) {
            result = 31 * result + frame.contentHashCode()
        }
        return result
    }
}

/**
 * Compact gallery-shareable recipe capable of deterministically reproducing both
 * the Glyph matrix and audio playback without shipping heavy `.ogg` payloads.
 */
@Serializable
data class GlyphRecipe(
    val algoVersion: String,
    val seed: String,
    val engineId: Int,
    val mode: GenerationMode,
    val zoneCount: Int,
    val frameCount: Int,
    val density: Float,
    val leadInFrames: Int,
    val fps: Int
) {
    fun toGeneratorConfig(seedSourceText: String? = null): GeneratorConfig = GeneratorConfig(
        seed = seed,
        algoVersion = algoVersion,
        mode = mode,
        engineId = engineId,
        zoneCount = zoneCount,
        fps = fps,
        frameCount = frameCount,
        density = density,
        leadInFrames = leadInFrames,
        seedSourceText = seedSourceText
    )

    fun toJson(pretty: Boolean = false): String =
        if (pretty) prettyJson.encodeToString(serializer(), this)
        else compactJson.encodeToString(serializer(), this)

    fun toQueryString(): String {
        val densityStr = String.format(Locale.US, "%.3f", density)
        val enc = { s: String -> URLEncoder.encode(s, StandardCharsets.UTF_8.name()) }
        return buildString {
            append("v=").append(enc(algoVersion))
            append("&s=").append(enc(seed))
            append("&e=").append(engineId)
            append("&m=").append(mode.id)
            append("&z=").append(zoneCount)
            append("&f=").append(frameCount)
            append("&d=").append(densityStr)
            append("&l=").append(leadInFrames)
            append("&fps=").append(fps)
        }
    }

    companion object {
        private val compactJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        private val prettyJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }

        fun fromConfig(config: GeneratorConfig): GlyphRecipe = GlyphRecipe(
            algoVersion = config.algoVersion,
            seed = config.seed,
            engineId = config.engineId,
            mode = config.mode,
            zoneCount = config.zoneCount,
            frameCount = config.frameCount,
            density = config.density,
            leadInFrames = config.leadInFrames,
            fps = config.fps
        )

        fun fromJson(json: String): GlyphRecipe =
            compactJson.decodeFromString(serializer(), json)

        fun fromQueryString(query: String): GlyphRecipe {
            val cleaned = query.trim().removePrefix("?")
            require(cleaned.isNotBlank()) { "Query string is blank" }
            val params = LinkedHashMap<String, String>()
            for (pair in cleaned.split('&')) {
                if (pair.isBlank()) continue
                val eq = pair.indexOf('=')
                if (eq <= 0) {
                    throw IllegalArgumentException("Invalid recipe query pair: '$pair'")
                }
                val key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name())
                val value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name())
                params[key] = value
            }
            val seed = params["s"] ?: params["seed"]
                ?: throw IllegalArgumentException("Recipe query missing 's' (seed)")
            val algoVersion = params["v"] ?: params["algoVersion"]
                ?: GlyphGenerationDefaults.DEFAULT_ALGO_VERSION
            val engineId = (params["e"] ?: params["engineId"] ?: "1").toIntOrNull()
                ?: throw IllegalArgumentException("Invalid engineId in recipe query")
            val mode = GenerationMode.fromId(params["m"] ?: params["mode"] ?: "ringtone")
            val zoneCount = (params["z"] ?: params["zoneCount"]
                ?: GlyphGenerationDefaults.DEFAULT_ZONE_COUNT.toString()).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid zoneCount in recipe query")
            val frameCount = (params["f"] ?: params["frameCount"]
                ?: GeneratorConfig.defaultFrameCountFor(mode).toString()).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid frameCount in recipe query")
            val density = (params["d"] ?: params["density"]
                ?: GlyphGenerationDefaults.DEFAULT_DENSITY.toString()).toFloatOrNull()
                ?: throw IllegalArgumentException("Invalid density in recipe query")
            val leadInFrames = (params["l"] ?: params["leadInFrames"]
                ?: GeneratorConfig.defaultLeadInFor(mode).toString()).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid leadInFrames in recipe query")
            val fps = (params["fps"] ?: GlyphGenerationDefaults.DEFAULT_FPS.toString()).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid fps in recipe query")

            val recipe = GlyphRecipe(
                algoVersion = algoVersion,
                seed = seed,
                engineId = engineId,
                mode = mode,
                zoneCount = zoneCount,
                frameCount = frameCount,
                density = density,
                leadInFrames = leadInFrames,
                fps = fps
            )
            // Validate bounds via GeneratorConfig
            recipe.toGeneratorConfig()
            return recipe
        }
    }
}
