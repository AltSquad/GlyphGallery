package app.altsquad.glyphgallery.viewmodel

import android.app.Application
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.altsquad.glyphgallery.generative.audio.AudioRenderer
import app.altsquad.glyphgallery.generative.audio.GeneratedBundle
import app.altsquad.glyphgallery.generative.audio.GeneratedBundleDetectedException
import app.altsquad.glyphgallery.generative.audio.GeneratedBundleImporter
import app.altsquad.glyphgallery.generative.audio.GeneratedBundleTrack
import app.altsquad.glyphgallery.generative.audio.SampleBank
import app.altsquad.glyphgallery.generative.audio.SampleBankStatus
import app.altsquad.glyphgallery.generative.core.AudioMixer
import app.altsquad.glyphgallery.generative.core.FFmpegCommandBuilder
import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GenerativeMapping
import app.altsquad.glyphgallery.generative.core.GeneratorConfig
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.generative.core.GlyphMatrix
import app.altsquad.glyphgallery.generative.core.GlyphMatrixGenerator
import app.altsquad.glyphgallery.generative.core.GlyphRecipe
import app.altsquad.glyphgallery.generative.core.SeedGenerator
import app.altsquad.glyphgallery.generative.core.TriggerExtractor
import app.altsquad.glyphgallery.generative.core.TriggerFrame
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GenerativeUiState(
    val sourceText: String = "Nothing",
    val seed: String = SeedGenerator.hashString("Nothing"),
    val mode: GenerationMode = GenerationMode.RINGTONE,
    val engineId: Int = GlyphGenerationDefaults.ENGINE_SOFT,
    val zoneCount: Int = GlyphGenerationDefaults.DEFAULT_ZONE_COUNT,
    val fps: Int = GlyphGenerationDefaults.DEFAULT_FPS,
    val frameCount: Int = GlyphGenerationDefaults.RINGTONE_DEFAULT_FRAMES,
    val density: Float = GlyphGenerationDefaults.DEFAULT_DENSITY,
    val leadInFrames: Int = GlyphGenerationDefaults.DEFAULT_RINGTONE_LEAD_IN,
    val trailingComma: Boolean = true,
    val isPlaying: Boolean = false,
    val currentFrameIndex: Int = 0,
    val isBusy: Boolean = false,
    val matrix: GlyphMatrix = GlyphMatrix(
        fps = GlyphGenerationDefaults.DEFAULT_FPS,
        zoneCount = GlyphGenerationDefaults.DEFAULT_ZONE_COUNT,
        frames = emptyList()
    ),
    val previewFrames: List<GlyphFrameData> = emptyList(),
    val triggers: List<TriggerFrame> = emptyList(),
    val sampleBankStatus: SampleBankStatus = SampleBankStatus(),
    val importedBundle: GeneratedBundle? = null,
    val playingBundleTrackId: String? = null
) {
    val frameRange: IntRange get() = GeneratorConfig.frameRangeFor(mode)
    val durationSeconds: Float get() = frameCount.toFloat() / fps.toFloat()

    fun toConfig(): GeneratorConfig = GeneratorConfig(
        seed = seed.ifBlank { SeedGenerator.hashString("") },
        algoVersion = GlyphGenerationDefaults.DEFAULT_ALGO_VERSION,
        mode = mode,
        engineId = engineId,
        zoneCount = zoneCount,
        fps = fps,
        frameCount = frameCount.coerceIn(frameRange.first, frameRange.last),
        density = density.coerceIn(0f, 1f),
        leadInFrames = leadInFrames.coerceIn(
            GlyphGenerationDefaults.MIN_LEAD_IN_FRAMES,
            minOf(GlyphGenerationDefaults.MAX_LEAD_IN_FRAMES, frameCount)
        ),
        seedSourceText = sourceText.ifBlank { null }
    )

    fun toRecipe(): GlyphRecipe = GlyphRecipe.fromConfig(toConfig())
}

class GenerativeViewModel(app: Application) : AndroidViewModel(app) {

    private val sampleBank = SampleBank()
    private val audioRenderer = AudioRenderer()
    private var lastRenderedPcm: FloatArray = FloatArray(0)
    private var cachedPcmKey: String = ""
    private var bundleMediaPlayer: MediaPlayer? = null
    private var bundleMonitorJob: Job? = null

    private val _uiState = MutableStateFlow(GenerativeUiState())
    val uiState: StateFlow<GenerativeUiState> = _uiState.asStateFlow()

