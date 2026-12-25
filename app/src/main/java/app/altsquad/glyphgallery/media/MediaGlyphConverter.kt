package app.altsquad.glyphgallery.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.math.min
import kotlin.math.roundToInt

data class ConvertedMedia(
    val title: String,
    val frames: List<GlyphFrameData>,
    val sourceType: String
)

object MediaGlyphConverter {

    const val MAX_EDITOR_FRAMES = 40
    const val DEFAULT_VIDEO_MAX_FRAMES = 24
    private const val MAX_DECODE_DIMENSION = 256
    private const val MAX_INPUT_BYTES = 32 * 1024 * 1024

    suspend fun importMedia(
        context: Context,
        uri: Uri,
        device: GlyphDevice,
        maxVideoFrames: Int = DEFAULT_VIDEO_MAX_FRAMES
    ): Result<ConvertedMedia> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val rawMime = resolver.getType(uri)?.lowercase().orEmpty()
            val displayName = queryDisplayName(context, uri)
                ?.substringBeforeLast('.')
                ?.trim()
                ?.take(48)
                .orEmpty()
            val ext = queryDisplayName(context, uri)
                ?.substringAfterLast('.', "")
                ?.lowercase()
                .orEmpty()

            val isVideo = rawMime.startsWith("video/") ||
                ext in setOf("mp4", "mov", "webm", "mkv", "3gp", "m4v", "avi")
            val maybeGif = rawMime == "image/gif" || ext == "gif"

