package com.example.data.provider

import com.example.data.remote.DeezerApiService
import com.example.data.remote.DeezerTrackDto
import com.example.domain.model.RemoteCollection
import com.example.domain.model.RemoteCollectionType
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/**
 * Pure MetadataProvider backed by Deezer Public API.
 * Supplies real Turkish & Global playlists, albums, charts, and high-res covers.
 * Never serves 30-second preview clips; audio is always resolved in full length
 * by Stage-2 StreamingProviders (Navidrome / Piped + Invidious / Audius).
 */
class DeezerProvider(
    private val api: DeezerApiService
) : MetadataProvider {

    override val id: String = "deezer"
    override val displayName: String = "Deezer Katalog & Listeler"
    override val description: String = "Gerçek Türkçe ve Dünya listeleri, albümler ve sanatçı katalogları"

    override suspend fun searchTracks(query: String, limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            runCatching {
                api.searchTracks(query = query, limit = limit).data
                    .mapNotNull { it.toDomainTrack("GLOBAL") }
            }.getOrDefault(emptyList())
        }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            val queries = listOf(
                "Tarkan", "Sezen Aksu", "Mabel Matiz", "Duman",
                "Mor ve Ötesi", "Ezhel", "Sagopa Kajmer", "Sertab Erener", "Teoman"
            )
            val tracks = queries.map { q ->
                async {
                    runCatching {
                        api.searchTracks(query = q, limit = 6).data
                            .mapNotNull { it.toDomainTrack("TR") }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
            tracks.distinctBy { it.id }.shuffled().take(limit)
        }

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.getGlobalChartTracks(limit = limit).data
                    .mapNotNull { it.toDomainTrack("GLOBAL") }
            }.getOrDefault(emptyList())
        }

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            val region = if (countryCode.equals("TR", true)) "TR" else "GLOBAL"
            runCatching {
                api.searchTracks(query = genreQuery, limit = limit).data
                    .mapNotNull { it.toDomainTrack(region) }
            }.getOrDefault(emptyList())
        }

    suspend fun getTurkishPlaylists(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        val queries = listOf(
            "Türkçe Pop", "Türkçe Rap", "Anadolu Rock", "Arabesk",
            "90lar Türkçe Pop", "Türk Halk Müziği", "Türkçe Alternatif", "Türk Sanat Müziği"
        )
        queries.map { q ->
            async {
                runCatching {
                    api.searchPlaylists(query = q, limit = 4).data.mapNotNull { dto ->
                        val plId = dto.id ?: return@mapNotNull null
                        RemoteCollection(
                            id = plId.toString(),
                            title = dto.title ?: q,
                            subtitle = "${dto.user?.name ?: "Deezer"} • ${dto.nbTracks ?: 0} parça",
                            coverUrl = dto.pictureBig ?: dto.pictureMedium,
                            trackCount = dto.nbTracks ?: 0,
                            type = RemoteCollectionType.DEEZER_PLAYLIST,
                            region = "TR",
                            accentHex = 0xFF1DB954
                        )
                    }
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten().distinctBy { it.id }.take(24)
    }

    suspend fun getGlobalPlaylists(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        val chartDeferred = async {
            runCatching {
                api.getGlobalChartPlaylists(limit = 12).data.mapNotNull { dto ->
                    val plId = dto.id ?: return@mapNotNull null
                    RemoteCollection(
                        id = plId.toString(),
                        title = dto.title ?: "Global Playlist",
                        subtitle = "${dto.user?.name ?: "Deezer"} • ${dto.nbTracks ?: 0} parça",
                        coverUrl = dto.pictureBig ?: dto.pictureMedium,
                        trackCount = dto.nbTracks ?: 0,
                        type = RemoteCollectionType.DEEZER_PLAYLIST,
                        region = "GLOBAL",
                        accentHex = 0xFF2563EB
                    )
                }
            }.getOrDefault(emptyList())
        }
        val worldGenres = listOf("Latin Hits", "K-Pop", "Electronic Dance", "Rock Classics", "Jazz Soul")
        val genreDeferred = worldGenres.map { q ->
            async {
                runCatching {
                    api.searchPlaylists(query = q, limit = 3).data.mapNotNull { dto ->
                        val plId = dto.id ?: return@mapNotNull null
                        RemoteCollection(
                            id = plId.toString(),
                            title = dto.title ?: q,
                            subtitle = "${dto.user?.name ?: "Deezer"} • ${dto.nbTracks ?: 0} parça",
                            coverUrl = dto.pictureBig ?: dto.pictureMedium,
                            trackCount = dto.nbTracks ?: 0,
                            type = RemoteCollectionType.DEEZER_PLAYLIST,
                            region = "GLOBAL",
                            accentHex = 0xFF2563EB
                        )
                    }
                }.getOrDefault(emptyList())
            }
        }
        (chartDeferred.await() + genreDeferred.awaitAll().flatten())
            .distinctBy { it.id }
            .take(24)
    }

    suspend fun getTrendingAlbums(): List<RemoteCollection> = withContext(Dispatchers.IO) {
        runCatching {
            api.getGlobalChartAlbums(limit = 16).data.mapNotNull { dto ->
                val albumId = dto.id ?: return@mapNotNull null
                RemoteCollection(
                    id = albumId.toString(),
                    title = dto.title ?: "Albüm",
                    subtitle = dto.artist?.name ?: "Sanatçı",
                    coverUrl = dto.coverBig ?: dto.coverMedium,
                    trackCount = dto.nbTracks ?: 0,
                    type = RemoteCollectionType.DEEZER_ALBUM,
                    region = "GLOBAL",
                    accentHex = 0xFFD97706
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun getPlaylistTracks(playlistId: Long, region: String): List<Track> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.getPlaylistTracks(playlistId = playlistId, limit = 100).data
                    .mapNotNull { it.toDomainTrack(region) }
            }.getOrDefault(emptyList())
        }

    suspend fun getAlbumTracks(albumId: Long, region: String): List<Track> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.getAlbumTracks(albumId = albumId, limit = 50).data
                    .mapNotNull { it.toDomainTrack(region) }
            }.getOrDefault(emptyList())
        }

    private fun DeezerTrackDto.toDomainTrack(region: String): Track? {
        val trackId = id ?: return null
        val name = title?.takeIf { it.isNotBlank() } ?: return null
        val artistName = artist?.name?.takeIf { it.isNotBlank() } ?: return null
        val cover = album?.coverBig ?: album?.coverXl ?: album?.coverMedium
            ?: artist?.pictureBig ?: artist?.pictureMedium
        return Track(
            id = "deezer_$trackId",
            title = name,
            artist = artistName,
            album = album?.title ?: "",
            genre = "",
            region = region,
            durationMs = (durationSec ?: 0) * 1000L,
            coverUrl = cover,
            streamUrl = null, // Never use 30s preview
            providerId = this@DeezerProvider.id,
            sourceType = SourceType.ONLINE_DEEZER,
            isFullStream = true
        )
    }
}
