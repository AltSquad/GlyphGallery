package app.altsquad.glyphgallery.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.model.AlertRule
import app.altsquad.glyphgallery.model.AppSettings
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.TriggerRule
import app.altsquad.glyphgallery.ui.theme.ExpressiveSwitch
import app.altsquad.glyphgallery.ui.theme.GlyphMatrixCanvas
import app.altsquad.glyphgallery.ui.theme.SectionLabel
import app.altsquad.glyphgallery.ui.theme.SegmentedCard
import app.altsquad.glyphgallery.ui.theme.SegmentedSettingRow
import app.altsquad.glyphgallery.viewmodel.GenerativeViewModel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun GenerativeScreen(
    settings: AppSettings,
    alertRules: List<AlertRule> = emptyList(),
    triggerRules: List<TriggerRule> = emptyList(),
    onAssignAlert: (id: String, recipeQuery: String?, playAudio: Boolean) -> Unit = { _, _, _ -> },
    onAssignTrigger: (id: String, recipeQuery: String?, playAudio: Boolean) -> Unit = { _, _, _ -> },
    onSaveDraft: (GlyphDesign) -> Unit = {},
    onToast: (String) -> Unit,
    genVm: GenerativeViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by genVm.uiState.collectAsState()
    var showAssignDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { genVm.stopPreview() }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            genVm.importSampleFolder(uri, onToast)
        }
    }

    val csvExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            genVm.exportCsv(uri, onToast)
        }
    }

    val oggExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/ogg")
    ) { uri ->
        if (uri != null) {
            genVm.exportOgg(uri, onToast)
        }
    }

    val safeSeedName = state.seed.ifBlank { "GLYPH" }
    val durationLabel = String.format(Locale.US, "%.2f с", state.durationSeconds)
    val densityPercent = (state.density * 100f).roundToInt()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Preview Card synced with AudioTrack or imported NothingOS .ogg playback
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GlyphMatrixCanvas(
                        device = GlyphDevice.PHONE_4A_PRO,
                        frames = state.previewFrames,
                        modifier = Modifier.fillMaxWidth(0.76f),
                        isPlaying = false,
                        fixedFrameIndex = state.currentFrameIndex,
                        ledGapFactor = settings.ledGapFactor,
                        showOffLeds = true,
                        showGlow = settings.showLedGlow,
                        innerPadding = 10.dp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${state.matrix.frameCount} кадр. · $durationLabel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Триггеров: ${state.triggers.size} · ${state.zoneCount} зон · ${state.fps} FPS",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = genVm::togglePreview,
                            enabled = state.seed.isNotBlank() && !state.isBusy
                        ) {
                            Icon(
                                if (state.isPlaying && state.playingBundleTrackId == null) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (state.isPlaying && state.playingBundleTrackId == null) "Стоп" else "Играть")
                        }
                    }
                }
            }
        }

        // Source text & Seed input
        item {
            SegmentedCard(index = 0, count = 2) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.sourceText,
                        onValueChange = genVm::updateSourceText,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        label = { Text("Имя или строка для сида") }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = state.seed,
                            onValueChange = genVm::updateSeed,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            label = { Text("Сид (Base36, 7 симв.)") }
                        )
                        FilledTonalIconButton(
                            onClick = genVm::randomizeSeed,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Rounded.Casino, contentDescription = "Случайный сид")
                        }
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            SegmentedCard(index = 1, count = 2) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.mode == GenerationMode.RINGTONE,
                            onClick = { genVm.setMode(GenerationMode.RINGTONE) },
                            label = { Text("Рингтон", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = state.mode == GenerationMode.NOTIFICATION,
                            onClick = { genVm.setMode(GenerationMode.NOTIFICATION) },
                            label = { Text("Уведомление", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.engineId == GlyphGenerationDefaults.ENGINE_SOFT,
                            onClick = { genVm.setEngineId(GlyphGenerationDefaults.ENGINE_SOFT) },
                            label = { Text("1 · Мягкий", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = state.engineId == GlyphGenerationDefaults.ENGINE_SHARP,
                            onClick = { genVm.setEngineId(GlyphGenerationDefaults.ENGINE_SHARP) },
                            label = { Text("2 · Резкий", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val bankStatus = state.sampleBankStatus
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (bankStatus.customFolderName != null) {
                                    "Пак: ${bankStatus.customFolderName} (${bankStatus.customSampleCount}/36)"
                                } else {
                                    "Встроенный банк (36/36)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Поддерживает сэмплы 0–9/A–Z и папки NTGenerate*",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            if (bankStatus.customFolderName != null) {
                                IconButton(onClick = { genVm.resetSampleBank(onToast) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Сбросить сэмплы")
                                }
                            }
                            TextButton(onClick = { folderPicker.launch(null) }) {
                                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Папка")
                            }
                        }
                    }
                }
            }
        }

        // Imported NothingOS bundle browser (NTGenerateRingtone / NTGenerateNotification)
        state.importedBundle?.let { bundle ->
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("Папка ${bundle.folderName} (${bundle.tracks.size})")
                    IconButton(onClick = genVm::clearImportedBundle) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть список")
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    bundle.tracks.forEachIndexed { idx, track ->
                        val isTrackPlaying = state.playingBundleTrackId == track.id
                        val badges = buildList {
                            if (track.audioUri != null) add("OGG")
                            if (track.glyphCsvUri != null) add("CSV")
                            if (track.hasVibrFile) add("вибро")
                        }.joinToString(" · ")
                        SegmentedSettingRow(
                            index = idx,
                            count = bundle.tracks.size,
                            title = track.baseName,
                            subtitle = badges.ifEmpty { "файл" },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { genVm.toggleBundleTrackPreview(track, onToast) }) {
                                        Icon(
                                            if (isTrackPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                            contentDescription = "Воспроизвести"
                                        )
                                    }
                                    if (track.glyphCsvUri != null) {
                                        IconButton(onClick = {
                                            genVm.saveBundleTrackToDrafts(
                                                track = track,
                                                targetDevice = settings.targetDevice,
                                                onSaveDraft = onSaveDraft,
                                                onToast = onToast
                                            )
                                        }) {
                                            Icon(Icons.Rounded.Save, contentDescription = "Сохранить в Дизайны")
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Duration & Density sliders
        item {
            val range = state.frameRange
            SegmentedCard(index = 0, count = 1) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = "Длительность: ${state.frameCount} кадр. ($durationLabel)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = state.frameCount.toFloat(),
                        onValueChange = { genVm.setFrameCount(it.roundToInt()) },
                        valueRange = range.first.toFloat()..range.last.toFloat()
                    )
                    Text(
                        text = "Плотность: $densityPercent%",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = state.density,
                        onValueChange = genVm::setDensity,
                        valueRange = 0.05f..1f
                    )
                }
            }
        }

        // Exports, Assign to Alerts/Triggers & Recipe
        item {
            if (alertRules.isNotEmpty() || triggerRules.isNotEmpty()) {
                FilledTonalButton(
                    onClick = { showAssignDialog = true },
                    enabled = state.seed.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Назначить в Алерты / Триггеры")
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { csvExporter.launch("glyph_$safeSeedName.csv") },
                    enabled = !state.isBusy && state.matrix.frameCount > 0,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV")
                }
                Button(
                    onClick = { oggExporter.launch("glyph_$safeSeedName.ogg") },
                    enabled = !state.isBusy && state.triggers.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AudioFile, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("OGG")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        copyToClipboard(context, "Glyph Recipe JSON", genVm.buildRecipeJson())
                        onToast("Рецепт (JSON) скопирован")
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Рецепт", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = {
                        copyToClipboard(context, "Glyph Recipe Query", genVm.buildRecipeQuery())
                        onToast("Компактный рецепт скопирован")
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Code, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Query", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = {
                        val cmd = genVm.buildFfmpegCommand()
                        if (cmd.isNotEmpty()) {
                            copyToClipboard(context, "FFmpeg Command", cmd)
                            onToast("Команда FFmpeg скопирована")
                        }
                    },
                    enabled = state.triggers.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("FFmpeg", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showAssignDialog) {
        var playAudio by remember { mutableStateOf(true) }
        val query = genVm.buildRecipeQuery()
        AlertDialog(
            onDismissRequest = { showAssignDialog = false },
            title = { Text("Назначить рецепт (${state.seed})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Воспроизводить звук", style = MaterialTheme.typography.bodyMedium)
                        ExpressiveSwitch(checked = playAudio, onCheckedChange = { playAudio = it })
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (alertRules.isNotEmpty()) {
                            item { SectionLabel("Алерты") }
                            items(alertRules.size) { idx ->
                                val r = alertRules[idx]
                                SegmentedSettingRow(
                                    index = idx,
                                    count = alertRules.size,
                                    title = r.name,
                                    subtitle = r.packageFilter,
                                    onClick = {
                                        onAssignAlert(r.id, query, playAudio)
                                        showAssignDialog = false
                                    }
                                )
                            }
                        }
                        if (triggerRules.isNotEmpty()) {
                            item { SectionLabel("Триггеры") }
                            items(triggerRules.size) { idx ->
                                val t = triggerRules[idx]
                                SegmentedSettingRow(
                                    index = idx,
                                    count = triggerRules.size,
                                    title = t.type.title,
                                    subtitle = t.type.subtitle,
                                    onClick = {
                                        onAssignTrigger(t.id, query, playAudio)
                                        showAssignDialog = false
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAssignDialog = false }) { Text("Закрыть") }
            }
        )
    }
}
