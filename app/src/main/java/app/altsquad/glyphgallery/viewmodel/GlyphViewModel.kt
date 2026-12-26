package app.altsquad.glyphgallery.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.altsquad.glyphgallery.BuildConfig
import app.altsquad.glyphgallery.data.GitHubGlyphRepository
import app.altsquad.glyphgallery.data.LocalGlyphStore
import app.altsquad.glyphgallery.data.PersistedWorkspace
import app.altsquad.glyphgallery.github.GitHubApiClient
import app.altsquad.glyphgallery.github.GitHubAuthState
import app.altsquad.glyphgallery.github.GitHubLibrarySpec
import app.altsquad.glyphgallery.github.GitHubRateLimit
import app.altsquad.glyphgallery.github.GitHubRepoSummary
import app.altsquad.glyphgallery.github.GitHubTokenStore
import app.altsquad.glyphgallery.hardware.GlyphMatrixBridge
import app.altsquad.glyphgallery.hardware.HardwareStatus
import app.altsquad.glyphgallery.media.MediaGlyphConverter
import app.altsquad.glyphgallery.model.AlertMode
import app.altsquad.glyphgallery.model.AlertRule
import app.altsquad.glyphgallery.model.AppSettings
import app.altsquad.glyphgallery.model.BeatTheme
import app.altsquad.glyphgallery.model.CustomTriggerRule
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.model.GlyphPack
import app.altsquad.glyphgallery.model.GlyphStory
import app.altsquad.glyphgallery.model.ToySlot
import app.altsquad.glyphgallery.model.TriggerRule
import app.altsquad.glyphgallery.model.TriggerType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class MainTab(val label: String) {
    EXPLORE("Обзор"),
    MATRIX("Матрица"),
    CREATE("Создать"),
    PROFILE("Профиль")
}

enum class EditorTool(val label: String) {
    TAP("Тап"),
    BRUSH("Кисть"),
    ERASER("Ластик"),
    FILL("Заливка")
}

data class EditorState(
    val editingDesignId: String? = null,
    val title: String = "Новый дизайн",
    val description: String = "",
    val tagsText: String = "",
    val device: GlyphDevice = GlyphDevice.PHONE_3,
    val frames: List<GlyphFrameData> = listOf(GlyphMatrixMask.blankFrame(GlyphDevice.PHONE_3, 120)),
    val currentFrameIndex: Int = 0,
    val tool: EditorTool = EditorTool.TAP,
    val brushBrightness: Int = 255,
    val mirrorX: Boolean = false,
    val onionSkin: Boolean = true,
    val isPlaying: Boolean = false,
    val undoStack: List<List<GlyphFrameData>> = emptyList(),
    val redoStack: List<List<GlyphFrameData>> = emptyList()
) {
    val activeFrame: GlyphFrameData
        get() = frames.getOrElse(currentFrameIndex) { frames.first() }
}

data class GlyphUiState(
    val isLoading: Boolean = true,
    val activeTab: MainTab = MainTab.EXPLORE,
    val matrixSubTab: Int = 0,
    val createSubTab: Int = 0,
    val backendName: String = "GitHub (glyph-gallery-library)",
    val hardwareStatus: HardwareStatus? = null,
    val githubAuth: GitHubAuthState = GitHubAuthState(),
    val githubClientId: String = "",
    val githubRepos: List<GitHubRepoSummary> = emptyList(),
    val githubRateLimit: GitHubRateLimit = GitHubRateLimit(),
    val isSyncingGitHub: Boolean = false,
    val isPublishing: Boolean = false,
    val isDeleting: Boolean = false,
    val isImportingMedia: Boolean = false,
    val blockedAuthors: Set<String> = emptySet(),
    val catalog: List<GlyphDesign> = emptyList(),
    val drafts: List<GlyphDesign> = emptyList(),
    val remotePacks: List<GlyphPack> = emptyList(),
    val localPacks: List<GlyphPack> = emptyList(),
    val stories: List<GlyphStory> = emptyList(),
    val searchQuery: String = "",
    val searchScope: Int = 0,
    val selectedCategory: String = "Все",
    val deviceFilter: GlyphDevice? = null,
    val bookmarkedIds: Set<String> = emptySet(),
    val likedIds: Set<String> = emptySet(),
    val slots: List<ToySlot> = emptyList(),
    val alertRules: List<AlertRule> = emptyList(),
    val triggerRules: List<TriggerRule> = emptyList(),
    val customTriggers: List<CustomTriggerRule> = emptyList(),
    val activeBeatTheme: BeatTheme = BeatTheme.VINYL,
    val beatPlaying: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val editor: EditorState = EditorState(),
    val detailDesignId: String? = null,
    val selectedAuthor: String? = null,
    val starredAuthors: Set<String> = emptySet(),
    val toastMessage: String? = null
) {
    val allDesigns: List<GlyphDesign>
        get() = (drafts + catalog).filterNot { it.author in blockedAuthors }
    val allPacks: List<GlyphPack> get() = localPacks + remotePacks

    fun findDesign(id: String?): GlyphDesign? =
        if (id == null) null else (drafts + catalog).firstOrNull { it.id == id }

    fun canDeleteDesign(design: GlyphDesign): Boolean {
        if (design.isLocalDraft) return true
        val login = githubAuth.user?.login ?: return false
        return githubAuth.isSignedIn &&
            design.id.startsWith("gh:") &&
            design.author.equals("@$login", ignoreCase = true)
    }
}

