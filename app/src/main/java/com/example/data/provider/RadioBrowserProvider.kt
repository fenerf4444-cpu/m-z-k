package com.example.data.provider

import com.example.data.remote.RadioBrowserApiService
import com.example.data.remote.RadioStationDto
import com.example.data.remote.StreamProbe
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.StreamingProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * Live 24/7 Turkish & World Music Radio provider via Radio Browser Open API
 * with automatic multi-mirror failover (de2 -> fi1 -> at1 -> de1).
 */
class RadioBrowserProvider(
    private val api: RadioBrowserApiService,
    private val streamProbe: StreamProbe? = null
) : StreamingProvider {

    override val id: String = "radio"
    override val displayName: String = "Canlı Radyo İstasyonları"

    @Volatile
    private var preferredMirrorIndex = 0

    suspend fun getTurkishStations(limit: Int = 35): List<Track> = withContext(Dispatchers.IO) {
        val code = URLEncoder.encode("TR", "UTF-8")
        fetchFromMirrors("json/stations/bycountrycodeexact/$code?order=clickcount&reverse=true&hidebroken=true&limit=$limit")
            .mapNotNull { it.toDomainTrack("TR") }
    }

    suspend fun getGlobalMusicStations(tag: String = "pop", limit: Int = 25): List<Track> =
        withContext(Dispatchers.IO) {
            val encodedTag = URLEncoder.encode(tag, "UTF-8")
            fetchFromMirrors("json/stations/bytag/$encodedTag?order=votes&reverse=true&hidebroken=true&limit=$limit")
                .mapNotNull { it.toDomainTrack("GLOBAL") }
        }

    suspend fun searchStations(query: String): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        fetchFromMirrors("json/stations/search?name=$encoded&order=clickcount&reverse=true&hidebroken=true&limit=25")
            .mapNotNull { it.toDomainTrack("GLOBAL") }
    }

    private suspend fun fetchFromMirrors(relativePath: String): List<RadioStationDto> {
        val start = preferredMirrorIndex
        for (offset in MIRRORS.indices) {
            val idx = (start + offset) % MIRRORS.size
            val base = MIRRORS[idx]
            val result = runCatching { api.getStationsByUrl("$base/$relativePath") }.getOrNull()
            if (!result.isNullOrEmpty()) {
                preferredMirrorIndex = idx
                return result
            }
        }
        return emptyList()
    }

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.LIVE_RADIO && !track.streamUrl.isNullOrBlank()
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val url = track.streamUrl ?: return null
        if (streamProbe != null && !streamProbe.isLiveStreamPlayable(url)) return null
        val isHls = url.contains(".m3u8", ignoreCase = true) ||
            track.genre.contains("HLS", ignoreCase = true)
        return ResolvedStream(
            url = url,
            qualityLabel = track.genre.ifBlank { "Canlı Yayın" },
            format = if (isHls) "hls" else "radio",
            isPreviewOnly = false
        )
    }

    private fun RadioStationDto.toDomainTrack(region: String): Track? {
        val uuid = stationUuid ?: return null
        val stationName = name?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val stream = (urlResolved ?: url)?.takeIf { it.isNotBlank() } ?: return null
        val kbps = bitrate?.takeIf { it > 0 }?.let { "$it kbps" } ?: "Canlı"
        val isHls = stream.contains(".m3u8", ignoreCase = true)
        val codecLabel = codec?.takeIf { it.isNotBlank() }
            ?: if (isHls) "HLS" else "MP3"
        return Track(
            id = "radio_$uuid",
            title = stationName,
            artist = tags?.split(",")?.take(2)?.joinToString(" • ")?.ifBlank { "Canlı Radyo" } ?: "Canlı Radyo",
            album = countryCode ?: region,
            genre = "$codecLabel $kbps",
            region = region,
            durationMs = 0L,
            coverUrl = favicon?.takeIf { it.startsWith("http") },
            streamUrl = stream,
            providerId = id,
            sourceType = SourceType.LIVE_RADIO,
            isFullStream = true
        )
    }

    companion object {
        val MIRRORS = listOf(
            "https://de2.api.radio-browser.info",
            "https://fi1.api.radio-browser.info",
            "https://at1.api.radio-browser.info",
            "https://de1.api.radio-browser.info"
        )
    }
}
