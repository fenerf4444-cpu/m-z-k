package com.example.data.provider

import com.example.data.remote.StreamProbe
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
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class HearThisUserDto(
    @Json(name = "username") val username: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class HearThisTrackDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "duration") val duration: String? = null,
    @Json(name = "genre") val genre: String? = null,
    @Json(name = "stream_url") val streamUrl: String? = null,
    @Json(name = "artwork_url") val artworkUrl: String? = null,
    @Json(name = "thumb") val thumb: String? = null,
    @Json(name = "user") val user: HearThisUserDto? = null
)

/**
 * HearThis.at Open Streaming Provider (https://api-v2.hearthis.at).
 * Delivers full-length MP3/AAC streams for electronic, Turkish mixes, rock, and global tracks
 * without requiring API keys or being affected by YouTube bot checks.
 */
class HearThisProvider(
    okHttpClient: OkHttpClient,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient),
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
) : MetadataProvider, StreamingProvider {

    override val id: String = "hearthis"
    override val displayName: String = "HearThis.at Open Stream"
    override val description: String = "Türkçe ve global DJ setleri, rock ve elektronik tam süre ses akışı"

    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val listAdapter by lazy {
        val type = Types.newParameterizedType(List::class.java, HearThisTrackDto::class.java)
        moshi.adapter<List<HearThisTrackDto>>(type)
    }

    override suspend fun searchTracks(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$BASE_URL/search/?t=$enc&page=1&count=${limit.coerceIn(1, 30)}"
        val raw = executeGet(url) ?: return@withContext emptyList()
        parseTracksJson(raw, region = "GLOBAL", limit = limit)
    }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val queries = listOf("turkish", "istanbul", "tarkan")
        val tracks = queries.map { q ->
            async { searchTracks(q, limit = 10) }
        }.awaitAll().flatten()
        tracks.distinctBy { it.id }.map { it.copy(region = "TR") }.take(limit)
    }

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val url = "$BASE_URL/feed/?type=popular&page=1&count=${limit.coerceIn(1, 30)}"
        val raw = executeGet(url) ?: return@withContext emptyList()
        parseTracksJson(raw, region = "GLOBAL", limit = limit)
    }

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        searchTracks(genreQuery, limit).map {
            if (countryCode.equals("TR", ignoreCase = true)) it.copy(region = "TR") else it
        }

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.ONLINE_HEARTHIS && !track.streamUrl.isNullOrBlank()
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val url = track.streamUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return null
        if (!streamProbe.isPlayable(url, userAgent = USER_AGENT)) return null
        return ResolvedStream(
            url = url,
            qualityLabel = "HearThis HQ Audio",
            format = "mp3",
            isPreviewOnly = false,
            userAgent = USER_AGENT
        )
    }

    private fun executeGet(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    internal fun parseTracksJson(rawJson: String, region: String, limit: Int): List<Track> {
        val items = runCatching { listAdapter.fromJson(rawJson) }.getOrNull().orEmpty()
        val out = mutableListOf<Track>()
        for (dto in items) {
            val trackId = dto.id?.takeIf { it.isNotBlank() } ?: continue
            val title = dto.title?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val streamUrl = dto.streamUrl?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: continue
            val durationSec = dto.duration?.toLongOrNull() ?: 0L
            if (durationSec in 1L..54L) continue

            val artist = dto.user?.username?.trim()?.takeIf { it.isNotBlank() } ?: "HearThis Artist"
            val coverUrl = dto.artworkUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: dto.thumb?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: dto.user?.avatarUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
            val genre = dto.genre?.trim()?.ifBlank { "Electronic" } ?: "Electronic"

            out.add(
                Track(
                    id = "ht_$trackId",
                    title = title,
                    artist = artist,
                    album = "HearThis.at",
                    genre = genre,
                    region = region,
                    durationMs = durationSec * 1000L,
                    coverUrl = coverUrl,
                    streamUrl = streamUrl,
                    providerId = id,
                    sourceType = SourceType.ONLINE_HEARTHIS,
                    isFullStream = true
                )
            )
            if (out.size >= limit) break
        }
        return out
    }

    companion object {
        const val BASE_URL = "https://api-v2.hearthis.at"
        private const val USER_AGENT = "MelodiAndroid/1.0"
    }
}
