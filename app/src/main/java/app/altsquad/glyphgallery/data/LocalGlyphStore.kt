package app.altsquad.glyphgallery.data

import android.content.Context
import app.altsquad.glyphgallery.model.AlertRule
import app.altsquad.glyphgallery.model.AppSettings
import app.altsquad.glyphgallery.model.CustomTriggerRule
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMeta
import app.altsquad.glyphgallery.model.GlyphPack
import app.altsquad.glyphgallery.model.LevelBarConfig
import app.altsquad.glyphgallery.model.LevelBarStyle
import app.altsquad.glyphgallery.model.OpenGlyphJson
import app.altsquad.glyphgallery.model.ToySlot
import app.altsquad.glyphgallery.model.TriggerRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class PersistedWorkspace(
    val settings: AppSettings = AppSettings(),
    val bookmarkedIds: Set<String> = emptySet(),
    val likedIds: Set<String> = emptySet(),
    val blockedAuthors: Set<String> = emptySet(),
    val drafts: List<GlyphDesign> = emptyList(),
    val localPacks: List<GlyphPack> = emptyList(),
    val slots: List<ToySlot> = emptyList(),
    val alertRules: List<AlertRule> = emptyList(),
    val triggerRules: List<TriggerRule> = emptyList(),
    val customTriggers: List<CustomTriggerRule> = emptyList(),
    val volumeBarConfig: LevelBarConfig = LevelBarConfig(LevelBarStyle.BOTTOM_UP, 255, 1600),
    val chargingBarConfig: LevelBarConfig = LevelBarConfig(LevelBarStyle.BATTERY, 255, 2600),
    val timerBarConfig: LevelBarConfig = LevelBarConfig(LevelBarStyle.ARC_GAUGE, 255, 10000)
)

class LocalGlyphStore(context: Context) {

    private val file = File(context.filesDir, "glyph_gallery_workspace.json")

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): PersistedWorkspace {
        return runCatching {
            if (!file.exists()) return PersistedWorkspace()
            json.decodeFromString<PersistedWorkspace>(file.readText(Charsets.UTF_8))
        }.getOrElse { PersistedWorkspace() }
    }

    fun save(workspace: PersistedWorkspace) {
        runCatching {
            file.writeText(json.encodeToString(workspace), Charsets.UTF_8)
        }
    }

    fun exportOpenJson(design: GlyphDesign): String {
        val payload = OpenGlyphJson(
            v = design.device.jsonVersion,
            frames = design.frames.map { f ->
                GlyphFrameData(
                    p = f.p.map { it.coerceIn(0, 255) },
                    d = f.d.coerceIn(16, 10000)
                )
            },
            meta = GlyphMeta(
                title = design.title,
                author = design.author,
                description = design.description,
                tags = design.tags,
                category = design.category,
                remixedFrom = design.remixedFrom
            )
        )
        return json.encodeToString(payload)
    }

    fun importOpenJson(raw: String): Result<GlyphDesign> = runCatching {
        require(raw.toByteArray(Charsets.UTF_8).size <= 2 * 1024 * 1024) {
            "Файл превышает ограничение 2 МБ"
        }
        val parsed = json.decodeFromString<OpenGlyphJson>(raw)
        val device = GlyphDevice.fromJsonVersion(parsed.v)
            ?: error("Неподдерживаемая версия формата v=${parsed.v} (ожидается 1 или 4)")
        require(parsed.frames.isNotEmpty()) { "В JSON отсутствуют кадры (frames)" }
        val normalizedFrames = parsed.frames.mapIndexed { idx, frame ->
            require(frame.p.size == device.ledCount) {
                "Кадр #$idx: ожидается ${device.ledCount} LED, получено ${frame.p.size}"
            }
            GlyphFrameData(
                p = frame.p.map { it.coerceIn(0, 255) },
                d = frame.d.coerceIn(16, 10000)
            )
        }
        val meta = parsed.meta ?: GlyphMeta()
        GlyphDesign(
            id = "imp-${UUID.randomUUID().toString().take(8)}",
            title = meta.title.ifBlank { "Импорт ${device.shortName}" },
            author = meta.author.ifBlank { "@import" },
            description = meta.description,
            device = device,
            frames = normalizedFrames,
            tags = meta.tags,
            category = meta.category.ifBlank { "Арт" },
            isLocalDraft = true,
            remixedFrom = meta.remixedFrom
        )
    }
}