    init {
        regenerate()
    }

    fun updateSourceText(text: String) {
        val nextSeed = SeedGenerator.hashString(text)
        _uiState.update { it.copy(sourceText = text, seed = nextSeed) }
        regenerate()
    }

    fun updateSeed(raw: String) {
        val sanitized = raw
            .uppercase()
            .filter { it in SeedGenerator.BASE36 }
            .take(SeedGenerator.DEFAULT_SEED_LENGTH)
        _uiState.update { it.copy(seed = sanitized) }
        if (sanitized.isNotEmpty()) {
            regenerate()
        }
    }

    fun randomizeSeed() {
        val generated = SeedGenerator.randomSeed(SeedGenerator.DEFAULT_SEED_LENGTH)
        _uiState.update { it.copy(sourceText = "", seed = generated) }
        regenerate()
    }

    fun setMode(mode: GenerationMode) {
        if (_uiState.value.mode == mode) return
        stopPreview()
        _uiState.update {
            val defaultFrames = GeneratorConfig.defaultFrameCountFor(mode)
            val defaultLeadIn = GeneratorConfig.defaultLeadInFor(mode)
            it.copy(
                mode = mode,
                frameCount = defaultFrames,
                leadInFrames = defaultLeadIn,
                currentFrameIndex = 0
            )
        }
        regenerate()
    }

    fun setEngineId(engineId: Int) {
        if (_uiState.value.engineId == engineId) return
        stopPreview()
        cachedPcmKey = ""
        _uiState.update {
            val leadIn = if (engineId == GlyphGenerationDefaults.ENGINE_SHARP) {
                GlyphGenerationDefaults.DIODE_MIN_LEAD_IN + 1
            } else {
                GlyphGenerationDefaults.DEFAULT_RINGTONE_LEAD_IN
            }.coerceAtMost(it.frameCount)
            it.copy(engineId = engineId, leadInFrames = leadIn, currentFrameIndex = 0)
        }
        regenerate()
    }

    fun setFrameCount(frames: Int) {
        val range = _uiState.value.frameRange
        val clamped = frames.coerceIn(range.first, range.last)
        if (clamped == _uiState.value.frameCount) return
        _uiState.update {
            it.copy(
                frameCount = clamped,
                leadInFrames = it.leadInFrames.coerceAtMost(clamped)
            )
        }
        regenerate()
    }

    fun setDensity(density: Float) {
        val clamped = density.coerceIn(0.05f, 1f)
        _uiState.update { it.copy(density = clamped) }
        regenerate()
    }

