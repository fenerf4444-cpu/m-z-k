package com.example.domain.model

enum class SourceType(val label: String, val badge: String) {
    ONLINE_DEEZER("Deezer Katalog", "Deezer"),
    ONLINE_ITUNES("iTunes Katalog", "iTunes"),
    ONLINE_YTMUSIC("YouTube Music", "YouTube"),
    ONLINE_JIOSAAVN("JioSaavn", "320 kbps"),
    ONLINE_AUDIUS("Audius", "320 kbps"),
    ONLINE_HEARTHIS("HearThis.at", "HearThis"),
    ONLINE_SOUNDCLOUD("SoundCloud", "SoundCloud"),
    ONLINE_PIPED("Piped / Invidious", "Piped"),
    ONLINE_ARCHIVE("Internet Archive", "Archive"),
    LIVE_RADIO("Canlı Radyo", "Canlı"),
    LOCAL_SAF("Cihaz Kütüphanesi", "Yerel"),
    SUBSONIC("Navidrome", "Hi-Fi Sunucu")
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val genre: String = "",
    val region: String = "TR", // "TR", "GLOBAL", "LOCAL", "SUBSONIC"
    val durationMs: Long = 0L,
    val coverUrl: String? = null,
    val streamUrl: String? = null,
    val providerId: String = "deezer",
    val sourceType: SourceType = SourceType.ONLINE_DEEZER,
    val isFullStream: Boolean = true
)

data class Playlist(
    val id: String,
    val name: String,
    val description: String = "",
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val isSmart: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

enum class RemoteCollectionType {
    DEEZER_PLAYLIST,
    DEEZER_ALBUM,
    SOUNDCLOUD_PLAYLIST,
    YTMUSIC_PLAYLIST,
    AUDIUS_PLAYLIST,
    ARCHIVE_ITEM,
    SUBSONIC_PLAYLIST,
    SUBSONIC_ALBUM,
    SUBSONIC_ARTIST,
    RADIO_CATEGORY
}

data class RemoteCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val type: RemoteCollectionType,
    val region: String = "TR",
    val accentHex: Long = 0xFF1DB954
)

data class GenreCategory(
    val id: String,
    val title: String,
    val query: String,
    val countryCode: String,
    val colorHex: Long
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class LyricsResult(
    val trackName: String,
    val artistName: String,
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String = ""
)
