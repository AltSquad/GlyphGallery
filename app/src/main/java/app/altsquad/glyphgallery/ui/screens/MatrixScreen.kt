package app.altsquad.glyphgallery.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.altsquad.glyphgallery.generative.audio.GenerativePlayer
import app.altsquad.glyphgallery.generative.core.GenerationMode
import app.altsquad.glyphgallery.generative.core.GeneratorConfig
import app.altsquad.glyphgallery.generative.core.GlyphGenerationDefaults
import app.altsquad.glyphgallery.generative.core.GlyphMatrixGenerator
import app.altsquad.glyphgallery.generative.core.GlyphRecipe
import app.altsquad.glyphgallery.generative.core.SeedGenerator
import app.altsquad.glyphgallery.hardware.GlyphMatrixBridge
import app.altsquad.glyphgallery.model.AlertMode
import app.altsquad.glyphgallery.model.BeatTheme
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.model.PlaybackDirection
import app.altsquad.glyphgallery.ui.theme.ExpressivePillTabs
import app.altsquad.glyphgallery.ui.theme.ExpressiveSwitch
import app.altsquad.glyphgallery.ui.theme.GlyphMatrixCanvas
import app.altsquad.glyphgallery.ui.theme.SectionLabel
import app.altsquad.glyphgallery.ui.theme.SegmentedCard
import app.altsquad.glyphgallery.ui.theme.SegmentedSettingRow
import app.altsquad.glyphgallery.viewmodel.GlyphUiState
import app.altsquad.glyphgallery.viewmodel.GlyphViewModel
import kotlinx.coroutines.delay

@Composable
fun MatrixScreen(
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
                text = "Матрица",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            ExpressivePillTabs(
                titles = listOf("Фреймы", "Алерты", "Триггеры", "Ритм"),
                selectedIndex = state.matrixSubTab,
                onSelect = vm::selectMatrixSubTab
            )
        }
        Spacer(Modifier.height(10.dp))

        when (state.matrixSubTab) {
            0 -> FramesTab(state, vm)
            1 -> AlertsTab(state, vm)
            2 -> TriggersTab(state, vm)
            else -> BeatTab(state, vm)
        }
    }
}

