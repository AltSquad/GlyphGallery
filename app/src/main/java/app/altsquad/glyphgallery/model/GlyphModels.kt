package app.altsquad.glyphgallery.model

import kotlinx.serialization.Serializable

@Serializable
enum class GlyphDevice(
    val displayName: String,
    val shortName: String,
    val side: Int,
    val ledCount: Int,
    val jsonVersion: Int,
    val sdkTarget: String,
    val supportsButtonCarousel: Boolean
) {
    PHONE_3(
        displayName = "Nothing Phone (3)",
        shortName = "Phone (3)",
        side = 25,
        ledCount = 489,
        jsonVersion = 1,
        sdkTarget = "DEVICE_23112",
        supportsButtonCarousel = true
    ),
    PHONE_4A_PRO(
        displayName = "Nothing Phone (4a) Pro",
        shortName = "Phone (4a) Pro",
        side = 13,
        ledCount = 137,
        jsonVersion = 4,
        sdkTarget = "DEVICE_25111p",
        supportsButtonCarousel = false
    );

    companion object {
        fun fromJsonVersion(v: Int): GlyphDevice? = when (v) {
            1 -> PHONE_3
            4 -> PHONE_4A_PRO
            else -> null
        }

        fun fromLedCount(count: Int): GlyphDevice? = when (count) {
            489 -> PHONE_3
            137 -> PHONE_4A_PRO
            else -> null
        }
    }
}

@Serializable
enum class PlaybackDirection(val label: String) {
    FORWARD("Вперёд"),
    REVERSE("Назад"),
    PING_PONG("Пинг-понг")
}

@Serializable
enum class AlertMode(val label: String) {
    LOOP("Циклы"),
    UNTIL_UNLOCK("До разблокировки"),
    UNTIL_DISMISS("До смахивания"),
    ONLY_LOCKED("Только на блокировке")
}

@Serializable
enum class TriggerType(val title: String, val subtitle: String) {
    UNLOCK("Разблокировка", "Показать анимацию при входе"),
    LOCK("Блокировка", "Краткий сигнал при выключении экрана"),
    SHAKE("Встряхивание", "Реакция на резкое движение корпуса"),
    CHARGING("Зарядка", "Индикация при подключении кабеля"),
    VOLUME("Громкость", "Уровень звука на матрице"),
    TORCH("Фонарик", "Подсветка при включении фонарика"),
    CAMERA("Камера", "Активность при открытии камеры"),
    ALARM("Будильник / Таймер", "Световое оповещение по времени"),
    IN_CALL("Звонок", "Индикация активного вызова")
}

@Serializable
enum class BeatTheme(val title: String, val description: String) {
    EQUALIZER("Эквалайзер", "Вертикальные полосы по частотам"),
    PULSE("Пульс", "Расходящиеся кольца баса от центра"),
    VINYL("Винил", "Вращающийся диск со стробами"),
    WAVEFORM("Волна", "Плавная бегущая синусоида"),
    SPECTRUM_RING("Кольцо спектра", "Круговой VU-метр по периметру"),
    HORIZON("Горизонт", "Симметричная линия пиков по центру"),
    SPIRAL("Спираль", "Вращающийся вихрь под темп"),
    DROPS("Дождь", "Падающие энергетические капли")
}

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("Системная"),
    DARK("Тёмная"),
    LIGHT("Светлая")
}

@Serializable
data class GlyphFrameData(
    val p: List<Int>,
    val d: Int = 100
)

@Serializable
data class GlyphMeta(
    val title: String = "Без названия",
    val author: String = "@local",
    val description: String = "",
    val url: String = "",
    val tags: List<String> = emptyList(),
    val category: String = "Арт",
    val remixedFrom: String? = null
)

@Serializable
data class OpenGlyphJson(
    val v: Int,
    val frames: List<GlyphFrameData>,
    val meta: GlyphMeta? = null
)

@Serializable
data class GlyphDesign(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val device: GlyphDevice,
    val frames: List<GlyphFrameData>,
    val tags: List<String> = emptyList(),
    val category: String = "Арт",
    val likes: Int = 0,
    val isLiked: Boolean = false,
    val isBookmarked: Boolean = false,
    val isLocalDraft: Boolean = false,
    val remixedFrom: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val isAnimated: Boolean get() = frames.size > 1
}

@Serializable
data class GlyphPack(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val designIds: List<String>,
    val isLocal: Boolean = true
)

@Serializable
data class GlyphStory(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val designId: String
)

@Serializable
data class EffectsConfig(
    val invert: Boolean = false,
    val mirrorX: Boolean = false,
    val outline: Boolean = false,
    val breathe: Boolean = false,
    val rotationSteps: Int = 0, // 0,1,2,3 -> 0,90,180,270
    val brightness: Float = 1f,
    val contrast: Float = 1f
)

@Serializable
data class ToySlot(
    val id: String,
    val name: String,
    val designId: String? = null,
    val carouselDesignIds: List<String> = emptyList(),
    val carouselEnabled: Boolean = false,
    val speed: Float = 1f,
    val direction: PlaybackDirection = PlaybackDirection.FORWARD,
    val effects: EffectsConfig = EffectsConfig()
)

@Serializable
data class AlertRule(
    val id: String,
    val name: String,
    val packageFilter: String,
    val keyword: String = "",
    val mode: AlertMode = AlertMode.UNTIL_UNLOCK,
    val designId: String,
    val priority: Int = 1,
    val enabled: Boolean = true,
    val generativeRecipeQuery: String? = null,
    val playGenerativeAudio: Boolean = false
)

@Serializable
data class TriggerRule(
    val id: String,
    val type: TriggerType,
    val designId: String,
    val durationMs: Int = 2500,
    val enabled: Boolean = false,
    val generativeRecipeQuery: String? = null,
    val playGenerativeAudio: Boolean = false
)

@Serializable
data class CustomTriggerRule(
    val id: String,
    val name: String,
    val conditionSummary: String,
    val actionSummary: String,
    val designId: String,
    val enabled: Boolean = true
)

@Serializable
data class AppSettings(
    val targetDevice: GlyphDevice = GlyphDevice.PHONE_3,
    val filterOnlyMyDevice: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColors: Boolean = true,
    val amoledDark: Boolean = false,
    val useNdotFont: Boolean = false,
    val useNothingSwitches: Boolean = false,
    val ledGapFactor: Float = 0.22f,
    val showOffLeds: Boolean = true,
    val showLedGlow: Boolean = true,
    val hapticFeedback: Boolean = true,
    val bedtimeEnabled: Boolean = false,
    val bedtimeRange: String = "23:00 - 07:00"
)

@Serializable
enum class LevelBarStyle(val label: String) {
    BOTTOM_UP("Снизу вверх"),
    RING("Кольцо"),
    RADIAL("Из центра"),
    MIRROR("Симметрия"),
    DOTS("Точки"),
    BATTERY("Батарея"),
    WAVE("Волна"),
    ARC_GAUGE("Дуга")
}

@Serializable
data class LevelBarConfig(
    val style: LevelBarStyle = LevelBarStyle.BOTTOM_UP,
    val maxBrightness: Int = 255,
    val durationMs: Int = 1400
)
