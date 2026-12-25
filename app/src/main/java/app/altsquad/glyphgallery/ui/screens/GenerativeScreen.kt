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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.model.AppSettings
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.ui.theme.GlyphMatrixCanvas
import app.altsquad.glyphgallery.ui.theme.SegmentedCard
import app.altsquad.glyphgallery.viewmodel.GenerativeViewModel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun GenerativeScreen(
    settings: AppSettings,
    onToast: (String) -> Unit,
    genVm: GenerativeViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by genVm.uiState.collectAsState()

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
        // Preview Card synced with AudioTrack playback head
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
                                if (state.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (state.isPlaying) "Стоп" else "Играть")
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
                                    "Встроенный процедурный банк (36/36)"
                                },
                                style = MaterialTheme.typography.bodySmall,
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

        // Exports & Recipe
        item {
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
}
