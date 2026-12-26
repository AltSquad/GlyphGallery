package app.altsquad.glyphgallery.generative.audio

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.altsquad.glyphgallery.generative.core.GenerativeMapping
import app.altsquad.glyphgallery.generative.core.GlyphCsvCodec
import app.altsquad.glyphgallery.generative.core.GlyphMatrix
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.util.UUID

data class GeneratedBundleTrack(
    val id: String,
    val baseName: String,
    val audioUri: Uri? = null,
    val audioFileName: String? = null,
    val glyphCsvUri: Uri? = null,
    val hasVibrFile: Boolean = false
)

data class GeneratedBundle(
    val folderName: String,
    val tracks: List<GeneratedBundleTrack>,
    val hasVibrFolder: Boolean
)

/**
 * Clean-room importer for already-rendered NothingOS-style output folders explicitly picked
 * by the user via SAF (`OpenDocumentTree`), such as:
 * - `NTGenerateRingtone/` (`GenerateRingtones/`, `GenerateGlyph/`, `GenerateVibr/`)
 * - `NTGenerateNotification/` (`GenerateNotification/`, `GenerateGlyph/`, `GenerateVibr/`)
 * - or any of those subdirectories directly.
 *
 * Zero private/system paths are hardcoded.
 */
object GeneratedBundleImporter {

    private data class DocEntry(
        val docId: String,
        val name: String,
        val isDir: Boolean,
        val uri: Uri
    )

    suspend fun importBundle(context: Context, treeUri: Uri): Result<GeneratedBundle> =
        withContext(Dispatchers.IO) {
            runCatching {
                val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    ?: throw IllegalArgumentException("Не удалось прочитать выбранную папку")
                val folderLabel = treeDocId.substringAfterLast(':').ifBlank { "Папка NothingOS" }
                val rootEntries = listChildren(context, treeUri, treeDocId)

                val audioFiles = LinkedHashMap<String, DocEntry>()
                val glyphFiles = LinkedHashMap<String, DocEntry>()
                val vibrKeys = HashSet<String>()
                var hasVibrFolder = false

                fun ingestDir(entries: List<DocEntry>, hint: String) {
                    for (entry in entries) {
                        if (entry.isDir) continue
                        val lower = entry.name.lowercase()
                        val base = entry.name.substringBeforeLast('.')
                        when {
                            hint == "vibr" -> vibrKeys.add(base.lowercase())
                            hint == "glyph" || lower.endsWith(".csv") || lower.endsWith(".txt") -> {
                                if (hint == "glyph" || lower.endsWith(".csv")) {
                                    glyphFiles[base.lowercase()] = entry
                                }
                            }
                            lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".aif") || lower.endsWith(".mp3") -> {
                                audioFiles[base.lowercase()] = entry
                            }
                        }
                    }
                }

                val subDirs = rootEntries.filter { it.isDir }
                if (subDirs.isNotEmpty()) {
                    for (dir in subDirs) {
                        val lowerName = dir.name.lowercase()
                        val children = listChildren(context, treeUri, dir.docId)
                        when {
                            lowerName.contains("glyph") -> ingestDir(children, "glyph")
                            lowerName.contains("vibr") -> {
                                hasVibrFolder = true
                                ingestDir(children, "vibr")
                            }
                            lowerName.contains("ringtone") || lowerName.contains("notification") || lowerName.contains("audio") ->
                                ingestDir(children, "audio")
                            else -> ingestDir(children, "auto")
                        }
                    }
                } else {
                    val lowerRoot = folderLabel.lowercase()
                    val hint = when {
                        lowerRoot.contains("glyph") -> "glyph"
                        lowerRoot.contains("vibr") -> {
                            hasVibrFolder = true
                            "vibr"
                        }
                        else -> "auto"
                    }
                    ingestDir(rootEntries, hint)
                }

                val allKeys = (audioFiles.keys + glyphFiles.keys).toSortedSet()
                if (allKeys.isEmpty()) {
                    throw IllegalArgumentException(
                        "В папке не найдены аудиофайлы (.ogg/.wav/.aif) или матрицы Glyph (.csv)"
                    )
                }

                val tracks = allKeys.map { key ->
                    val audio = audioFiles[key]
                    val glyph = glyphFiles[key]
                    val display = (audio?.name ?: glyph?.name ?: key).substringBeforeLast('.')
                    GeneratedBundleTrack(
                        id = key,
                        baseName = display,
                        audioUri = audio?.uri,
                        audioFileName = audio?.name,
                        glyphCsvUri = glyph?.uri,
                        hasVibrFile = key in vibrKeys
                    )
                }

                GeneratedBundle(
                    folderName = folderLabel,
                    tracks = tracks,
                    hasVibrFolder = hasVibrFolder
                )
            }
        }

    suspend fun loadTrackMatrix(context: Context, track: GeneratedBundleTrack): Result<GlyphMatrix> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = track.glyphCsvUri
                    ?: throw IllegalArgumentException("Для трека «${track.baseName}» нет CSV-матрицы")
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(StandardCharsets.UTF_8)
                } ?: throw IllegalStateException("Не удалось прочитать CSV-файл")
                GlyphCsvCodec.decode(raw, fps = 60, lenient = true)
            }
        }

    fun matrixToDraftDesign(
        title: String,
        matrix: GlyphMatrix,
        device: GlyphDevice,
        maxFrames: Int = 40
    ): GlyphDesign {
        val allFrames = GenerativeMapping.toDeviceFrames(matrix, device)
        val trimmed = if (allFrames.size <= maxFrames || maxFrames <= 0) {
            allFrames
        } else {
            val step = allFrames.size.toDouble() / maxFrames.toDouble()
            List(maxFrames) { idx ->
                val src = allFrames[(idx * step).toInt().coerceIn(0, allFrames.lastIndex)]
                src.copy(d = (src.d * step).toInt().coerceIn(16, 1000))
            }
        }
        return GlyphDesign(
            id = "gen-${UUID.randomUUID().toString().take(8)}",
            title = title.ifBlank { "Импорт Glyph" },
            author = "@local",
            description = "Импортировано из CSV (${matrix.frameCount} кадр., ${matrix.zoneCount} зон)",
            device = device,
            frames = trimmed,
            tags = listOf("генерация", "csv", "${device.side}x${device.side}"),
            category = "Эффекты",
            isLocalDraft = true
        )
    }

    private fun listChildren(context: Context, treeUri: Uri, parentDocId: String): List<DocEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val out = ArrayList<DocEntry>()
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: return out
        cursor.use { c ->
            val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (c.moveToNext()) {
                val id = if (idCol >= 0) c.getString(idCol) else null
                val name = if (nameCol >= 0) c.getString(nameCol) else null
                val mime = if (mimeCol >= 0) c.getString(mimeCol) else null
                if (id.isNullOrBlank() || name.isNullOrBlank()) continue
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                out.add(
                    DocEntry(
                        docId = id,
                        name = name,
                        isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                        uri = docUri
                    )
                )
            }
        }
        return out
    }
}
