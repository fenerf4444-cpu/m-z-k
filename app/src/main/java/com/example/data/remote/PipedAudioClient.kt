package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@JsonClass(generateAdapter = true)
data class PipedSearchResponse(
    @Json(name = "items") val items: List<PipedSearchItem> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PipedSearchItem(
    @Json(name = "url") val url: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "uploaderName") val uploaderName: String? = null,
    @Json(name = "duration") val duration: Long? = null,
    @Json(name = "thumbnail") val thumbnail: String? = null
)

@JsonClass(generateAdapter = true)
data class PipedStreamsResponse(
    @Json(name = "title") val title: String? = null,
    @Json(name = "uploader") val uploader: String? = null,
    @Json(name = "duration") val duration: Long? = null,
    @Json(name = "thumbnailUrl") val thumbnailUrl: String? = null,
    @Json(name = "audioStreams") val audioStreams: List<PipedAudioStream> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PipedAudioStream(
    @Json(name = "url") val url: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "quality") val quality: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "bitrate") val bitrate: Int? = null,
    @Json(name = "codec") val codec: String? = null
)

@JsonClass(generateAdapter = true)
data class InvidiousSearchItem(
    @Json(name = "type") val type: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "videoId") val videoId: String? = null,
    @Json(name = "author") val author: String? = null,
    @Json(name = "lengthSeconds") val lengthSeconds: Long? = null,
    @Json(name = "videoThumbnails") val thumbnails: List<InvidiousThumbnail>? = null
)

@JsonClass(generateAdapter = true)
data class InvidiousThumbnail(
    @Json(name = "url") val url: String? = null,
    @Json(name = "quality") val quality: String? = null
)

@JsonClass(generateAdapter = true)
data class InvidiousVideoResponse(
    @Json(name = "title") val title: String? = null,
    @Json(name = "lengthSeconds") val lengthSeconds: Long? = null,
    @Json(name = "adaptiveFormats") val adaptiveFormats: List<InvidiousFormat> = emptyList()
)

@JsonClass(generateAdapter = true)
data class InvidiousFormat(
    @Json(name = "url") val url: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "bitrate") val bitrate: String? = null,
    @Json(name = "audioQuality") val audioQuality: String? = null
)

/**
 * Resilient concurrent Invidious + Piped multi-instance audio resolver.
 * Probes healthy instances concurrently with per-instance failure cooldowns
 * so dead mirrors fail in <5 seconds total instead of blocking for minutes.
 */
