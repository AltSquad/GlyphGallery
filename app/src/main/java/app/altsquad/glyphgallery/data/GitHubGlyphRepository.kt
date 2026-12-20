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
 * Pure decentralized GitHub catalog repository.
 * No hardcoded sample glyphs are injected into Explore/Recommendations — everything comes
 * from public `glyph-gallery-library` repositories (including `AltSquad/glyph-gallery-library`).
 */
class GitHubGlyphRepository(
    context: Context,
    val api: GitHubApiClient
) : GlyphRepository {

    private val cacheFile = File(context.filesDir, "github_catalog_cache.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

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
        val starsByAuthor = cache.repos.associate { "@${it.owner}".lowercase() to it.stars }
        return cache.designs.sortedByDescending { starsByAuthor[it.author.lowercase()] ?: 0 }
    }

    override suspend fun loadPacks(): List<GlyphPack> = emptyList()
    override suspend fun loadStories(): List<GlyphStory> = emptyList()

    suspend fun syncFromGitHub(token: String?): Result<List<GlyphDesign>> {
        val prev = loadCache()
        return when (val res = api.searchLibraryRepos(token, prev.searchEtag)) {
            is SearchResult.NotModified -> {
                val starsByAuthor = prev.repos.associate { "@${it.owner}".lowercase() to it.stars }
                Result.success(prev.designs.sortedByDescending { starsByAuthor[it.author.lowercase()] ?: 0 })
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
                val mergedRemote = (collected + prev.designs).distinctBy { it.id }.take(500)
                val starsByAuthor = res.value.associate { "@${it.owner}".lowercase() to it.stars }
                val sorted = mergedRemote.sortedByDescending { starsByAuthor[it.author.lowercase()] ?: 0 }
                saveCache(
                    GitHubCatalogCache(
                        searchEtag = res.etag,
                        fileEtags = fileEtags,
                        repos = res.value,
                        designs = sorted,
                        lastSyncMs = System.currentTimeMillis()
                    )
                )
                Result.success(sorted)
            }
        }
    }
}