            if (isVideo) {
                val frames = decodeVideo(context, uri, device, maxVideoFrames.coerceIn(1, MAX_EDITOR_FRAMES))
                ConvertedMedia(
                    title = displayName.ifBlank { "Видео" },
                    frames = frames,
                    sourceType = "видео"
                )
            } else {
                val header = resolver.openInputStream(uri)?.use { stream ->
                    val buf = ByteArray(6)
                    val read = stream.read(buf)
                    if (read > 0) buf.copyOf(read) else ByteArray(0)
                } ?: ByteArray(0)

                val isGif = maybeGif || isGifMagic(header)
                if (isGif) {
                    val bytes = readBytesLimited(resolver.openInputStream(uri), MAX_INPUT_BYTES)
                    val frames = decodeGif(bytes, device, MAX_EDITOR_FRAMES)
                    ConvertedMedia(
                        title = displayName.ifBlank { "GIF" },
                        frames = frames,
                        sourceType = "GIF"
                    )
                } else {
                    val frame = decodeStaticImage(context, uri, device)
                    ConvertedMedia(
                        title = displayName.ifBlank { "Изображение" },
                        frames = listOf(frame),
                        sourceType = "изображение"
                    )
                }
            }
        }
    }

    private fun isGifMagic(header: ByteArray): Boolean {
        if (header.size < 6) return false
        val sig = String(header, 0, 6, Charsets.US_ASCII)
        return sig == "GIF87a" || sig == "GIF89a"
    }

    private fun readBytesLimited(stream: InputStream?, maxBytes: Int): ByteArray {
        requireNotNull(stream) { "Не удалось открыть файл" }
        stream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                require(total <= maxBytes) { "Файл слишком большой (максимум ${maxBytes / (1024 * 1024)} МБ)" }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun decodeStaticImage(
        context: Context,
        uri: Uri,
        device: GlyphDevice
    ): GlyphFrameData {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val w = info.size.width
            val h = info.size.height
            if (w > MAX_DECODE_DIMENSION || h > MAX_DECODE_DIMENSION) {
                val scale = MAX_DECODE_DIMENSION.toFloat() / maxOf(w, h).coerceAtLeast(1)
                decoder.setTargetSize(
                    (w * scale).roundToInt().coerceAtLeast(1),
                    (h * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }
        return try {
            bitmapToFrame(bitmap, device, durationMs = 200)
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeVideo(
        context: Context,
        uri: Uri,
        device: GlyphDevice,
        maxFrames: Int
    ): List<GlyphFrameData> {
        val retriever = MediaMetadataRetriever()
        var tempFile: File? = null
        try {
            val bound = runCatching {
                retriever.setDataSource(context, uri)
                true
            }.getOrDefault(false)

            if (!bound) {
                val copy = File.createTempFile("glyph_video_", ".tmp", context.cacheDir)
                tempFile = copy
                context.contentResolver.openInputStream(uri)?.use { input ->
                    copy.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Не удалось прочитать видео")
                retriever.setDataSource(copy.absolutePath)
            }

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L

            if (durationMs <= 100L) {
                val bmp = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: error("Не удалось извлечь кадр из видео")
                return try {
                    listOf(bitmapToFrame(bmp, device, durationMs = 200))
                } finally {
                    bmp.recycle()
                }
            }

            val targetCount = min(maxFrames, ((durationMs / 80L).toInt()).coerceIn(2, maxFrames))
            val frameDurationMs = (durationMs / targetCount).toInt().coerceIn(50, 1000)
            val option = if (durationMs <= 15_000L) {
                MediaMetadataRetriever.OPTION_CLOSEST
            } else {
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            }
            val targetDim = device.side * 4
            val frames = ArrayList<GlyphFrameData>(targetCount)

            for (i in 0 until targetCount) {
                val timeMs = (i * durationMs) / targetCount
                val timeUs = timeMs * 1000L
                val bmp = runCatching {
                    retriever.getScaledFrameAtTime(timeUs, option, targetDim, targetDim)
                }.getOrNull()
                    ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: continue
                try {
                    frames.add(bitmapToFrame(bmp, device, durationMs = frameDurationMs))
                } finally {
                    bmp.recycle()
                }
            }

            check(frames.isNotEmpty()) { "Не удалось извлечь кадры из видео" }
            return frames
        } finally {
            runCatching { retriever.release() }
            runCatching { tempFile?.delete() }
        }
    }

    fun decodeGif(
        bytes: ByteArray,
        device: GlyphDevice,
        maxFrames: Int = MAX_EDITOR_FRAMES
    ): List<GlyphFrameData> {
        val rawFrames = SimpleGifDecoder.decode(bytes, maxRawFrames = 120)
        check(rawFrames.isNotEmpty()) { "Не удалось декодировать кадры GIF" }

        val selected = if (rawFrames.size <= maxFrames) {
            rawFrames
        } else {
            val step = rawFrames.size.toFloat() / maxFrames
            List(maxFrames) { i ->
                val start = (i * step).toInt().coerceIn(0, rawFrames.lastIndex)
                val end = (((i + 1) * step).toInt()).coerceIn(start + 1, rawFrames.size)
                var totalDelay = 0
                for (j in start until end) totalDelay += rawFrames[j].delayMs
                rawFrames[start].copy(delayMs = totalDelay.coerceIn(40, 10000))
            }
        }

        return try {
            selected.map { frame ->
                bitmapToFrame(frame.bitmap, device, durationMs = frame.delayMs.coerceIn(40, 10000))
            }
        } finally {
            rawFrames.forEach { it.bitmap.recycle() }
        }
    }

    fun bitmapToFrame(
        source: Bitmap,
        device: GlyphDevice,
        durationMs: Int = 100,
        threshold: Int = 20,
        contrast: Float = 1.15f,
        invert: Boolean = false
    ): GlyphFrameData {
        val side = device.side
        val safeBitmap = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }

        val srcW = safeBitmap.width
        val srcH = safeBitmap.height
        val cropSize = min(srcW, srcH).coerceAtLeast(1)
        val cropX = (srcW - cropSize) / 2
        val cropY = (srcH - cropSize) / 2

        val cropped = if (srcW != srcH) {
            Bitmap.createBitmap(safeBitmap, cropX, cropY, cropSize, cropSize)
        } else {
            safeBitmap
        }
        val scaled = if (cropped.width != side || cropped.height != side) {
            Bitmap.createScaledBitmap(cropped, side, side, true)
        } else {
            cropped
        }

        try {
            val pixels = IntArray(side * side)
            scaled.getPixels(pixels, 0, side, 0, 0, side, side)
            val coords = GlyphMatrixMask.coordsFor(device)
            val ledValues = MutableList(coords.size) { 0 }

            for (i in coords.indices) {
                val (x, y) = coords[i]
                val color = pixels[y * side + x]
                val a = Color.alpha(color) / 255f
                val r = Color.red(color) * a
                val g = Color.green(color) * a
                val b = Color.blue(color) * a
                var norm = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                if (invert) norm = 1f - norm
                norm = ((norm - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                val v = (norm * 255f).roundToInt()
                ledValues[i] = if (v < threshold) 0 else v.coerceIn(0, 255)
            }
            return GlyphFrameData(p = ledValues, d = durationMs.coerceIn(20, 10000))
        } finally {
            if (scaled !== cropped && scaled !== safeBitmap) scaled.recycle()
            if (cropped !== safeBitmap) cropped.recycle()
            if (safeBitmap !== source) safeBitmap.recycle()
        }
    }
}

private data class DecodedGifFrame(
    val bitmap: Bitmap,
    val delayMs: Int
)

/**
 * Minimal pure-Kotlin GIF87a/GIF89a decoder supporting LZW decompression,
 * global/local color tables, transparency, disposal methods, and interlacing.
 */
private object SimpleGifDecoder {

    private const val MAX_STACK_SIZE = 4096

    fun decode(data: ByteArray, maxRawFrames: Int): List<DecodedGifFrame> {
        if (data.size < 14) return emptyList()
        val sig = String(data, 0, 6, Charsets.US_ASCII)
        if (sig != "GIF87a" && sig != "GIF89a") return emptyList()

        val reader = ByteReader(data, 6)
        val logicalW = reader.readUShort()
        val logicalH = reader.readUShort()
        if (logicalW <= 0 || logicalH <= 0 || logicalW > 4096 || logicalH > 4096) return emptyList()

        val packed = reader.readByte()
        val hasGct = (packed and 0x80) != 0
        val gctSize = 2 shl (packed and 0x07)
        val bgIndex = reader.readByte()
        reader.readByte() // pixel aspect ratio

        val gct = if (hasGct) reader.readColorTable(gctSize) else IntArray(0)
        val bgColor = if (hasGct && bgIndex in gct.indices) gct[bgIndex] else Color.TRANSPARENT

        val canvasBitmap = Bitmap.createBitmap(logicalW, logicalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val frames = ArrayList<DecodedGifFrame>()
        var delayMs = 100
        var disposal = 0
        var transparency = false
        var transIndex = 0
        var prevPixels: IntArray? = null

        try {
            while (reader.hasRemaining() && frames.size < maxRawFrames) {
                when (reader.readByte()) {
                    0x21 -> { // Extension block
                        val label = reader.readByte()
                        if (label == 0xF9) { // Graphic Control Extension
                            val blockSize = reader.readByte()
                            if (blockSize >= 4) {
                                val gcePacked = reader.readByte()
                                disposal = (gcePacked and 0x1C) shr 2
                                transparency = (gcePacked and 0x01) != 0
                                val rawDelay = reader.readUShort()
                                delayMs = if (rawDelay <= 1) 100 else rawDelay * 10
                                transIndex = reader.readByte()
                                if (blockSize > 4) reader.skip(blockSize - 4)
                            } else {
                                reader.skip(blockSize)
                            }
                            reader.skipSubBlocks()
                        } else {
                            reader.skipSubBlocks()
                        }
                    }

                    0x2C -> { // Image descriptor
                        val ix = reader.readUShort()
                        val iy = reader.readUShort()
                        val iw = reader.readUShort()
                        val ih = reader.readUShort()
                        val imgPacked = reader.readByte()
                        val hasLct = (imgPacked and 0x80) != 0
                        val interlaced = (imgPacked and 0x40) != 0
                        val lctSize = 2 shl (imgPacked and 0x07)
                        val colorTable = if (hasLct) reader.readColorTable(lctSize) else gct

                        if (disposal == 3) {
                            prevPixels = IntArray(logicalW * logicalH)
                            canvasBitmap.getPixels(prevPixels, 0, logicalW, 0, 0, logicalW, logicalH)
                        }

                        val minCodeSize = reader.readByte()
                        val imageData = reader.readSubBlocks()
                        val indices = decodeLzw(imageData, iw * ih, minCodeSize)

                        if (iw > 0 && ih > 0 && colorTable.isNotEmpty()) {
                            val patch = IntArray(iw * ih)
                            val existing = IntArray(iw * ih)
                            val clampedW = min(iw, (logicalW - ix).coerceAtLeast(0))
                            val clampedH = min(ih, (logicalH - iy).coerceAtLeast(0))
                            if (clampedW > 0 && clampedH > 0) {
                                canvasBitmap.getPixels(existing, 0, iw, ix, iy, clampedW, clampedH)
                                var pass = 1
                                var inc = 8
                                var iline = 0
                                for (row in 0 until ih) {
                                    var line = row
                                    if (interlaced) {
                                        if (iline >= ih) {
                                            pass++
                                            when (pass) {
                                                2 -> iline = 4
                                                3 -> { iline = 2; inc = 4 }
                                                4 -> { iline = 1; inc = 2 }
                                            }
                                        }
                                        line = iline
                                        iline += inc
                                    }
                                    if (line !in 0 until clampedH) continue
                                    val srcOff = row * iw
                                    val dstOff = line * iw
                                    for (col in 0 until clampedW) {
                                        val cIdx = indices[srcOff + col].toInt() and 0xFF
                                        patch[dstOff + col] = if (transparency && cIdx == transIndex) {
                                            existing[dstOff + col]
                                        } else if (cIdx in colorTable.indices) {
                                            colorTable[cIdx]
                                        } else {
                                            existing[dstOff + col]
                                        }
                                    }
                                }
                                canvasBitmap.setPixels(patch, 0, iw, ix, iy, clampedW, clampedH)
                            }
                        }

                        val frameCopy = canvasBitmap.copy(Bitmap.Config.ARGB_8888, false)
                        frames.add(DecodedGifFrame(frameCopy, delayMs.coerceIn(40, 10000)))

                        when (disposal) {
                            2 -> { // Restore to background
                                val clampedW = min(iw, (logicalW - ix).coerceAtLeast(0))
                                val clampedH = min(ih, (logicalH - iy).coerceAtLeast(0))
                                if (clampedW > 0 && clampedH > 0) {
                                    val fill = IntArray(clampedW * clampedH) {
                                        if (transparency) Color.TRANSPARENT else bgColor
                                    }
                                    canvasBitmap.setPixels(fill, 0, clampedW, ix, iy, clampedW, clampedH)
                                }
                            }
                            3 -> { // Restore to previous
                                prevPixels?.let {
                                    canvasBitmap.setPixels(it, 0, logicalW, 0, 0, logicalW, logicalH)
                                }
                            }
                        }

                        // Reset GCE state after each image block
                        delayMs = 100
                        disposal = 0
                        transparency = false
                        transIndex = 0
                    }

                    0x3B -> break // Trailer
                    else -> break
                }
            }
        } finally {
            canvasBitmap.recycle()
        }
        return frames
    }

    private fun decodeLzw(data: ByteArray, npix: Int, dataSize: Int): ByteArray {
        val pixels = ByteArray(npix.coerceAtLeast(0))
        if (npix <= 0 || data.isEmpty() || dataSize < 1 || dataSize > 11) return pixels

        val clear = 1 shl dataSize
        val endOfInfo = clear + 1
        var available = clear + 2
        var oldCode = -1
        var codeSize = dataSize + 1
        var codeMask = (1 shl codeSize) - 1

        val prefix = IntArray(MAX_STACK_SIZE)
        val suffix = ByteArray(MAX_STACK_SIZE)
        val pixelStack = ByteArray(MAX_STACK_SIZE + 1)

        for (code in 0 until clear) {
            prefix[code] = 0
            suffix[code] = code.toByte()
        }

        var datum = 0
        var bits = 0
        var pos = 0
        var top = 0
        var first = 0
        var pi = 0

        while (pi < npix) {
            if (top == 0) {
                while (bits < codeSize) {
                    if (pos >= data.size) break
                    datum += (data[pos].toInt() and 0xFF) shl bits
                    bits += 8
                    pos++
                }
                if (bits < codeSize) break
                var code = datum and codeMask
                datum = datum ushr codeSize
                bits -= codeSize

                if (code == endOfInfo) break
                if (code == clear) {
                    codeSize = dataSize + 1
                    codeMask = (1 shl codeSize) - 1
                    available = clear + 2
                    oldCode = -1
                    continue
                }
                if (oldCode == -1) {
                    if (code < clear) {
                        pixelStack[top++] = suffix[code]
                    }
                    oldCode = code
                    first = code
                    continue
                }
                val inCode = code
                if (code >= available) {
                    pixelStack[top++] = first.toByte()
                    code = oldCode
                }
                while (code >= clear && code < MAX_STACK_SIZE && top < MAX_STACK_SIZE) {
                    pixelStack[top++] = suffix[code]
                    code = prefix[code]
                }
                if (code >= clear) break
                first = suffix[code].toInt() and 0xFF
                pixelStack[top++] = first.toByte()

                if (available < MAX_STACK_SIZE) {
                    prefix[available] = oldCode
                    suffix[available] = first.toByte()
                    available++
                    if ((available and codeMask) == 0 && available < MAX_STACK_SIZE) {
                        codeSize++
                        codeMask += available
                    }
                }
                oldCode = inCode
            }
            top--
            pixels[pi++] = pixelStack[top]
        }
        return pixels
    }

    private class ByteReader(private val data: ByteArray, private var pos: Int = 0) {
        fun hasRemaining(): Boolean = pos < data.size

        fun readByte(): Int = if (pos < data.size) data[pos++].toInt() and 0xFF else 0

        fun readUShort(): Int {
            val lo = readByte()
            val hi = readByte()
            return lo or (hi shl 8)
        }

        fun skip(count: Int) {
            pos = (pos + count).coerceIn(0, data.size)
        }

        fun readColorTable(count: Int): IntArray {
            val table = IntArray(count)
            for (i in 0 until count) {
                val r = readByte()
                val g = readByte()
                val b = readByte()
                table[i] = Color.argb(255, r, g, b)
            }
            return table
        }

        fun skipSubBlocks() {
            while (hasRemaining()) {
                val len = readByte()
                if (len == 0) break
                skip(len)
            }
        }

        fun readSubBlocks(): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            while (hasRemaining()) {
                val len = readByte()
                if (len == 0) break
                val avail = min(len, data.size - pos)
                if (avail > 0) {
                    out.write(data, pos, avail)
                    pos += avail
                }
            }
            return out.toByteArray()
        }
    }
}
