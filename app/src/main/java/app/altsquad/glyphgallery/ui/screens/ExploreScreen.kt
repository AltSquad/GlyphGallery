package app.altsquad.glyphgallery.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.ui.theme.GlyphMatrixCanvas
import app.altsquad.glyphgallery.ui.theme.SectionLabel
import app.altsquad.glyphgallery.viewmodel.GlyphUiState
import app.altsquad.glyphgallery.viewmodel.GlyphViewModel

private val CATEGORIES = listOf("Все", "Эффекты", "Часы", "Иконки", "Природа", "Игры")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExploreScreen(
    state: GlyphUiState,
    vm: GlyphViewModel,
    contentPadding: PaddingValues
) {
    val q = state.searchQuery.trim().lowercase()
    val filteredDesigns = remember(state.allDesigns, q, state.searchScope, state.selectedCategory, state.deviceFilter) {
        state.allDesigns.filter { d ->
            val matchCat = state.selectedCategory == "Все" || d.category == state.selectedCategory
            val matchDev = state.deviceFilter == null || d.device == state.deviceFilter
            val qTag = q.removePrefix("#").trim()
            val matchQ = when {
                q.isBlank() -> true
                q.startsWith("@") -> d.author.lowercase().contains(q)
                q.startsWith("#") -> d.tags.any { it.lowercase().removePrefix("#").contains(qTag) }
                state.searchScope == 2 -> d.author.lowercase().contains(q)
                else -> d.title.lowercase().contains(q) ||
                    d.author.lowercase().contains(q) ||
                    d.description.lowercase().contains(q) ||
                    d.category.lowercase().contains(q) ||
                    d.tags.any { it.lowercase().removePrefix("#").contains(qTag) }
            }
            matchCat && matchDev && matchQ
        }
    }

    val filteredPacks = remember(state.allPacks, q) {
        state.allPacks.filter { p ->
            q.isBlank() || p.title.lowercase().contains(q) || p.author.lowercase().contains(q)
        }
    }

    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = state.isSyncingGitHub,
        onRefresh = vm::refreshGitHubLibrary,
        state = pullState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = state.isSyncingGitHub,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = contentPadding.calculateTopPadding())
            )
        }
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 16.dp,
            end = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Glyph Gallery",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }

        // Stories strip (hidden when remote catalog is empty)
        if (state.stories.isNotEmpty()) item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(state.stories, key = { it.id }) { story ->
                    val design = state.findDesign(story.designId)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .width(120.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { vm.openDetail(story.designId) }
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (design != null) {
                                GlyphMatrixCanvas(
                                    device = design.device,
                                    frames = design.frames,
                                    modifier = Modifier.size(68.dp),
                                    isPlaying = true,
                                    ledGapFactor = state.settings.ledGapFactor,
                                    showOffLeds = state.settings.showOffLeds,
                                    showGlow = state.settings.showLedGlow,
                                    innerPadding = 5.dp
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = story.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = story.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Search field (native M3 OutlinedTextField)
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = vm::setSearchQuery,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { vm.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Очистить")
                        }
                    }
                },
                placeholder = { Text("Поиск дизайнов, тегов или @автора") }
            )
        }

        // Device resolution & Category filter chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.deviceFilter == null,
                    onClick = { vm.setDeviceFilter(null) },
                    label = { Text("Все сетки") }
                )
                FilterChip(
                    selected = state.deviceFilter == GlyphDevice.PHONE_3,
                    onClick = { vm.setDeviceFilter(GlyphDevice.PHONE_3) },
                    label = { Text("25x25") }
                )
                FilterChip(
                    selected = state.deviceFilter == GlyphDevice.PHONE_4A_PRO,
                    onClick = { vm.setDeviceFilter(GlyphDevice.PHONE_4A_PRO) },
                    label = { Text("13x13") }
                )
                CATEGORIES.forEach { cat ->
                    FilterChip(
                        selected = state.selectedCategory == cat,
                        onClick = { vm.setSelectedCategory(cat) },
                        label = { Text(cat) }
                    )
                }
            }
        }

        // Packs horizontal showcase
        if (filteredPacks.isNotEmpty()) {
            item {
                SectionLabel("Подборки и паки")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filteredPacks, key = { it.id }) { pack ->
                        val preview = state.findDesign(pack.designIds.firstOrNull())
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .width(220.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    pack.designIds.firstOrNull()?.let(vm::openDetail)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (preview != null) {
                                    GlyphMatrixCanvas(
                                        device = preview.device,
                                        frames = preview.frames,
                                        modifier = Modifier.size(52.dp),
                                        isPlaying = false,
                                        innerPadding = 4.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pack.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pack.designIds.size} дизайнов · ${pack.author}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionLabel("Каталог (${filteredDesigns.size})")
        }

        // 2-column grid rendered inside LazyColumn rows
        val rows = filteredDesigns.chunked(2)
        items(rows.size) { rowIndex ->
            val pair = rows[rowIndex]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { design ->
                    DesignGridCard(
                        design = design,
                        isLiked = design.id in state.likedIds,
                        isBookmarked = design.id in state.bookmarkedIds,
                        ledGapFactor = state.settings.ledGapFactor,
                        showOffLeds = state.settings.showOffLeds,
                        showGlow = state.settings.showLedGlow,
                        onOpen = { vm.openDetail(design.id) },
                        onLike = { vm.toggleLike(design.id) },
                        onBookmark = { vm.toggleBookmark(design.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    }
}

@Composable
fun DesignGridCard(
    design: GlyphDesign,
    isLiked: Boolean,
    isBookmarked: Boolean,
    ledGapFactor: Float,
    showOffLeds: Boolean,
    showGlow: Boolean,
    onOpen: () -> Unit,
    onLike: () -> Unit,
    onBookmark: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(contentAlignment = Alignment.TopEnd, modifier = Modifier.fillMaxWidth()) {
                GlyphMatrixCanvas(
                    device = design.device,
                    frames = design.frames,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    isPlaying = true,
                    ledGapFactor = ledGapFactor,
                    showOffLeds = showOffLeds,
                    showGlow = showGlow,
                    innerPadding = 8.dp
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                    modifier = Modifier.padding(2.dp)
                ) {
                    Text(
                        text = "${design.device.side}x${design.device.side}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = design.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = design.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onLike, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Нравится",
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onBookmark, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = "Закладка",
                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignDetailSheet(
    design: GlyphDesign,
    state: GlyphUiState,
    vm: GlyphViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var previewDevice by remember(design.id) { mutableStateOf(design.device) }
    var showSlotPicker by remember { mutableStateOf(false) }
    var showPackPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val canDelete = state.canDeleteDesign(design)

    val previewFrames = remember(design, previewDevice) {
        if (previewDevice == design.device) design.frames
        else design.frames.map { GlyphMatrixMask.resample(it, design.device, previewDevice) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlyphMatrixCanvas(
                device = previewDevice,
                frames = previewFrames,
                modifier = Modifier.size(220.dp),
                isPlaying = true,
                ledGapFactor = state.settings.ledGapFactor,
                showOffLeds = state.settings.showOffLeds,
                showGlow = state.settings.showLedGlow,
                innerPadding = 12.dp
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = design.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${design.author} · ${design.frames.size} кадр. · ${previewDevice.shortName} (${previewDevice.ledCount} LED)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (design.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = design.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    previewDevice = if (previewDevice == GlyphDevice.PHONE_3) GlyphDevice.PHONE_4A_PRO else GlyphDevice.PHONE_3
                }) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (previewDevice == GlyphDevice.PHONE_3) "Как на 13x13" else "Как на 25x25")
                }
                FilledTonalButton(onClick = { vm.toggleBookmark(design.id) }) {
                    Icon(
                        if (design.id in state.bookmarkedIds) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (design.id in state.bookmarkedIds) "В закладках" else "Сохранить")
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showSlotPicker = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("На фрейм")
                }
                FilledTonalButton(
                    onClick = { vm.openInEditor(design, asRemix = !design.isLocalDraft) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (design.isLocalDraft) "Править" else "Ремикс")
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { showPackPicker = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.FolderCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("В пак")
                }
                FilledTonalButton(
                    onClick = {
                        val exported = vm.exportDesignJson(design)
                        copyToClipboard(context, "Glyph JSON", exported)
                        vm.showToast("JSON (v:${design.device.jsonVersion}) скопирован")
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Экспорт JSON")
                }
            }
            if (canDelete) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !state.isDeleting
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            state.isDeleting -> "Удаление..."
                            design.isLocalDraft -> "Удалить черновик"
                            else -> "Удалить работу"
                        },
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else if (design.author != "@local") {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { vm.blockAuthor(design.author) }) {
                    Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Скрыть автора ${design.author}")
                }
            }
        }
    }

    if (showSlotPicker) {
        AlertDialog(
            onDismissRequest = { showSlotPicker = false },
            title = { Text("Закрепить на фрейме") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.slots.forEach { slot ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    vm.pinDesignToSlot(slot.id, design.id)
                                    showSlotPicker = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text(slot.name, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSlotPicker = false }) { Text("Закрыть") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(if (design.isLocalDraft) "Удалить черновик?" else "Удалить работу?") },
            text = {
                Text(
                    if (design.isLocalDraft) {
                        "Черновик «${design.title}» будет удалён с устройства."
                    } else {
                        "Работа «${design.title}» будет удалена из вашего репозитория GitHub и локального кэша."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    vm.deleteDesign(design)
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Отмена") }
            }
        )
    }

    if (showPackPicker) {
        AlertDialog(
            onDismissRequest = { showPackPicker = false },
            title = { Text("Добавить в локальный пак") },
            text = {
                if (state.localPacks.isEmpty()) {
                    Text("Пока нет локальных паков. Создайте первый во вкладке «Создать -> Паки».")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.localPacks.forEach { pack ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        vm.addDesignToPack(pack.id, design.id)
                                        showPackPicker = false
                                    }
                            ) {
                                Text(
                                    text = "${pack.title} (${pack.designIds.size}/30)",
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPackPicker = false }) { Text("Закрыть") }
            }
        )
    }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun AuthorProfileDialog(
    author: String,
    state: GlyphUiState,
    vm: GlyphViewModel,
    onDismiss: () -> Unit
) {
    val works = remember(state.allDesigns, author) {
        state.allDesigns.filter { it.author.equals(author, ignoreCase = true) }
    }
    val stars = vm.starsForAuthor(author)
    val isStarred = author.lowercase() in state.starredAuthors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(author, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${works.size} работ · $stars звёзд на GitHub",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(works, key = { it.id }) { work ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onDismiss()
                                vm.openDetail(work.id)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GlyphMatrixCanvas(
                                device = work.device,
                                frames = work.frames,
                                modifier = Modifier.size(44.dp),
                                isPlaying = false,
                                fixedFrameIndex = 0,
                                innerPadding = 4.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(work.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(work.device.shortName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state.canDeleteDesign(work)) {
                                IconButton(
                                    onClick = { vm.deleteDesign(work) },
                                    enabled = !state.isDeleting
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Удалить",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { vm.starAuthor(author, !isStarred) }) {
                Icon(if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isStarred) "Убрать звезду" else "Поставить звезду")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}
