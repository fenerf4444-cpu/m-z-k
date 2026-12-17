package com.example.data.remote

import com.example.domain.model.RemoteCollection
import com.example.domain.model.RemoteCollectionType
import com.example.domain.model.SourceType
import com.example.domain.model.SubsonicConfig
import com.example.domain.model.SubsonicTranscodeFormat
import com.example.domain.model.Track
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.UUID

@JsonClass(generateAdapter = true)
data class SubsonicEnvelope(
    @Json(name = "subsonic-response") val response: SubsonicBody? = null
)

@JsonClass(generateAdapter = true)
data class SubsonicBody(
    @Json(name = "status") val status: String? = null,
    @Json(name = "version") val version: String? = null,
    @Json(name = "type") val serverType: String? = null,
    @Json(name = "serverVersion") val serverVersion: String? = null,
    @Json(name = "error") val error: SubsonicError? = null,
    @Json(name = "searchResult3") val searchResult3: SubsonicSearchResult3? = null,
    @Json(name = "randomSongs") val randomSongs: SubsonicRandomSongs? = null,
    @Json(name = "albumList2") val albumList2: SubsonicAlbumList2? = null,
    @Json(name = "album") val album: SubsonicAlbumDetailDto? = null,
    @Json(name = "playlists") val playlists: SubsonicPlaylistsDto? = null,
    @Json(name = "playlist") val playlist: SubsonicPlaylistDetailDto? = null,
    @Json(name = "artists") val artists: SubsonicArtistsDto? = null,
    @Json(name = "artist") val artist: SubsonicArtistDetailDto? = null,
    @Json(name = "starred2") val starred2: SubsonicStarred2Dto? = null,
    @Json(name = "lyrics") val lyrics: SubsonicLyricsDto? = null
)

@JsonClass(generateAdapter = true)
data class SubsonicError(
    @Json(name = "code") val code: Int? = null,
    @Json(name = "message") val message: String? = null
)

@JsonClass(generateAdapter = true)
data class SubsonicSearchResult3(
    @Json(name = "song") val song: List<SubsonicSongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicRandomSongs(
    @Json(name = "song") val song: List<SubsonicSongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicStarred2Dto(
    @Json(name = "song") val song: List<SubsonicSongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicAlbumList2(
    @Json(name = "album") val album: List<SubsonicAlbumDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicAlbumDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "artist") val artist: String? = null,
    @Json(name = "coverArt") val coverArt: String? = null,
    @Json(name = "songCount") val songCount: Int? = null
)

@JsonClass(generateAdapter = true)
data class SubsonicAlbumDetailDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "song") val song: List<SubsonicSongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicArtistsDto(
    @Json(name = "index") val index: List<SubsonicArtistIndexDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicArtistIndexDto(
    @Json(name = "artist") val artist: List<SubsonicArtistEntryDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicArtistEntryDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "albumCount") val albumCount: Int? = null,
    @Json(name = "coverArt") val coverArt: String? = null
)

@JsonClass(generateAdapter = true)
data class SubsonicArtistDetailDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "album") val album: List<SubsonicAlbumDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicPlaylistsDto(
    @Json(name = "playlist") val playlist: List<SubsonicPlaylistDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicPlaylistDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "songCount") val songCount: Int? = null,
    @Json(name = "coverArt") val coverArt: String? = null
)

@JsonClass(generateAdapter = true)
data class SubsonicPlaylistDetailDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "entry") val entry: List<SubsonicSongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SubsonicLyricsDto(
    @Json(name = "artist") val artist: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "value") val value: String? = null
)

@JsonClass(generateAdapter = true)
data class SubsonicSongDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "artist") val artist: String? = null,
    @Json(name = "album") val album: String? = null,
    @Json(name = "genre") val genre: String? = null,
    @Json(name = "duration") val durationSeconds: Int? = null,
    @Json(name = "coverArt") val coverArt: String? = null,
    @Json(name = "suffix") val suffix: String? = null
)

/**
 * Complete Navidrome / OpenSubsonic REST API client (Symfonium / Feishin parity):
 * Supports ping, search3, albums, artists, playlists, starred favorites, lyrics,
 * on-the-fly transcoding (RAW / Opus / MP3), and scrobbling.
 */
