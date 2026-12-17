package com.example.data.provider

import com.example.data.remote.SubsonicClient
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.SubsonicConfig
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.StreamingProvider

/**
 * Navidrome / OpenSubsonic provider implementing both MetadataProvider and StreamingProvider.
 */
class SubsonicProvider(
    private val client: SubsonicClient,
    private val configProvider: () -> SubsonicConfig
) : MetadataProvider, StreamingProvider {

    override val id: String = "subsonic"
    override val displayName: String = "OpenSubsonic / Navidrome"
    override val description: String = "Kendi Navidrome veya Subsonic müzik sunucunuzdan FLAC/MP3 akışı"

    override suspend fun searchTracks(query: String, limit: Int): List<Track> {
        val cfg = configProvider()
        if (!cfg.enabled || !cfg.isValid) return emptyList()
        return client.searchSongs(cfg, query, limit)
    }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> = emptyList()

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> {
        val cfg = configProvider()
        if (!cfg.enabled || !cfg.isValid) return emptyList()
        return client.getRandomSongs(cfg, limit)
    }

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> {
        return searchTracks(genreQuery, limit)
    }

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.SUBSONIC
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val cfg = configProvider()
        val rawId = track.id.removePrefix("subsonic_")
        val url = track.streamUrl ?: client.buildStreamUrl(cfg, rawId) ?: return null
        return ResolvedStream(
            url = url,
            qualityLabel = "Subsonic Hi-Fi",
            format = "stream",
            isPreviewOnly = false
        )
    }
}