class GlyphViewModel(app: Application) : AndroidViewModel(app) {

    private val store = LocalGlyphStore(app)
    private val tokenStore = GitHubTokenStore(app)
    private val githubApi = GitHubApiClient()
    private val repository = GitHubGlyphRepository(app, githubApi)

    private var deviceFlowJob: Job? = null

    private val _uiState = MutableStateFlow(GlyphUiState())
    val uiState: StateFlow<GlyphUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = store.load()
            val catalog = repository.loadCatalog()
            val packs = repository.loadPacks()
            val stories = repository.loadStories()
            val hw = GlyphMatrixBridge.inspect(app)
            val savedUser = tokenStore.getUser()
            val savedToken = tokenStore.getToken()
            val clientId = tokenStore.getClientId(BuildConfig.GITHUB_CLIENT_ID)

            val defaultSlots = saved.slots.ifEmpty {
                listOf(
                    ToySlot("slot-1", "Фрейм 1 (AOD)", "radar-pulse", listOf("radar-pulse", "orbit-clock"), speed = 1f),
                    ToySlot("slot-2", "Фрейм 2", "pixel-heart", speed = 1f),
                    ToySlot("slot-3", "Фрейм 3", "vinyl-spin", speed = 1.25f)
                )
            }

            val defaultAlerts = saved.alertRules.ifEmpty {
                listOf(
                    AlertRule("al-1", "Важные сообщения", "org.telegram.messenger", "", AlertMode.UNTIL_UNLOCK, "pixel-heart", 1, true),
                    AlertRule("al-2", "Входящие вызовы", "com.android.dialer", mode = AlertMode.LOOP, designId = "star-burst", priority = 0, enabled = true)
                )
            }

            val defaultTriggers = saved.triggerRules.ifEmpty {
                TriggerType.entries.map { type ->
                    TriggerRule(
                        id = "tr-${type.name.lowercase()}",
                        type = type,
                        designId = when (type) {
                            TriggerType.CHARGING -> "star-burst"
                            TriggerType.SHAKE -> "arcade-ghost"
                            TriggerType.TORCH -> "radar-pulse"
                            else -> "orbit-clock"
                        },
                        enabled = type == TriggerType.CHARGING || type == TriggerType.SHAKE
                    )
                }
            }

            val effectiveDevice = hw.detectedDevice ?: saved.settings.targetDevice

