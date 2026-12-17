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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

@JsonClass(generateAdapter = true)
data class ArchiveSearchEnvelope(
    @Json(name = "response") val response: ArchiveSearchBody? = null
)

@JsonClass(generateAdapter = true)
data class ArchiveSearchBody(
    @Json(name = "docs") val docs: List<ArchiveDocDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ArchiveDocDto(
    @Json(name = "identifier") val identifier: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "creator") val creator: Any? = null
)

@JsonClass(generateAdapter = true)
data class ArchiveMetadataResponse(
    @Json(name = "files") val files: List<ArchiveFileDto> = emptyList(),
    @Json(name = "metadata") val metadata: ArchiveMetaInfo? = null
)

@JsonClass(generateAdapter = true)
data class ArchiveMetaInfo(
    @Json(name = "title") val title: String? = null,
    @Json(name = "creator") val creator: Any? = null
)

@JsonClass(generateAdapter = true)
data class ArchiveFileDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "artist") val artist: String? = null,
    @Json(name = "album") val album: String? = null,
    @Json(name = "length") val length: String? = null
)

/**
 * Internet Archive Audio Provider: full-length open MP3/FLAC/OGG recordings & albums.
 */
class ArchiveOrgProvider(
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient)
) : MetadataProvider, StreamingProvider {

    override val id: String = "archive"
    override val displayName: String = "Internet Archive Ses Arşivi"
    override val description: String = "Açık lisanslı albümler, Türk sanat müziği ve dünya kayıtları"

    private val searchAdapter by lazy { moshi.adapter(ArchiveSearchEnvelope::class.java) }
    private val metaAdapter by lazy { moshi.adapter(ArchiveMetadataResponse::class.java) }

    override suspend fun searchTracks(query: String, limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val collections = searchItems(query, rows = 4)
            val all = mutableListOf<Track>()
            for (col in collections.take(3)) {
                all += getItemTracks(col.id, col.region)
                if (all.size >= limit) break
            }
            all.take(limit)
        }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> =
        searchTracks("turkish music", limit)

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> =
        searchTracks("jazz ambient electronic", limit)

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        searchTracks(genreQuery, limit)

    suspend fun getFeaturedCollections(query: String = "turkish OR anatolian OR jazz OR lo-fi"): List<RemoteCollection> =
        searchItems(query, rows = 12)

    suspend fun searchItems(query: String, rows: Int = 10): List<RemoteCollection> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = URLEncoder.encode("mediatype:audio AND ($query)", "UTF-8")
                val url = "https://archive.org/advancedsearch.php?q=$q&fl[]=identifier,title,creator&sort[]=downloads+desc&rows=$rows&output=json"
                val req = Request.Builder().url(url).get().build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val parsed = searchAdapter.fromJson(resp.body?.string().orEmpty())
                    parsed?.response?.docs.orEmpty().mapNotNull { doc ->
                        val ident = doc.identifier ?: return@mapNotNull null
                        val creatorText = when (val c = doc.creator) {
                            is String -> c
                            is List<*> -> c.firstOrNull()?.toString() ?: "Archive.org"
                            else -> "Archive.org"
                        }
                        RemoteCollection(
                            id = ident,
                            title = doc.title ?: ident,
                            subtitle = creatorText,
                            coverUrl = "https://archive.org/services/img/$ident",
                            trackCount = 0,
                            type = RemoteCollectionType.ARCHIVE_ITEM,
                            region = if (query.contains("turkish", true)) "TR" else "GLOBAL",
                            accentHex = 0xFF0D9488
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun getItemTracks(identifier: String, region: String = "GLOBAL"): List<Track> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://archive.org/metadata/$identifier"
                val req = Request.Builder().url(url).get().build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val parsed = metaAdapter.fromJson(resp.body?.string().orEmpty()) ?: return@runCatching emptyList()
                    val albumTitle = parsed.metadata?.title ?: identifier
                    val defaultArtist = when (val c = parsed.metadata?.creator) {
                        is String -> c
                        is List<*> -> c.firstOrNull()?.toString() ?: "Archive.org"
                        else -> "Archive.org"
                    }
                    val cover = "https://archive.org/services/img/$identifier"
                    parsed.files
                        .filter { f ->
                            val n = f.name.orEmpty().lowercase()
                            n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".ogg") || n.endsWith(".m4a")
                        }
                        .take(30)
                        .mapNotNull { file ->
                            val fileName = file.name ?: return@mapNotNull null
                            val cleanPath = fileName.split("/").joinToString("/") {
                                URLEncoder.encode(it, "UTF-8").replace("+", "%20")
                            }
                            val durationSec = file.length?.toDoubleOrNull()?.toLong() ?: 0L
                            Track(
                                id = "archive_${identifier}_${fileName.hashCode()}",
                                title = file.title?.takeIf { it.isNotBlank() }
                                    ?: fileName.substringAfterLast('/').substringBeforeLast('.'),
                                artist = file.artist?.takeIf { it.isNotBlank() } ?: defaultArtist,
                                album = file.album?.takeIf { it.isNotBlank() } ?: albumTitle,
                                genre = file.format ?: "Audio",
                                region = region,
                                durationMs = durationSec * 1000L,
                                coverUrl = cover,
                                streamUrl = "https://archive.org/download/$identifier/$cleanPath",
                                providerId = id,
                                sourceType = SourceType.ONLINE_ARCHIVE,
                                isFullStream = true
                            )
                        }
                }
            }.getOrDefault(emptyList())
        }

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.ONLINE_ARCHIVE && !track.streamUrl.isNullOrBlank()
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val url = track.streamUrl ?: return null
        if (!streamProbe.isPlayable(url)) return null
        val fmt = url.substringAfterLast('.', "mp3").lowercase()
        return ResolvedStream(
            url = url,
            qualityLabel = "Archive ${fmt.uppercase()}",
            format = fmt,
            isPreviewOnly = false
        )
    }
}
