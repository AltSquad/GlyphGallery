package app.altsquad.glyphgallery.data

import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.model.GlyphPack
import app.altsquad.glyphgallery.model.GlyphStory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

object SampleCatalog {

    val designs: List<GlyphDesign> by lazy {
        listOf(
            GlyphDesign(
                id = "radar-pulse",
                title = "Радарный скан",
                author = "@glyphlab",
                description = "Плавный круговой луч радара с затухающим шлейфом и концентрическими кольцами.",
                device = GlyphDevice.PHONE_3,
                frames = buildRadarFrames(GlyphDevice.PHONE_3),
                tags = listOf("Эффекты", "Минимал", "Анимация"),
                category = "Эффекты",
                likes = 1284
            ),
            GlyphDesign(
                id = "orbit-clock",
                title = "Орбитальные часы",
                author = "@dotsmith",
                description = "Лаконичный циферблат с метками по кругу и движущейся стрелкой.",
                device = GlyphDevice.PHONE_3,
                frames = buildClockFrames(GlyphDevice.PHONE_3),
                tags = listOf("Часы", "Минимал"),
                category = "Часы",
                likes = 942
            ),
            GlyphDesign(
                id = "pixel-heart",
                title = "Пульс сердца",
                author = "@pixelheart",
                description = "Пиксельное сердце с мягким двойным ударом.",
                device = GlyphDevice.PHONE_3,
                frames = buildHeartFrames(GlyphDevice.PHONE_3),
                tags = listOf("Иконки", "Анимация"),
                category = "Иконки",
                likes = 1890
            ),
            GlyphDesign(
                id = "rain-drops",
                title = "Ночной дождь",
                author = "@monoart",
                description = "Случайные капли, плавно затухающие по всей круглой матрице.",
                device = GlyphDevice.PHONE_3,
                frames = buildRainFrames(GlyphDevice.PHONE_3),
                tags = listOf("Природа", "Анимация"),
                category = "Природа",
                likes = 765
            ),
            GlyphDesign(
                id = "vinyl-spin",
                title = "Виниловый диск",
                author = "@beatcraft",
                description = "Классическая пластинка с вращающимися бликами для музыкального режима.",
                device = GlyphDevice.PHONE_3,
                frames = buildVinylFrames(GlyphDevice.PHONE_3),
                tags = listOf("Эффекты", "Музыка"),
                category = "Эффекты",
                likes = 1120
            ),
            GlyphDesign(
                id = "arcade-ghost",
                title = "Аркадный призрак",
                author = "@retrogrid",
                description = "Ретро-спрайт в духе 8-битных аркад с живой анимацией взгляда.",
                device = GlyphDevice.PHONE_3,
                frames = buildGhostFrames(GlyphDevice.PHONE_3),
                tags = listOf("Игры", "Анимация"),
                category = "Игры",
                likes = 1540
            ),
            GlyphDesign(
                id = "star-burst",
                title = "Вспышка сверхновой",
                author = "@cosmodot",
                description = "Пульсирующая восьмилучевая звезда из центра матрицы.",
                device = GlyphDevice.PHONE_3,
                frames = buildStarFrames(GlyphDevice.PHONE_3),
                tags = listOf("Эффекты", "Минимал"),
                category = "Эффекты",
                likes = 630
            ),
            GlyphDesign(
                id = "hi-marquee",
                title = "Бегущая строка HI",
                author = "@typeset",
                description = "Пример пиксельного шрифта 3x5 с плавным скроллом.",
                device = GlyphDevice.PHONE_3,
                frames = GlyphMatrixMask.generateTextScrollFrames(GlyphDevice.PHONE_3, "HELLO"),
                tags = listOf("Текст", "Минимал"),
                category = "Иконки",
                likes = 510
            ),
            GlyphDesign(
                id = "mini-radar-4a",
                title = "Компактный радар",
                author = "@glyphlab",
                description = "Оптимизированный луч радара под сетку 13x13 (137 LED).",
                device = GlyphDevice.PHONE_4A_PRO,
                frames = buildRadarFrames(GlyphDevice.PHONE_4A_PRO),
                tags = listOf("Эффекты", "13x13"),
                category = "Эффекты",
                likes = 830
            ),
            GlyphDesign(
                id = "mini-heart-4a",
                title = "Сердце 13x13",
                author = "@pixelheart",
                description = "Контрастная иконка сердца для Phone (4a) Pro.",
                device = GlyphDevice.PHONE_4A_PRO,
                frames = buildHeartFrames(GlyphDevice.PHONE_4A_PRO),
                tags = listOf("Иконки", "13x13"),
                category = "Иконки",
                likes = 920
            ),
            GlyphDesign(
                id = "mini-wave-4a",
                title = "Волна 13x13",
                author = "@beatcraft",
                description = "Бегущая синусоида на 137 светодиодах.",
                device = GlyphDevice.PHONE_4A_PRO,
                frames = buildWaveFrames(GlyphDevice.PHONE_4A_PRO),
                tags = listOf("Природа", "13x13"),
                category = "Природа",
                likes = 415
            ),
            GlyphDesign(
                id = "mini-clock-4a",
                title = "Стрелка 13x13",
                author = "@dotsmith",
                description = "Минималистичный индикатор времени для режима AOD.",
                device = GlyphDevice.PHONE_4A_PRO,
                frames = buildClockFrames(GlyphDevice.PHONE_4A_PRO),
                tags = listOf("Часы", "13x13"),
                category = "Часы",
                likes = 702
            )
        )
    }