    /**
     * Accepts EITHER:
     * 1. Raw single-char sample pack (`[0-9A-Za-z].(aif|wav|ogg)`) for synthesis, OR
     * 2. NothingOS-style generated bundle folder (`NTGenerateRingtone` / `NTGenerateNotification`
     *    or `GenerateRingtones` / `GenerateNotification` / `GenerateGlyph`).
     */
    fun importSampleFolder(uri: Uri, onToast: (String) -> Unit) {
        stopPreview()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val sampleResult = sampleBank.importFromTreeUri(getApplication(), uri)
            sampleResult
                .onSuccess { status ->
                    cachedPcmKey = ""
                    _uiState.update {
                        it.copy(isBusy = false, sampleBankStatus = status)
                    }
                    val note = status.warningNote?.let { " · $it" }.orEmpty()
                    onToast("Импортировано сэмплов: ${status.customSampleCount}/36$note")
                }
                .onFailure { err ->
                    if (err is GeneratedBundleDetectedException) {
                        GeneratedBundleImporter.importBundle(getApplication(), uri)
                            .onSuccess { bundle ->
                                _uiState.update {
                                    it.copy(isBusy = false, importedBundle = bundle)
                                }
                                val vibrNote = if (bundle.hasVibrFolder) " (в т.ч. GenerateVibr)" else ""
                                onToast("Открыта папка NothingOS «${bundle.folderName}»: ${bundle.tracks.size} трек.$vibrNote")
                            }
                            .onFailure { bundleErr ->
                                _uiState.update { it.copy(isBusy = false) }
                                onToast(bundleErr.message ?: "Не удалось прочитать папку NothingOS")
                            }
                    } else {
                        _uiState.update { it.copy(isBusy = false) }
                        onToast(err.message ?: "Не удалось загрузить папку со сэмплами")
                    }
                }
        }
    }

    fun resetSampleBank(onToast: (String) -> Unit) {
        stopPreview()
        sampleBank.clearCustomFolder()
        cachedPcmKey = ""
        _uiState.update { it.copy(sampleBankStatus = sampleBank.status()) }
        onToast("Возвращён встроенный банк сэмплов")
    }

    fun clearImportedBundle() {
        stopPreview()
        _uiState.update { it.copy(importedBundle = null, playingBundleTrackId = null) }
    }

    fun toggleBundleTrackPreview(track: GeneratedBundleTrack, onToast: (String) -> Unit) {
        if (_uiState.value.playingBundleTrackId == track.id) {
            stopPreview()
            return
        }
        stopPreview()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val loadedMatrix = if (track.glyphCsvUri != null) {
                GeneratedBundleImporter.loadTrackMatrix(getApplication(), track).getOrNull()
            } else null

            if (loadedMatrix != null && loadedMatrix.frames.isNotEmpty()) {
                val previewFrames = GenerativeMapping.toDeviceFrames(loadedMatrix, GlyphDevice.PHONE_4A_PRO)
                _uiState.update {
                    it.copy(
                        matrix = loadedMatrix,
                        previewFrames = previewFrames,
                        currentFrameIndex = 0,
                        triggers = TriggerExtractor.extract(loadedMatrix, it.seed.ifBlank { "NOTHING" })
                    )
                }
            }

            _uiState.update { it.copy(isBusy = false, isPlaying = true, playingBundleTrackId = track.id) }
            val matrixToSync = loadedMatrix

            if (track.audioUri != null) {
                val mp = runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        setDataSource(getApplication(), track.audioUri)
                        prepare()
                    }
                }.getOrNull()

                if (mp == null) {
                    stopPreview()
                    onToast("Не удалось воспроизвести аудио «${track.audioFileName ?: track.baseName}»")
                    return@launch
                }

                bundleMediaPlayer = mp
                mp.setOnCompletionListener {
                    if (bundleMediaPlayer === mp) stopPreview()
                }
                mp.start()
                bundleMonitorJob = viewModelScope.launch(Dispatchers.Main.immediate) {
                    while (isActive && bundleMediaPlayer === mp) {
                        val posMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                        if (matrixToSync != null && matrixToSync.frames.isNotEmpty()) {
                            val idx = matrixToSync.frameIndexAt(posMs)
                            _uiState.update { s -> if (s.playingBundleTrackId == track.id) s.copy(currentFrameIndex = idx) else s }
                        }
                        delay(16L)
                    }
                }
            } else if (matrixToSync != null && matrixToSync.frames.isNotEmpty()) {
                val totalMs = matrixToSync.durationMs.toLong().coerceAtLeast(200L)
                bundleMonitorJob = viewModelScope.launch(Dispatchers.Main.immediate) {
                    val start = SystemClock.elapsedRealtime()
                    while (isActive && _uiState.value.playingBundleTrackId == track.id) {
                        val posMs = SystemClock.elapsedRealtime() - start
                        val idx = matrixToSync.frameIndexAt(posMs)
                        _uiState.update { s -> s.copy(currentFrameIndex = idx) }
                        if (posMs >= totalMs) break
                        delay(16L)
                    }
                    if (_uiState.value.playingBundleTrackId == track.id) stopPreview()
                }
            } else {
                stopPreview()
                onToast("В треке нет ни аудио, ни CSV-матрицы")
            }
        }
    }

    fun saveBundleTrackToDrafts(
        track: GeneratedBundleTrack,
        targetDevice: GlyphDevice,
        onSaveDraft: (GlyphDesign) -> Unit,
        onToast: (String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            GeneratedBundleImporter.loadTrackMatrix(getApplication(), track)
                .onSuccess { matrix ->
                    val design = GeneratedBundleImporter.matrixToDraftDesign(
                        title = track.baseName,
                        matrix = matrix,
                        device = targetDevice
                    )
                    onSaveDraft(design)
                }
                .onFailure { err ->
                    onToast(err.message ?: "Нет CSV-матрицы для сохранения")
                }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun togglePreview() {
        if (_uiState.value.isPlaying) {
            stopPreview()
            return
        }
        val state = _uiState.value
        if (state.seed.isBlank()) return
        // Ensure preview reflects current generative config (not a previously played bundle track).
        regenerate()
        viewModelScope.launch {
            val pcm = renderCurrentPcm()
            if (pcm.isEmpty()) return@launch
            val matrix = _uiState.value.matrix
            _uiState.update { it.copy(isPlaying = true, playingBundleTrackId = null, currentFrameIndex = 0) }
            audioRenderer.playPreview(
                scope = viewModelScope,
                samples = pcm,
                matrixDurationMs = matrix.durationMs,
                onPositionMs = { posMs ->
                    val frameIdx = matrix.frameIndexAt(posMs)
                    _uiState.update { current ->
                        if (!current.isPlaying) current
                        else current.copy(currentFrameIndex = frameIdx)
                    }
                },
                onFinished = {
                    _uiState.update { it.copy(isPlaying = false, currentFrameIndex = 0) }
                }
            )
        }
    }

    fun stopPreview() {
        audioRenderer.stopPreview()
        bundleMonitorJob?.cancel()
        bundleMonitorJob = null
        val mp = bundleMediaPlayer
        bundleMediaPlayer = null
        if (mp != null) {
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        _uiState.update { it.copy(isPlaying = false, playingBundleTrackId = null, currentFrameIndex = 0) }
    }

    fun exportCsv(uri: Uri, onToast: (String) -> Unit) {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            audioRenderer.exportCsv(getApplication(), uri, state.matrix, state.trailingComma)
                .onSuccess {
                    onToast("CSV экспортирован (${state.matrix.frameCount} кадр., ${state.matrix.zoneCount} зон)")
                }
                .onFailure { err ->
                    onToast("Ошибка экспорта CSV: ${err.message ?: "неизвестная ошибка"}")
                }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun exportOgg(uri: Uri, onToast: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val pcm = renderCurrentPcm()
            audioRenderer.exportOggOpus(getApplication(), uri, pcm)
                .onSuccess { detail ->
                    onToast("Экспортировано: $detail")
                }
                .onFailure { err ->
                    onToast("Ошибка экспорта OGG: ${err.message ?: "кодек Opus недоступен"}")
                }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun buildRecipeJson(): String = _uiState.value.toRecipe().toJson(pretty = false)

    fun buildRecipeQuery(): String = _uiState.value.toRecipe().toQueryString()

    fun buildFfmpegCommand(outPath: String = "out.ogg", useStockGain: Boolean = true): String {
        val state = _uiState.value
        val triggers = state.triggers
        if (triggers.isEmpty()) return ""
        val dir = state.sampleBankStatus.customFolderName?.let { "<samples>/$it" } ?: "<sampleDir>"
        return FFmpegCommandBuilder.build(
            triggers = triggers,
            sampleDir = dir,
            outPath = outPath,
            useStockGain = useStockGain,
            sampleExtension = { key -> sampleBank.extensionFor(key, defaultExt = "aif") }
        ).commandLine
    }

    private fun regenerate() {
        val snapshot = _uiState.value
        if (snapshot.seed.isBlank()) return
        val config = snapshot.toConfig()
        val matrix = GlyphMatrixGenerator.generate(config)
        val previewFrames = GenerativeMapping.toDeviceFrames(matrix, GlyphDevice.PHONE_4A_PRO)
        val triggers = TriggerExtractor.extract(matrix, config.seed)
        cachedPcmKey = ""
        _uiState.update {
            it.copy(
                matrix = matrix,
                previewFrames = previewFrames,
                triggers = triggers,
                currentFrameIndex = it.currentFrameIndex.coerceIn(0, (previewFrames.size - 1).coerceAtLeast(0))
            )
        }
    }

    private suspend fun renderCurrentPcm(): FloatArray {
        val state = _uiState.value
        val key = "${state.seed}|${state.engineId}|${state.mode.id}|${state.frameCount}|${state.density}|${state.sampleBankStatus.customSampleCount}|${state.sampleBankStatus.customFolderName}"
        if (key == cachedPcmKey && lastRenderedPcm.isNotEmpty()) {
            return lastRenderedPcm
        }
        return withContext(Dispatchers.Default) {
            val mixed = AudioMixer.mix(
                triggers = state.triggers,
                sampleRate = audioRenderer.sampleRate,
                padShortToMinDuration = true,
                sampleProvider = { ch -> sampleBank.getSample(ch, state.engineId) }
            )
            lastRenderedPcm = mixed
            cachedPcmKey = key
            mixed
        }
    }

    override fun onCleared() {
        stopPreview()
        super.onCleared()
    }
}
