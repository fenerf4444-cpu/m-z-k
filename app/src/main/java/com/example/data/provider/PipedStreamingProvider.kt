package com.example.data.provider

import com.example.data.remote.NewPipeExtractorEngine
import com.example.data.remote.PipedAudioClient
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.StreamingProvider
import java.util.concurrent.ConcurrentHashMap

/**
 * Spotube / Nuclear inspired full-length StreamingProvider using resilient Piped API nodes.
 * Resolves full-length high-bitrate M4A/Opus audio streams for any catalog track.
 */
class PipedStreamingProvider(
    private val client: PipedAudioClient
) : MetadataProvider, StreamingProvider {

    override val id: String = "piped"
    override val displayName: String = "Piped / Invidious"
    override val description: String = "Spotube tarzı çoklu sunuculu yüksek kaliteli ses akışı"

    private data class CachedStream(val stream: ResolvedStream, val cachedAtMs: Long)
    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val cacheTtlMs = 25 * 60 * 1000L

    override suspend fun searchTracks(query: String, limit: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        return client.searchMusicItems(query, limit).mapNotNull { item ->
            val vid = client.extractVideoId(item.url) ?: return@mapNotNull null
            val rawTitle = item.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Track(
                id = "piped_$vid",
                title = rawTitle,
                artist = item.uploaderName?.removeSuffix(" - Topic") ?: "Müzik",
                album = "Piped / Invidious",
                genre = "Online",
                region = "GLOBAL",
                durationMs = (item.duration ?: 0L) * 1000L,
                coverUrl = item.thumbnail,
                streamUrl = vid,
                providerId = id,
                sourceType = SourceType.ONLINE_PIPED,
                isFullStream = true
            )
        }
    }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> = emptyList()
    override suspend fun getFeaturedGlobal(limit: Int): List<Track> = emptyList()
    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        searchTracks(genreQuery, limit)

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.ONLINE_PIPED ||
            track.sourceType == SourceType.ONLINE_DEEZER ||
            track.sourceType == SourceType.ONLINE_ITUNES
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val now = System.currentTimeMillis()
        streamCache[track.id]?.let { cached ->
            if (now - cached.cachedAtMs < cacheTtlMs && !client.isBlacklisted(cached.stream.url)) {
                return cached.stream
            } else {
                streamCache.remove(track.id)
            }
        }

        val audioStream = if (track.sourceType == SourceType.ONLINE_PIPED) {
            val vid = track.id.removePrefix("piped_")
            client.resolveBestAudioStream(vid)
        } else {
            client.findAndResolveTrackAudio(
                title = track.title,
                artist = track.artist,
                expectedDurationSec = track.durationMs / 1000L
            )
        } ?: return null

        val url = audioStream.url ?: return null
        val kbps = ((audioStream.bitrate ?: 128_000) / 1000).coerceAtLeast(64)
        val codec = audioStream.codec?.uppercase() ?: audioStream.format?.uppercase() ?: "AUDIO"
        val resolved = ResolvedStream(
            url = url,
            qualityLabel = "$codec $kbps kbps",
            format = audioStream.format ?: "m4a",
            isPreviewOnly = false,
            userAgent = NewPipeExtractorEngine.inferUserAgentFromUrl(url)
        )
        streamCache[track.id] = CachedStream(resolved, now)
        return resolved
    }
}