    val packs: List<GlyphPack> = listOf(
        GlyphPack(
            id = "pack-essentials",
            title = "Базовый набор",
            author = "@glyphlab",
            description = "Универсальные анимации для повседневных фреймов.",
            designIds = listOf("radar-pulse", "orbit-clock", "pixel-heart"),
            isLocal = false
        ),
        GlyphPack(
            id = "pack-ambient",
            title = "Спокойный фон",
            author = "@monoart",
            description = "Мягкие петли для AOD и вечернего режима.",
            designIds = listOf("rain-drops", "vinyl-spin", "star-burst"),
            isLocal = false
        ),
        GlyphPack(
            id = "pack-4a-pro",
            title = "Набор 13x13",
            author = "@dotsmith",
            description = "Дизайны, созданные специально под 137 LED Phone (4a) Pro.",
            designIds = listOf("mini-radar-4a", "mini-heart-4a", "mini-wave-4a", "mini-clock-4a"),
            isLocal = false
        )
    )

    val stories: List<GlyphStory> = listOf(
        GlyphStory("st-1", "Радар", "Луч 25x25", "Топ", "radar-pulse"),
        GlyphStory("st-2", "13x13", "Для 4a Pro", "Новое", "mini-radar-4a"),
        GlyphStory("st-3", "Винил", "Под музыку", "Ритм", "vinyl-spin"),
        GlyphStory("st-4", "Аркада", "Ретро 8-bit", "Хит", "arcade-ghost")
    )

    private fun buildRadarFrames(device: GlyphDevice): List<GlyphFrameData> {
        val count = 16
        return (0 until count).map { step ->
            val sweep = (step.toFloat() / count) * (2f * PI.toFloat())
            GlyphMatrixMask.buildFrame(device, durationMs = 70) { x, y, cx, cy, maxR ->
                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                var ang = atan2(dy.toDouble(), dx.toDouble()).toFloat()
                if (ang < 0) ang += (2f * PI.toFloat())
                var diff = sweep - ang
                while (diff < 0) diff += (2f * PI.toFloat())
                while (diff >= 2f * PI.toFloat()) diff -= (2f * PI.toFloat())
                val beam = if (diff < 1.35f) ((1f - diff / 1.35f) * 255f).roundToInt() else 0
                val ring = if (abs(r - maxR * 0.55f) < 0.7f || abs(r - maxR * 0.92f) < 0.75f) 55 else 0
                val dot = if (r < 1.2f) 220 else 0
                maxOf(beam, ring, dot)
            }
        }
    }

    private fun buildClockFrames(device: GlyphDevice): List<GlyphFrameData> {
        val count = 12
        return (0 until count).map { step ->
            val angle = (step.toFloat() / count) * (2f * PI.toFloat()) - (PI.toFloat() / 2f)
            val hx = cos(angle)
            val hy = sin(angle)
            GlyphMatrixMask.buildFrame(device, durationMs = 260) { x, y, cx, cy, maxR ->
                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                val proj = dx * hx + dy * hy
                val perp = abs(dx * (-hy) + dy * hx)
                val hand = if (proj in 0f..(maxR * 0.78f) && perp < (if (device == GlyphDevice.PHONE_3) 0.95f else 0.7f)) 255 else 0
                val ang = atan2(dy.toDouble(), dx.toDouble()).toFloat()
                val tick = if (r > maxR * 0.8f && abs(sin(ang * 6f)) < 0.14f) 140 else 0
                val center = if (r < 1.4f) 255 else 0
                maxOf(hand, tick, center)
            }
        }
    }

