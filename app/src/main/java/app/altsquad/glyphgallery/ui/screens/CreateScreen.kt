package app.altsquad.glyphgallery.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.ui.theme.ExpressivePillTabs
import app.altsquad.glyphgallery.ui.theme.GlyphMatrixCanvas
import app.altsquad.glyphgallery.ui.theme.SectionLabel
import app.altsquad.glyphgallery.ui.theme.SegmentedCard
import app.altsquad.glyphgallery.ui.theme.SegmentedSettingRow
import app.altsquad.glyphgallery.viewmodel.EditorTool
import app.altsquad.glyphgallery.viewmodel.GlyphUiState
import app.altsquad.glyphgallery.viewmodel.GlyphViewModel

@Composable
fun CreateScreen(
    state: GlyphUiState,
    vm: GlyphViewModel,
    contentPadding: PaddingValues
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding()
            )
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = "Создать",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            ExpressivePillTabs(
                titles = listOf("Редактор", "Дизайны", "Паки", "Закладки", "Звук"),
                selectedIndex = state.createSubTab,
                onSelect = vm::selectCreateSubTab
            )
        }
        Spacer(Modifier.height(8.dp))

        when (state.createSubTab) {
            0 -> EditorTab(state, vm)
            1 -> DraftsTab(state, vm)
            2 -> PacksTab(state, vm)
            3 -> BookmarksTab(state, vm)
            else -> GenerativeScreen(
                settings = state.settings,
                alertRules = state.alertRules,
                triggerRules = state.triggerRules,
                onAssignAlert = vm::updateAlertGenerative,
                onAssignTrigger = vm::setTriggerGenerative,
                onSaveDraft = vm::saveDraftDesign,
                onToast = vm::showToast
            )
        }
    }
}