            _uiState.update {
                it.copy(
                    isLoading = false,
                    backendName = repository.backendName,
                    hardwareStatus = hw,
                    githubAuth = if (savedUser != null && !savedToken.isNullOrBlank()) {
                        GitHubAuthState(
                            isSignedIn = true,
                            user = savedUser,
                            authMethod = tokenStore.getMethod(),
                            libraryRepoUrl = "https://github.com/${savedUser.login}/${GitHubLibrarySpec.REPO_NAME}"
                        )
                    } else GitHubAuthState(),
                    githubClientId = clientId,
                    githubRepos = repository.cachedRepos,
                    blockedAuthors = saved.blockedAuthors,
                    catalog = catalog,
                    drafts = saved.drafts,
                    remotePacks = packs,
                    localPacks = saved.localPacks,
                    stories = stories,
                    bookmarkedIds = saved.bookmarkedIds,
                    likedIds = saved.likedIds,
                    slots = defaultSlots,
                    alertRules = defaultAlerts,
                    triggerRules = defaultTriggers,
                    customTriggers = saved.customTriggers,
                    settings = saved.settings.copy(targetDevice = effectiveDevice),
                    deviceFilter = if (saved.settings.filterOnlyMyDevice) effectiveDevice else null,
                    editor = EditorState(
                        device = effectiveDevice,
                        frames = listOf(GlyphMatrixMask.blankFrame(effectiveDevice, 120))
                    )
                )
            }
        }
    }

    private fun persist() {
        val s = _uiState.value
        store.save(
            PersistedWorkspace(
                settings = s.settings,
                bookmarkedIds = s.bookmarkedIds,
                likedIds = s.likedIds,
                blockedAuthors = s.blockedAuthors,
                drafts = s.drafts,
                localPacks = s.localPacks,
                slots = s.slots,
                alertRules = s.alertRules,
                triggerRules = s.triggerRules,
                customTriggers = s.customTriggers
            )
        )
    }

    // --- GitHub Auth (Device Flow + Fine-grained PAT) ---
    fun setGitHubClientId(id: String) {
        tokenStore.setClientId(id)
        _uiState.update { it.copy(githubClientId = id.trim()) }
    }

    fun startGitHubDeviceFlow() {
        val clientId = _uiState.value.githubClientId.trim()
        if (clientId.isBlank()) {
            showToast("Укажите Client ID GitHub OAuth App (или войдите по Fine-grained токену)")
            return
        }
        deviceFlowJob?.cancel()
        deviceFlowJob = viewModelScope.launch {
            githubApi.startDeviceFlow(clientId)
                .onSuccess { code ->
                    _uiState.update {
                        it.copy(
                            githubAuth = it.githubAuth.copy(
                                activeDeviceCode = code,
                                isPollingDeviceFlow = true
                            )
                        )
                    }
                    var intervalMs = (code.interval.coerceAtLeast(5)) * 1000L
                    val deadline = System.currentTimeMillis() + code.expiresIn * 1000L
                    while (System.currentTimeMillis() < deadline) {
                        delay(intervalMs)
                        val poll = githubApi.pollDeviceToken(clientId, code.deviceCode).getOrNull() ?: continue
                        val token = poll.accessToken
                        if (!token.isNullOrBlank()) {
                            completeSignIn(token, "device_flow")
                            return@launch
                        }
                        when (poll.error) {
                            "authorization_pending" -> Unit
                            "slow_down" -> intervalMs += 5000L
                            "access_denied" -> {
                                cancelGitHubDeviceFlow()
                                showToast("Вход через GitHub отклонён")
                                return@launch
                            }
                            "expired_token" -> {
                                cancelGitHubDeviceFlow()
                                showToast("Код подтверждения истёк")
                                return@launch
                            }
                        }
                    }
                    cancelGitHubDeviceFlow()
                }
                .onFailure { err ->
                    showToast(err.message ?: "Не удалось запустить Device Flow")
                }
        }
    }

    fun cancelGitHubDeviceFlow() {
        deviceFlowJob?.cancel()
        deviceFlowJob = null
        _uiState.update {
            it.copy(githubAuth = it.githubAuth.copy(activeDeviceCode = null, isPollingDeviceFlow = false))
        }
    }

    fun signInWithFineGrainedToken(rawToken: String) {
        val token = rawToken.trim()
        if (token.isBlank()) {
            showToast("Вставьте токен GitHub")
            return
        }
        viewModelScope.launch {
            completeSignIn(token, "fine_grained_pat")
        }
    }

    private suspend fun completeSignIn(token: String, method: String) {
        githubApi.fetchCurrentUser(token)
            .onSuccess { user ->
                tokenStore.saveSession(token, user, method)
                _uiState.update {
                    it.copy(
                        githubAuth = GitHubAuthState(
                            isSignedIn = true,
                            user = user,
                            authMethod = method,
                            libraryRepoUrl = "https://github.com/${user.login}/${GitHubLibrarySpec.REPO_NAME}"
                        ),
                        githubRateLimit = githubApi.lastRateLimit,
                        toastMessage = "Вход выполнен: @${user.login}"
                    )
                }
                refreshGitHubLibrary()
            }
            .onFailure { err ->
                cancelGitHubDeviceFlow()
                showToast(err.message ?: "Ошибка авторизации GitHub")
            }
    }

    fun signOutGitHub() {
        cancelGitHubDeviceFlow()
        tokenStore.clear()
        _uiState.update {
            it.copy(
                githubAuth = GitHubAuthState(),
                toastMessage = "Вы вышли из GitHub"
            )
        }
    }

    fun refreshGitHubLibrary() {
        if (_uiState.value.isSyncingGitHub) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingGitHub = true) }
            repository.syncFromGitHub(tokenStore.getToken())
                .onSuccess { merged ->
                    _uiState.update {
                        it.copy(
                            isSyncingGitHub = false,
                            catalog = merged,
                            githubRepos = repository.cachedRepos,
                            githubRateLimit = githubApi.lastRateLimit,
                            toastMessage = "Библиотека обновлена (${repository.cachedRepos.size} репо)"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSyncingGitHub = false,
                            githubRateLimit = githubApi.lastRateLimit,
                            toastMessage = err.message ?: "Не удалось обновить каталог"
                        )
                    }
                }
        }
    }

    fun publishDesignToGitHub(design: GlyphDesign) {
        val token = tokenStore.getToken()
        val user = _uiState.value.githubAuth.user
        if (token.isNullOrBlank() || user == null) {
            _uiState.update { it.copy(activeTab = MainTab.PROFILE, toastMessage = "Сначала войдите через GitHub") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isPublishing = true) }
            githubApi.publishDesign(token, user.login, design)
                .onSuccess {
                    val slug = GitHubLibrarySpec.toSafeSlug(design.title, design.id)
                    val publishedDesign = design.copy(
                        id = "gh:${user.login}:$slug",
                        author = "@${user.login}",
                        isLocalDraft = false,
                        tags = (design.tags + listOf("GitHub")).distinct().take(6),
                        createdAtMs = System.currentTimeMillis()
                    )
                    val updatedCatalog = repository.upsertPublished(publishedDesign, user.login)
                    _uiState.update {
                        it.copy(
                            isPublishing = false,
                            catalog = updatedCatalog,
                            githubRateLimit = githubApi.lastRateLimit,
                            toastMessage = "Опубликовано в ${user.login}/${GitHubLibrarySpec.REPO_NAME}"
                        )
                    }
                    refreshGitHubLibrary()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isPublishing = false,
                            githubRateLimit = githubApi.lastRateLimit,
                            toastMessage = err.message ?: "Ошибка публикации"
                        )
                    }
                }
        }
    }

    fun publishEditorToGitHub() {
        val e = _uiState.value.editor
        val design = GlyphDesign(
            id = e.editingDesignId ?: "draft-${UUID.randomUUID().toString().take(8)}",
            title = e.title.ifBlank { "Без названия" },
            author = _uiState.value.githubAuth.user?.let { "@${it.login}" } ?: "@local",
            description = e.description,
            device = e.device,
            frames = e.frames,
            tags = (parseTags(e.tagsText) + "${e.device.side}x${e.device.side}").distinct(),
            category = "Арт",
            isLocalDraft = true
        )
        publishDesignToGitHub(design)
    }

    fun blockAuthor(author: String) {
        _uiState.update { s ->
            s.copy(
                blockedAuthors = s.blockedAuthors + author,
                detailDesignId = null,
                toastMessage = "Автор $author скрыт"
            )
        }
        persist()
    }

    fun unblockAuthor(author: String) {
        _uiState.update { s -> s.copy(blockedAuthors = s.blockedAuthors - author) }
        persist()
    }

    // --- Navigation & Filters ---
    fun selectTab(tab: MainTab) = _uiState.update { it.copy(activeTab = tab) }
    fun selectMatrixSubTab(index: Int) = _uiState.update { it.copy(matrixSubTab = index) }
    fun selectCreateSubTab(index: Int) = _uiState.update { it.copy(createSubTab = index) }
    fun setSearchQuery(q: String) = _uiState.update { it.copy(searchQuery = q) }
    fun setSearchScope(scope: Int) = _uiState.update { it.copy(searchScope = scope) }
    fun setSelectedCategory(cat: String) = _uiState.update { it.copy(selectedCategory = cat) }
    fun setDeviceFilter(device: GlyphDevice?) = _uiState.update { it.copy(deviceFilter = device) }
    fun openDetail(designId: String?) = _uiState.update { it.copy(detailDesignId = designId) }
    fun clearToast() = _uiState.update { it.copy(toastMessage = null) }
    fun showToast(msg: String) = _uiState.update { it.copy(toastMessage = msg) }

    fun toggleLike(designId: String) {
        _uiState.update { s ->
            val likes = if (designId in s.likedIds) s.likedIds - designId else s.likedIds + designId
            s.copy(likedIds = likes)
        }
        persist()
    }

    fun toggleBookmark(designId: String) {
        _uiState.update { s ->
            val bm = if (designId in s.bookmarkedIds) s.bookmarkedIds - designId else s.bookmarkedIds + designId
            s.copy(
                bookmarkedIds = bm,
                toastMessage = if (designId in bm) "Сохранено в закладки" else "Удалено из закладок"
            )
        }
        persist()
    }

    fun pinDesignToSlot(slotId: String, designId: String) {
        _uiState.update { s ->
            val updated = s.slots.map { slot ->
                if (slot.id == slotId) slot.copy(designId = designId) else slot
            }
            s.copy(slots = updated, toastMessage = "Дизайн закреплён в ${updated.firstOrNull { it.id == slotId }?.name ?: "фрейме"}")
        }
        persist()
    }

    fun updateSlot(slotId: String, transform: (ToySlot) -> ToySlot) {
        _uiState.update { s -> s.copy(slots = s.slots.map { if (it.id == slotId) transform(it) else it }) }
        persist()
    }

    fun updateAlertDesign(id: String, designId: String) {
        _uiState.update { s ->
            s.copy(
                alertRules = s.alertRules.map {
                    if (it.id == id) it.copy(designId = designId, generativeRecipeQuery = null, playGenerativeAudio = false) else it
                }
            )
        }
        persist()
    }

    fun updateAlertGenerative(id: String, recipeQuery: String?, playAudio: Boolean) {
        _uiState.update { s ->
            s.copy(
                alertRules = s.alertRules.map {
                    if (it.id == id) it.copy(generativeRecipeQuery = recipeQuery, playGenerativeAudio = playAudio) else it
                },
                toastMessage = if (recipeQuery != null) "Генеративный рецепт привязан к алерту" else "Рецепт отвязан"
            )
        }
        persist()
    }

    fun toggleAlertRule(id: String) {
        _uiState.update { s -> s.copy(alertRules = s.alertRules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }) }
        persist()
    }

    fun addAlertRule(name: String, pkg: String, keyword: String, mode: AlertMode, designId: String) {
        val rule = AlertRule("al-${UUID.randomUUID().toString().take(6)}", name.ifBlank { "Новое правило" }, pkg.ifBlank { "*" }, keyword, mode, designId, _uiState.value.alertRules.size + 1)
        _uiState.update { it.copy(alertRules = it.alertRules + rule, toastMessage = "Правило оповещений добавлено") }
        persist()
    }

    fun deleteAlertRule(id: String) {
        _uiState.update { s -> s.copy(alertRules = s.alertRules.filterNot { it.id == id }) }
        persist()
    }

    fun toggleTrigger(id: String) {
        _uiState.update { s -> s.copy(triggerRules = s.triggerRules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }) }
        persist()
    }

    fun setTriggerDesign(id: String, designId: String) {
        _uiState.update { s ->
            s.copy(
                triggerRules = s.triggerRules.map {
                    if (it.id == id) it.copy(designId = designId, generativeRecipeQuery = null, playGenerativeAudio = false) else it
                }
            )
        }
        persist()
    }

    fun setTriggerGenerative(id: String, recipeQuery: String?, playAudio: Boolean) {
        _uiState.update { s ->
            s.copy(
                triggerRules = s.triggerRules.map {
                    if (it.id == id) it.copy(generativeRecipeQuery = recipeQuery, playGenerativeAudio = playAudio) else it
                },
                toastMessage = if (recipeQuery != null) "Генеративный рецепт привязан к триггеру" else "Рецепт отвязан"
            )
        }
        persist()
    }

    fun saveDraftDesign(design: GlyphDesign) {
        _uiState.update { s ->
            val others = s.drafts.filterNot { it.id == design.id }
            s.copy(drafts = listOf(design) + others, toastMessage = "Сохранено в «Дизайны»: ${design.title}")
        }
        persist()
    }

    fun addCustomTrigger(name: String, condition: String, action: String, designId: String) {
        val rule = CustomTriggerRule("ctr-${UUID.randomUUID().toString().take(6)}", name.ifBlank { "Свой триггер" }, condition.ifBlank { "Когда экран выключен" }, action.ifBlank { "Показать дизайн" }, designId)
        _uiState.update { it.copy(customTriggers = it.customTriggers + rule, toastMessage = "Триггер создан") }
        persist()
    }

    fun toggleCustomTrigger(id: String) {
        _uiState.update { s -> s.copy(customTriggers = s.customTriggers.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }) }
        persist()
    }

    fun setBeatTheme(theme: BeatTheme) = _uiState.update { it.copy(activeBeatTheme = theme) }
    fun toggleBeatPlaying() = _uiState.update { it.copy(beatPlaying = !it.beatPlaying) }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _uiState.update { s ->
            val next = transform(s.settings)
            s.copy(settings = next, deviceFilter = if (next.filterOnlyMyDevice) next.targetDevice else null)
        }
        persist()
    }

    // --- Packs ---
    fun createLocalPack(title: String, description: String, initialDesignIds: List<String> = emptyList()) {
        val pack = GlyphPack("pack-${UUID.randomUUID().toString().take(8)}", title.ifBlank { "Новый пак" }, "@local", description, initialDesignIds.take(30), true)
        _uiState.update { it.copy(localPacks = listOf(pack) + it.localPacks, toastMessage = "Пак создан") }
        persist()
    }

    fun addDesignToPack(packId: String, designId: String) {
        _uiState.update { s ->
            val next = s.localPacks.map { p ->
                if (p.id == packId && designId !in p.designIds && p.designIds.size < 30) p.copy(designIds = p.designIds + designId) else p
            }
            s.copy(localPacks = next, toastMessage = "Добавлено в пак")
        }
        persist()
    }

    fun deleteLocalPack(packId: String) {
        _uiState.update { s -> s.copy(localPacks = s.localPacks.filterNot { it.id == packId }) }
        persist()
    }

    // --- Editor ---
    fun openInEditor(design: GlyphDesign, asRemix: Boolean = false) {
        _uiState.update {
            it.copy(
                activeTab = MainTab.CREATE,
                createSubTab = 0,
                detailDesignId = null,
                editor = EditorState(
                    editingDesignId = if (asRemix || !design.isLocalDraft) null else design.id,
                    title = if (asRemix) "${design.title} (ремикс)" else design.title,
                    description = design.description,
                    tagsText = design.tags.joinToString(", ") { "#$it" },
                    device = design.device,
                    frames = design.frames.map { f -> f.copy(p = f.p.toList()) },
                    currentFrameIndex = 0
                )
            )
        }
    }

    fun updateEditorTitle(title: String) = _uiState.update { it.copy(editor = it.editor.copy(title = title)) }
    fun updateEditorTags(tags: String) = _uiState.update { it.copy(editor = it.editor.copy(tagsText = tags)) }
    fun toggleEditorTag(tag: String) {
        _uiState.update { s ->
            val current = parseTags(s.editor.tagsText).toMutableList()
            val clean = tag.removePrefix("#").trim()
            if (current.any { it.equals(clean, ignoreCase = true) }) current.removeAll { it.equals(clean, ignoreCase = true) }
            else current.add(clean)
            s.copy(editor = s.editor.copy(tagsText = current.joinToString(", ") { "#$it" }))
        }
    }
    private fun parseTags(raw: String): List<String> =
        raw.split(",", " ", ";").map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.distinct().take(8)
    fun setEditorTool(tool: EditorTool) = _uiState.update { it.copy(editor = it.editor.copy(tool = tool)) }
    fun setEditorBrightness(value: Int) = _uiState.update { it.copy(editor = it.editor.copy(brushBrightness = value.coerceIn(10, 255))) }
    fun toggleEditorMirror() = _uiState.update { it.copy(editor = it.editor.copy(mirrorX = !it.editor.mirrorX)) }
    fun toggleEditorOnionSkin() = _uiState.update { it.copy(editor = it.editor.copy(onionSkin = !it.editor.onionSkin)) }
    fun toggleEditorPlaying() = _uiState.update { it.copy(editor = it.editor.copy(isPlaying = !it.editor.isPlaying)) }

    fun switchEditorDevice(newDevice: GlyphDevice) {
        _uiState.update { s ->
            val e = s.editor
            if (e.device == newDevice) return@update s
            val converted = e.frames.map { GlyphMatrixMask.resample(it, e.device, newDevice) }
            s.copy(editor = e.copy(device = newDevice, frames = converted, undoStack = (e.undoStack + listOf(e.frames)).takeLast(25), redoStack = emptyList()))
        }
    }

    fun paintCell(x: Int, y: Int, pushUndo: Boolean = false) {
        _uiState.update { s ->
            val e = s.editor
            val idx = GlyphMatrixMask.ledIndex(e.device, x, y)
            if (idx < 0) return@update s
            val curFrame = e.activeFrame
            val updatedFrame = when (e.tool) {
                EditorTool.FILL -> GlyphMatrixMask.floodFill(e.device, curFrame, x, y, e.brushBrightness)
                EditorTool.TAP, EditorTool.ERASER, EditorTool.BRUSH -> {
                    val value = when (e.tool) {
                        EditorTool.ERASER -> 0
                        EditorTool.BRUSH -> e.brushBrightness
                        EditorTool.TAP -> if (curFrame.p[idx] > 0) 0 else e.brushBrightness
                        EditorTool.FILL -> e.brushBrightness
                    }
                    val pixels = curFrame.p.toMutableList()
                    pixels[idx] = value
                    if (e.mirrorX) {
                        val mx = e.device.side - 1 - x
                        val midx = GlyphMatrixMask.ledIndex(e.device, mx, y)
                        if (midx >= 0) pixels[midx] = value
                    }
                    curFrame.copy(p = pixels)
                }
            }
            if (updatedFrame == curFrame) return@update s
            val nextFrames = e.frames.toMutableList().also { it[e.currentFrameIndex] = updatedFrame }
            val undo = if (pushUndo) (e.undoStack + listOf(e.frames)).takeLast(25) else e.undoStack
            s.copy(editor = e.copy(frames = nextFrames, undoStack = undo, redoStack = if (pushUndo) emptyList() else e.redoStack))
        }
    }

    fun commitUndoSnapshot() {
        _uiState.update { s ->
            val e = s.editor
            s.copy(editor = e.copy(undoStack = (e.undoStack + listOf(e.frames)).takeLast(25), redoStack = emptyList()))
        }
    }

    fun undoEditor() {
        _uiState.update { s ->
            val e = s.editor
            val prev = e.undoStack.lastOrNull() ?: return@update s
            s.copy(editor = e.copy(frames = prev, currentFrameIndex = e.currentFrameIndex.coerceIn(0, prev.lastIndex), undoStack = e.undoStack.dropLast(1), redoStack = (e.redoStack + listOf(e.frames)).takeLast(25)))
        }
    }

    fun redoEditor() {
        _uiState.update { s ->
            val e = s.editor
            val next = e.redoStack.lastOrNull() ?: return@update s
            s.copy(editor = e.copy(frames = next, currentFrameIndex = e.currentFrameIndex.coerceIn(0, next.lastIndex), redoStack = e.redoStack.dropLast(1), undoStack = (e.undoStack + listOf(e.frames)).takeLast(25)))
        }
    }

    fun clearActiveFrame() {
        _uiState.update { s ->
            val e = s.editor
            val next = e.frames.toMutableList()
            next[e.currentFrameIndex] = GlyphMatrixMask.blankFrame(e.device, e.activeFrame.d)
            s.copy(editor = e.copy(frames = next, undoStack = (e.undoStack + listOf(e.frames)).takeLast(25), redoStack = emptyList()))
        }
    }

    fun addFrame(duplicate: Boolean = false) {
        _uiState.update { s ->
            val e = s.editor
            if (e.frames.size >= 40) return@update s.copy(toastMessage = "Максимум 40 кадров")
            val newFrame = if (duplicate) e.activeFrame.copy(p = e.activeFrame.p.toList()) else GlyphMatrixMask.blankFrame(e.device, e.activeFrame.d)
            val insertAt = e.currentFrameIndex + 1
            val next = e.frames.toMutableList().also { it.add(insertAt, newFrame) }
            s.copy(editor = e.copy(frames = next, currentFrameIndex = insertAt, undoStack = (e.undoStack + listOf(e.frames)).takeLast(25)))
        }
    }

    fun deleteActiveFrame() {
        _uiState.update { s ->
            val e = s.editor
            if (e.frames.size <= 1) return@update s
            val next = e.frames.toMutableList().also { it.removeAt(e.currentFrameIndex) }
            val idx = e.currentFrameIndex.coerceIn(0, next.lastIndex)
            s.copy(editor = e.copy(frames = next, currentFrameIndex = idx, undoStack = (e.undoStack + listOf(e.frames)).takeLast(25)))
        }
    }

    fun selectEditorFrame(index: Int) {
        _uiState.update { s -> s.copy(editor = s.editor.copy(currentFrameIndex = index.coerceIn(0, s.editor.frames.lastIndex))) }
    }

    fun setActiveFrameDuration(ms: Int) {
        _uiState.update { s ->
            val e = s.editor
            val next = e.frames.toMutableList()
            next[e.currentFrameIndex] = next[e.currentFrameIndex].copy(d = ms.coerceIn(20, 10000))
            s.copy(editor = e.copy(frames = next))
        }
    }

    fun applyTextToEditor(text: String) {
        _uiState.update { s ->
            val e = s.editor
            val generated = GlyphMatrixMask.generateTextScrollFrames(e.device, text)
            s.copy(editor = e.copy(frames = generated, currentFrameIndex = 0, undoStack = (e.undoStack + listOf(e.frames)).takeLast(25), redoStack = emptyList()), toastMessage = "Сгенерировано кадров: ${generated.size}")
        }
    }

    fun saveEditorDraft() {
        _uiState.update { s ->
            val e = s.editor
            val id = e.editingDesignId ?: "draft-${UUID.randomUUID().toString().take(8)}"
            val saved = GlyphDesign(id, e.title.ifBlank { "Без названия" }, "@local", e.description.ifBlank { "Создано в редакторе Glyph Gallery" }, e.device, e.frames, (parseTags(e.tagsText) + "${e.device.side}x${e.device.side}").distinct(), "Арт", isLocalDraft = true, createdAtMs = System.currentTimeMillis())
            val others = s.drafts.filterNot { it.id == id }
            s.copy(drafts = listOf(saved) + others, editor = e.copy(editingDesignId = id), toastMessage = "Сохранено в «Дизайны»")
        }
        persist()
    }

    fun deleteDraft(id: String) {
        _uiState.update { s ->
            s.copy(
                drafts = s.drafts.filterNot { it.id == id },
                bookmarkedIds = s.bookmarkedIds - id,
                likedIds = s.likedIds - id,
                detailDesignId = if (s.detailDesignId == id) null else s.detailDesignId,
                editor = if (s.editor.editingDesignId == id) s.editor.copy(editingDesignId = null) else s.editor,
                toastMessage = "Черновик удалён"
            )
        }
        persist()
    }

    fun deletePublishedDesign(design: GlyphDesign) {
        val token = tokenStore.getToken()
        val user = _uiState.value.githubAuth.user
        if (token.isNullOrBlank() || user == null) {
            _uiState.update { it.copy(activeTab = MainTab.PROFILE, toastMessage = "Сначала войдите через GitHub") }
            return
        }
        if (!design.author.equals("@${user.login}", ignoreCase = true)) {
            showToast("Можно удалять только свои опубликованные работы")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            githubApi.deleteDesign(token, user.login, design)
                .onSuccess {
                    val remaining = repository.removeById(design.id)
                    _uiState.update { s ->
                        s.copy(
                            isDeleting = false,
                            catalog = remaining,
                            bookmarkedIds = s.bookmarkedIds - design.id,
                            likedIds = s.likedIds - design.id,
                            detailDesignId = if (s.detailDesignId == design.id) null else s.detailDesignId,
                            githubRateLimit = githubApi.lastRateLimit,
                            toastMessage = "Удалено из ${user.login}/${GitHubLibrarySpec.REPO_NAME}"
                        )
                    }
                    persist()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isDeleting = false,
                            githubRateLimit = githubApi.lastRateLimit,
                            toastMessage = err.message ?: "Не удалось удалить работу"
                        )
                    }
                }
        }
    }

    fun deleteDesign(design: GlyphDesign) {
        if (design.isLocalDraft) deleteDraft(design.id)
        else deletePublishedDesign(design)
    }

    fun importMedia(uri: Uri) {
        if (_uiState.value.isImportingMedia) return
        val device = _uiState.value.editor.device
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingMedia = true) }
            MediaGlyphConverter.importMedia(getApplication(), uri, device)
                .onSuccess { media ->
                    _uiState.update { s ->
                        val e = s.editor
                        val nextTitle = if (e.title.isBlank() || e.title == "Новый дизайн") {
                            media.title
                        } else {
                            e.title
                        }
                        s.copy(
                            isImportingMedia = false,
                            activeTab = MainTab.CREATE,
                            createSubTab = 0,
                            editor = e.copy(
                                title = nextTitle,
                                frames = media.frames,
                                currentFrameIndex = 0,
                                isPlaying = media.frames.size > 1,
                                undoStack = (e.undoStack + listOf(e.frames)).takeLast(25),
                                redoStack = emptyList()
                            ),
                            toastMessage = "Импортировано (${media.sourceType}): ${media.frames.size} кадр."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isImportingMedia = false,
                            toastMessage = "Ошибка импорта медиа: ${err.message ?: "неподдерживаемый файл"}"
                        )
                    }
                }
        }
    }

    fun exportDesignJson(design: GlyphDesign): String = store.exportOpenJson(design)

    fun exportEditorJson(): String {
        val e = _uiState.value.editor
        return store.exportOpenJson(GlyphDesign(e.editingDesignId ?: "export", e.title, "@local", e.description, e.device, e.frames))
    }

    fun importJson(raw: String) {
        store.importOpenJson(raw)
            .onSuccess { design ->
                _uiState.update { s -> s.copy(drafts = listOf(design) + s.drafts, activeTab = MainTab.CREATE, createSubTab = 1, toastMessage = "Импортировано: ${design.title} (${design.device.shortName})") }
                persist()
            }
            .onFailure { err -> showToast("Ошибка импорта: ${err.message ?: "неверный JSON"}") }
    }

    fun addSlot() {
        _uiState.update { s ->
            val nextNum = s.slots.size + 1
            val defaultDesignId = s.catalog.firstOrNull()?.id ?: s.drafts.firstOrNull()?.id ?: ""
            val newSlot = ToySlot(
                id = "slot-$nextNum-${java.util.UUID.randomUUID().toString().take(4)}",
                name = "Слот $nextNum",
                designId = defaultDesignId
            )
            val updated = s.slots + newSlot
            app.altsquad.glyphgallery.hardware.GlyphToySlotsController.syncEnabledSlots(getApplication(), updated.size)
            s.copy(slots = updated, toastMessage = "Добавлен слот $nextNum (до 12 в системе, в приложении без лимита)")
        }
        persist()
    }

    fun resetSlotParams(slotId: String) {
        updateSlot(slotId) {
            it.copy(speed = 1f, direction = app.altsquad.glyphgallery.model.PlaybackDirection.FORWARD, effects = app.altsquad.glyphgallery.model.EffectsConfig())
        }
        showToast("Параметры слота сброшены")
    }

    fun starAuthor(authorHandle: String, starred: Boolean) {
        val owner = authorHandle.removePrefix("@").trim()
        if (owner.isBlank()) return
        val token = tokenStore.getToken()
        if (token.isNullOrBlank()) {
            showToast("Войдите через GitHub, чтобы ставить звёзды авторам")
            return
        }
        viewModelScope.launch {
            githubApi.setRepoStarred(token, owner, starred)
                .onSuccess {
                    _uiState.update { s ->
                        val key = "@$owner".lowercase()
                        val next = if (starred) s.starredAuthors + key else s.starredAuthors - key
                        s.copy(starredAuthors = next)
                    }
                    showToast(if (starred) "Звезда поставлена @$owner" else "Звезда снята с @$owner")
                    refreshGitHubLibrary()
                }
                .onFailure { err ->
                    showToast("Ошибка: ${err.message ?: "не удалось обновить звезду"}")
                }
        }
    }

    fun openAuthor(author: String?) = _uiState.update { it.copy(selectedAuthor = author, detailDesignId = null) }

    fun starsForAuthor(author: String): Int {
        val owner = author.removePrefix("@").lowercase()
        return _uiState.value.githubRepos.firstOrNull { it.owner.equals(owner, ignoreCase = true) }?.stars ?: 0
    }
}
