package app.altsquad.glyphgallery.data

import app.altsquad.glyphgallery.model.GlyphDesign
import app.altsquad.glyphgallery.model.GlyphPack
import app.altsquad.glyphgallery.model.GlyphStory

/**
 * Pluggable repository contract.
 * Currently backed by [OfflineGlyphRepository]; swap in a REST/GraphQL/Supabase
 * implementation later without changing ViewModel or UI screens.
 */
interface GlyphRepository {
    val backendName: String
    val isOnline: Boolean
    suspend fun loadCatalog(): List<GlyphDesign>
    suspend fun loadPacks(): List<GlyphPack>
    suspend fun loadStories(): List<GlyphStory>
}

class OfflineGlyphRepository : GlyphRepository {
    override val backendName: String = "Локальный каталог (офлайн)"
    override val isOnline: Boolean = false

    override suspend fun loadCatalog(): List<GlyphDesign> = SampleCatalog.designs
    override suspend fun loadPacks(): List<GlyphPack> = SampleCatalog.packs
    override suspend fun loadStories(): List<GlyphStory> = SampleCatalog.stories
}
