package app.altsquad.glyphgallery.github

import app.altsquad.glyphgallery.model.GlyphDesign
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object GitHubLibrarySpec {
    const val REPO_NAME = "glyph-gallery-library"
    const val REPO_TOPIC = "glyph-gallery"
    const val MANIFEST_FILE = "manifest.json"
    const val GLYPHS_DIR = "glyphs"
    const val MAX_FILES_PER_REPO = 50
    const val MAX_JSON_BYTES = 2 * 1024 * 1024
    const val MAX_FRAMES = 60
    const val SCHEMA_VERSION = 1

    private val SLUG_REGEX = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")

    fun isSafeSlug(slug: String): Boolean = SLUG_REGEX.matches(slug)

    fun toSafeSlug(title: String, fallback: String = "design"): String {
        val raw = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
        return raw.ifBlank { fallback.lowercase().replace(Regex("[^a-z0-9]+"), "-").ifBlank { "design" } }
    }

    /** Only accepts normalized relative paths inside `glyphs/<slug>.json` without traversal. */
    fun isSafeGlyphPath(path: String): Boolean {
        if (path.contains("..") || path.startsWith("/") || path.contains("\\")) return false
        val prefix = "$GLYPHS_DIR/"
        if (!path.startsWith(prefix) || !path.endsWith(".json")) return false
        val slug = path.removePrefix(prefix).removeSuffix(".json")
        return isSafeSlug(slug)
    }
}

@Serializable
data class GitHubUser(
    val login: String,
    val id: Long = 0L,
    @SerialName("avatar_url") val avatarUrl: String = "",
    @SerialName("html_url") val htmlUrl: String = ""
)

@Serializable
data class DeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("expires_in") val expiresIn: Int = 900,
    val interval: Int = 5
)

@Serializable
data class DeviceTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val scope: String? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null
)

@Serializable
data class LibraryEntry(
    val id: String,
    val path: String,
    val title: String,
    val deviceVersion: Int = 1,
    val category: String = "Арт",
    val tags: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

@Serializable
data class LibraryManifest(
    val schema: Int = GitHubLibrarySpec.SCHEMA_VERSION,
    val author: String = "",
    val title: String = "Glyph Gallery Library",
    val description: String = "",
    val updatedAtMs: Long = System.currentTimeMillis(),
    val items: List<LibraryEntry> = emptyList()
)

@Serializable
data class GitHubRepoSummary(
    val owner: String,
    val name: String,
    @SerialName("default_branch") val defaultBranch: String = "main",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("stargazers_count") val stars: Int = 0,
    val description: String = ""
)

@Serializable
data class GitHubRateLimit(
    val remaining: Int = -1,
    val limit: Int = -1,
    val resetEpochSec: Long = 0L
)

@Serializable
data class GitHubCatalogCache(
    val searchEtag: String? = null,
    val fileEtags: Map<String, String> = emptyMap(),
    val repos: List<GitHubRepoSummary> = emptyList(),
    val designs: List<GlyphDesign> = emptyList(),
    val lastSyncMs: Long = 0L
)

data class GitHubAuthState(
    val isSignedIn: Boolean = false,
    val user: GitHubUser? = null,
    val authMethod: String = "", // "device_flow" or "fine_grained_pat"
    val libraryRepoUrl: String? = null,
    val activeDeviceCode: DeviceCodeResponse? = null,
    val isPollingDeviceFlow: Boolean = false
)
