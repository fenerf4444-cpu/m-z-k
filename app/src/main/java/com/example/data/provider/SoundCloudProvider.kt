package com.example.data.provider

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
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@JsonClass(generateAdapter = true)
data class SoundCloudSearchResponse(
    @Json(name = "collection") val collection: List<SoundCloudTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SoundCloudPlaylistSearchResponse(
    @Json(name = "collection") val collection: List<SoundCloudPlaylistDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SoundCloudPlaylistDto(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "track_count") val trackCount: Int? = null,
    @Json(name = "artwork_url") val artworkUrl: String? = null,
    @Json(name = "user") val user: SoundCloudUserDto? = null,
    @Json(name = "tracks") val tracks: List<SoundCloudTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SoundCloudTrackDto(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "duration") val duration: Long? = null,
    @Json(name = "full_duration") val fullDuration: Long? = null,
    @Json(name = "genre") val genre: String? = null,
    @Json(name = "artwork_url") val artworkUrl: String? = null,
    @Json(name = "policy") val policy: String? = null,
    @Json(name = "user") val user: SoundCloudUserDto? = null,
    @Json(name = "media") val media: SoundCloudMediaDto? = null
)

@JsonClass(generateAdapter = true)
data class SoundCloudUserDto(
    @Json(name = "username") val username: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class SoundCloudMediaDto(
    @Json(name = "transcodings") val transcodings: List<SoundCloudTranscodingDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SoundCloudTranscodingDto(
    @Json(name = "url") val url: String? = null,
    @Json(name = "preset") val preset: String? = null,
    @Json(name = "format") val format: SoundCloudFormatDto? = null
)

@JsonClass(generateAdapter = true)
data class SoundCloudFormatDto(
    @Json(name = "protocol") val protocol: String? = null,
    @Json(name = "mime_type") val mimeType: String? = null
)

@JsonClass(generateAdapter = true)
data class SoundCloudStreamEnvelope(
    @Json(name = "url") val url: String? = null
)

/**
 * SoundCloud full-track & playlist provider using dynamic client_id discovery from public web bundles.
 * Strictly filters out SNIP/30s previews and encrypted-hls transcodings, selecting unencrypted
 * progressive MP3 or HLS AAC (160/96 kbps) streams compatible with Media3 ExoPlayer.
 */
class SoundCloudProvider(
    okHttpClient: OkHttpClient,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient),
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
) : MetadataProvider, StreamingProvider {

    override val id: String = "soundcloud"
    override val displayName: String = "SoundCloud Tam Akış"
    override val description: String = "Türkçe pop/rock/rap ve global hit parçalar ile kapsamlı çalma listeleri"

    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val searchAdapter by lazy { moshi.adapter(SoundCloudSearchResponse::class.java) }
    private val playlistSearchAdapter by lazy { moshi.adapter(SoundCloudPlaylistSearchResponse::class.java) }
    private val playlistAdapter by lazy { moshi.adapter(SoundCloudPlaylistDto::class.java) }
    private val trackDtoAdapter by lazy { moshi.adapter(SoundCloudTrackDto::class.java) }
    private val trackListAdapter by lazy {
        val type = Types.newParameterizedType(List::class.java, SoundCloudTrackDto::class.java)
        moshi.adapter<List<SoundCloudTrackDto>>(type)
    }
    private val streamEnvelopeAdapter by lazy { moshi.adapter(SoundCloudStreamEnvelope::class.java) }

    @Volatile
    private var cachedClientId: String? = null

    @Volatile
    private var clientIdFetchedAtMs: Long = 0L

    private data class CachedTranscodings(
        val list: List<SoundCloudTranscodingDto>,
        val cachedAtMs: Long
    )

    private val transcodingCache = ConcurrentHashMap<String, CachedTranscodings>()

    private suspend fun getClientId(forceRefresh: Boolean = false): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = cachedClientId
        if (!forceRefresh && !existing.isNullOrBlank() && now - clientIdFetchedAtMs < 6 * 60 * 60 * 1000L) {
            return@withContext existing
        }

        val discovered = runCatching {
            val homeHtml = executeGetString("https://soundcloud.com") ?: return@runCatching null
            val scriptRegex = Regex("""src="(https://a-v2\.sndcdn\.com/assets/[^"]+\.js)"""")
            val scriptUrls = scriptRegex.findAll(homeHtml).map { it.groupValues[1] }.toList()
            val idRegex = Regex("""client_id\s*:\s*"([a-zA-Z0-9]{20,40})"""")
            for (jsUrl in scriptUrls.takeLast(6).asReversed()) {
                val jsBody = executeGetString(jsUrl) ?: continue
                val match = idRegex.find(jsBody)
                if (match != null) {
                    return@runCatching match.groupValues[1]
                }
            }
            null
        }.getOrNull()

        if (!discovered.isNullOrBlank()) {
            cachedClientId = discovered
            clientIdFetchedAtMs = now
        }
        discovered ?: existing
    }

    override suspend fun searchTracks(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val cid = getClientId() ?: return@withContext emptyList()
        val enc = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$API_BASE/search/tracks?q=$enc&client_id=$cid&limit=${limit.coerceIn(1, 25)}"
        val raw = executeApiGet(url) ?: return@withContext emptyList()
        parseSearchTracksJson(raw, region = "GLOBAL", limit = limit)
    }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val queries = listOf("Türkçe Pop", "Anadolu Rock", "Tarkan Sezen Aksu", "Türkçe Rap")
        val combined = queries.map { q ->
            async { searchTracks(q, limit = 10) }
        }.awaitAll().flatten()
        combined.distinctBy { it.id }.map { it.copy(region = "TR") }.take(limit)
    }

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val queries = listOf("Top 50 Pop Hits", "Electronic Dance Mix", "Rock Classics")
        val combined = queries.map { q ->
            async { searchTracks(q, limit = 10) }
        }.awaitAll().flatten()
        combined.distinctBy { it.id }.map { it.copy(region = "GLOBAL") }.take(limit)
    }

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        searchTracks(genreQuery, limit).map {
            if (countryCode.equals("TR", ignoreCase = true)) it.copy(region = "TR") else it
        }

    suspend fun getTurkishPlaylists(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        val queries = listOf("Türkçe Pop", "Anadolu Rock", "Türkçe Rap", "90lar Türkçe")
        queries.map { q ->
            async { searchPlaylists(q, region = "TR", limit = 4) }
        }.awaitAll().flatten().distinctBy { it.id }.take(14)
    }

    suspend fun getGlobalPlaylists(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        val queries = listOf("Global Top 50", "Electronic Dance Hits", "Rock Classics", "Hip Hop Mix")
        queries.map { q ->
            async { searchPlaylists(q, region = "GLOBAL", limit = 4) }
        }.awaitAll().flatten().distinctBy { it.id }.take(14)
    }

    private suspend fun searchPlaylists(query: String, region: String, limit: Int): List<RemoteCollection> {
        val cid = getClientId() ?: return emptyList()
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "$API_BASE/search/playlists?q=$enc&client_id=$cid&limit=$limit"
        val raw = executeApiGet(url) ?: return emptyList()
        val parsed = runCatching { playlistSearchAdapter.fromJson(raw) }.getOrNull() ?: return emptyList()
        return parsed.collection.mapNotNull { pl ->
            val plId = pl.id ?: return@mapNotNull null
            val title = pl.title?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val count = pl.trackCount ?: pl.tracks.size
            if (count <= 0) return@mapNotNull null
            val cover = normalizeArtwork(pl.artworkUrl ?: pl.user?.avatarUrl)
            RemoteCollection(
                id = plId.toString(),
                title = title,
                subtitle = "${pl.user?.username ?: "SoundCloud"} • $count parça",
                coverUrl = cover,
                trackCount = count,
                type = RemoteCollectionType.SOUNDCLOUD_PLAYLIST,
                region = region,
                accentHex = if (region == "TR") 0xFF1DB954 else 0xFFFF5500
            )
        }
    }

    suspend fun getPlaylistTracks(playlistId: String, region: String): List<Track> = withContext(Dispatchers.IO) {
        val cid = getClientId() ?: return@withContext emptyList()
        val raw = executeApiGet("$API_BASE/playlists/$playlistId?client_id=$cid") ?: return@withContext emptyList()
        val pl = runCatching { playlistAdapter.fromJson(raw) }.getOrNull() ?: return@withContext emptyList()

        val ready = pl.tracks.filter { !it.title.isNullOrBlank() && it.media != null }
        val stubIds = pl.tracks
            .filter { it.title.isNullOrBlank() || it.media == null }
            .mapNotNull { it.id }
            .take(50)

        val hydrated = if (stubIds.isNotEmpty()) {
            stubIds.chunked(25).map { batch ->
                async {
                    val idsCsv = batch.joinToString(",")
                    val tracksJson = executeApiGet("$API_BASE/tracks?ids=$idsCsv&client_id=$cid") ?: return@async emptyList()
                    runCatching { trackListAdapter.fromJson(tracksJson) }.getOrNull().orEmpty()
                }
            }.awaitAll().flatten()
        } else {
            emptyList()
        }

        val albumTitle = pl.title ?: "SoundCloud"
        (ready + hydrated)
            .distinctBy { it.id }
            .mapNotNull { it.toDomainTrack(region = region, fallbackAlbum = albumTitle) }
    }

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.ONLINE_SOUNDCLOUD && !track.streamUrl.isNullOrBlank()
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? = withContext(Dispatchers.IO) {
        val cid = getClientId() ?: return@withContext null
        val cached = transcodingCache[track.id]
            ?.takeIf { System.currentTimeMillis() - it.cachedAtMs < 30 * 60 * 1000L }
            ?.list

        val transcodings = cached ?: run {
            val scId = track.id.removePrefix("sc_")
            val raw = executeApiGet("$API_BASE/tracks/$scId?client_id=$cid") ?: return@withContext null
            val dto = runCatching { trackDtoAdapter.fromJson(raw) }.getOrNull() ?: return@withContext null
            val usable = selectUsableTranscodings(dto)
            if (usable.isNotEmpty()) {
                transcodingCache[track.id] = CachedTranscodings(usable, System.currentTimeMillis())
            }
            usable
        }

        resolveFromTranscodings(transcodings, cid)
    }

    suspend fun findAndResolveMatch(
        target: Track,
        matcher: (Track, Track) -> Boolean
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        val cid = getClientId() ?: return@withContext null
        val expectedSec = target.durationMs / 1000L
        val candidates = searchTracks("${target.artist} ${target.title}", limit = 10)
            .ifEmpty { searchTracks(target.title, limit = 8) }

        val ranked = candidates
            .filter { cand ->
                val durSec = cand.durationMs / 1000L
                val durationOk = expectedSec < 60L || durSec == 0L || abs(durSec - expectedSec) <= 45L
                durationOk && matcher(cand, target)
            }
            .sortedBy { cand ->
                if (expectedSec > 0L && cand.durationMs > 0L) {
                    abs((cand.durationMs / 1000L) - expectedSec)
                } else {
                    20L
                }
            }

        for (cand in ranked.take(3)) {
            resolveStream(cand)?.let { return@withContext it }
        }
        null
    }

    private suspend fun resolveFromTranscodings(
        transcodings: List<SoundCloudTranscodingDto>,
        cid: String
    ): ResolvedStream? {
        for (tc in transcodings) {
            val tcUrl = tc.url?.takeIf { it.startsWith("http") } ?: continue
            val sep = if (tcUrl.contains("?")) "&" else "?"
            val json = executeApiGet("$tcUrl${sep}client_id=$cid") ?: continue
            val finalUrl = runCatching { streamEnvelopeAdapter.fromJson(json) }.getOrNull()?.url
                ?.takeIf { it.startsWith("http") } ?: continue

            val isHls = tc.format?.protocol.equals("hls", ignoreCase = true) ||
                finalUrl.contains(".m3u8", ignoreCase = true)
            val ok = if (isHls) {
                streamProbe.isLiveStreamPlayable(finalUrl, USER_AGENT)
            } else {
                streamProbe.isPlayable(finalUrl, USER_AGENT)
            }
            if (!ok) continue

            val preset = tc.preset.orEmpty().lowercase()
            val qualityLabel = when {
                preset.contains("aac_160") -> "SoundCloud AAC 160 kbps"
                preset.contains("aac_96") -> "SoundCloud AAC 96 kbps"
                preset.contains("opus") -> "SoundCloud OPUS"
                else -> "SoundCloud MP3"
            }
            return ResolvedStream(
                url = finalUrl,
                qualityLabel = qualityLabel,
                format = if (isHls) "hls" else "mp3",
                isPreviewOnly = false,
                userAgent = USER_AGENT
            )
        }
        return null
    }

    internal fun parseSearchTracksJson(rawJson: String, region: String, limit: Int): List<Track> {
        val parsed = runCatching { searchAdapter.fromJson(rawJson) }.getOrNull() ?: return emptyList()
        return parsed.collection
            .mapNotNull { it.toDomainTrack(region = region) }
            .take(limit)
    }

    private fun SoundCloudTrackDto.toDomainTrack(
        region: String,
        fallbackAlbum: String = "SoundCloud"
    ): Track? {
        val trackId = id ?: return null
        val trackTitle = title?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val pol = policy.orEmpty()
        if (pol.equals("SNIP", ignoreCase = true) || pol.equals("BLOCK", ignoreCase = true)) {
            return null
        }

        val durMs = duration ?: 0L
        val fullMs = fullDuration ?: 0L
        if (durMs in 1L..54_999L) return null
        if (fullMs > 0L && durMs > 0L && durMs < (fullMs * 3L / 4L)) return null

        val usable = selectUsableTranscodings(this)
        if (usable.isEmpty()) return null

        val key = "sc_$trackId"
        transcodingCache[key] = CachedTranscodings(usable, System.currentTimeMillis())

        val artistName = user?.username?.trim()?.takeIf { it.isNotBlank() } ?: "SoundCloud"
        val cover = normalizeArtwork(artworkUrl ?: user?.avatarUrl)

        return Track(
            id = key,
            title = trackTitle,
            artist = artistName,
            album = fallbackAlbum,
            genre = genre?.trim().orEmpty().ifBlank { "Music" },
            region = region,
            durationMs = durMs,
            coverUrl = cover,
            streamUrl = usable.firstOrNull()?.url,
            providerId = this@SoundCloudProvider.id,
            sourceType = SourceType.ONLINE_SOUNDCLOUD,
            isFullStream = true
        )
    }

    internal fun selectUsableTranscodings(dto: SoundCloudTrackDto): List<SoundCloudTranscodingDto> {
        val list = dto.media?.transcodings.orEmpty()
        return list.filter { tc ->
            val proto = tc.format?.protocol.orEmpty().lowercase()
            val url = tc.url.orEmpty().lowercase()
            (proto == "progressive" || proto == "hls") &&
                !proto.contains("encrypted") &&
                !url.contains("encrypted")
        }.sortedByDescending { tc ->
            val proto = tc.format?.protocol.orEmpty().lowercase()
            val preset = tc.preset.orEmpty().lowercase()
            when {
                proto == "progressive" -> 100
                preset.contains("aac_160") -> 80
                preset.contains("mp3") -> 70
                preset.contains("aac_96") -> 60
                else -> 40
            }
        }
    }

    private fun normalizeArtwork(raw: String?): String? {
        if (raw.isNullOrBlank() || !raw.startsWith("http", ignoreCase = true)) return null
        return raw.replace("-large.", "-t500x500.")
    }

    private suspend fun executeApiGet(url: String): String? {
        val result = executeGetWithStatus(url)
        if (result.first == 401 || result.first == 403) {
            val freshCid = getClientId(forceRefresh = true) ?: return null
            val refreshedUrl = url.replace(Regex("""client_id=[^&]+"""), "client_id=$freshCid")
            return executeGetString(refreshedUrl)
        }
        return result.second
    }

    private fun executeGetString(url: String): String? = executeGetWithStatus(url).second

    private fun executeGetWithStatus(url: String): Pair<Int, String?> = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching resp.code to null
            resp.code to resp.body?.string()?.takeIf { it.isNotBlank() }
        }
    }.getOrDefault(-1 to null)

    companion object {
        private const val API_BASE = "https://api-v2.soundcloud.com"
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
    }
}
