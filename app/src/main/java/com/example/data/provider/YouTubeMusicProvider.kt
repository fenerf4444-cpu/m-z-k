package com.example.data.provider

import com.example.data.remote.InnerTubeMusicService
import com.example.data.remote.NewPipeExtractorEngine
import com.example.data.remote.PipedAudioClient
import com.example.domain.model.RemoteCollection
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.StreamingProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/**
 * Full-length YouTube Music provider:
 * 1. InnerTube WEB_REMIX + NewPipeExtractor search across Turkish & World music.
 * 2. Multi-layer stream extraction:
 *    InnerTube direct player (ANDROID_VR / IOS) -> NewPipeExtractor v0.27.1 -> Invidious/Piped fallback.
 */
class YouTubeMusicProvider(
    private val innerTube: InnerTubeMusicService,
    private val newPipeEngine: NewPipeExtractorEngine,
    private val pipedFallback: PipedAudioClient
) : MetadataProvider, StreamingProvider {

    override val id: String = "ytmusic"
    override val displayName: String = "YouTube Music (NewPipe)"
    override val description: String = "InnerTube + NewPipeExtractor ile Türkçe ve dünya kataloğundan yüksek kaliteli ses akışı"

    override suspend fun searchTracks(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val ytm = innerTube.searchSongs(query = query, regionCode = "TR", limit = limit)
        if (ytm.isNotEmpty()) return@withContext ytm
        newPipeEngine.searchTracks(query = query, region = "TR", limit = limit)
    }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val queries = listOf(
            "Türkçe Pop Hit",
            "Anadolu Rock Barış Manço Duman",
            "Türkçe Rap Ezhel",
            "Sezen Aksu Tarkan Mabel Matiz"
        )
        val combined = queries.map { q ->
            async { searchTracks(q, limit = 8) }
        }.awaitAll().flatten()
        combined.distinctBy { it.id }.map { it.copy(region = "TR") }.take(limit)
    }

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val queries = listOf(
            "Global Top Hits",
            "The Weeknd Dua Lipa Daft Punk",
            "Latin Electronic Rock Classics"
        )
        val combined = queries.map { q ->
            async {
                val res = innerTube.searchSongs(query = q, regionCode = "US", limit = 10)
                res.ifEmpty { newPipeEngine.searchTracks(query = q, region = "GLOBAL", limit = 10) }
            }
        }.awaitAll().flatten()
        combined.distinctBy { it.id }.map { it.copy(region = "GLOBAL") }.take(limit)
    }

    suspend fun getTurkishPlaylists(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        val queries = listOf(
            "Türkçe Pop Hitleri",
            "Türkçe Rap Mix",
            "Anadolu Rock Efsaneleri",
            "90lar Türkçe Nostalji"
        )
        queries.map { q ->
            async { innerTube.searchPlaylists(q, regionCode = "TR", limit = 4) }
        }.awaitAll().flatten().distinctBy { it.id }.take(14)
    }

    suspend fun getGlobalPlaylists(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        val queries = listOf(
            "Global Top Hits",
            "Electronic Dance Party",
            "Latin Reggaeton Hits",
            "K-Pop Top Hits"
        )
        queries.map { q ->
            async { innerTube.searchPlaylists(q, regionCode = "US", limit = 4) }
        }.awaitAll().flatten().distinctBy { it.id }.take(14)
    }

    suspend fun getPlaylistTracks(playlistId: String, region: String): List<Track> = withContext(Dispatchers.IO) {
        val regionCode = if (region.equals("TR", ignoreCase = true)) "TR" else "US"
        val browse = innerTube.getPlaylistTracks(playlistId, regionCode = regionCode, limit = 60)
        if (browse.isNotEmpty()) return@withContext browse
        newPipeEngine.getPlaylistTracks(playlistId, region = region, limit = 60)
    }

    suspend fun getUpNextRadio(videoId: String, region: String): List<Track> = withContext(Dispatchers.IO) {
        val regionCode = if (region.equals("TR", ignoreCase = true)) "TR" else "US"
        innerTube.getUpNextRadio(videoId, regionCode = regionCode, limit = 12)
    }

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            val res = innerTube.searchSongs(query = genreQuery, regionCode = countryCode, limit = limit)
            if (res.isNotEmpty()) return@withContext res
            newPipeEngine.searchTracks(
                query = genreQuery,
                region = if (countryCode.equals("TR", true)) "TR" else "GLOBAL",
                limit = limit
            )
        }

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.ONLINE_YTMUSIC ||
            track.sourceType == SourceType.ONLINE_DEEZER ||
            track.sourceType == SourceType.ONLINE_ITUNES ||
            track.sourceType == SourceType.ONLINE_PIPED
    }

    fun invalidateTrackCache(trackId: String) {
        newPipeEngine.invalidateCache(trackId)
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? =
        resolveStream(track, isRetry = false)

    suspend fun resolveStream(track: Track, isRetry: Boolean): ResolvedStream? {
        val expectedSec = track.durationMs / 1000L

        suspend fun resolveByVideoId(videoId: String, cacheKey: String): ResolvedStream? {
            val innerTubeAttempt: suspend () -> ResolvedStream? = {
                innerTube.resolvePlayerDirect(videoId, expectedSec)
            }
            val newPipeAttempt: suspend () -> ResolvedStream? = {
                newPipeEngine.extractAudioByVideoId(
                    videoIdOrUrl = videoId,
                    cacheKey = cacheKey,
                    expectedDurationSec = expectedSec
                )
            }
            val pipedAttempt: suspend () -> ResolvedStream? = {
                pipedFallback.resolveBestAudioStream(videoId)?.let { fallback ->
                    val streamUrl = fallback.url ?: return@let null
                    val kbps = ((fallback.bitrate ?: 128_000) / 1000).coerceAtLeast(64)
                    val codec = fallback.codec?.uppercase() ?: fallback.format?.uppercase() ?: "AUDIO"
                    ResolvedStream(
                        url = streamUrl,
                        qualityLabel = "$codec $kbps kbps",
                        format = fallback.format ?: "m4a",
                        isPreviewOnly = false,
                        userAgent = NewPipeExtractorEngine.inferUserAgentFromUrl(streamUrl)
                    )
                }
            }
            // Run the extractors concurrently instead of one after another: on mobile networks the
            // sequential chain regularly ran past its deadline before NewPipe even started.
            // On a retry the InnerTube URL that just failed is tried last.
            val ordered = if (isRetry) {
                listOf(newPipeAttempt, pipedAttempt, innerTubeAttempt)
            } else {
                listOf(innerTubeAttempt, newPipeAttempt, pipedAttempt)
            }
            return StreamRace.firstByPriority(
                totalTimeoutMs = 18_000L,
                graceMs = 800L,
                candidates = ordered
            )
        }

        // 1. Direct videoId extraction (YouTube Music / Piped)
        if (track.sourceType == SourceType.ONLINE_YTMUSIC || track.sourceType == SourceType.ONLINE_PIPED) {
            val videoId = track.streamUrl?.takeIf { it.isNotBlank() }
                ?: track.id.removePrefix("ytm_").removePrefix("piped_")
            return resolveByVideoId(videoId, track.id)
        }

        // 2. Catalog tracks (Deezer / iTunes / fallback): search YouTube Music via InnerTube first, then resolve
        val cleanQuery = "${track.artist} ${track.title}".trim()
        val ytmMatches = innerTube.searchSongs(cleanQuery, regionCode = track.region, limit = 4)
            .ifEmpty { newPipeEngine.searchTracks(cleanQuery, region = track.region, limit = 4) }

        for (match in ytmMatches) {
            val vid = match.streamUrl ?: continue
            val durSec = match.durationMs / 1000L
            if (expectedSec >= 70L && durSec in 1L..54L) continue
            resolveByVideoId(vid, track.id)?.let { return it }
        }

        // 3. Final NewPipe searchAndExtract pass
        return newPipeEngine.searchAndExtract(
            title = track.title,
            artist = track.artist,
            cacheKey = track.id,
            expectedDurationSec = expectedSec
        )
    }
}
