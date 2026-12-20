package app.altsquad.glyphgallery.data

import android.content.Context
import app.altsquad.glyphgallery.github.GitHubApiClient
import app.altsquad.glyphgallery.github.GitHubCatalogCache
import app.altsquad.glyphgallery.github.GitHubRepoSummary
import app.altsquad.glyphgallery.github.SearchResult
import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphPack
import app.altsquad.glyphgallery.model.GlyphStory
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Decentralized GitHub repository implementation of [GlyphRepository].
 * Uses `ETag` caching (`If-None-Match` -> 304) and merges verified community designs
 * with the built-in offline catalog.
 */
class GitHubGlyphRepository(
    context: Context,
    val api: GitHubApiClient
) : GlyphRepository {

    private val cacheFile = File(context.filesDir, "github_catalog_cache.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fallback = OfflineGlyphRepository()

    override val backendName: String = "GitHub (glyph-gallery-library)"
    override val isOnline: Boolean = true

    var cachedRepos: List<GitHubRepoSummary> = emptyList()
        private set

    fun loadCache(): GitHubCatalogCache {
        return runCatching {
            if (!cacheFile.exists()) return GitHubCatalogCache()
            json.decodeFromString<GitHubCatalogCache>(cacheFile.readText(Charsets.UTF_8))
                .also { cachedRepos = it.repos }
        }.getOrElse { GitHubCatalogCache() }
    }

    private fun saveCache(cache: GitHubCatalogCache) {
        cachedRepos = cache.repos
        runCatching {
            cacheFile.writeText(json.encodeToString(cache), Charsets.UTF_8)
        }
    }

    override suspend fun loadCatalog(): List<GlyphDesign> {
        val cache = loadCache()
        return (cache.designs + SampleCatalog.designs).distinctBy { it.id }
    }

    override suspend fun loadPacks(): List<GlyphPack> = fallback.loadPacks()
    override suspend fun loadStories(): List<GlyphStory> = fallback.loadStories()

    suspend fun syncFromGitHub(token: String?): Result<List<GlyphDesign>> {
        val prev = loadCache()
        return when (val res = api.searchLibraryRepos(token, prev.searchEtag)) {
            is SearchResult.NotModified -> {
                Result.success((prev.designs + SampleCatalog.designs).distinctBy { it.id })
            }
            is SearchResult.Err -> {
                Result.failure(IllegalStateException(res.message))
            }
            is SearchResult.Ok -> {
                val collected = ArrayList<GlyphDesign>()
                var fileEtags = prev.fileEtags
                for (repo in res.value) {
                    val (repoDesigns, nextEtags) = api.fetchDesignsFromRepo(repo, token, fileEtags)
                    fileEtags = nextEtags
                    collected.addAll(repoDesigns)
                }
                val mergedRemote = (collected + prev.designs).distinctBy { it.id }.take(200)
                saveCache(
                    GitHubCatalogCache(
                        searchEtag = res.etag,
                        fileEtags = fileEtags,
                        repos = res.value,
                        designs = mergedRemote,
                        lastSyncMs = System.currentTimeMillis()
                    )
                )
                Result.success((mergedRemote + SampleCatalog.designs).distinctBy { it.id })
            }
        }
    }
}
