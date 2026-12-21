package app.altsquad.glyphgallery.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.altsquad.glyphgallery.hardware.GlyphNotificationService
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.altsquad.glyphgallery.github.GitHubLibrarySpec
import app.altsquad.glyphgallery.hardware.GlyphMatrixBridge
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.ThemeMode
import app.altsquad.glyphgallery.ui.theme.ExpressiveSwitch
import app.altsquad.glyphgallery.ui.theme.SectionLabel
import app.altsquad.glyphgallery.ui.theme.SegmentedCard
import app.altsquad.glyphgallery.ui.theme.SegmentedSettingRow
import app.altsquad.glyphgallery.viewmodel.GlyphUiState
import app.altsquad.glyphgallery.viewmodel.GlyphViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfileScreen(
    state: GlyphUiState,
    vm: GlyphViewModel,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val s = state.settings
    val hw = state.hardwareStatus
    val gh = state.githubAuth

    var showTokenDialog by remember { mutableStateOf(false) }
    var showClientIdDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 16.dp,
            end = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item {
            Text(
                text = "Профиль и настройки",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (gh.isSignedIn) "@${gh.user?.login}" else "@local",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Черновиков: ${state.drafts.size} · Закладок: ${state.bookmarkedIds.size} · Паков: ${state.localPacks.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (gh.isSignedIn) {
                        Icon(
                            Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // --- GitHub Decentralized Library ---
        item { SectionLabel("GitHub") }

        if (!gh.isSignedIn) {
            item {
                val activeCode = gh.activeDeviceCode
                LaunchedEffect(activeCode?.userCode) {
                    val code = activeCode ?: return@LaunchedEffect
                    copyToClipboard(context, "GitHub Code", code.userCode)
                    vm.showToast("Код ${code.userCode} скопирован — вставьте его на GitHub")
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUri)))
                    }
                }
                SegmentedCard(index = 0, count = 3) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeCode != null) {
                            Text(
                                text = "Подтвердите вход в браузере",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = activeCode.userCode,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    IconButton(onClick = {
                                        copyToClipboard(context, "GitHub Code", activeCode.userCode)
                                        vm.showToast("Код скопирован")
                                    }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Копировать")
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LoadingIndicator(modifier = Modifier.size(22.dp))
                                Text(
                                    text = "Ожидание подтверждения на github.com...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        copyToClipboard(context, "GitHub Code", activeCode.userCode)
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeCode.verificationUri)))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Открыть браузер")
                                }
                                FilledTonalButton(onClick = vm::cancelGitHubDeviceFlow) {
                                    Text("Отмена")
                                }
                            }
                        } else {
                            Text(
                                text = "Вход через GitHub",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Код скопируется и браузер откроется автоматически. Приложение работает только с репо ${GitHubLibrarySpec.REPO_NAME} (тег ${GitHubLibrarySpec.REPO_TOPIC}), токен хранится в Android Keystore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = vm::startGitHubDeviceFlow,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Войти через GitHub")
                                }
                                FilledTonalButton(onClick = { showTokenDialog = true }) {
                                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Токен")
                                }
                            }
                        }
                    }
                }
            }
            item {
                SegmentedSettingRow(
                    index = 1, count = 3,
                    title = "OAuth Client ID",
                    subtitle = if (state.githubClientId.isNotBlank()) "Встроен (${state.githubClientId.take(8)}...)" else "Не задан",
                    onClick = { showClientIdDialog = true }
                )
            }
            item {
                SegmentedSettingRow(
                    index = 2, count = 3,
                    title = "Обновить публичный каталог",
                    subtitle = if (state.githubRateLimit.remaining >= 0) {
                        "Найдено репо: ${state.githubRepos.size} · Квота API: ${state.githubRateLimit.remaining}/${state.githubRateLimit.limit}"
                    } else {
                        "Работает без входа с кэшированием ETag"
                    },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    onClick = vm::refreshGitHubLibrary
                )
            }
        } else {
            item {
                SegmentedSettingRow(
                    index = 0, count = 3,
                    title = "Репозиторий: ${gh.user?.login}/${GitHubLibrarySpec.REPO_NAME}",
                    subtitle = "Метод: ${if (gh.authMethod == "fine_grained_pat") "Fine-grained токен" else "Device Flow"} · Тег: ${GitHubLibrarySpec.REPO_TOPIC}",
                    leadingIcon = { Icon(Icons.Rounded.CloudDone, contentDescription = null) },
                    trailing = { Icon(Icons.Rounded.OpenInNew, contentDescription = null) },
                    onClick = {
                        gh.libraryRepoUrl?.let { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    }
                )
            }
            item {
                SegmentedSettingRow(
                    index = 1, count = 3,
                    title = if (state.isSyncingGitHub) "Синхронизация..." else "Обновить каталог GitHub",
                    subtitle = if (state.githubRateLimit.remaining >= 0) {
                        "Репо в кэше: ${state.githubRepos.size} · Квота API: ${state.githubRateLimit.remaining}/${state.githubRateLimit.limit}"
                    } else {
                        "Репо в кэше: ${state.githubRepos.size}"
                    },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    onClick = vm::refreshGitHubLibrary
                )
            }
            item {
                SegmentedSettingRow(
                    index = 2, count = 3,
                    title = "Выйти из GitHub",
                    subtitle = "Удалить зашифрованный токен с устройства",
                    leadingIcon = { Icon(Icons.Rounded.Logout, contentDescription = null) },
                    onClick = vm::signOutGitHub
                )
            }
        }

        if (state.blockedAuthors.isNotEmpty()) {
            item { SectionLabel("Скрытые авторы (${state.blockedAuthors.size})") }
            val list = state.blockedAuthors.toList()
            itemsIndexed(list) { idx, author ->
                SegmentedSettingRow(
                    index = idx,
                    count = list.size,
                    title = author,
                    subtitle = "Нажмите, чтобы снова показывать дизайны",
                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                    onClick = { vm.unblockAuthor(author) }
                )
            }
        }

        item { SectionLabel("Устройство и матрица") }
        item {
            SegmentedCard(index = 0, count = 3) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Целевая модель", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val detected = hw?.detectedDevice
                        FilterChip(
                            selected = detected != null && s.targetDevice == detected,
                            enabled = detected != null,
                            onClick = {
                                if (detected != null) {
                                    vm.updateSettings { it.copy(targetDevice = detected) }
                                    vm.showToast("Авто: ${detected.shortName}")
                                }
                            },
                            label = {
                                Text(if (detected != null) "Авто (${detected.shortName})" else "Авто")
                            }
                        )
                        GlyphDevice.entries.forEach { dev ->
                            FilterChip(
                                selected = s.targetDevice == dev,
                                onClick = { vm.updateSettings { it.copy(targetDevice = dev) } },
                                label = { Text("${dev.shortName} (${dev.side}x${dev.side})") }
                            )
                        }
                    }
                }
            }
        }
        item {
            SegmentedSettingRow(
                index = 1, count = 3,
                title = "Только дизайны для моего телефона",
                trailing = {
                    ExpressiveSwitch(
                        checked = s.filterOnlyMyDevice,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(filterOnlyMyDevice = v) } }
                    )
                }
            )
        }
        item {
            SegmentedSettingRow(
                index = 2, count = 3,
                title = "Режим сна (${s.bedtimeRange})",
                trailing = {
                    ExpressiveSwitch(
                        checked = s.bedtimeEnabled,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(bedtimeEnabled = v) } }
                    )
                }
            )
        }

        item {
            SectionLabel("Разрешения и доступ")
            val lifecycleOwner = LocalLifecycleOwner.current
            var permRefreshTick by remember { mutableIntStateOf(0) }
            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) permRefreshTick++
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            val audioGranted = remember(permRefreshTick) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            }
            val notifGranted = remember(permRefreshTick) {
                if (Build.VERSION.SDK_INT >= 33) {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                } else true
            }
            val listenerEnabled = remember(permRefreshTick) {
                GlyphNotificationService.isEnabled(context)
            }
            val batteryIgnored = remember(permRefreshTick) {
                val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as PowerManager
                pm.isIgnoringBatteryOptimizations(context.packageName)
            }

            val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                permRefreshTick++
                vm.showToast(if (granted) "Доступ к аудио для FFT выдан" else "Разрешение отклонено")
            }
            val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                permRefreshTick++
                vm.showToast(if (granted) "Уведомления разрешены" else "Разрешение отклонено")
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val totalRows = 6
                SegmentedSettingRow(
                    index = 0,
                    count = totalRows,
                    title = "Аудио для ритма",
                    subtitle = if (audioGranted) "Разрешено · ритм реагирует на спектр" else "Нужно для реальной реакции на музыку",
                    trailing = {
                        Text(
                            text = if (audioGranted) "Вкл" else "Выдать",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (audioGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    },
                    onClick = {
                        if (!audioGranted) audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        else vm.showToast("Доступ к аудио уже выдан")
                    }
                )
                SegmentedSettingRow(
                    index = 1,
                    count = totalRows,
                    title = "Доступ к уведомлениям",
                    subtitle = if (listenerEnabled) "Активен" else "Открыть настройки",
                    trailing = {
                        Text(
                            text = if (listenerEnabled) "Вкл" else "Открыть",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (listenerEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }.onFailure {
                            vm.showToast("Не удалось открыть настройки уведомлений")
                        }
                    }
                )
                SegmentedSettingRow(
                    index = 2,
                    count = totalRows,
                    title = "Показ уведомлений службы",
                    subtitle = if (notifGranted) "Разрешено" else "Нужно для стабильного фона (Android 13+)",
                    trailing = {
                        Text(
                            text = if (notifGranted) "Вкл" else "Выдать",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (notifGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33 && !notifGranted) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.showToast("Разрешение уже активно")
                        }
                    }
                )
                SegmentedSettingRow(
                    index = 3,
                    count = totalRows,
                    title = "Фон без ограничений батареи",
                    subtitle = if (batteryIgnored) "Разрешено · система не убьёт триггеры" else "Рекомендуется, чтобы триггеры не засыпали",
                    trailing = {
                        Text(
                            text = if (batteryIgnored) "Вкл" else "Открыть",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (batteryIgnored) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }.onFailure {
                            runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        }
                    }
                )
                SegmentedSettingRow(
                    index = 4,
                    count = totalRows,
                    title = "Менеджер Glyph Toys",
                    subtitle = "Открыть системный выбор Always-on Glyph Toy",
                    onClick = {
                        if (!GlyphMatrixBridge.openSystemToysManager(context)) {
                            vm.showToast("Откройте Настройки -> Glyph Interface -> Glyph Toy")
                        }
                    }
                )
                SegmentedSettingRow(
                    index = 5,
                    count = totalRows,
                    title = "Настройки приложения",
                    subtitle = "Все системные разрешения и память",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    }
                )
            }
        }

        item { SectionLabel("Оформление") }
        item {
            SegmentedCard(index = 0, count = 4) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Тема", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = s.themeMode == mode,
                                onClick = { vm.updateSettings { it.copy(themeMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }
        }
        item {
            SegmentedSettingRow(
                index = 1, count = 6,
                title = "Динамические цвета Monet",
                trailing = {
                    ExpressiveSwitch(
                        checked = s.dynamicColors,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(dynamicColors = v) } }
                    )
                }
            )
        }
        item {
            SegmentedSettingRow(
                index = 2, count = 6,
                title = "Чистый чёрный AMOLED",
                trailing = {
                    ExpressiveSwitch(
                        checked = s.amoledDark,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(amoledDark = v) } }
                    )
                }
            )
        }
        item {
            SegmentedSettingRow(
                index = 3, count = 6,
                title = "Шрифт заголовков NDot",
                trailing = {
                    ExpressiveSwitch(
                        checked = s.useNdotFont,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(useNdotFont = v) } }
                    )
                }
            )
        }
        item {
            SegmentedSettingRow(
                index = 4, count = 6,
                title = "Тумблеры Nothing OS",
                trailing = {
                    ExpressiveSwitch(
                        checked = s.useNothingSwitches,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(useNothingSwitches = v) } }
                    )
                }
            )
        }
        item {
            SegmentedCard(index = 5, count = 6) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Зазор между LED: ${(s.ledGapFactor * 100).toInt()}%")
                    Slider(
                        value = s.ledGapFactor,
                        onValueChange = { v -> vm.updateSettings { it.copy(ledGapFactor = v) } },
                        valueRange = 0.08f..0.45f
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = s.showOffLeds,
                            onClick = { vm.updateSettings { it.copy(showOffLeds = !it.showOffLeds) } },
                            label = { Text("Фоновая сетка") }
                        )
                        FilterChip(
                            selected = s.showLedGlow,
                            onClick = { vm.updateSettings { it.copy(showLedGlow = !it.showLedGlow) } },
                            label = { Text("Свечение LED") }
                        )
                    }
                }
            }
        }

        item { SectionLabel("Устройство") }
        item {
            SegmentedSettingRow(
                index = 0, count = 1,
                title = "Системный менеджер Glyph Toys",
                trailing = { Icon(Icons.Rounded.OpenInNew, contentDescription = null) },
                onClick = {
                    if (!GlyphMatrixBridge.openSystemToysManager(context)) {
                        vm.showToast("Менеджер Nothing Glyph Toys не найден")
                    }
                }
            )
        }
    }

    if (showTokenDialog) {
        var token by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTokenDialog = false },
            title = { Text("Fine-grained токен GitHub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Самый безопасный способ: в настройках GitHub создайте Fine-grained token только для одного репозитория ${GitHubLibrarySpec.REPO_NAME} с правом Contents: Read and write.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("github_pat_...") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.signInWithFineGrainedToken(token)
                    showTokenDialog = false
                }) { Text("Войти") }
            },
            dismissButton = {
                TextButton(onClick = { showTokenDialog = false }) { Text("Отмена") }
            }
        )
    }

    if (showClientIdDialog) {
        var cid by remember { mutableStateOf(state.githubClientId) }
        AlertDialog(
            onDismissRequest = { showClientIdDialog = false },
            title = { Text("GitHub OAuth Client ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Укажите Client ID вашего GitHub OAuth App с включённым Device Flow (client_secret не нужен).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = cid,
                        onValueChange = { cid = it },
                        label = { Text("Ov23li...") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.setGitHubClientId(cid)
                    showClientIdDialog = false
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { showClientIdDialog = false }) { Text("Отмена") }
            }
        )
    }
}
