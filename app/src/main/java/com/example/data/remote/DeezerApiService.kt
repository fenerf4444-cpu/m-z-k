package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class DeezerTracksResponse(
    @Json(name = "data") val data: List<DeezerTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DeezerPlaylistsResponse(
    @Json(name = "data") val data: List<DeezerPlaylistDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DeezerAlbumsResponse(
    @Json(name = "data") val data: List<DeezerAlbumDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DeezerTrackDto(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "duration") val durationSec: Int? = null,
    @Json(name = "preview") val preview: String? = null,
    @Json(name = "artist") val artist: DeezerArtistDto? = null,
    @Json(name = "album") val album: DeezerAlbumDto? = null
)

@JsonClass(generateAdapter = true)
data class DeezerArtistDto(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "picture_medium") val pictureMedium: String? = null,
    @Json(name = "picture_big") val pictureBig: String? = null
)

@JsonClass(generateAdapter = true)
data class DeezerAlbumDto(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "cover_medium") val coverMedium: String? = null,
    @Json(name = "cover_big") val coverBig: String? = null,
    @Json(name = "cover_xl") val coverXl: String? = null,
    @Json(name = "artist") val artist: DeezerArtistDto? = null,
    @Json(name = "nb_tracks") val nbTracks: Int? = null
)

@JsonClass(generateAdapter = true)
data class DeezerPlaylistDto(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "nb_tracks") val nbTracks: Int? = null,
    @Json(name = "picture_medium") val pictureMedium: String? = null,
    @Json(name = "picture_big") val pictureBig: String? = null,
    @Json(name = "picture_xl") val pictureXl: String? = null,
    @Json(name = "user") val user: DeezerUserDto? = null
)

@JsonClass(generateAdapter = true)
data class DeezerUserDto(
    @Json(name = "name") val name: String? = null
)

interface DeezerApiService {
    @GET("chart/0/tracks")
    suspend fun getGlobalChartTracks(
        @Query("limit") limit: Int = 50
    ): DeezerTracksResponse

    @GET("chart/0/playlists")
    suspend fun getGlobalChartPlaylists(
        @Query("limit") limit: Int = 20
    ): DeezerPlaylistsResponse

    @GET("chart/0/albums")
    suspend fun getGlobalChartAlbums(
        @Query("limit") limit: Int = 20
    ): DeezerAlbumsResponse

    @GET("search/track")
    suspend fun searchTracks(
        @Query("q") query: String,
        @Query("limit") limit: Int = 40
    ): DeezerTracksResponse

    @GET("search/playlist")
    suspend fun searchPlaylists(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20
    ): DeezerPlaylistsResponse

    @GET("search/album")
    suspend fun searchAlbums(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20
    ): DeezerAlbumsResponse

    @GET("playlist/{id}/tracks")
    suspend fun getPlaylistTracks(
        @Path("id") playlistId: Long,
        @Query("limit") limit: Int = 100
    ): DeezerTracksResponse

    @GET("album/{id}/tracks")
    suspend fun getAlbumTracks(
        @Path("id") albumId: Long,
        @Query("limit") limit: Int = 50
    ): DeezerTracksResponse
}
