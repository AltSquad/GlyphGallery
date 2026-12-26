package app.altsquad.glyphgallery.generative.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.DocumentsContract
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.generative.core.ProceduralSampleSynth
import app.altsquad.glyphgallery.generative.core.SeedGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.roundToInt

data class SampleBankStatus(
    val customFolderName: String? = null,
    val customSampleCount: Int = 0,
    val fallbackKeyCount: Int = SeedGenerator.BASE36.length,
    val importedKeys: Set<Char> = emptySet(),
    val warningNote: String? = null
)

class GeneratedBundleDetectedException(message: String) : IllegalArgumentException(message)

/**
 * Manages the 36-key Base36 sample bank (`'0'..'9'`, `'A'..'Z'`).
 *
 * Uses built-in procedural fallback samples immediately out of the box for both
 * `engineId = 1` (soft/chemical) and `engineId = 2` (sharp/diode).
 * User folders are connected strictly via explicit SAF `OpenDocumentTree` selection.
 */
class SampleBank(
    private val sampleRate: Int = ProceduralSampleSynth.DEFAULT_SAMPLE_RATE
) {
    private val builtInSoft: Map<Char, FloatArray> by lazy {
        ProceduralSampleSynth.synthesizeBank(GlyphGenerationDefaults.ENGINE_SOFT, sampleRate)
    }
    private val builtInSharp: Map<Char, FloatArray> by lazy {
        ProceduralSampleSynth.synthesizeBank(GlyphGenerationDefaults.ENGINE_SHARP, sampleRate)
    }

    private var customSamples: Map<Char, FloatArray> = emptyMap()
    private var customExtensions: Map<Char, String> = emptyMap()
    private var customFolderLabel: String? = null
    private var customWarning: String? = null

    fun getSample(key: Char, engineId: Int): FloatArray {
        val upper = key.uppercaseChar()
        customSamples[upper]?.let { return it }
        val builtIn = if (engineId == GlyphGenerationDefaults.ENGINE_SHARP) builtInSharp else builtInSoft
        return builtIn[upper] ?: builtIn.getValue('0')
    }

    fun extensionFor(key: Char, defaultExt: String = "wav"): String =
        customExtensions[key.uppercaseChar()] ?: defaultExt

    fun status(): SampleBankStatus = SampleBankStatus(
        customFolderName = customFolderLabel,
        customSampleCount = customSamples.size,
        fallbackKeyCount = (SeedGenerator.BASE36.length - customSamples.size).coerceAtLeast(0),
        importedKeys = customSamples.keys.toSet(),
        warningNote = customWarning
    )

    fun clearCustomFolder() {
        customSamples = emptyMap()
        customExtensions = emptyMap()
        customFolderLabel = null
        customWarning = null
    }

    /**
     * Imports `[0-9A-Za-z].(aif|wav|ogg)` files from an explicit SAF document tree URI.
     * Keys are matched case-insensitively; missing keys fall back to the built-in bank.
     */
    suspend fun importFromTreeUri(context: Context, treeUri: Uri): Result<SampleBankStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    ?: throw IllegalArgumentException("Не удалось прочитать идентификатор папки")
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                )

                val matchedFiles = ArrayList<Triple<Uri, Char, String>>()
                var sawSubBundleDir = false
                var sawRenderedFiles = false
                val cursor = resolver.query(childrenUri, projection, null, null, null)
                    ?: throw IllegalStateException("Папка недоступна для чтения")

                cursor.use { c ->
                    val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (c.moveToNext()) {
                        val docId = if (idCol >= 0) c.getString(idCol) else null
                        val name = if (nameCol >= 0) c.getString(nameCol) else null
                        val mime = if (mimeCol >= 0) c.getString(mimeCol) else null
                        if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val lowerDir = name.lowercase()
                            if (lowerDir.contains("glyph") || lowerDir.contains("ringtone") ||
                                lowerDir.contains("notification") || lowerDir.contains("vibr")
                            ) {
                                sawSubBundleDir = true
                            }
                            continue
                        }
                        val trimmed = name.trim()
                        val match = SAMPLE_FILE_REGEX.matchEntire(trimmed)
                        if (match == null) {
                            val lowerFile = trimmed.lowercase()
                            if (lowerFile.endsWith(".ogg") || lowerFile.endsWith(".csv") || lowerFile.endsWith(".wav") || lowerFile.endsWith(".aif")) {
                                sawRenderedFiles = true
                            }
                            continue
                        }
                        val key = match.groupValues[1].uppercase()[0]
                        val ext = match.groupValues[2].lowercase()
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        matchedFiles.add(Triple(docUri, key, ext))
                    }
                }

                if (matchedFiles.isEmpty()) {
                    if (sawSubBundleDir || sawRenderedFiles) {
                        throw GeneratedBundleDetectedException(
                            "Обнаружена папка с готовыми треками NothingOS (не исходные сэмплы 0–9/A–Z)"
                        )
                    }
                    throw IllegalArgumentException(
                        "В папке не найдены файлы формата [0-9A-Z].(aif|wav|ogg)"
                    )
                }

                val decodedSamples = LinkedHashMap<Char, FloatArray>()
                val decodedExts = LinkedHashMap<Char, String>()
                val failedNames = ArrayList<String>()

                for ((docUri, key, ext) in matchedFiles) {
                    val decoded = runCatching {
                        decodeUriToMonoFloat(context, docUri, ext, sampleRate)
                    }
                    decoded.onSuccess { pcm ->
                        if (pcm.isNotEmpty()) {
                            decodedSamples[key] = pcm
                            decodedExts[key] = ext
                        } else {
                            failedNames.add("$key.$ext")
                        }
                    }.onFailure {
                        failedNames.add("$key.$ext")
                    }
                }

                if (decodedSamples.isEmpty()) {
                    throw IllegalStateException(
                        "Не удалось декодировать ни одного сэмпла (${failedNames.take(5).joinToString(", ")})"
                    )
                }

                customSamples = decodedSamples
                customExtensions = decodedExts
                customFolderLabel = treeDocId.substringAfterLast(':').ifBlank { "Пользовательская папка" }
                customWarning = if (failedNames.isNotEmpty()) {
                    "Пропущено файлов: ${failedNames.size} (${failedNames.take(4).joinToString(", ")})"
                } else {
                    null
                }
                status()
            }
        }

    companion object {
        private val SAMPLE_FILE_REGEX = Regex("^([0-9A-Za-z])\\.(aif|wav|ogg)$", RegexOption.IGNORE_CASE)

        private fun decodeUriToMonoFloat(
            context: Context,
            uri: Uri,
            ext: String,
            targetSampleRate: Int
        ): FloatArray {
            if (ext == "wav" || ext == "aif") {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Не удалось открыть поток файла")
                val parsed = if (ext == "wav") parseWav(bytes) else parseAiff(bytes)
                if (parsed != null) {
                    return resampleLinear(parsed.first, parsed.second, targetSampleRate)
                }
            }
            return decodeWithMediaCodec(context, uri, targetSampleRate)
        }

        internal fun parseWav(bytes: ByteArray): Pair<FloatArray, Int>? {
            if (bytes.size < 44) return null
            if (!matchesAscii(bytes, 0, "RIFF") || !matchesAscii(bytes, 8, "WAVE")) return null

            var offset = 12
            var audioFormat = 0
            var channels = 0
            var srcRate = 0
            var bitsPerSample = 0
            var dataOffset = -1
            var dataSize = 0

            while (offset + 8 <= bytes.size) {
                val chunkSize = readIntLE(bytes, offset + 4)
                if (chunkSize < 0) return null
                val payload = offset + 8
                when {
                    matchesAscii(bytes, offset, "fmt ") && chunkSize >= 16 && payload + 16 <= bytes.size -> {
                        audioFormat = readShortLE(bytes, payload)
                        channels = readShortLE(bytes, payload + 2)
                        srcRate = readIntLE(bytes, payload + 4)
                        bitsPerSample = readShortLE(bytes, payload + 14)
                    }
                    matchesAscii(bytes, offset, "data") -> {
                        dataOffset = payload
                        dataSize = chunkSize.coerceAtMost(bytes.size - payload)
                    }
                }
                val padded = chunkSize + (chunkSize and 1)
                offset = payload + padded
            }

            if (dataOffset < 0 || dataSize <= 0 || channels <= 0 || srcRate <= 0) return null
            if (audioFormat != 1 && audioFormat != 3) return null // PCM int or IEEE float only
            val bytesPerSample = bitsPerSample / 8
            if (bytesPerSample <= 0) return null
            val frameBytes = bytesPerSample * channels
            val frames = dataSize / frameBytes
            if (frames <= 0) return null

            val out = FloatArray(frames)
            for (f in 0 until frames) {
                var sum = 0.0
                val base = dataOffset + f * frameBytes
                for (ch in 0 until channels) {
                    val pos = base + ch * bytesPerSample
                    val v = when {
                        audioFormat == 3 && bitsPerSample == 32 -> readFloatLE(bytes, pos).toDouble()
                        bitsPerSample == 8 -> ((bytes[pos].toInt() and 0xFF) - 128) / 128.0
                        bitsPerSample == 16 -> readShortSignedLE(bytes, pos) / 32768.0
                        bitsPerSample == 24 -> readInt24LE(bytes, pos) / 8388608.0
                        bitsPerSample == 32 -> readIntLE(bytes, pos) / 2147483648.0
                        else -> return null
                    }
                    sum += v
                }
                out[f] = (sum / channels.toDouble()).toFloat().coerceIn(-1f, 1f)
            }
            return out to srcRate
        }

        internal fun parseAiff(bytes: ByteArray): Pair<FloatArray, Int>? {
            if (bytes.size < 54) return null
            if (!matchesAscii(bytes, 0, "FORM") || !matchesAscii(bytes, 8, "AIFF")) return null

            var offset = 12
            var channels = 0
            var bitsPerSample = 0
            var srcRate = 0
            var ssndOffset = -1
            var ssndDataSize = 0

            while (offset + 8 <= bytes.size) {
                val chunkSize = readIntBE(bytes, offset + 4)
                if (chunkSize < 0) return null
                val payload = offset + 8
                when {
                    matchesAscii(bytes, offset, "COMM") && chunkSize >= 18 && payload + 18 <= bytes.size -> {
                        channels = readShortBE(bytes, payload)
                        bitsPerSample = readShortBE(bytes, payload + 6)
                        srcRate = readExtended80BE(bytes, payload + 8).roundToInt()
                    }
                    matchesAscii(bytes, offset, "SSND") && chunkSize >= 8 && payload + 8 <= bytes.size -> {
                        val soundOffset = readIntBE(bytes, payload)
                        if (soundOffset < 0) return null
                        val start = payload + 8 + soundOffset
                        if (start > bytes.size) return null
                        ssndOffset = start
                        ssndDataSize = (chunkSize - 8 - soundOffset).coerceAtLeast(0).coerceAtMost(bytes.size - start)
                    }
                    // Other chunks (COMT, CHAN, NAME, MARK, etc.) are intentionally skipped cleanly.
                }
                val padded = chunkSize.toLong() + (chunkSize and 1).toLong()
                val nextOffset = payload.toLong() + padded
                if (nextOffset <= offset.toLong() || nextOffset > bytes.size.toLong()) break
                offset = nextOffset.toInt()
            }

            if (ssndOffset < 0 || ssndDataSize <= 0 || channels <= 0 || srcRate <= 0) return null
            val bytesPerSample = (bitsPerSample + 7) / 8
            if (bytesPerSample !in 1..4) return null
            val frameBytes = bytesPerSample * channels
            val frames = ssndDataSize / frameBytes
            if (frames <= 0) return null

            val out = FloatArray(frames)
            for (f in 0 until frames) {
                var sum = 0.0
                val base = ssndOffset + f * frameBytes
                for (ch in 0 until channels) {
                    val pos = base + ch * bytesPerSample
                    val v = when (bytesPerSample) {
                        1 -> bytes[pos].toInt() / 128.0
                        2 -> readShortSignedBE(bytes, pos) / 32768.0
                        3 -> readInt24BE(bytes, pos) / 8388608.0
                        4 -> readIntBE(bytes, pos) / 2147483648.0
                        else -> 0.0
                    }
                    sum += v
                }
                out[f] = (sum / channels.toDouble()).toFloat().coerceIn(-1f, 1f)
            }
            return out to srcRate
        }

        private fun decodeWithMediaCodec(
            context: Context,
            uri: Uri,
            targetSampleRate: Int
        ): FloatArray {
            val tmpFile = File.createTempFile("gg_sample_", ".tmp", context.cacheDir)
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Не удалось прочитать файл")

                val extractor = MediaExtractor()
                extractor.setDataSource(tmpFile.absolutePath)
                try {
                    var trackIndex = -1
                    var format: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val f = extractor.getTrackFormat(i)
                        val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) {
                            trackIndex = i
                            format = f
                            break
                        }
                    }
                    if (trackIndex < 0 || format == null) {
                        throw IllegalArgumentException("Аудиодорожка не найдена")
                    }
                    extractor.selectTrack(trackIndex)
                    val mime = format.getString(MediaFormat.KEY_MIME)!!
                    val codec = MediaCodec.createDecoderByType(mime)
                    var srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    } else targetSampleRate
                    var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else 1

                    val pcmOut = ByteArrayOutputStream()
                    val info = MediaCodec.BufferInfo()
                    var inputDone = false
                    var outputDone = false

                    codec.configure(format, null, null, 0)
                    codec.start()
                    try {
                        while (!outputDone) {
                            if (!inputDone) {
                                val inIdx = codec.dequeueInputBuffer(10_000L)
                                if (inIdx >= 0) {
                                    val buf = codec.getInputBuffer(inIdx) ?: continue
                                    val size = extractor.readSampleData(buf, 0)
                                    if (size < 0) {
                                        codec.queueInputBuffer(
                                            inIdx, 0, 0, 0L,
                                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                        )
                                        inputDone = true
                                    } else {
                                        codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                        extractor.advance()
                                    }
                                }
                            }
                            val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                            when {
                                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                    val nf = codec.outputFormat
                                    if (nf.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                        srcRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                    }
                                    if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                        channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                    }
                                }
                                outIdx >= 0 -> {
                                    val buf = codec.getOutputBuffer(outIdx)
                                    if (buf != null && info.size > 0) {
                                        buf.position(info.offset)
                                        buf.limit(info.offset + info.size)
                                        val chunk = ByteArray(info.size)
                                        buf.get(chunk)
                                        pcmOut.write(chunk)
                                    }
                                    codec.releaseOutputBuffer(outIdx, false)
                                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                        outputDone = true
                                    }
                                }
                            }
                        }
                    } finally {
                        codec.stop()
                        codec.release()
                    }

                    val raw = pcmOut.toByteArray()
                    val safeChannels = channels.coerceAtLeast(1)
                    val totalShorts = raw.size / 2
                    val frames = totalShorts / safeChannels
                    if (frames <= 0) return FloatArray(0)
                    val mono = FloatArray(frames)
                    val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                    for (f in 0 until frames) {
                        var sum = 0f
                        for (ch in 0 until safeChannels) {
                            sum += bb.short.toFloat() / 32768f
                        }
                        mono[f] = (sum / safeChannels).coerceIn(-1f, 1f)
                    }
                    return resampleLinear(mono, srcRate, targetSampleRate)
                } finally {
                    extractor.release()
                }
            } finally {
                tmpFile.delete()
            }
        }

        internal fun resampleLinear(input: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
            if (input.isEmpty() || srcRate <= 0 || srcRate == dstRate) return input
            val ratio = srcRate.toDouble() / dstRate.toDouble()
            val outSize = (input.size / ratio).roundToInt().coerceAtLeast(1)
            val out = FloatArray(outSize)
            val isDownsampling = ratio > 1.25
            for (i in 0 until outSize) {
                val srcPos = i * ratio
                if (isDownsampling) {
                    val start = srcPos.toInt().coerceIn(0, input.lastIndex)
                    val end = ((i + 1) * ratio).toInt().coerceIn(start + 1, input.size)
                    var sum = 0f
                    for (k in start until end) sum += input[k]
                    out[i] = sum / (end - start).toFloat()
                } else {
                    val lo = srcPos.toInt().coerceIn(0, input.lastIndex)
                    val hi = (lo + 1).coerceAtMost(input.lastIndex)
                    val frac = (srcPos - lo).toFloat()
                    out[i] = input[lo] * (1f - frac) + input[hi] * frac
                }
            }
            return out
        }

        private fun matchesAscii(bytes: ByteArray, offset: Int, text: String): Boolean {
            if (offset + text.length > bytes.size) return false
            for (i in text.indices) {
                if (bytes[offset + i].toInt().toChar() != text[i]) return false
            }
            return true
        }

        private fun readShortLE(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

        private fun readShortSignedLE(bytes: ByteArray, offset: Int): Int {
            val v = readShortLE(bytes, offset)
            return if (v >= 0x8000) v - 0x10000 else v
        }

        private fun readInt24LE(bytes: ByteArray, offset: Int): Int {
            val v = (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16)
            return if ((v and 0x800000) != 0) v or -0x1000000 else v
        }

        private fun readIntLE(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)

        private fun readFloatLE(bytes: ByteArray, offset: Int): Float =
            java.lang.Float.intBitsToFloat(readIntLE(bytes, offset))

        private fun readShortBE(bytes: ByteArray, offset: Int): Int =
            ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

        private fun readShortSignedBE(bytes: ByteArray, offset: Int): Int {
            val v = readShortBE(bytes, offset)
            return if (v >= 0x8000) v - 0x10000 else v
        }

        private fun readInt24BE(bytes: ByteArray, offset: Int): Int {
            val v = ((bytes[offset].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                (bytes[offset + 2].toInt() and 0xFF)
            return if ((v and 0x800000) != 0) v or -0x1000000 else v
        }

        private fun readIntBE(bytes: ByteArray, offset: Int): Int =
            ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)

        private fun readExtended80BE(bytes: ByteArray, offset: Int): Double {
            val expon = ((bytes[offset].toInt() and 0x7F) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
            var hiMant = 0L
            for (i in 2..5) {
                hiMant = (hiMant shl 8) or (bytes[offset + i].toLong() and 0xFFL)
            }
            var loMant = 0L
            for (i in 6..9) {
                loMant = (loMant shl 8) or (bytes[offset + i].toLong() and 0xFFL)
            }
            if (expon == 0 && hiMant == 0L && loMant == 0L) return 0.0
            val expVal = expon - 16383
            val f = hiMant.toDouble() * 2.0.pow(expVal - 31) + loMant.toDouble() * 2.0.pow(expVal - 63)
            return if ((bytes[offset].toInt() and 0x80) != 0) -f else f
        }
    }
}
