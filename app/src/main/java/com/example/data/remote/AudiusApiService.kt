package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class AudiusTracksResponse(
    @Json(name = "data") val data: List<AudiusTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AudiusPlaylistsResponse(
    @Json(name = "data") val data: List<AudiusPlaylistDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AudiusPlaylistDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "playlist_name") val playlistName: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "user") val user: AudiusUserDto? = null,
    @Json(name = "artwork") val artwork: AudiusArtworkDto? = null,
    @Json(name = "total_play_count") val playCount: Long? = null
)

@JsonClass(generateAdapter = true)
data class AudiusTrackDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "genre") val genre: String? = null,
    @Json(name = "duration") val durationSeconds: Int? = null,
    @Json(name = "is_streamable") val isStreamable: Boolean? = null,
    @Json(name = "user") val user: AudiusUserDto? = null,
    @Json(name = "artwork") val artwork: AudiusArtworkDto? = null
)

@JsonClass(generateAdapter = true)
data class AudiusUserDto(
    @Json(name = "name") val name: String? = null
)

@JsonClass(generateAdapter = true)
data class AudiusArtworkDto(
    @Json(name = "150x150") val small: String? = null,
    @Json(name = "480x480") val medium: String? = null,
    @Json(name = "1000x1000") val large: String? = null
)

interface AudiusApiService {
    @GET("v1/tracks/search")
    suspend fun searchTracks(
        @Query("query") query: String,
        @Query("app_name") appName: String = "Melodi"
    ): AudiusTracksResponse

    @GET("v1/tracks/trending")
    suspend fun getTrendingTracks(
        @Query("genre") genre: String? = null,
        @Query("time") time: String = "week",
        @Query("app_name") appName: String = "Melodi"
    ): AudiusTracksResponse

    @GET("v1/playlists/trending")
    suspend fun getTrendingPlaylists(
        @Query("time") time: String = "week",
        @Query("app_name") appName: String = "Melodi"
    ): AudiusPlaylistsResponse

    @GET("v1/playlists/{id}/tracks")
    suspend fun getPlaylistTracks(
        @Path("id") playlistId: String,
        @Query("app_name") appName: String = "Melodi"
    ): AudiusTracksResponse
}
