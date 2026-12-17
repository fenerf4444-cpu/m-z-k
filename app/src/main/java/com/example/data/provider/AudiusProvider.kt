package com.example.data.provider

import com.example.data.remote.AudiusPlaylistsResponse
import com.example.data.remote.AudiusTrackDto
import com.example.data.remote.AudiusTracksResponse
import com.example.data.remote.StreamProbe
import com.example.domain.model.RemoteCollection
import com.example.domain.model.RemoteCollectionType
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.StreamingProvider
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

@JsonClass(generateAdapter = true)
data class AudiusDiscoveryNodesResponse(
    @Json(name = "data") val data: List<String> = emptyList()
)

/**
 * Audius Open Streaming Provider with dynamic healthy discovery node selection.
 * Delivers full-length 320 kbps independent & world tracks and playlists with zero API keys.
 */
class AudiusProvider(
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient)
) : MetadataProvider, StreamingProvider {

    override val id: String = "audius"
    override val displayName: String = "Audius Open Stream"
    override val description: String = "Dinamik discovery node ağıyla 320 kbps yüksek kaliteli müzik akışı"

    private val nodesAdapter by lazy { moshi.adapter(AudiusDiscoveryNodesResponse::class.java) }
    private val tracksAdapter by lazy { moshi.adapter(AudiusTracksResponse::class.java) }
    private val playlistsAdapter by lazy { moshi.adapter(AudiusPlaylistsResponse::class.java) }

    @Volatile
    private var cachedNodes: List<String> = listOf(
        "https://discoveryprovider.audius.co",
        "https://discoveryprovider2.audius.co",
        "https://discoveryprovider3.audius.co"
    )

    @Volatile
    private var lastNodeRefreshMs: Long = 0L

    private suspend fun getNodes(): List<String> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - lastNodeRefreshMs > 10 * 60 * 1000L) {
            runCatching {
                val req = Request.Builder().url("https://api.audius.co").get().build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val parsed = nodesAdapter.fromJson(resp.body?.string().orEmpty())
                        val fresh = parsed?.data?.filter { it.startsWith("https://") }.orEmpty()
                        if (fresh.isNotEmpty()) {
                            cachedNodes = fresh.take(5)
                            lastNodeRefreshMs = now
                        }
                    }
                }
            }
        }
        cachedNodes
    }

    override suspend fun searchTracks(query: String, limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val enc = URLEncoder.encode(query, "UTF-8")
            for (node in getNodes()) {
                val resp = executeJson("$node/v1/tracks/search?query=$enc&app_name=Melodi", tracksAdapter)
                if (resp != null && resp.data.isNotEmpty()) {
                    return@withContext resp.data
                        .filter { it.isStreamable != false }
                        .mapNotNull { it.toDomainTrack(node, "GLOBAL") }
                        .take(limit)
                }
            }
            emptyList()
        }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            val queries = listOf("turkish", "istanbul", "anatolian")
            val combined = mutableListOf<Track>()
            for (q in queries) {
                combined += searchTracks(q, limit = 10)
                if (combined.size >= limit) break
            }
            combined.distinctBy { it.id }.map { it.copy(region = "TR") }.take(limit)
        }

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            for (node in getNodes()) {
                val resp = executeJson("$node/v1/tracks/trending?time=week&app_name=Melodi", tracksAdapter)
                if (resp != null && resp.data.isNotEmpty()) {
                    return@withContext resp.data
                        .filter { it.isStreamable != false }
                        .mapNotNull { it.toDomainTrack(node, "GLOBAL") }
                        .take(limit)
                }
            }
            emptyList()
        }

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        searchTracks(genreQuery, limit)

    suspend fun getTrendingPlaylists(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        for (node in getNodes()) {
            val resp = executeJson("$node/v1/playlists/trending?time=week&app_name=Melodi", playlistsAdapter)
            if (resp != null && resp.data.isNotEmpty()) {
                return@withContext resp.data.mapNotNull { dto ->
                    val plId = dto.id ?: return@mapNotNull null
                    RemoteCollection(
                        id = plId,
                        title = dto.playlistName ?: "Audius Playlist",
                        subtitle = "${dto.user?.name ?: "Audius"} • Çalma Listesi",
                        coverUrl = dto.artwork?.large ?: dto.artwork?.medium ?: dto.artwork?.small,
                        trackCount = 0,
                        type = RemoteCollectionType.AUDIUS_PLAYLIST,
                        region = "GLOBAL",
                        accentHex = 0xFF7C3AED
                    )
                }
            }
        }
        emptyList()
    }

    suspend fun getPlaylistTracks(playlistId: String): List<Track> = withContext(Dispatchers.IO) {
        for (node in getNodes()) {
            val resp = executeJson("$node/v1/playlists/$playlistId/tracks?app_name=Melodi", tracksAdapter)
            if (resp != null && resp.data.isNotEmpty()) {
                return@withContext resp.data
                    .filter { it.isStreamable != false }
                    .mapNotNull { it.toDomainTrack(node, "GLOBAL") }
            }
        }
        emptyList()
    }

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.ONLINE_AUDIUS && !track.streamUrl.isNullOrBlank()
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val primaryUrl = track.streamUrl ?: return null
        val trackId = track.id.removePrefix("audius_")
        val candidateUrls = buildList {
            add(primaryUrl)
            if (trackId.isNotBlank() && trackId != track.id) {
                getNodes().forEach { node ->
                    add("$node/v1/tracks/$trackId/stream?app_name=Melodi")
                }
            }
        }.distinct()

        for (candidate in candidateUrls) {
            if (!streamProbe.isPlayable(candidate)) continue
            return ResolvedStream(
                url = candidate,
                qualityLabel = "Audius 320 kbps",
                format = "mp3",
                isPreviewOnly = false
            )
        }
        return null
    }

    private fun <T> executeJson(url: String, adapter: com.squareup.moshi.JsonAdapter<T>): T? {
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@runCatching null
                adapter.fromJson(body)
            }
        }.getOrNull()
    }

    private fun AudiusTrackDto.toDomainTrack(nodeBaseUrl: String, region: String): Track? {
        val trackId = id ?: return null
        val trackTitle = title?.takeIf { it.isNotBlank() } ?: return null
        val artistName = user?.name?.takeIf { it.isNotBlank() } ?: "Audius Artist"
        val cover = artwork?.large ?: artwork?.medium ?: artwork?.small
        return Track(
            id = "audius_$trackId",
            title = trackTitle,
            artist = artistName,
            album = genre ?: "Audius Stream",
            genre = genre ?: "Electronic",
            region = region,
            durationMs = (durationSeconds ?: 0) * 1000L,
            coverUrl = cover,
            streamUrl = "$nodeBaseUrl/v1/tracks/$trackId/stream?app_name=Melodi",
            providerId = id,
            sourceType = SourceType.ONLINE_AUDIUS,
            isFullStream = true
        )
    }
}
