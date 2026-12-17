package com.example.data.remote

import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private class NewPipeOkHttpDownloader(
    private val okHttpClient: OkHttpClient,
    private val onBlocked: () -> Unit
) : Downloader() {

    override fun execute(request: Request): Response {
        val bodyBytes = request.dataToSend()
        val requestBody = when {
            bodyBytes != null -> bodyBytes.toRequestBody()
            request.httpMethod().equals("POST", ignoreCase = true) -> ByteArray(0).toRequestBody()
            else -> null
        }

        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), requestBody)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")

        request.headers().forEach { (headerName, values) ->
            builder.removeHeader(headerName)
            values.forEach { value ->
                builder.addHeader(headerName, value)
            }
        }

        if (request.url().contains("youtubei/v1/player") && bodyBytes != null) {
            val ua = request.headers().entries
                .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                ?.value?.firstOrNull()
            if (!ua.isNullOrBlank()) {
                val bodyText = runCatching { bodyBytes.toString(Charsets.UTF_8) }.getOrNull().orEmpty()
                val match = Regex(""""clientName"\s*:\s*"([^"]+)"""").find(bodyText)
                val clientName = match?.groupValues?.getOrNull(1)
                if (!clientName.isNullOrBlank()) {
                    NewPipeExtractorEngine.recordClientUserAgent(clientName, ua)
                }
            }
        }

        okHttpClient.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) {
                onBlocked()
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            if (resp.code == 403 && request.url().contains("youtube", ignoreCase = true)) {
                onBlocked()
            }
            val responseBody = resp.body?.string().orEmpty()
            if (responseBody.contains("LOGIN_REQUIRED", ignoreCase = true) ||
                responseBody.contains("Sign in to confirm you’re not a bot", ignoreCase = true) ||
                responseBody.contains("Sign in to confirm you're not a bot", ignoreCase = true)
            ) {
                onBlocked()
            }
            val latestUrl = resp.request.url.toString()
            return Response(
                resp.code,
                resp.message,
                resp.headers.toMultimap(),
                responseBody,
                latestUrl
            )
        }
    }
}

/**
 * Native on-device YouTube / YouTube Music audio stream extractor powered by TeamNewPipe NewPipeExtractor v0.27.1.
 * Uses fast timeouts and an IP-block circuit breaker so blocked environments fall back cleanly without hanging.
 */