class PipedAudioClient(
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient)
) {
    private val fastClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val invidiousInstances = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://inv.tux.pizza",
        "https://yt.artemislena.eu",
        "https://invidious.perennialte.ch",
        "https://invidious.privacyredirect.com"
    )

    private val pipedInstances = listOf(
        "https://pipedapi.kavin.rocks",
        "https://api.piped.private.coffee",
        "https://pipedapi.adminforge.de",
        "https://pipedapi.darkness.services",
        "https://pipedapi.in.projectsegfau.lt"
    )

    private val deadInstancesUntilMs = ConcurrentHashMap<String, Long>()
    private val instanceCooldownMs = 3 * 60 * 1000L

    private fun isInstanceHealthy(base: String): Boolean {
        val until = deadInstancesUntilMs[base] ?: return true
        if (System.currentTimeMillis() >= until) {
            deadInstancesUntilMs.remove(base)
            return true
        }
        return false
    }

    private fun markInstanceDead(base: String) {
        deadInstancesUntilMs[base] = System.currentTimeMillis() + instanceCooldownMs
    }

    private val searchAdapter by lazy { moshi.adapter(PipedSearchResponse::class.java) }
    private val streamsAdapter by lazy { moshi.adapter(PipedStreamsResponse::class.java) }
    private val invSearchAdapter by lazy {
        val listType = Types.newParameterizedType(List::class.java, InvidiousSearchItem::class.java)
        moshi.adapter<List<InvidiousSearchItem>>(listType)
    }
    private val invVideoAdapter by lazy { moshi.adapter(InvidiousVideoResponse::class.java) }

    suspend fun searchMusicItems(query: String, limit: Int = 20): List<PipedSearchItem> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val activeInv = invidiousInstances.filter(::isInstanceHealthy).take(3)
            if (activeInv.isNotEmpty()) {
                val invResults = withTimeoutOrNull(4_500L) {
                    coroutineScope {
                        activeInv.map { base ->
                            async {
                                val url = "$base/api/v1/search?q=$encoded&type=video"
                                val parsed = executeJson(base, url, invSearchAdapter)
                                if (!parsed.isNullOrEmpty()) {
                                    parsed.filter { !it.videoId.isNullOrBlank() && (it.lengthSeconds ?: 0L) >= 45L }
                                        .take(limit)
                                        .map { item ->
                                            PipedSearchItem(
                                                url = "/watch?v=${item.videoId}",
                                                type = "stream",
                                                title = item.title,
                                                uploaderName = item.author,
                                                duration = item.lengthSeconds,
                                                thumbnail = item.thumbnails?.firstOrNull()?.url
                                            )
                                        }
                                } else {
                                    emptyList()
                                }
                            }
                        }.awaitAll()
                    }
                }.orEmpty()
                invResults.firstOrNull { it.isNotEmpty() }?.let { return@withContext it }
            }

            val activePiped = pipedInstances.filter(::isInstanceHealthy).take(3)
            if (activePiped.isNotEmpty()) {
                val pipedResults = withTimeoutOrNull(4_500L) {
                    coroutineScope {
                        activePiped.map { base ->
                            async {
                                val url = "$base/search?q=$encoded&filter=music_songs"
                                val parsed = executeJson(base, url, searchAdapter)
                                parsed?.items
                                    ?.filter { (it.duration ?: 0L) >= 45L }
                                    ?.take(limit)
                                    .orEmpty()
                            }
                        }.awaitAll()
                    }
                }.orEmpty()
                pipedResults.firstOrNull { it.isNotEmpty() }?.let { return@withContext it }
            }
            emptyList()
        }

    fun isBlacklisted(url: String): Boolean = streamProbe.isBlacklisted(url)

    suspend fun resolveBestAudioStream(videoId: String): PipedAudioStream? =
        withContext(Dispatchers.IO) {
            val activeInv = invidiousInstances.filter(::isInstanceHealthy).take(3)
            if (activeInv.isNotEmpty()) {
                val invResolved = withTimeoutOrNull(5_000L) {
                    coroutineScope {
                        activeInv.map { base ->
                            async {
                                val url = "$base/api/v1/videos/$videoId?local=true"
                                val parsed = executeJson(base, url, invVideoAdapter)
                                val candidates = parsed?.adaptiveFormats
                                    ?.filter { fmt ->
                                        !fmt.url.isNullOrBlank() &&
                                            fmt.type.orEmpty().startsWith("audio/", ignoreCase = true)
                                    }
                                    ?.sortedWith(
                                        compareByDescending<InvidiousFormat> {
                                            val t = it.type.orEmpty()
                                            when {
                                                t.contains("mp4", true) -> 3
                                                t.contains("opus", true) || t.contains("webm", true) -> 2
                                                else -> 1
                                            }
                                        }.thenByDescending { it.bitrate?.toIntOrNull() ?: 0 }
                                    )
                                    .orEmpty()

                                for (fmt in candidates.take(2)) {
                                    val rawUrl = fmt.url ?: continue
                                    val fullUrl = when {
                                        rawUrl.startsWith("http", ignoreCase = true) -> rawUrl
                                        rawUrl.startsWith("/") -> "$base$rawUrl"
                                        else -> "$base/$rawUrl"
                                    }
                                    val ua = NewPipeExtractorEngine.inferUserAgentFromUrl(fullUrl)
                                    if (!streamProbe.isPlayable(fullUrl, ua)) continue

                                    val mime = fmt.type.orEmpty()
                                    return@async PipedAudioStream(
                                        url = fullUrl,
                                        format = if (mime.contains("mp4", true)) "m4a" else "webm",
                                        quality = fmt.audioQuality,
                                        mimeType = mime,
                                        bitrate = fmt.bitrate?.toIntOrNull() ?: 128_000,
                                        codec = if (mime.contains("mp4", true)) "AAC" else "OPUS"
                                    )
                                }
                                null
                            }
                        }.awaitAll().firstOrNull { it != null }
                    }
                }
                if (invResolved != null) return@withContext invResolved
            }

            val activePiped = pipedInstances.filter(::isInstanceHealthy).take(3)
            if (activePiped.isNotEmpty()) {
                val pipedResolved = withTimeoutOrNull(5_000L) {
                    coroutineScope {
                        activePiped.map { base ->
                            async {
                                val url = "$base/streams/$videoId"
                                val parsed = executeJson(base, url, streamsAdapter)
                                val candidates = parsed?.audioStreams
                                    ?.filter { !it.url.isNullOrBlank() }
                                    ?.sortedWith(
                                        compareByDescending<PipedAudioStream> {
                                            val mime = it.mimeType.orEmpty()
                                            when {
                                                mime.contains("mp4", ignoreCase = true) -> 3
                                                mime.contains("opus", ignoreCase = true) || mime.contains("webm", ignoreCase = true) -> 2
                                                else -> 0
                                            }
                                        }.thenByDescending { it.bitrate ?: 0 }
                                    )
                                    .orEmpty()

                                for (stream in candidates.take(2)) {
                                    val streamUrl = stream.url ?: continue
                                    val ua = NewPipeExtractorEngine.inferUserAgentFromUrl(streamUrl)
                                    if (streamProbe.isPlayable(streamUrl, ua)) {
                                        return@async stream
                                    }
                                }
                                null
                            }
                        }.awaitAll().firstOrNull { it != null }
                    }
                }
                if (pipedResolved != null) return@withContext pipedResolved
            }

            null
        }

    suspend fun findAndResolveTrackAudio(
        title: String,
        artist: String,
        expectedDurationSec: Long
    ): PipedAudioStream? {
        val cleanQuery = "$artist - $title".trim()
        val candidates = searchMusicItems(cleanQuery, limit = 6)
            .filter { item ->
                val dur = item.duration ?: 0L
                expectedDurationSec < 70L || dur >= 55L
            }
        if (candidates.isEmpty()) return null

        val ranked = candidates.sortedBy { item ->
            val durDiff = if (expectedDurationSec > 0 && (item.duration ?: 0L) > 0L) {
                abs((item.duration ?: 0L) - expectedDurationSec)
            } else 15L
            val titleBonus = if (item.title.orEmpty().contains(title, ignoreCase = true)) 0L else 20L
            durDiff + titleBonus
        }

        for (candidate in ranked.take(2)) {
            val vid = extractVideoId(candidate.url) ?: continue
            val stream = resolveBestAudioStream(vid)
            if (stream != null) return stream
        }
        return null
    }

    fun extractVideoId(itemUrl: String?): String? {
        if (itemUrl.isNullOrBlank()) return null
        val normalized = if (itemUrl.startsWith("http", ignoreCase = true)) itemUrl else "https://piped.video$itemUrl"
        val parsed = normalized.toHttpUrlOrNull()
        return parsed?.queryParameter("v")
            ?: itemUrl.substringAfter("v=", "").substringBefore("&").takeIf { it.isNotBlank() }
            ?: itemUrl.substringAfterLast("/").takeIf { it.isNotBlank() }
    }

    private fun <T> executeJson(
        baseInstance: String,
        url: String,
        adapter: com.squareup.moshi.JsonAdapter<T>
    ): T? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "MelodiAndroid/1.0")
                .get()
                .build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    if (resp.code >= 400) markInstanceDead(baseInstance)
                    return@runCatching null
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@runCatching null
                adapter.fromJson(body)
            }
        }.onFailure {
            markInstanceDead(baseInstance)
        }.getOrNull()
    }
}