    private fun buildHeartFrames(device: GlyphDevice): List<GlyphFrameData> {
        val scales = listOf(0.82f, 0.98f, 0.86f, 0.94f, 0.82f)
        val durs = listOf(220, 100, 110, 100, 260)
        return scales.zip(durs).map { (sc, dur) ->
            GlyphMatrixMask.buildFrame(device, durationMs = dur) { x, y, cx, cy, maxR ->
                val nx = (x - cx) / (maxR * sc * 0.75f)
                val ny = -((y - cy - maxR * 0.08f) / (maxR * sc * 0.75f))
                val eq = (nx * nx + ny * ny - 1f)
                val value = eq * eq * eq - nx * nx * ny * ny * ny
                if (value <= 0f) 255 else 0
            }
        }
    }

    private fun buildRainFrames(device: GlyphDevice): List<GlyphFrameData> {
        val side = device.side
        val frames = ArrayList<GlyphFrameData>()
        for (f in 0 until 12) {
            frames.add(GlyphMatrixMask.buildFrame(device, durationMs = 110) { x, y, _, _, _ ->
                val colSeed = (x * 7 + 3) % side
                val dropY = (colSeed + f * 2) % (side + 4)
                val dist = dropY - y
                when {
                    dist == 0 && (x % 3 == 0 || device == GlyphDevice.PHONE_3 && x % 4 == 2) -> 255
                    dist == 1 && (x % 3 == 0 || device == GlyphDevice.PHONE_3 && x % 4 == 2) -> 160
                    dist == 2 && (x % 3 == 0 || device == GlyphDevice.PHONE_3 && x % 4 == 2) -> 75
                    else -> 0
                }
            })
        }
        return frames
    }

    private fun buildVinylFrames(device: GlyphDevice): List<GlyphFrameData> {
        return (0 until 10).map { step ->
            val p = step * (PI.toFloat() / 5f)
            GlyphMatrixMask.buildFrame(device, durationMs = 85) { x, y, cx, cy, maxR ->
                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                val ang = atan2(dy.toDouble(), dx.toDouble()).toFloat()
                val groove = if (abs(r - maxR * 0.72f) < 0.7f || abs(r - maxR * 0.5f) < 0.6f) 110 else 0
                val glint = if (r in (maxR * 0.25f)..(maxR * 0.85f) && abs(sin((ang + p) * 2f)) > 0.94f) 245 else 0
                val hub = if (r < 2.1f) 230 else 0
                maxOf(groove, glint, hub)
            }
        }
    }

    private fun buildGhostFrames(device: GlyphDevice): List<GlyphFrameData> {
        val eyeOffsets = listOf(-1f, 0f, 1f, 0f)
        return eyeOffsets.map { eyeShift ->
            GlyphMatrixMask.buildFrame(device, durationMs = 260) { x, y, cx, cy, maxR ->
                val nx = (x - cx) / (maxR * 0.68f)
                val ny = (y - cy) / (maxR * 0.68f)
                val inHead = ny <= 0.1f && (nx * nx + ny * ny <= 0.95f)
                val inBody = ny > 0.1f && ny <= 0.82f && abs(nx) <= 0.96f
                val skirtWave = ny > 0.68f && abs(sin(nx * 5f)) > 0.5f
                if ((!inHead && !inBody) || skirtWave) return@buildFrame 0
                val leftEye = hypot((nx + 0.36f - eyeShift * 0.08f).toDouble(), (ny + 0.1f).toDouble()) < 0.22
                val rightEye = hypot((nx - 0.36f - eyeShift * 0.08f).toDouble(), (ny + 0.1f).toDouble()) < 0.22
                if (leftEye || rightEye) 20 else 240
            }
        }
    }

    private fun buildStarFrames(device: GlyphDevice): List<GlyphFrameData> {
        return (0 until 8).map { step ->
            val pulse = 0.55f + 0.45f * sin(step * PI.toFloat() / 4f)
            GlyphMatrixMask.buildFrame(device, durationMs = 95) { x, y, cx, cy, maxR ->
                val dx = abs(x - cx)
                val dy = abs(y - cy)
                val r = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                val axis = (dx < 1.2f || dy < 1.2f) && r < maxR * pulse
                val diag = abs(dx - dy) < 1.1f && r < maxR * pulse * 0.72f
                when {
                    r < 1.8f -> 255
                    axis -> (230 * (1f - r / (maxR * 1.15f))).roundToInt().coerceAtLeast(80)
                    diag -> (170 * (1f - r / (maxR * 1.1f))).roundToInt().coerceAtLeast(50)
                    else -> 0
                }
            }
        }
    }

    private fun buildWaveFrames(device: GlyphDevice): List<GlyphFrameData> {
        return (0 until 12).map { step ->
            val ph = step * (2f * PI.toFloat() / 12f)
            GlyphMatrixMask.renderBeatFrame(device, app.altsquad.glyphgallery.model.BeatTheme.WAVEFORM, ph)
                .copy(d = 85)
        }
    }
}