class SubsonicClient(
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi
) {
    private val envelopeAdapter by lazy { moshi.adapter(SubsonicEnvelope::class.java) }

    suspend fun ping(config: SubsonicConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = executeGet(config, "ping.view")
            if (body?.status == "ok") {
                val srv = body.serverType ?: "Navidrome / OpenSubsonic"
                val ver = body.serverVersion ?: body.version ?: "1.16"
                "Bağlantı başarılı ($srv v$ver)"
            } else {
                throw IllegalStateException(body?.error?.message ?: "Sunucu yanıt vermedi")
            }
        }
    }

    suspend fun searchSongs(config: SubsonicConfig, query: String, count: Int = 40): List<Track> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(
                    config = config,
                    endpoint = "search3.view",
                    extraParams = mapOf(
                        "query" to query,
                        "songCount" to count.toString(),
                        "albumCount" to "0",
                        "artistCount" to "0"
                    )
                )
                body?.searchResult3?.song.orEmpty().mapNotNull { it.toDomainTrack(config) }
            }.getOrDefault(emptyList())
        }

    suspend fun getRandomSongs(config: SubsonicConfig, size: Int = 50): List<Track> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(
                    config = config,
                    endpoint = "getRandomSongs.view",
                    extraParams = mapOf("size" to size.toString())
                )
                body?.randomSongs?.song.orEmpty().mapNotNull { it.toDomainTrack(config) }
            }.getOrDefault(emptyList())
        }

    suspend fun getStarredSongs(config: SubsonicConfig): List<Track> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(config, "getStarred2.view")
                body?.starred2?.song.orEmpty().mapNotNull { it.toDomainTrack(config) }
            }.getOrDefault(emptyList())
        }

    suspend fun setStarred(config: SubsonicConfig, songId: String, starred: Boolean) =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext
            runCatching {
                executeGet(
                    config,
                    if (starred) "star.view" else "unstar.view",
                    mapOf("id" to songId)
                )
            }
        }

    suspend fun getAlbums(config: SubsonicConfig, type: String = "newest", size: Int = 24): List<RemoteCollection> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(
                    config = config,
                    endpoint = "getAlbumList2.view",
                    extraParams = mapOf("type" to type, "size" to size.toString())
                )
                body?.albumList2?.album.orEmpty().mapNotNull { dto ->
                    val albumId = dto.id ?: return@mapNotNull null
                    RemoteCollection(
                        id = albumId,
                        title = dto.name ?: "Albüm",
                        subtitle = dto.artist ?: "Navidrome",
                        coverUrl = dto.coverArt?.let { buildCoverArtUrl(config, it) },
                        trackCount = dto.songCount ?: 0,
                        type = RemoteCollectionType.SUBSONIC_ALBUM,
                        region = "SUBSONIC"
                    )
                }
            }.getOrDefault(emptyList())
        }

    suspend fun getAlbumTracks(config: SubsonicConfig, albumId: String): List<Track> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(config, "getAlbum.view", mapOf("id" to albumId))
                body?.album?.song.orEmpty().mapNotNull { it.toDomainTrack(config) }
            }.getOrDefault(emptyList())
        }

    suspend fun getArtists(config: SubsonicConfig): List<RemoteCollection> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(config, "getArtists.view")
                body?.artists?.index.orEmpty()
                    .flatMap { it.artist }
                    .take(30)
                    .mapNotNull { dto ->
                        val artistId = dto.id ?: return@mapNotNull null
                        RemoteCollection(
                            id = artistId,
                            title = dto.name ?: "Sanatçı",
                            subtitle = "${dto.albumCount ?: 0} albüm",
                            coverUrl = dto.coverArt?.let { buildCoverArtUrl(config, it) },
                            trackCount = dto.albumCount ?: 0,
                            type = RemoteCollectionType.SUBSONIC_ARTIST,
                            region = "SUBSONIC",
                            accentHex = 0xFFD97706
                        )
                    }
            }.getOrDefault(emptyList())
        }

    suspend fun getArtistTracks(config: SubsonicConfig, artistId: String): List<Track> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(config, "getArtist.view", mapOf("id" to artistId))
                val albums = body?.artist?.album.orEmpty().take(8)
                albums.flatMap { album ->
                    album.id?.let { getAlbumTracks(config, it) }.orEmpty()
                }
            }.getOrDefault(emptyList())
        }

    suspend fun getPlaylists(config: SubsonicConfig): List<RemoteCollection> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(config, "getPlaylists.view")
                body?.playlists?.playlist.orEmpty().mapNotNull { dto ->
                    val plId = dto.id ?: return@mapNotNull null
                    RemoteCollection(
                        id = plId,
                        title = dto.name ?: "Navidrome Listesi",
                        subtitle = "Navidrome • ${dto.songCount ?: 0} parça",
                        coverUrl = dto.coverArt?.let { buildCoverArtUrl(config, it) },
                        trackCount = dto.songCount ?: 0,
                        type = RemoteCollectionType.SUBSONIC_PLAYLIST,
                        region = "SUBSONIC"
                    )
                }
            }.getOrDefault(emptyList())
        }

    suspend fun getPlaylistTracks(config: SubsonicConfig, playlistId: String): List<Track> =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext emptyList()
            runCatching {
                val body = executeGet(config, "getPlaylist.view", mapOf("id" to playlistId))
                body?.playlist?.entry.orEmpty().mapNotNull { it.toDomainTrack(config) }
            }.getOrDefault(emptyList())
        }

    suspend fun getLyrics(config: SubsonicConfig, artist: String, title: String): String? =
        withContext(Dispatchers.IO) {
            if (!config.enabled || !config.isValid) return@withContext null
            runCatching {
                val body = executeGet(
                    config,
                    "getLyrics.view",
                    mapOf("artist" to artist, "title" to title)
                )
                body?.lyrics?.value?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }

    suspend fun scrobble(config: SubsonicConfig, songId: String) = withContext(Dispatchers.IO) {
        if (!config.enabled || !config.isValid) return@withContext
        runCatching {
            executeGet(config, "scrobble.view", mapOf("id" to songId, "submission" to "true"))
        }
    }

    fun buildStreamUrl(config: SubsonicConfig, songId: String): String? {
        val params = mutableMapOf("id" to songId)
        if (config.transcodeFormat == SubsonicTranscodeFormat.RAW || config.maxBitRateKbps <= 0) {
            params["format"] = "raw"
        } else {
            params["format"] = config.transcodeFormat.apiValue
            params["maxBitRate"] = config.maxBitRateKbps.toString()
        }
        return buildAuthUrl(config, "stream.view", params)
    }

    private fun buildCoverArtUrl(config: SubsonicConfig, coverId: String): String? {
        return buildAuthUrl(config, "getCoverArt.view", mapOf("id" to coverId, "size" to "600"))
    }

    private fun executeGet(
        config: SubsonicConfig,
        endpoint: String,
        extraParams: Map<String, String> = emptyMap()
    ): SubsonicBody? {
        val url = buildAuthUrl(config, endpoint, extraParams)
            ?: throw IllegalArgumentException("Geçersiz sunucu adresi")
        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${resp.message}")
            }
            val raw = resp.body?.string().orEmpty()
            return envelopeAdapter.fromJson(raw)?.response
        }
    }

    private fun buildAuthUrl(
        config: SubsonicConfig,
        endpoint: String,
        extraParams: Map<String, String>
    ): String? {
        val base = config.serverUrl.trim().trimEnd('/')
        val normalized = if (base.startsWith("http://") || base.startsWith("https://")) {
            base
        } else {
            "https://$base"
        }
        val httpUrl = "$normalized/rest/$endpoint".toHttpUrlOrNull() ?: return null
        val salt = UUID.randomUUID().toString().replace("-", "").take(8)
        val token = md5("${config.password}$salt")
        val builder = httpUrl.newBuilder()
            .addQueryParameter("u", config.username)
            .addQueryParameter("t", token)
            .addQueryParameter("s", salt)
            .addQueryParameter("v", "1.16.1")
            .addQueryParameter("c", "MelodiAndroid")
            .addQueryParameter("f", "json")
        extraParams.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }

    private fun SubsonicSongDto.toDomainTrack(config: SubsonicConfig): Track? {
        val songId = id ?: return null
        val stream = buildStreamUrl(config, songId)
        val cover = coverArt?.let { buildCoverArtUrl(config, it) }
        return Track(
            id = "subsonic_$songId",
            title = title ?: "Bilinmeyen Parça",
            artist = artist ?: "Bilinmeyen Sanatçı",
            album = album ?: "",
            genre = genre ?: "Navidrome",
            region = "SUBSONIC",
            durationMs = (durationSeconds ?: 0) * 1000L,
            coverUrl = cover,
            streamUrl = stream,
            providerId = "subsonic",
            sourceType = SourceType.SUBSONIC,
            isFullStream = true
        )
    }

    private fun md5(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
