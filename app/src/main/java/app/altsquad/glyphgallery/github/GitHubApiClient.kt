package app.altsquad.glyphgallery.github

import android.util.Base64
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMeta
import app.altsquad.glyphgallery.model.OpenGlyphJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

sealed class SearchResult<out T> {
    data class Ok<T>(val value: T, val etag: String?) : SearchResult<T>()
    data object NotModified : SearchResult<Nothing>()
    data class Err(val message: String, val code: Int = -1) : SearchResult<Nothing>()
}

class GitHubApiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(18, TimeUnit.SECONDS)
        .build()

    @Volatile
    var lastRateLimit: GitHubRateLimit = GitHubRateLimit()
        private set

    private fun updateRateLimit(headers: okhttp3.Headers) {
        val rem = headers["X-RateLimit-Remaining"]?.toIntOrNull() ?: return
        val lim = headers["X-RateLimit-Limit"]?.toIntOrNull() ?: -1
        val rst = headers["X-RateLimit-Reset"]?.toLongOrNull() ?: 0L
        lastRateLimit = GitHubRateLimit(remaining = rem, limit = lim, resetEpochSec = rst)
    }

    private fun apiRequest(url: String, token: String?, etag: String? = null): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "GlyphGallery-Android")
            .apply {
                if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
                if (!etag.isNullOrBlank()) header("If-None-Match", etag)
            }
    }

    // --- 1. GitHub Device Flow OAuth (no client_secret embedded in APK) ---
    suspend fun startDeviceFlow(clientId: String): Result<DeviceCodeResponse> = withContext(Dispatchers.IO) {
        runCatching {
            require(clientId.isNotBlank()) { "Укажите Client ID вашего GitHub OAuth App в настройках" }
            val body = FormBody.Builder()
                .add("client_id", clientId)
                .add("scope", "public_repo")
                .build()
            val req = Request.Builder()
                .url("https://github.com/login/device/code")
                .header("Accept", "application/json")
                .header("User-Agent", "GlyphGallery-Android")
                .post(body)
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Ошибка GitHub (${resp.code}): проверьте Client ID и включён ли Device Flow" }
                json.decodeFromString<DeviceCodeResponse>(raw)
            }
        }
    }

    suspend fun pollDeviceToken(clientId: String, deviceCode: String): Result<DeviceTokenResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("device_code", deviceCode)
                    .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                    .build()
                val req = Request.Builder()
                    .url("https://github.com/login/oauth/access_token")
                    .header("Accept", "application/json")
                    .header("User-Agent", "GlyphGallery-Android")
                    .post(body)
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    check(resp.isSuccessful) { "HTTP ${resp.code}" }
                    json.decodeFromString<DeviceTokenResponse>(raw)
                }
            }
        }

    suspend fun fetchCurrentUser(token: String): Result<GitHubUser> = withContext(Dispatchers.IO) {
        runCatching {
            val req = apiRequest("https://api.github.com/user", token).get().build()
            http.newCall(req).execute().use { resp ->
                updateRateLimit(resp.headers)
                val raw = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Не удалось проверить токен (HTTP ${resp.code})" }
                json.decodeFromString<GitHubUser>(raw)
            }
        }
    }

    // --- 2. Discovery & Safe Validation (ETag-cached) ---
    suspend fun searchLibraryRepos(
        token: String?,
        etag: String?
    ): SearchResult<List<GitHubRepoSummary>> = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/search/repositories" +
            "?q=${GitHubLibrarySpec.REPO_NAME}+in:name+topic:${GitHubLibrarySpec.REPO_TOPIC}" +
            "&sort=stars&order=desc&per_page=20"
        runCatching {
            val req = apiRequest(url, token, etag).get().build()
            http.newCall(req).execute().use { resp ->
                updateRateLimit(resp.headers)
                if (resp.code == 304) return@withContext SearchResult.NotModified
                if (!resp.isSuccessful) {
                    val msg = if (resp.code == 403 || resp.code == 429) {
                        "Достигнут лимит запросов GitHub API"
                    } else {
                        "Ошибка поиска GitHub (HTTP ${resp.code})"
                    }
                    return@withContext SearchResult.Err(msg, resp.code)
                }
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val items = root["items"]?.jsonArray.orEmpty()
                val repos = items.mapNotNull { el ->
                    val o = el.jsonObject
                    val name = o["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    if (name != GitHubLibrarySpec.REPO_NAME) return@mapNotNull null
                    val owner = o["owner"]?.jsonObject?.get("login")?.jsonPrimitive?.content ?: return@mapNotNull null
                    GitHubRepoSummary(
                        owner = owner,
                        name = name,
                        defaultBranch = o["default_branch"]?.jsonPrimitive?.content ?: "main",
                        htmlUrl = o["html_url"]?.jsonPrimitive?.content.orEmpty(),
                        stars = o["stargazers_count"]?.jsonPrimitive?.intOrNull ?: 0,
                        description = o["description"]?.jsonPrimitive?.content.orEmpty()
                    )
                }
                SearchResult.Ok(repos, resp.header("ETag"))
            }
        }.getOrElse { SearchResult.Err(it.message ?: "Ошибка сети") }
    }

    suspend fun fetchDesignsFromRepo(
        repo: GitHubRepoSummary,
        token: String?,
        existingEtags: Map<String, String>,
        previousDesigns: List<GlyphDesign> = emptyList(),
        forceRefresh: Boolean = false
    ): Pair<List<GlyphDesign>, Map<String, String>> = withContext(Dispatchers.IO) {
        val nextEtags = existingEtags.toMutableMap()
        val cb = if (forceRefresh) "?t=${System.currentTimeMillis()}" else ""
        val manifestUrl = "https://raw.githubusercontent.com/${repo.owner}/${repo.name}/${repo.defaultBranch}/${GitHubLibrarySpec.MANIFEST_FILE}$cb"
        val manifestRaw = fetchRawText(
            url = manifestUrl,
            token = token,
            etag = if (forceRefresh) null else existingEtags[manifestUrl],
            outEtags = nextEtags
        )
        if (manifestRaw == null) {
            // Keep previously cached designs for this author on 304/transient failure instead of wiping them
            val kept = previousDesigns.filter { it.author.equals("@${repo.owner}", ignoreCase = true) }
            return@withContext kept to nextEtags
        }
        val manifest = runCatching { json.decodeFromString<LibraryManifest>(manifestRaw) }.getOrNull()
            ?: return@withContext previousDesigns.filter { it.author.equals("@${repo.owner}", ignoreCase = true) } to nextEtags

        val prevById = previousDesigns.associateBy { it.id }
        val designs = ArrayList<GlyphDesign>()
        manifest.items.take(GitHubLibrarySpec.MAX_FILES_PER_REPO).forEach { entry ->
            if (!GitHubLibrarySpec.isSafeGlyphPath(entry.path)) return@forEach
            val glyphUrl = "https://raw.githubusercontent.com/${repo.owner}/${repo.name}/${repo.defaultBranch}/${entry.path}$cb"
            val raw = fetchRawText(
                url = glyphUrl,
                token = token,
                etag = if (forceRefresh) null else existingEtags[glyphUrl],
                outEtags = nextEtags
            )
            if (raw != null) {
                validateOpenGlyph(raw, repo.owner, entry, repo.stars)?.let { designs.add(it) }
            } else {
                prevById["gh:${repo.owner}:${entry.id}"]?.let { designs.add(it) }
            }
        }
        designs to nextEtags
    }

    private fun fetchRawText(
        url: String,
        token: String?,
        etag: String?,
        outEtags: MutableMap<String, String>
    ): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "GlyphGallery-Android")
                .apply {
                    if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
                    if (!etag.isNullOrBlank()) header("If-None-Match", etag)
                }
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.code == 304 || !resp.isSuccessful) return@use null
                val len = resp.body?.contentLength() ?: 0L
                if (len > GitHubLibrarySpec.MAX_JSON_BYTES) return@use null
                val text = resp.body?.string().orEmpty()
                if (text.toByteArray(Charsets.UTF_8).size > GitHubLibrarySpec.MAX_JSON_BYTES) return@use null
                resp.header("ETag")?.let { outEtags[url] = it }
                text
            }
        }.getOrNull()
    }

    private fun validateOpenGlyph(
        raw: String,
        owner: String,
        entry: LibraryEntry,
        stars: Int
    ): GlyphDesign? = runCatching {
        val parsed = json.decodeFromString<OpenGlyphJson>(raw)
        val device = GlyphDevice.fromJsonVersion(parsed.v) ?: return null
        if (parsed.frames.isEmpty() || parsed.frames.size > GitHubLibrarySpec.MAX_FRAMES) return null
        val safeFrames = parsed.frames.map { frame ->
            if (frame.p.size != device.ledCount) return null
            GlyphFrameData(
                p = frame.p.map { it.coerceIn(0, 255) },
                d = frame.d.coerceIn(16, 10000)
            )
        }
        val meta = parsed.meta ?: GlyphMeta()
        val safeTitle = (meta.title.ifBlank { entry.title }).take(60)
        GlyphDesign(
            id = "gh:$owner:${entry.id}",
            title = safeTitle,
            author = "@$owner",
            description = meta.description.take(280),
            device = device,
            frames = safeFrames,
            tags = (meta.tags + listOf("GitHub")).distinct().take(6),
            category = meta.category.ifBlank { entry.category }.take(24),
            likes = stars,
            isLocalDraft = false,
            remixedFrom = meta.remixedFrom,
            createdAtMs = entry.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
    }.getOrNull()

    // --- 3. Auto-create repo & publish design via GitHub Contents API ---
    suspend fun ensureLibraryRepo(token: String, login: String): Result<GitHubRepoSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val repoUrl = "https://api.github.com/repos/$login/${GitHubLibrarySpec.REPO_NAME}"
                val existing = http.newCall(apiRequest(repoUrl, token).get().build()).execute().use { resp ->
                    updateRateLimit(resp.headers)
                    if (resp.isSuccessful) {
                        val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        GitHubRepoSummary(
                            owner = login,
                            name = GitHubLibrarySpec.REPO_NAME,
                            defaultBranch = o["default_branch"]?.jsonPrimitive?.content ?: "main",
                            htmlUrl = o["html_url"]?.jsonPrimitive?.content.orEmpty(),
                            stars = o["stargazers_count"]?.jsonPrimitive?.intOrNull ?: 0
                        )
                    } else null
                }

                val repo = if (existing != null) {
                    existing
                } else {
                    val createPayload = buildJsonObject {
                        put("name", GitHubLibrarySpec.REPO_NAME)
                        put("description", "Public Glyph Gallery library for Nothing Phone (3) and Phone (4a) Pro")
                        put("private", false)
                        put("auto_init", true)
                    }.toString().toRequestBody(JSON_MEDIA)

                    http.newCall(apiRequest("https://api.github.com/user/repos", token).post(createPayload).build())
                        .execute().use { resp ->
                            updateRateLimit(resp.headers)
                            val raw = resp.body?.string().orEmpty()
                            check(resp.isSuccessful) { "Не удалось создать репозиторий (HTTP ${resp.code})" }
                            val o = json.parseToJsonElement(raw).jsonObject
                            GitHubRepoSummary(
                                owner = login,
                                name = GitHubLibrarySpec.REPO_NAME,
                                defaultBranch = o["default_branch"]?.jsonPrimitive?.content ?: "main",
                                htmlUrl = o["html_url"]?.jsonPrimitive?.content.orEmpty()
                            )
                        }
                }

                // Ensure discoverability topic is set automatically
                val topicsBody = buildJsonObject {
                    put("names", buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive(GitHubLibrarySpec.REPO_TOPIC))
                    })
                }.toString().toRequestBody(JSON_MEDIA)
                http.newCall(apiRequest("$repoUrl/topics", token).put(topicsBody).build()).execute().close()

                repo
            }
        }

    suspend fun publishDesign(
        token: String,
        login: String,
        design: GlyphDesign
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val repo = ensureLibraryRepo(token, login).getOrThrow()
            val slug = GitHubLibrarySpec.toSafeSlug(design.title, design.id)
            val path = "${GitHubLibrarySpec.GLYPHS_DIR}/$slug.json"
            val openJson = OpenGlyphJson(
                v = design.device.jsonVersion,
                frames = design.frames.map { f ->
                    GlyphFrameData(p = f.p.map { it.coerceIn(0, 255) }, d = f.d.coerceIn(16, 10000))
                },
                meta = GlyphMeta(
                    title = design.title,
                    author = "@$login",
                    description = design.description,
                    url = repo.htmlUrl,
                    tags = design.tags,
                    category = design.category,
                    remixedFrom = design.remixedFrom
                )
            )
            val contentStr = json.encodeToString(openJson)
            putFileContent(
                token = token,
                login = login,
                repoName = repo.name,
                path = path,
                content = contentStr,
                message = "Publish glyph: ${design.title}"
            ).getOrThrow()

            // Update manifest.json atomically
            val (oldManifestRaw, manifestSha) = getFileContentWithSha(token, login, repo.name, GitHubLibrarySpec.MANIFEST_FILE)
            val oldManifest = oldManifestRaw?.let {
                runCatching { json.decodeFromString<LibraryManifest>(it) }.getOrNull()
            } ?: LibraryManifest(author = "@$login")

            val newEntry = LibraryEntry(
                id = slug,
                path = path,
                title = design.title,
                deviceVersion = design.device.jsonVersion,
                category = design.category,
                tags = design.tags,
                updatedAtMs = System.currentTimeMillis()
            )
            val mergedItems = (listOf(newEntry) + oldManifest.items.filterNot { it.id == slug })
                .take(GitHubLibrarySpec.MAX_FILES_PER_REPO)
            val updatedManifest = oldManifest.copy(
                schema = GitHubLibrarySpec.SCHEMA_VERSION,
                author = "@$login",
                updatedAtMs = System.currentTimeMillis(),
                items = mergedItems
            )
            putFileContent(
                token = token,
                login = login,
                repoName = repo.name,
                path = GitHubLibrarySpec.MANIFEST_FILE,
                content = json.encodeToString(updatedManifest),
                message = "Update manifest for $slug",
                existingSha = manifestSha
            ).getOrThrow()

            "${repo.htmlUrl}/blob/${repo.defaultBranch}/$path"
        }
    }

    suspend fun deleteDesign(
        token: String,
        login: String,
        design: GlyphDesign
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val repoName = GitHubLibrarySpec.REPO_NAME
            val prefix = "gh:"
            val slug = if (design.id.startsWith(prefix)) {
                val parts = design.id.split(":", limit = 3)
                if (parts.size == 3 && parts[2].isNotBlank()) parts[2]
                else GitHubLibrarySpec.toSafeSlug(design.title, design.id)
            } else {
                GitHubLibrarySpec.toSafeSlug(design.title, design.id)
            }
            require(GitHubLibrarySpec.isSafeSlug(slug)) { "Некорректный идентификатор дизайна: $slug" }

            val path = "${GitHubLibrarySpec.GLYPHS_DIR}/$slug.json"
            deleteFileContent(
                token = token,
                login = login,
                repoName = repoName,
                path = path,
                message = "Delete glyph: $slug"
            ).getOrThrow()

            // Remove deleted entry from manifest.json if present
            val (oldManifestRaw, manifestSha) = getFileContentWithSha(token, login, repoName, GitHubLibrarySpec.MANIFEST_FILE)
            if (oldManifestRaw != null && !manifestSha.isNullOrBlank()) {
                val oldManifest = runCatching { json.decodeFromString<LibraryManifest>(oldManifestRaw) }.getOrNull()
                if (oldManifest != null) {
                    val filtered = oldManifest.items.filterNot { it.id == slug || it.path == path }
                    if (filtered.size != oldManifest.items.size) {
                        val updatedManifest = oldManifest.copy(
                            schema = GitHubLibrarySpec.SCHEMA_VERSION,
                            author = "@$login",
                            updatedAtMs = System.currentTimeMillis(),
                            items = filtered
                        )
                        putFileContent(
                            token = token,
                            login = login,
                            repoName = repoName,
                            path = GitHubLibrarySpec.MANIFEST_FILE,
                            content = json.encodeToString(updatedManifest),
                            message = "Remove $slug from manifest",
                            existingSha = manifestSha
                        ).getOrThrow()
                    }
                }
            }
            slug
        }
    }

    private fun deleteFileContent(
        token: String,
        login: String,
        repoName: String,
        path: String,
        message: String,
        existingSha: String? = null
    ): Result<Unit> = runCatching {
        val sha = existingSha ?: getFileContentWithSha(token, login, repoName, path).second
        if (sha.isNullOrBlank()) return@runCatching
        val url = "https://api.github.com/repos/$login/$repoName/contents/$path"
        val payload = buildJsonObject {
            put("message", message)
            put("sha", sha)
        }.toString().toRequestBody(JSON_MEDIA)
        http.newCall(apiRequest(url, token).delete(payload).build()).execute().use { resp ->
            updateRateLimit(resp.headers)
            check(resp.isSuccessful || resp.code == 404) { "Не удалось удалить $path (HTTP ${resp.code})" }
        }
    }

    private fun getFileContentWithSha(
        token: String,
        login: String,
        repoName: String,
        path: String
    ): Pair<String?, String?> {
        val url = "https://api.github.com/repos/$login/$repoName/contents/$path"
        return runCatching {
            http.newCall(apiRequest(url, token).get().build()).execute().use { resp ->
                updateRateLimit(resp.headers)
                if (!resp.isSuccessful) return@use null to null
                val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val sha = o["sha"]?.jsonPrimitive?.content
                val b64 = o["content"]?.jsonPrimitive?.content?.replace("\n", "").orEmpty()
                val decoded = if (b64.isNotBlank()) String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8) else null
                decoded to sha
            }
        }.getOrElse { null to null }
    }

    private fun putFileContent(
        token: String,
        login: String,
        repoName: String,
        path: String,
        content: String,
        message: String,
        existingSha: String? = null
    ): Result<Unit> = runCatching {
        val sha = existingSha ?: getFileContentWithSha(token, login, repoName, path).second
        val url = "https://api.github.com/repos/$login/$repoName/contents/$path"
        val encoded = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("message", message)
            put("content", encoded)
            if (!sha.isNullOrBlank()) put("sha", sha)
        }.toString().toRequestBody(JSON_MEDIA)
        http.newCall(apiRequest(url, token).put(payload).build()).execute().use { resp ->
            updateRateLimit(resp.headers)
            check(resp.isSuccessful) { "Не удалось загрузить $path (HTTP ${resp.code})" }
        }
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    // --- Author Repo Star API (real public boost in recommendations) ---
    suspend fun isRepoStarred(token: String, owner: String, repo: String = GitHubLibrarySpec.REPO_NAME): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = apiRequest("https://api.github.com/user/starred/$owner/$repo", token).get().build()
                http.newCall(req).execute().use { resp ->
                    updateRateLimit(resp.headers)
                    resp.code == 204
                }
            }.getOrDefault(false)
        }

    suspend fun setRepoStarred(token: String, owner: String, starred: Boolean, repo: String = GitHubLibrarySpec.REPO_NAME): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://api.github.com/user/starred/$owner/$repo"
                val builder = apiRequest(url, token)
                val req = if (starred) {
                    builder.put("".toRequestBody(null)).build()
                } else {
                    builder.delete().build()
                }
                http.newCall(req).execute().use { resp ->
                    updateRateLimit(resp.headers)
                    check(resp.code == 204 || resp.isSuccessful) { "HTTP ${resp.code}" }
                    starred
                }
            }
        }
}
