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

    fun upsertPublished(design: GlyphDesign, owner: String): List<GlyphDesign> {
        val prev = loadCache()
        val starsByAuthor = prev.repos.associate { "@${it.owner}".lowercase() to it.stars }
        val merged = (listOf(design) + prev.designs.filterNot { it.id == design.id })
            .sortedByDescending { starsByAuthor[it.author.lowercase()] ?: 0 }
        saveCache(prev.copy(designs = merged, lastSyncMs = System.currentTimeMillis()))
        return merged
    }

    fun removeById(id: String): List<GlyphDesign> {
        val prev = loadCache()
        val starsByAuthor = prev.repos.associate { "@${it.owner}".lowercase() to it.stars }
        val slug = id.substringAfterLast(':', "")
        val nextEtags = if (slug.isNotBlank()) {
            prev.fileEtags.filterKeys { !it.contains("/glyphs/$slug.json") }
        } else {
            prev.fileEtags
        }
        val remaining = prev.designs
            .filterNot { it.id == id }
            .sortedByDescending { starsByAuthor[it.author.lowercase()] ?: 0 }
        saveCache(prev.copy(designs = remaining, fileEtags = nextEtags, lastSyncMs = System.currentTimeMillis()))
        return remaining
    }

    override suspend fun loadCatalog(): List<GlyphDesign> {
        val cache = loadCache()
        val starsByAuthor = cache.repos.associate { "@${it.owner}".lowercase() to it.stars }
        return cache.designs.sortedByDescending { starsByAuthor[it.author.lowercase()] ?: 0 }
    }

    override suspend fun loadPacks(): List<GlyphPack> = emptyList()
    override suspend fun loadStories(): List<GlyphStory> = emptyList()

    suspend fun syncFromGitHub(token: String?, forceRefresh: Boolean = true): Result<List<GlyphDesign>> {
        val prev = loadCache()
        val searchRes = api.searchLibraryRepos(token, if (forceRefresh) null else prev.searchEtag)
        val reposToFetch = when (searchRes) {
            is SearchResult.Ok -> searchRes.value
            is SearchResult.NotModified -> prev.repos
            is SearchResult.Err -> {
                if (prev.repos.isEmpty()) return Result.failure(IllegalStateException(searchRes.message))
                prev.repos
            }
        }
        val collected = ArrayList<GlyphDesign>()
        var fileEtags = if (forceRefresh) emptyMap() else prev.fileEtags
        for (repo in reposToFetch) {
            val (repoDesigns, nextEtags) = api.fetchDesignsFromRepo(
                repo = repo,
                token = token,
                existingEtags = fileEtags,
                previousDesigns = prev.designs,
                forceRefresh = forceRefresh
            )
            fileEtags = nextEtags
            collected.addAll(repoDesigns)
        }
        val fetchedOwners = reposToFetch.map { "@${it.owner}".lowercase() }.toSet()
        val keptFromOtherRepos = if (searchRes is SearchResult.Err) {
            prev.designs.filterNot { it.author.lowercase() in fetchedOwners }
        } else {
            emptyList()
        }
        val mergedRemote = (collected + keptFromOtherRepos).distinctBy { it.id }.take(500)
        val starsByAuthor = reposToFetch.associate { "@${it.owner}".lowercase() to it.stars }
        val sorted = mergedRemote.sortedByDescending { starsByAuthor[it.author.lowercase()] ?: 0 }
        saveCache(
            GitHubCatalogCache(
                searchEtag = if (searchRes is SearchResult.Ok) searchRes.etag else prev.searchEtag,
                fileEtags = fileEtags,
                repos = reposToFetch,
                designs = sorted,
                lastSyncMs = System.currentTimeMillis()
            )
        )
        return Result.success(sorted)
    }
}