@Composable
private fun FramesTab(state: GlyphUiState, vm: GlyphViewModel) {
    val context = LocalContext.current
    var selectedSlotId by remember { mutableStateOf(state.slots.firstOrNull()?.id ?: "") }
    val slot = state.slots.firstOrNull { it.id == selectedSlotId } ?: state.slots.firstOrNull()
    val design = state.findDesign(slot?.designId)
    var liveHardware by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.slots.forEach { s ->
                    FilterChip(
                        selected = s.id == slot?.id,
                        onClick = { selectedSlotId = s.id },
                        label = { Text(s.name) }
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = vm::addSlot,
                    label = { Text("+ Слот") }
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        if (slot != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val previewDevice = state.settings.targetDevice
                        val previewFrames = remember(design, previewDevice) {
                            val src = design?.frames ?: listOf(GlyphMatrixMask.blankFrame(previewDevice))
                            if (design == null || design.device == previewDevice) src
                            else src.map { GlyphMatrixMask.resample(it, design.device, previewDevice) }
                        }
                        LaunchedEffect(liveHardware, previewFrames, slot.speed, slot.direction, slot.effects) {
                            if (!liveHardware) return@LaunchedEffect
                            GlyphMatrixBridge.connect(context, previewDevice)
                            var idx = 0
                            var phase = 0f
                            while (liveHardware) {
                                val f = previewFrames.getOrNull(idx.coerceIn(0, (previewFrames.size - 1).coerceAtLeast(0))) ?: break
                                val processed = GlyphMatrixMask.applyEffects(f, previewDevice, slot.effects, phase)
                                GlyphMatrixBridge.pushAppFrame(previewDevice, processed)
                                val waitMs = (f.d / slot.speed.coerceIn(0.25f, 3f)).toLong().coerceIn(25L, 4000L)
                                delay(waitMs)
                                phase += 0.314f
                                if (previewFrames.size > 1) idx = (idx + 1) % previewFrames.size
                            }
                        }
                        GlyphMatrixCanvas(
                            device = previewDevice,
                            frames = previewFrames,
                            modifier = Modifier.size(190.dp),
                            speed = slot.speed,
                            direction = slot.direction,
                            effects = slot.effects,
                            ledGapFactor = state.settings.ledGapFactor,
                            showOffLeds = state.settings.showOffLeds,
                            showGlow = state.settings.showLedGlow,
                            innerPadding = 10.dp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = design?.title ?: "Пустой слот",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    liveHardware = !liveHardware
                                    if (!liveHardware) {
                                        GlyphMatrixBridge.turnOff()
                                    } else if (!GlyphMatrixBridge.isSdkPresent()) {
                                        liveHardware = false
                                        vm.showToast("Glyph SDK не встроен в эту сборку")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.LightMode, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (liveHardware) "Выкл. матрицу" else "На матрицу")
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (!GlyphMatrixBridge.openSystemToysManager(context)) {
                                        vm.showToast("Откройте Настройки -> Glyph Interface -> Always-on Glyph Toy")
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Toys")
                            }
                        }
                    }
                }
            }

            item { SectionLabel("Воспроизведение") }

            item {
                SegmentedCard(index = 0, count = 2) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("Скорость: ${"%.2f".format(slot.speed)}x", style = MaterialTheme.typography.bodyLarge)
                        Slider(
                            value = slot.speed,
                            onValueChange = { v -> vm.updateSlot(slot.id) { it.copy(speed = v) } },
                            valueRange = 0.5f..2.0f
                        )
                    }
                }
            }
            item {
                SegmentedCard(index = 1, count = 2) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("Направление", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlaybackDirection.entries.forEach { dir ->
                                FilterChip(
                                    selected = slot.direction == dir,
                                    onClick = { vm.updateSlot(slot.id) { it.copy(direction = dir) } },
                                    label = { Text(dir.label) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("Эффекты")
                    TextButton(onClick = { vm.resetSlotParams(slot.id) }) {
                        Text("Сбросить")
                    }
                }
            }

            item {
                SegmentedSettingRow(
                    index = 0, count = 6,
                    title = "Инверсия",
                    trailing = {
                        ExpressiveSwitch(
                            checked = slot.effects.invert,
                            onCheckedChange = { v -> vm.updateSlot(slot.id) { it.copy(effects = it.effects.copy(invert = v)) } }
                        )
                    }
                )
            }
            item {
                SegmentedSettingRow(
                    index = 1, count = 6,
                    title = "Зеркало по горизонтали",
                    trailing = {
                        ExpressiveSwitch(
                            checked = slot.effects.mirrorX,
                            onCheckedChange = { v -> vm.updateSlot(slot.id) { it.copy(effects = it.effects.copy(mirrorX = v)) } }
                        )
                    }
                )
            }
            item {
                SegmentedSettingRow(
                    index = 2, count = 6,
                    title = "Контур",
                    subtitle = "Оставлять только границы фигур",
                    trailing = {
                        ExpressiveSwitch(
                            checked = slot.effects.outline,
                            onCheckedChange = { v -> vm.updateSlot(slot.id) { it.copy(effects = it.effects.copy(outline = v)) } }
                        )
                    }
                )
            }
            item {
                SegmentedSettingRow(
                    index = 3, count = 6,
                    title = "Дыхание",
                    trailing = {
                        ExpressiveSwitch(
                            checked = slot.effects.breathe,
                            onCheckedChange = { v -> vm.updateSlot(slot.id) { it.copy(effects = it.effects.copy(breathe = v)) } }
                        )
                    }
                )
            }
            item {
                SegmentedSettingRow(
                    index = 4, count = 6,
                    title = "Поворот: ${slot.effects.rotationSteps * 90} град.",
                    leadingIcon = { Icon(Icons.Rounded.RotateRight, contentDescription = null) },
                    onClick = {
                        vm.updateSlot(slot.id) {
                            it.copy(effects = it.effects.copy(rotationSteps = (it.effects.rotationSteps + 1) % 4))
                        }
                    }
                )
            }
            item {
                SegmentedCard(index = 5, count = 6) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("Яркость: ${(slot.effects.brightness * 100).toInt()}%")
                        Slider(
                            value = slot.effects.brightness,
                            onValueChange = { v -> vm.updateSlot(slot.id) { it.copy(effects = it.effects.copy(brightness = v)) } },
                            valueRange = 0.2f..1.4f
                        )
                        Text("Контраст: ${(slot.effects.contrast * 100).toInt()}%")
                        Slider(
                            value = slot.effects.contrast,
                            onValueChange = { v -> vm.updateSlot(slot.id) { it.copy(effects = it.effects.copy(contrast = v)) } },
                            valueRange = 0.5f..1.8f
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertsTab(state: GlyphUiState, vm: GlyphViewModel) {
    var showAdd by remember { mutableStateOf(false) }
    var pickAlertId by remember { mutableStateOf<String?>(null) }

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
                Text(
                    text = "Правила уведомлений",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FilledTonalButton(onClick = { showAdd = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Добавить")
                }
            }
        }

        item {
            val alertCtx = LocalContext.current
            if (!app.altsquad.glyphgallery.hardware.GlyphNotificationService.isEnabled(alertCtx)) {
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            alertCtx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Text("Разрешить доступ к уведомлениям (нужно для алертов)")
                }
            }
        }
        itemsIndexed(state.alertRules, key = { _, r -> r.id }) { idx, rule ->
            val design = state.findDesign(rule.designId)
            val alertCtx = LocalContext.current
            val recipeQuery = rule.generativeRecipeQuery
            val subtitle = if (!recipeQuery.isNullOrBlank()) {
                val audioTag = if (rule.playGenerativeAudio) "звук вкл" else "без звука"
                "${rule.packageFilter} · ${GenerativePlayer.describeRecipe(recipeQuery)} ($audioTag)"
            } else {
                "${rule.packageFilter} · ${design?.title ?: "выбрать глиф"} (нажми для смены)"
            }
            SegmentedSettingRow(
                index = idx,
                count = state.alertRules.size,
                title = rule.name,
                subtitle = subtitle,
                onClick = { pickAlertId = rule.id },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            if (!recipeQuery.isNullOrBlank()) {
                                GenerativePlayer.playRecipe(
                                    context = alertCtx,
                                    recipeQuery = recipeQuery,
                                    playAudio = rule.playGenerativeAudio,
                                    useNotificationUsage = false
                                )
                            } else if (design != null) {
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.playDesignOnce(alertCtx, design)
                            }
                        }) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Тест") }
                        ExpressiveSwitch(
                            checked = rule.enabled,
                            onCheckedChange = { vm.toggleAlertRule(rule.id) }
                        )
                        IconButton(onClick = { vm.deleteAlertRule(rule.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Удалить")
                        }
                    }
                }
            )
        }
    }

    if (pickAlertId != null) {
        val targetId = pickAlertId!!
        val targetRule = state.alertRules.firstOrNull { it.id == targetId }
        RuleAnimationPickerDialog(
            designs = state.allDesigns + state.drafts,
            initialRecipeQuery = targetRule?.generativeRecipeQuery,
            initialPlayAudio = targetRule?.playGenerativeAudio ?: true,
            defaultMode = GenerationMode.NOTIFICATION,
            onPickDesign = { d ->
                vm.updateAlertDesign(targetId, d.id)
                pickAlertId = null
            },
            onSaveGenerative = { query, playAudio ->
                vm.updateAlertGenerative(targetId, query, playAudio)
                pickAlertId = null
            },
            onDismiss = { pickAlertId = null }
        )
    }
    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var pkg by remember { mutableStateOf("org.telegram.messenger") }
        var keyword by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf(AlertMode.UNTIL_UNLOCK) }
        val designId = state.allDesigns.firstOrNull()?.id ?: "pixel-heart"

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Новое правило") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Название") }, singleLine = true)
                    OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Пакет приложения") }, singleLine = true)
                    OutlinedTextField(value = keyword, onValueChange = { keyword = it }, label = { Text("Ключевое слово (необязательно)") }, singleLine = true)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AlertMode.entries.forEach { m ->
                            FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addAlertRule(name, pkg, keyword, mode, designId)
                    showAdd = false
                }) { Text("Создать") }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun TriggersTab(state: GlyphUiState, vm: GlyphViewModel) {
    var showAdd by remember { mutableStateOf(false) }
    var pickTriggerId by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item {
            val ctx = LocalContext.current
            var volStyle by remember { mutableStateOf(app.altsquad.glyphgallery.hardware.GlyphActionManager.volumeBarConfig.style) }
            var chgStyle by remember { mutableStateOf(app.altsquad.glyphgallery.hardware.GlyphActionManager.chargingBarConfig.style) }
            var tmrStyle by remember { mutableStateOf(app.altsquad.glyphgallery.hardware.GlyphActionManager.timerBarConfig.style) }
            var maxBright by remember { mutableFloatStateOf(app.altsquad.glyphgallery.hardware.GlyphActionManager.volumeBarConfig.maxBrightness.toFloat()) }

            SectionLabel("Индикаторы")
            SegmentedCard(index = 0, count = 1) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Яркость индикаторов: ${maxBright.toInt()}/255",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = maxBright,
                        onValueChange = {
                            maxBright = it
                            val b = it.toInt()
                            app.altsquad.glyphgallery.hardware.GlyphActionManager.volumeBarConfig =
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.volumeBarConfig.copy(maxBrightness = b)
                            app.altsquad.glyphgallery.hardware.GlyphActionManager.chargingBarConfig =
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.chargingBarConfig.copy(maxBrightness = b)
                            app.altsquad.glyphgallery.hardware.GlyphActionManager.timerBarConfig =
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.timerBarConfig.copy(maxBrightness = b)
                        },
                        onValueChangeFinished = {
                            app.altsquad.glyphgallery.hardware.GlyphActionManager.saveConfigs(ctx)
                        },
                        valueRange = 40f..255f
                    )
                    Text("Громкость", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        app.altsquad.glyphgallery.model.LevelBarStyle.entries.forEach { st ->
                            FilterChip(selected = volStyle == st, onClick = {
                                volStyle = st
                                val cfg = app.altsquad.glyphgallery.model.LevelBarConfig(st, maxBright.toInt(), 1600)
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.volumeBarConfig = cfg
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.saveConfigs(ctx)
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.showLevelBar(ctx, 0.72f, cfg)
                            }, label = { Text(st.label) })
                        }
                    }
                    Text("Зарядка", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        app.altsquad.glyphgallery.model.LevelBarStyle.entries.forEach { st ->
                            FilterChip(selected = chgStyle == st, onClick = {
                                chgStyle = st
                                val cfg = app.altsquad.glyphgallery.model.LevelBarConfig(st, maxBright.toInt(), 2600)
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.chargingBarConfig = cfg
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.saveConfigs(ctx)
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.showLevelBar(
                                    ctx,
                                    app.altsquad.glyphgallery.hardware.GlyphActionManager.readBatteryPercent(ctx),
                                    cfg
                                )
                            }, label = { Text(st.label) })
                        }
                    }
                    Text("Таймер", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        app.altsquad.glyphgallery.model.LevelBarStyle.entries.forEach { st ->
                            FilterChip(selected = tmrStyle == st, onClick = {
                                tmrStyle = st
                                val cfg = app.altsquad.glyphgallery.model.LevelBarConfig(st, maxBright.toInt(), 10000)
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.timerBarConfig = cfg
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.saveConfigs(ctx)
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.runTimerPreview(ctx, 10, cfg)
                            }, label = { Text(st.label) })
                        }
                    }
                }
            }
        }
        item { SectionLabel("Встроенные триггеры (${state.triggerRules.size})") }
        itemsIndexed(state.triggerRules, key = { _, t -> t.id }) { idx, tr ->
            val design = state.findDesign(tr.designId)
            val trigCtx = LocalContext.current
            val recipeQuery = tr.generativeRecipeQuery
            val subtitle = if (!recipeQuery.isNullOrBlank()) {
                val audioTag = if (tr.playGenerativeAudio) "звук вкл" else "без звука"
                "${GenerativePlayer.describeRecipe(recipeQuery)} ($audioTag)"
            } else {
                "${design?.title ?: "выбрать глиф"} · нажми для смены анимации"
            }
            SegmentedSettingRow(
                index = idx,
                count = state.triggerRules.size,
                title = tr.type.title,
                subtitle = subtitle,
                onClick = { pickTriggerId = tr.id },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            if (!recipeQuery.isNullOrBlank()) {
                                GenerativePlayer.playRecipe(
                                    context = trigCtx,
                                    recipeQuery = recipeQuery,
                                    playAudio = tr.playGenerativeAudio,
                                    useNotificationUsage = false
                                )
                            } else if (design != null) {
                                app.altsquad.glyphgallery.hardware.GlyphActionManager.playDesignOnce(trigCtx, design)
                            } else {
                                vm.showToast("Сначала выберите глиф или рецепт для этого триггера")
                            }
                        }) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Тест") }
                        ExpressiveSwitch(
                            checked = tr.enabled,
                            onCheckedChange = { vm.toggleTrigger(tr.id) }
                        )
                    }
                }
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("Свои триггеры")
                FilledTonalButton(onClick = { showAdd = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Создать")
                }
            }
        }

        itemsIndexed(state.customTriggers, key = { _, c -> c.id }) { idx, rule ->
            SegmentedSettingRow(
                index = idx,
                count = state.customTriggers.size,
                title = rule.name,
                subtitle = "${rule.conditionSummary} -> ${rule.actionSummary}",
                trailing = {
                    ExpressiveSwitch(
                        checked = rule.enabled,
                        onCheckedChange = { vm.toggleCustomTrigger(rule.id) }
                    )
                }
            )
        }

        item {
            SectionLabel("Автоматизация")
            val actions = listOf(
                "app.altsquad.glyphgallery.RUN" to "extra: design (название или id), loops (1..3)",
                "app.altsquad.glyphgallery.SHOW" to "extra: text (бегущая строка) или level (0..1), style",
                "app.altsquad.glyphgallery.TRIGGER" to "extra: type (TORCH, CHARGING, VOLUME, UNLOCK, LOCK)",
                "app.altsquad.glyphgallery.OFF" to "выключить матрицу немедленно"
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                actions.forEachIndexed { i, (action, hint) ->
                    SegmentedSettingRow(
                        index = i,
                        count = actions.size,
                        title = action,
                        subtitle = "$hint · нажми чтобы скопировать",
                        onClick = {
                            clipboard.setPrimaryClip(ClipData.newPlainText("GlyphAction", action))
                            vm.showToast("Скопировано: $action")
                        }
                    )
                }
            }
        }
    }

    if (pickTriggerId != null) {
        val targetId = pickTriggerId!!
        val targetRule = state.triggerRules.firstOrNull { it.id == targetId }
        RuleAnimationPickerDialog(
            designs = state.allDesigns + state.drafts,
            initialRecipeQuery = targetRule?.generativeRecipeQuery,
            initialPlayAudio = targetRule?.playGenerativeAudio ?: true,
            defaultMode = if (targetRule?.type == app.altsquad.glyphgallery.model.TriggerType.IN_CALL) {
                GenerationMode.RINGTONE
            } else {
                GenerationMode.NOTIFICATION
            },
            onPickDesign = { d ->
                vm.setTriggerDesign(targetId, d.id)
                pickTriggerId = null
            },
            onSaveGenerative = { query, playAudio ->
                vm.setTriggerGenerative(targetId, query, playAudio)
                pickTriggerId = null
            },
            onDismiss = { pickTriggerId = null }
        )
    }
    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var cond by remember { mutableStateOf("Зарядка + ночь") }
        var act by remember { mutableStateOf("Показать выбранный фрейм") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Свой триггер") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Название") }, singleLine = true)
                    OutlinedTextField(value = cond, onValueChange = { cond = it }, label = { Text("Условие") }, singleLine = true)
                    OutlinedTextField(value = act, onValueChange = { act = it }, label = { Text("Действие") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addCustomTrigger(name, cond, act, state.allDesigns.firstOrNull()?.id ?: "radar-pulse")
                    showAdd = false
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun BeatTab(state: GlyphUiState, vm: GlyphViewModel) {
    var phase by remember { mutableFloatStateOf(0f) }
    val beatCtx = LocalContext.current
    var hasAudioPerm by remember {
        mutableStateOf(app.altsquad.glyphgallery.hardware.GlyphAudioReactor.hasAudioPermission(beatCtx))
    }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPerm = granted
        if (granted) {
            vm.showToast("Доступ к аудио выдан")
            if (state.beatPlaying) {
                app.altsquad.glyphgallery.hardware.GlyphAudioReactor.start(beatCtx)
            }
        } else {
            vm.showToast("Без RECORD_AUDIO работает только демо-анимация")
        }
    }

    val captureMode by app.altsquad.glyphgallery.hardware.GlyphAudioReactor.mode.collectAsState()
    val liveBands by app.altsquad.glyphgallery.hardware.GlyphAudioReactor.bands.collectAsState()
    val liveWave by app.altsquad.glyphgallery.hardware.GlyphAudioReactor.waveform.collectAsState()
    val liveEnergy by app.altsquad.glyphgallery.hardware.GlyphAudioReactor.energy.collectAsState()

    LaunchedEffect(state.beatPlaying, state.activeBeatTheme, state.settings.targetDevice, hasAudioPerm) {
        if (state.beatPlaying) {
            GlyphMatrixBridge.connectAndWait(beatCtx, state.settings.targetDevice)
            app.altsquad.glyphgallery.hardware.GlyphAudioReactor.start(beatCtx)
            try {
                while (state.beatPlaying) {
                    val reactor = app.altsquad.glyphgallery.hardware.GlyphAudioReactor
                    val live = reactor.isRunning
                    val frame = GlyphMatrixMask.renderBeatFrame(
                        device = state.settings.targetDevice,
                        theme = state.activeBeatTheme,
                        phase = phase,
                        audioBands = if (live) reactor.bands.value else null,
                        audioWaveform = if (live) reactor.waveform.value else null,
                        audioEnergy = if (live) reactor.energy.value else -1f
                    )
                    GlyphMatrixBridge.pushAppFrame(state.settings.targetDevice, frame)
                    delay(40)
                    phase += if (live) (0.04f + reactor.energy.value * 0.16f) else 0.14f
                }
            } finally {
                app.altsquad.glyphgallery.hardware.GlyphAudioReactor.stop()
            }
        } else {
            app.altsquad.glyphgallery.hardware.GlyphAudioReactor.stop()
            GlyphMatrixBridge.turnOff()
        }
    }

    val device = state.settings.targetDevice
    val isLive = state.beatPlaying && captureMode == app.altsquad.glyphgallery.hardware.AudioCaptureMode.LIVE_FFT
    val frame = remember(device, state.activeBeatTheme, phase, isLive, liveBands, liveWave, liveEnergy) {
        GlyphMatrixMask.renderBeatFrame(
            device = device,
            theme = state.activeBeatTheme,
            phase = phase,
            audioBands = if (isLive) liveBands else null,
            audioWaveform = if (isLive) liveWave else null,
            audioEnergy = if (isLive) liveEnergy else -1f
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GlyphMatrixCanvas(
                        device = device,
                        frames = listOf(frame),
                        modifier = Modifier.size(220.dp),
                        isPlaying = false,
                        fixedFrameIndex = 0,
                        ledGapFactor = state.settings.ledGapFactor,
                        showOffLeds = state.settings.showOffLeds,
                        showGlow = state.settings.showLedGlow,
                        innerPadding = 10.dp
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = state.activeBeatTheme.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::toggleBeatPlaying) {
                            Icon(
                                if (state.beatPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.beatPlaying) "Стоп" else "Включить на матрицу")
                        }
                        if (!hasAudioPerm) {
                            FilledTonalButton(onClick = { permLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                                Text("Дать доступ")
                            }
                        }
                    }
                }
            }
        }

        item { SectionLabel("Визуализатор") }
        itemsIndexed(BeatTheme.entries) { idx, theme ->
            SegmentedSettingRow(
                index = idx,
                count = BeatTheme.entries.size,
                title = theme.title,
                trailing = {
                    if (theme == state.activeBeatTheme) {
                        Text(
                            text = "Активна",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                onClick = { vm.setBeatTheme(theme) }
            )
        }
    }
}

@Composable
private fun RuleAnimationPickerDialog(
    designs: List<app.altsquad.glyphgallery.model.GlyphDesign>,
    initialRecipeQuery: String?,
    initialPlayAudio: Boolean,
    defaultMode: GenerationMode,
    onPickDesign: (app.altsquad.glyphgallery.model.GlyphDesign) -> Unit,
    onSaveGenerative: (recipeQuery: String, playAudio: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val initialRecipe = remember(initialRecipeQuery) {
        initialRecipeQuery?.let { runCatching { GlyphRecipe.fromQueryString(it) }.getOrNull() }
    }
    var tab by remember { mutableStateOf(if (initialRecipe != null) 1 else 0) }
    var seed by remember { mutableStateOf(initialRecipe?.seed ?: SeedGenerator.hashString("Nothing")) }
    var mode by remember { mutableStateOf(initialRecipe?.mode ?: defaultMode) }
    var engineId by remember { mutableStateOf(initialRecipe?.engineId ?: GlyphGenerationDefaults.ENGINE_SOFT) }
    var density by remember { mutableFloatStateOf(initialRecipe?.density ?: GlyphGenerationDefaults.DEFAULT_DENSITY) }
    var playAudio by remember { mutableStateOf(initialPlayAudio) }

    fun currentQuery(): String {
        val safeSeed = seed.ifBlank { SeedGenerator.hashString("Nothing") }
        val cfg = GlyphMatrixGenerator.defaultConfig(
            seed = safeSeed,
            mode = mode,
            engineId = engineId,
            density = density.coerceIn(0.05f, 1f)
        )
        return GlyphRecipe.fromConfig(cfg).toQueryString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Анимация и звук") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExpressivePillTabs(
                    titles = listOf("Галерея", "Генератор"),
                    selectedIndex = tab,
                    onSelect = { tab = it }
                )
                if (tab == 0) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(designs.distinctBy { it.id }, key = { _, d -> d.id }) { _, d ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickDesign(d) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    GlyphMatrixCanvas(
                                        device = d.device,
                                        frames = d.frames,
                                        modifier = Modifier.size(38.dp),
                                        isPlaying = false,
                                        fixedFrameIndex = 0,
                                        innerPadding = 3.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(d.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(d.device.shortName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = seed,
                            onValueChange = { raw ->
                                seed = raw.uppercase().filter { it in SeedGenerator.BASE36 }.take(SeedGenerator.DEFAULT_SEED_LENGTH)
                            },
                            label = { Text("Сид (Base36)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = { seed = SeedGenerator.randomSeed() }) {
                            Text("Случ.")
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = mode == GenerationMode.NOTIFICATION,
                            onClick = { mode = GenerationMode.NOTIFICATION },
                            label = { Text("Уведомл.") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = mode == GenerationMode.RINGTONE,
                            onClick = { mode = GenerationMode.RINGTONE },
                            label = { Text("Рингтон") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = engineId == GlyphGenerationDefaults.ENGINE_SOFT,
                            onClick = { engineId = GlyphGenerationDefaults.ENGINE_SOFT },
                            label = { Text("1 · Мягкий") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = engineId == GlyphGenerationDefaults.ENGINE_SHARP,
                            onClick = { engineId = GlyphGenerationDefaults.ENGINE_SHARP },
                            label = { Text("2 · Резкий") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text("Плотность: ${(density * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = density,
                        onValueChange = { density = it },
                        valueRange = 0.05f..1f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Воспроизводить звук", style = MaterialTheme.typography.bodyMedium)
                        ExpressiveSwitch(checked = playAudio, onCheckedChange = { playAudio = it })
                    }
                    FilledTonalButton(
                        onClick = {
                            GenerativePlayer.playRecipe(
                                context = ctx,
                                recipeQuery = currentQuery(),
                                playAudio = playAudio,
                                useNotificationUsage = false
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Тест на матрице")
                    }
                }
            }
        },
        confirmButton = {
            if (tab == 1) {
                Button(onClick = { onSaveGenerative(currentQuery(), playAudio) }) {
                    Text("Сохранить")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