class NewPipeExtractorEngine(
    okHttpClient: OkHttpClient,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient)
) {
    private val fastClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private data class CachedEntry(val stream: ResolvedStream, val cachedAtMs: Long)

    private val cache = ConcurrentHashMap<String, CachedEntry>()
    private val cacheTtlMs = 2 * 60 * 60 * 1000L

    @Volatile
    private var youtubeBlockedUntilMs: Long = 0L

    @Volatile
    private var initialized = false

    private fun isTemporarilyBlocked(): Boolean = System.currentTimeMillis() < youtubeBlockedUntilMs

    private fun markBlocked() {
        youtubeBlockedUntilMs = System.currentTimeMillis() + 3 * 60 * 1000L
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(
                    NewPipeOkHttpDownloader(fastClient) { markBlocked() },
                    Localization("tr", "TR")
                )
                initialized = true
            }
        }
    }

    fun invalidateCache(key: String) {
        cache.remove(key)
    }

    suspend fun searchTracks(query: String, region: String = "TR", limit: Int = 20): List<Track> =
        withContext(Dispatchers.IO) {
            if (query.isBlank() || isTemporarilyBlocked()) return@withContext emptyList()
            runCatching {
                ensureInitialized()
                val extractor = ServiceList.YouTube.getSearchExtractor(query)
                extractor.fetchPage()
                extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .filter { item ->
                        val titleLower = item.name.orEmpty().lowercase()
                        val isShort = item.duration in 1L..54L ||
                            titleLower.contains("#shorts") ||
                            titleLower.contains("teaser")
                        !isShort && !item.url.isNullOrBlank()
                    }
                    .take(limit)
                    .mapNotNull { item ->
                        val vid = extractVideoId(item.url) ?: return@mapNotNull null
                        val cover = item.thumbnails.lastOrNull()?.url
                        Track(
                            id = "ytm_$vid",
                            title = item.name ?: return@mapNotNull null,
                            artist = item.uploaderName?.removeSuffix(" - Topic").orEmpty().ifBlank { "Müzik" },
                            album = "YouTube Music",
                            genre = "YouTube",
                            region = region,
                            durationMs = item.duration.coerceAtLeast(0L) * 1000L,
                            coverUrl = cover,
                            streamUrl = vid,
                            providerId = "ytmusic",
                            sourceType = SourceType.ONLINE_YTMUSIC,
                            isFullStream = true
                        )
                    }
            }.getOrDefault(emptyList())
        }

    suspend fun getPlaylistTracks(
        playlistIdOrUrl: String,
        region: String = "TR",
        limit: Int = 60
    ): List<Track> = withContext(Dispatchers.IO) {
        if (playlistIdOrUrl.isBlank() || isTemporarilyBlocked()) return@withContext emptyList()
        runCatching {
            ensureInitialized()
            val cleanId = playlistIdOrUrl.removePrefix("VL")
            val url = if (cleanId.startsWith("http", ignoreCase = true)) {
                cleanId
            } else {
                "https://www.youtube.com/playlist?list=$cleanId"
            }
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
            info.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .filter { item ->
                    val titleLower = item.name.orEmpty().lowercase()
                    val isShort = item.duration in 1L..54L ||
                        titleLower.contains("#shorts") ||
                        titleLower.contains("teaser")
                    !isShort && !item.url.isNullOrBlank()
                }
                .take(limit)
                .mapNotNull { item ->
                    val vid = extractVideoId(item.url) ?: return@mapNotNull null
                    val cover = item.thumbnails.lastOrNull()?.url
                    Track(
                        id = "ytm_$vid",
                        title = item.name ?: return@mapNotNull null,
                        artist = item.uploaderName?.removeSuffix(" - Topic").orEmpty().ifBlank { "Müzik" },
                        album = info.name ?: "YouTube Çalma Listesi",
                        genre = "YouTube Music",
                        region = region,
                        durationMs = item.duration.coerceAtLeast(0L) * 1000L,
                        coverUrl = cover,
                        streamUrl = vid,
                        providerId = "ytmusic",
                        sourceType = SourceType.ONLINE_YTMUSIC,
                        isFullStream = true
                    )
                }
        }.getOrDefault(emptyList())
    }

    suspend fun extractAudioByVideoId(
        videoIdOrUrl: String,
        cacheKey: String = videoIdOrUrl,
        expectedDurationSec: Long = 0L
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache[cacheKey]?.let { entry ->
            if (now - entry.cachedAtMs < cacheTtlMs && !streamProbe.isBlacklisted(entry.stream.url)) {
                return@withContext entry.stream
            } else {
                cache.remove(cacheKey)
            }
        }
        if (isTemporarilyBlocked()) return@withContext null

        runCatching {
            ensureInitialized()
            val url = if (videoIdOrUrl.startsWith("http", ignoreCase = true)) {
                videoIdOrUrl
            } else {
                "https://www.youtube.com/watch?v=$videoIdOrUrl"
            }

            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, url)
            val durationSec = streamInfo.duration
            if (expectedDurationSec >= 70L && durationSec in 1L..54L) {
                return@withContext null
            }

            val candidates = selectCandidateAudioStreams(streamInfo.audioStreams)
            for (bestAudio in candidates) {
                val streamUrl = bestAudio.content.takeIf { it.isNotBlank() } ?: continue
                val ua = inferUserAgentFromUrl(streamUrl)
                val referer = if (streamUrl.contains("c=WEB")) "https://www.youtube.com/" else null
                if (!streamProbe.isPlayable(streamUrl, ua, referer)) continue

                val bitrate = bestAudio.averageBitrate.takeIf { it > 0 } ?: 128
                val formatName = bestAudio.format?.suffix?.uppercase() ?: "M4A"
                val resolved = ResolvedStream(
                    url = streamUrl,
                    qualityLabel = "YTMusic $formatName $bitrate kbps",
                    format = bestAudio.format?.suffix ?: "m4a",
                    isPreviewOnly = false,
                    userAgent = ua,
                    referer = referer
                )
                cache[cacheKey] = CachedEntry(resolved, now)
                return@withContext resolved
            }
            null
        }.getOrNull()
    }

    suspend fun searchAndExtract(
        title: String,
        artist: String,
        cacheKey: String,
        expectedDurationSec: Long
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache[cacheKey]?.let { entry ->
            if (now - entry.cachedAtMs < cacheTtlMs && !streamProbe.isBlacklisted(entry.stream.url)) {
                return@withContext entry.stream
            } else {
                cache.remove(cacheKey)
            }
        }
        if (isTemporarilyBlocked()) return@withContext null

        runCatching {
            ensureInitialized()
            val query = "$artist - $title".trim()
            val extractor = ServiceList.YouTube.getSearchExtractor(query)
            extractor.fetchPage()
            val candidates = extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .filter { item ->
                    val dur = item.duration
                    val titleLower = item.name.orEmpty().lowercase()
                    val isSnippet = expectedDurationSec >= 70L && dur in 1L..54L
                    val isShort = titleLower.contains("#shorts") || titleLower.contains("teaser")
                    !isSnippet && !isShort && !item.url.isNullOrBlank()
                }
                .sortedBy { item ->
                    val durDiff = if (expectedDurationSec > 0 && item.duration > 0) {
                        abs(item.duration - expectedDurationSec)
                    } else 15L
                    val titleBonus = if (item.name.orEmpty().contains(title, ignoreCase = true)) 0L else 20L
                    durDiff + titleBonus
                }

            for (candidate in candidates.take(2)) {
                val extracted = extractAudioByVideoId(
                    videoIdOrUrl = candidate.url,
                    cacheKey = cacheKey,
                    expectedDurationSec = expectedDurationSec
                )
                if (extracted != null) return@withContext extracted
            }
            null
        }.getOrNull()
    }

    private fun selectCandidateAudioStreams(streams: List<AudioStream>): List<AudioStream> {
        if (streams.isEmpty()) return emptyList()
        val progressive = streams.filter {
            it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank()
        }
        return progressive.sortedWith(
            compareByDescending<AudioStream> {
                val suffix = it.format?.suffix.orEmpty().lowercase()
                when (suffix) {
                    "m4a", "mp4" -> 3
                    "opus", "webm" -> 2
                    else -> 1
                }
            }.thenByDescending { it.averageBitrate }
        ).take(3)
    }

    private fun extractVideoId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url.substringAfter("v=", "").substringBefore("&").takeIf { it.isNotBlank() }
            ?: url.substringAfterLast("/").takeIf { it.isNotBlank() }
    }

    companion object {
        private val capturedClientUas = ConcurrentHashMap<String, String>()

        fun recordClientUserAgent(clientName: String, userAgent: String) {
            capturedClientUas[clientName.uppercase()] = userAgent
        }

        fun inferUserAgentFromUrl(url: String): String? {
            val cMatch = Regex("""(?:[?&])c=([A-Z0-9_]+)""").find(url)
            val cName = cMatch?.groupValues?.getOrNull(1)?.uppercase()
            if (!cName.isNullOrBlank()) {
                capturedClientUas[cName]?.let { return it }
            }
            return when {
                url.contains("c=ANDROID_VR") ->
                    "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
                url.contains("c=IOS") ->
                    "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)"
                url.contains("c=ANDROID_MUSIC") ->
                    "com.google.android.apps.youtube.music/7.02.52 (Linux; U; Android 13) gzip"
                url.contains("c=ANDROID") ->
                    "com.google.android.youtube/19.29.37 (Linux; U; Android 11) gzip"
                url.contains("c=WEB") || url.contains("c=MWEB") ->
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
                else -> null
            }
        }
    }
}
