package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.Playlist
import com.example.domain.model.SourceType
import com.example.domain.model.Track

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val region: String,
    val durationMs: Long,
    val coverUrl: String?,
    val streamUrl: String?,
    val providerId: String,
    val sourceTypeName: String,
    val isFullStream: Boolean,
    val isLiked: Boolean = false,
    val likedAt: Long = 0L,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val coverUrl: String?,
    val isSmart: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"]
)
data class PlaylistTrackCrossRef(
    val playlistId: String,
    val trackId: String,
    val addedAt: Long = System.currentTimeMillis()
)

data class PlaylistWithCountRow(
    val id: String,
    val name: String,
    val description: String,
    val coverUrl: String?,
    val isSmart: Boolean,
    val createdAt: Long,
    @ColumnInfo(name = "trackCount") val trackCount: Int
)

fun TrackEntity.toDomain(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    region = region,
    durationMs = durationMs,
    coverUrl = coverUrl,
    streamUrl = streamUrl,
    providerId = providerId,
    sourceType = runCatching { SourceType.valueOf(sourceTypeName) }.getOrDefault(SourceType.ONLINE_ITUNES),
    isFullStream = isFullStream
)

fun Track.toEntity(
    isLiked: Boolean = false,
    likedAt: Long = 0L,
    playCount: Int = 0,
    lastPlayedAt: Long = 0L
): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    region = region,
    durationMs = durationMs,
    coverUrl = coverUrl,
    streamUrl = streamUrl,
    providerId = providerId,
    sourceTypeName = sourceType.name,
    isFullStream = isFullStream,
    isLiked = isLiked,
    likedAt = likedAt,
    playCount = playCount,
    lastPlayedAt = lastPlayedAt
)

fun PlaylistWithCountRow.toDomain(): Playlist = Playlist(
    id = id,
    name = name,
    description = description,
    coverUrl = coverUrl,
    trackCount = trackCount,
    isSmart = isSmart,
    createdAt = createdAt
)