@Composable
private fun EditorTab(state: GlyphUiState, vm: GlyphViewModel) {
    val context = LocalContext.current
    val editor = state.editor
    var showTextDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importMedia(uri)
        }
    }

    val onion = if (editor.onionSkin && !editor.isPlaying && editor.currentFrameIndex > 0) {
        editor.frames.getOrNull(editor.currentFrameIndex - 1)
    } else null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = editor.title,
                    onValueChange = vm::updateEditorTitle,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    label = { Text("Название") }
                )
                FilterChip(
                    selected = editor.device == GlyphDevice.PHONE_3,
                    onClick = { vm.switchEditorDevice(GlyphDevice.PHONE_3) },
                    label = { Text("25x25") }
                )
                FilterChip(
                    selected = editor.device == GlyphDevice.PHONE_4A_PRO,
                    onClick = { vm.switchEditorDevice(GlyphDevice.PHONE_4A_PRO) },
                    label = { Text("13x13") }
                )
            }
        }

        // Interactive circular LED Matrix canvas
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
                        device = editor.device,
                        frames = editor.frames,
                        modifier = Modifier
                            .fillMaxWidth(0.88f),
                        isPlaying = editor.isPlaying,
                        fixedFrameIndex = if (editor.isPlaying) null else editor.currentFrameIndex,
                        onionFrame = onion,
                        ledGapFactor = state.settings.ledGapFactor,
                        showOffLeds = true,
                        showGlow = state.settings.showLedGlow,
                        innerPadding = 10.dp,
                        onDragStart = { if (!editor.isPlaying) vm.commitUndoSnapshot() },
                        onCellInteract = if (editor.isPlaying) null else { x, y -> vm.paintCell(x, y, pushUndo = false) }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row {
                            IconButton(onClick = vm::undoEditor, enabled = editor.undoStack.isNotEmpty()) {
                                Icon(Icons.Rounded.Undo, contentDescription = "Отменить")
                            }
                            IconButton(onClick = vm::redoEditor, enabled = editor.redoStack.isNotEmpty()) {
                                Icon(Icons.Rounded.Redo, contentDescription = "Повторить")
                            }
                            IconButton(onClick = vm::clearActiveFrame) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Очистить кадр")
                            }
                        }
                        FilledTonalButton(onClick = vm::toggleEditorPlaying) {
                            Icon(
                                if (editor.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (editor.isPlaying) "Стоп" else "Превью")
                        }
                    }
                }
            }
        }

        // Tools row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = editor.tool == EditorTool.TAP,
                    onClick = { vm.setEditorTool(EditorTool.TAP) },
                    label = { Text("Тап") }
                )
                FilterChip(
                    selected = editor.tool == EditorTool.BRUSH,
                    onClick = { vm.setEditorTool(EditorTool.BRUSH) },
                    leadingIcon = { Icon(Icons.Rounded.Brush, null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Кисть") }
                )
                FilterChip(
                    selected = editor.tool == EditorTool.ERASER,
                    onClick = { vm.setEditorTool(EditorTool.ERASER) },
                    label = { Text("Ластик") }
                )
                FilterChip(
                    selected = editor.tool == EditorTool.FILL,
                    onClick = { vm.setEditorTool(EditorTool.FILL) },
                    leadingIcon = { Icon(Icons.Rounded.FormatColorFill, null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Заливка") }
                )
                FilledTonalIconToggleButton(
                    checked = editor.mirrorX,
                    onCheckedChange = { vm.toggleEditorMirror() }
                ) {
                    Icon(Icons.Rounded.Flip, contentDescription = "Симметрия")
                }
                FilledTonalIconToggleButton(
                    checked = editor.onionSkin,
                    onCheckedChange = { vm.toggleEditorOnionSkin() }
                ) {
                    Icon(Icons.Rounded.Layers, contentDescription = "Onion skin")
                }
                FilledTonalButton(onClick = { showTextDialog = true }) {
                    Icon(Icons.Rounded.TextFields, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Текст")
                }
            }
        }

        // Hashtags
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = editor.tagsText,
                    onValueChange = vm::updateEditorTags,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Хештеги (через запятую или пробел)") },
                    placeholder = { Text("#минимал, #анимация, #часы") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp)
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("минимал", "анимация", "часы", "иконки", "природа", "музыка", "игры").forEach { tag ->
                        val active = editor.tagsText.contains(tag, ignoreCase = true)
                        FilterChip(
                            selected = active,
                            onClick = { vm.toggleEditorTag(tag) },
                            label = { Text("#$tag") }
                        )
                    }
                }
            }
        }

        // Brightness & Frame duration
        item {
            SegmentedCard(index = 0, count = 1) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("Яркость кисти: ${editor.brushBrightness}/255", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = editor.brushBrightness.toFloat(),
                        onValueChange = { vm.setEditorBrightness(it.toInt()) },
                        valueRange = 16f..255f
                    )
                    Text("Длительность кадра #${editor.currentFrameIndex + 1}: ${editor.activeFrame.d} мс", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = editor.activeFrame.d.toFloat().coerceIn(20f, 1000f),
                        onValueChange = { vm.setActiveFrameDuration(it.toInt()) },
                        valueRange = 20f..1000f
                    )
                }
            }
        }

        // Multi-frame timeline
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Кадры (${editor.frames.size}/40)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row {
                    IconButton(onClick = { vm.addFrame(duplicate = true) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Дублировать")
                    }
                    IconButton(onClick = { vm.addFrame(duplicate = false) }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Новый кадр")
                    }
                    IconButton(onClick = vm::deleteActiveFrame, enabled = editor.frames.size > 1) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Удалить кадр")
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(editor.frames) { idx, frame ->
                    val selected = idx == editor.currentFrameIndex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            )
                            .clickable { vm.selectEditorFrame(idx) }
                            .padding(6.dp)
                    ) {
                        GlyphMatrixCanvas(
                            device = editor.device,
                            frames = listOf(frame),
                            modifier = Modifier.size(52.dp),
                            isPlaying = false,
                            fixedFrameIndex = 0,
                            innerPadding = 4.dp
                        )
                        Text(
                            text = "#${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Save / Export / Import
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::saveEditorDraft, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Сохранить")
                }
                FilledTonalButton(
                    onClick = {
                        copyToClipboard(context, "Glyph JSON", vm.exportEditorJson())
                        vm.showToast("JSON скопирован (v:${editor.device.jsonVersion})")
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Code, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Экспорт")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = vm::publishEditorToGitHub,
                    enabled = !state.isPublishing,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CloudUpload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.isPublishing) "Публикация..." else "На GitHub")
                }
                FilledTonalButton(
                    onClick = { showImportDialog = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Upload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Импорт JSON")
                }
            }
            Spacer(Modifier.height(6.dp))
            FilledTonalButton(
                onClick = { mediaPickerLauncher.launch(arrayOf("image/*", "video/*")) },
                enabled = !state.isImportingMedia,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.PermMedia, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isImportingMedia) "Конвертация медиа..." else "Импорт фото / GIF / видео")
            }
        }
    }

    if (showTextDialog) {
        var text by remember { mutableStateOf("HELLO") }
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("Генерация бегущей строки") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(24) },
                    label = { Text("Латиница / цифры") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.applyTextToEditor(text)
                    showTextDialog = false
                }) { Text("Создать кадры") }
            },
            dismissButton = {
                TextButton(onClick = { showTextDialog = false }) { Text("Отмена") }
            }
        )
    }

    if (showImportDialog) {
        var raw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Импорт Glyph JSON") },
            text = {
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it },
                    label = { Text("Вставьте JSON (v: 1 или v: 4)") },
                    minLines = 4,
                    maxLines = 8
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.importJson(raw)
                    showImportDialog = false
                }) { Text("Импортировать") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun DraftsTab(state: GlyphUiState, vm: GlyphViewModel) {
    var pendingDelete by remember { mutableStateOf<GlyphDesign?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (state.drafts.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Локальных черновиков пока нет. Нарисуйте дизайн в редакторе или импортируйте JSON.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            itemsIndexed(state.drafts, key = { idx, d -> "${d.id}_$idx" }) { idx, draft ->
                SegmentedSettingRow(
                    index = idx,
                    count = state.drafts.size,
                    title = draft.title,
                    subtitle = "${draft.device.shortName} · ${draft.frames.size} кадр.",
                    leadingIcon = {
                        GlyphMatrixCanvas(
                            device = draft.device,
                            frames = draft.frames,
                            modifier = Modifier.size(44.dp),
                            isPlaying = false,
                            fixedFrameIndex = 0,
                            innerPadding = 4.dp
                        )
                    },
                    trailing = {
                        Row {
                            IconButton(onClick = { vm.publishDesignToGitHub(draft) }, enabled = !state.isPublishing) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = "Опубликовать на GitHub")
                            }
                            IconButton(onClick = { pendingDelete = draft }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Удалить")
                            }
                        }
                    },
                    onClick = { vm.openInEditor(draft, asRemix = false) }
                )
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Удалить черновик?") },
            text = { Text("Черновик «${target.title}» будет удалён с устройства.") },
            confirmButton = {
                Button(onClick = {
                    vm.deleteDraft(target.id)
                    pendingDelete = null
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun PacksTab(state: GlyphUiState, vm: GlyphViewModel) {
    var showCreate by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Локальные паки", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                FilledTonalButton(onClick = { showCreate = true }) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Создать")
                }
            }
        }

        if (state.localPacks.isEmpty()) {
            item {
                Text(
                    text = "Создайте локальный пак, чтобы группировать до 30 дизайнов.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        } else {
            itemsIndexed(state.localPacks, key = { _, p -> p.id }) { idx, pack ->
                SegmentedSettingRow(
                    index = idx,
                    count = state.localPacks.size,
                    title = pack.title,
                    subtitle = "${pack.designIds.size}/30 дизайнов",
                    trailing = {
                        IconButton(onClick = { vm.deleteLocalPack(pack.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Удалить")
                        }
                    }
                )
            }
        }

        item { SectionLabel("Подборки каталога") }
        itemsIndexed(state.remotePacks, key = { _, p -> p.id }) { idx, pack ->
            SegmentedSettingRow(
                index = idx,
                count = state.remotePacks.size,
                title = pack.title,
                subtitle = "${pack.author} · ${pack.designIds.size} дизайнов",
                onClick = { pack.designIds.firstOrNull()?.let(vm::openDetail) }
            )
        }
    }

    if (showCreate) {
        var title by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Новый локальный пак") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Название") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Описание") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.createLocalPack(title, desc)
                    showCreate = false
                }) { Text("Создать") }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun BookmarksTab(state: GlyphUiState, vm: GlyphViewModel) {
    val saved = remember(state.allDesigns, state.bookmarkedIds) {
        state.allDesigns.filter { it.id in state.bookmarkedIds }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (saved.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Закладок пока нет. Нажимайте иконку закладки на карточках в «Обзоре».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            val rows = saved.chunked(2)
            itemsIndexed(rows) { _, pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { d ->
                        DesignGridCard(
                            design = d,
                            isLiked = d.id in state.likedIds,
                            isBookmarked = true,
                            ledGapFactor = state.settings.ledGapFactor,
                            showOffLeds = state.settings.showOffLeds,
                            showGlow = state.settings.showLedGlow,
                            onOpen = { vm.openDetail(d.id) },
                            onLike = { vm.toggleLike(d.id) },
                            onBookmark = { vm.toggleBookmark(d.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
