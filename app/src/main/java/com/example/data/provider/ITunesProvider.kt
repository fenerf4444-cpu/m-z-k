package com.example.data.provider

import com.example.data.remote.ITunesApiService
import com.example.data.remote.ITunesTrackDto
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/**
 * Pure MetadataProvider backed by iTunes Search API (Turkish + Global catalog).
 * Never serves 30-second preview audio; full-length audio is resolved via Stage-2
 * full-stream providers (Navidrome / Piped / Invidious / Audius).
 */
class ITunesProvider(
    private val api: ITunesApiService
) : MetadataProvider {

    override val id: String = "itunes"
    override val displayName: String = "iTunes Global & TR Katalog"
    override val description: String = "Türkçe ve dünya kataloğu için yüksek çözünürlüklü albüm ve parça kataloğu"

    override suspend fun searchTracks(query: String, limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val trDeferred = async {
                runCatching {
                    api.searchTracks(term = query, country = "TR", limit = limit).results
                        .mapNotNull { it.toDomainTrack("TR") }
                }.getOrDefault(emptyList())
            }
            val globalDeferred = async {
                runCatching {
                    api.searchTracks(term = query, country = "US", limit = (limit / 2).coerceAtLeast(8)).results
                        .mapNotNull { it.toDomainTrack("GLOBAL") }
                }.getOrDefault(emptyList())
            }
            (trDeferred.await() + globalDeferred.await())
                .distinctBy { "${it.title.lowercase()}_${it.artist.lowercase()}" }
                .take(limit)
        }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            val queries = listOf("Tarkan", "Sezen Aksu", "Mabel Matiz", "Duman", "Ezhel")
            val results = queries.map { q ->
                async {
                    runCatching {
                        api.searchTracks(term = q, country = "TR", limit = 6).results
                            .mapNotNull { it.toDomainTrack("TR") }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
            results.distinctBy { it.id }.shuffled().take(limit)
        }

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            val queries = listOf("The Weeknd", "Daft Punk", "Coldplay", "Dua Lipa")
            val results = queries.map { q ->
                async {
                    runCatching {
                        api.searchTracks(term = q, country = "US", limit = 6).results
                            .mapNotNull { it.toDomainTrack("GLOBAL") }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
            results.distinctBy { it.id }.shuffled().take(limit)
        }

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.searchTracks(term = genreQuery, country = countryCode, limit = limit).results
                    .mapNotNull { it.toDomainTrack(if (countryCode.equals("TR", true)) "TR" else "GLOBAL") }
            }.getOrDefault(emptyList())
        }

    private fun ITunesTrackDto.toDomainTrack(region: String): Track? {
        val idVal = trackId ?: return null
        val name = trackName?.takeIf { it.isNotBlank() } ?: return null
        val artistVal = artistName?.takeIf { it.isNotBlank() } ?: return null
        val highResCover = artworkUrl100
            ?.replace("100x100bb", "600x600bb")
            ?.replace("http://", "https://")
        return Track(
            id = "itunes_$idVal",
            title = name,
            artist = artistVal,
            album = collectionName ?: "",
            genre = primaryGenreName ?: "",
            region = region,
            durationMs = trackTimeMillis ?: 210_000L,
            coverUrl = highResCover,
            streamUrl = null, // Never use 30s previewUrl
            providerId = id,
            sourceType = SourceType.ONLINE_ITUNES,
            isFullStream = true
        )
    }
}
