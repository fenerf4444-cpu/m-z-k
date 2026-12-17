package com.example.data.remote

import com.example.domain.model.RemoteCollection
import com.example.domain.model.RemoteCollectionType
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * YouTube Music InnerTube client:
 * 1. `WEB_REMIX` search & charts (`hl=tr, gl=TR` + Global) returning clean Track metadata.
 * 2. Direct multi-client `/youtubei/v1/player` (`ANDROID_VR` -> `IOS`) extraction with
 *    fast timeouts and automatic 403/bot-check circuit breaking.
 */
class InnerTubeMusicService(
    private val okHttpClient: OkHttpClient,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient)
) {
    private val musicBaseUrl = "https://music.youtube.com/youtubei/v1"
    private val youtubeBaseUrl = "https://www.youtube.com/youtubei/v1"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val fastClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var searchBlockedUntilMs: Long = 0L

    @Volatile
    private var playerBlockedUntilMs: Long = 0L

    private val blockCooldownMs = 60 * 1000L

    fun isSearchTemporarilyBlocked(): Boolean = System.currentTimeMillis() < searchBlockedUntilMs

    fun isPlayerTemporarilyBlocked(): Boolean = System.currentTimeMillis() < playerBlockedUntilMs

    private data class PlayerClientProfile(
        val clientName: String,
        val clientVersion: String,
        val clientIdHeader: String,
        val userAgent: String,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val isEmbedded: Boolean = false
    )

    private val playerProfiles = listOf(
        PlayerClientProfile(
            clientName = "ANDROID_VR",
            clientVersion = "1.60.19",
            clientIdHeader = "28",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            osName = "Android",
            osVersion = "12L"
        ),
        PlayerClientProfile(
            clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientVersion = "2.0",
            clientIdHeader = "85",
            userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",
            isEmbedded = true
        ),
        PlayerClientProfile(
            clientName = "ANDROID_MUSIC",
            clientVersion = "7.02.52",
            clientIdHeader = "21",
            userAgent = "com.google.android.apps.youtube.music/7.02.52 (Linux; U; Android 13) gzip",
            deviceMake = "Google",
            deviceModel = "Pixel 7",
            osName = "Android",
            osVersion = "13"
        ),
        PlayerClientProfile(
            clientName = "IOS",
            clientVersion = "20.10.4",
            clientIdHeader = "5",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            osName = "iPhone",
            osVersion = "18.3.2.22D82"
        )
    )

    suspend fun searchSongs(
        query: String,
        regionCode: String = "TR",
        limit: Int = 20
    ): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank() || isSearchTemporarilyBlocked()) return@withContext emptyList()
        val filtered = executeSearch(query, regionCode, limit, params = "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D")
        if (filtered.isNotEmpty() || isSearchTemporarilyBlocked()) return@withContext filtered
        executeSearch(query, regionCode, limit, params = null)
    }

    private fun executeSearch(
        query: String,
        regionCode: String,
        limit: Int,
        params: String?
    ): List<Track> = runCatching {
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20250310.01.00")
                    put("hl", if (regionCode.equals("TR", ignoreCase = true)) "tr" else "en")
                    put("gl", regionCode.uppercase())
                })
            })
            put("query", query)
            if (params != null) put("params", params)
        }

        val req = Request.Builder()
            .url("$musicBaseUrl/search?prettyPrint=false")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", "1.20250310.01.00")
            .build()

        fastClient.newCall(req).execute().use { resp ->
            if (resp.code == 403 || resp.code == 429) {
                searchBlockedUntilMs = System.currentTimeMillis() + blockCooldownMs
                return emptyList()
            }
            if (!resp.isSuccessful) return emptyList()
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) return emptyList()
            parseSearchResults(raw, regionCode, limit)
        }
    }.getOrDefault(emptyList())

    suspend fun searchPlaylists(
        query: String,
        regionCode: String = "TR",
        limit: Int = 6
    ): List<RemoteCollection> = withContext(Dispatchers.IO) {
        if (query.isBlank() || isSearchTemporarilyBlocked()) return@withContext emptyList()
        val community = executePlaylistSearch(query, regionCode, limit, "EgeKAQQoADgBagwQDhAKEAMQBBAJEAU%3D")
        if (community.isNotEmpty() || isSearchTemporarilyBlocked()) return@withContext community
        executePlaylistSearch(query, regionCode, limit, "EgWKAQIoAWoKEAMQBBAJEAoQBQ%3D%3D")
    }

    private fun executePlaylistSearch(
        query: String,
        regionCode: String,
        limit: Int,
        params: String
    ): List<RemoteCollection> = runCatching {
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20250310.01.00")
                    put("hl", if (regionCode.equals("TR", ignoreCase = true)) "tr" else "en")
                    put("gl", regionCode.uppercase())
                })
            })
            put("query", query)
            put("params", params)
        }

        val req = Request.Builder()
            .url("$musicBaseUrl/search?prettyPrint=false")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", "1.20250310.01.00")
            .build()

        fastClient.newCall(req).execute().use { resp ->
            if (resp.code == 403 || resp.code == 429) {
                searchBlockedUntilMs = System.currentTimeMillis() + blockCooldownMs
                return emptyList()
            }
            if (!resp.isSuccessful) return emptyList()
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) return emptyList()
            parsePlaylistSearchResults(raw, regionCode, limit)
        }
    }.getOrDefault(emptyList())

    suspend fun getPlaylistTracks(
        playlistId: String,
        regionCode: String = "TR",
        limit: Int = 60
    ): List<Track> = withContext(Dispatchers.IO) {
        if (playlistId.isBlank() || isSearchTemporarilyBlocked()) return@withContext emptyList()
        val browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
        runCatching {
            val payload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20250310.01.00")
                        put("hl", if (regionCode.equals("TR", ignoreCase = true)) "tr" else "en")
                        put("gl", regionCode.uppercase())
                    })
                })
                put("browseId", browseId)
            }
            val req = Request.Builder()
                .url("$musicBaseUrl/browse?prettyPrint=false")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", "1.20250310.01.00")
                .build()

            fastClient.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429) {
                    searchBlockedUntilMs = System.currentTimeMillis() + blockCooldownMs
                    return@runCatching emptyList()
                }
                if (!resp.isSuccessful) return@runCatching emptyList()
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@runCatching emptyList()
                parseBrowsePlaylistTracks(raw, regionCode, limit)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun getUpNextRadio(
        videoId: String,
        regionCode: String = "TR",
        limit: Int = 12
    ): List<Track> = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || isSearchTemporarilyBlocked()) return@withContext emptyList()
        runCatching {
            val payload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20250310.01.00")
                        put("hl", if (regionCode.equals("TR", ignoreCase = true)) "tr" else "en")
                        put("gl", regionCode.uppercase())
                    })
                })
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("isAudioOnly", true)
            }
            val req = Request.Builder()
                .url("$musicBaseUrl/next?prettyPrint=false")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", "1.20250310.01.00")
                .build()

            fastClient.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429) {
                    searchBlockedUntilMs = System.currentTimeMillis() + blockCooldownMs
                    return@runCatching emptyList()
                }
                if (!resp.isSuccessful) return@runCatching emptyList()
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@runCatching emptyList()
                parseNextRadioTracks(raw, videoId, regionCode, limit)
            }
        }.getOrDefault(emptyList())
    }

    private data class CandidateFormat(
        val url: String,
        val bitrate: Int,
        val mime: String,
        val score: Int
    )

    suspend fun resolvePlayerDirect(
        videoId: String,
        expectedDurationSec: Long = 0L
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || isPlayerTemporarilyBlocked()) return@withContext null

        var hardBlocks = 0
        for (profile in playerProfiles) {
            if (isPlayerTemporarilyBlocked()) break
            val candidates = runCatching {
                val payload = JSONObject().apply {
                    put("context", JSONObject().apply {
                        put("client", JSONObject().apply {
                            put("clientName", profile.clientName)
                            put("clientVersion", profile.clientVersion)
                            put("hl", "tr")
                            put("gl", "TR")
                            profile.deviceMake?.let { put("deviceMake", it) }
                            profile.deviceModel?.let { put("deviceModel", it) }
                            profile.osName?.let { put("osName", it) }
                            profile.osVersion?.let { put("osVersion", it) }
                        })
                        if (profile.isEmbedded) {
                            put("thirdParty", JSONObject().apply {
                                put("embedUrl", "https://www.youtube.com/embed/$videoId")
                            })
                        }
                    })
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                }

                val playerEndpoint = if (profile.clientName == "ANDROID_MUSIC") {
                    "$musicBaseUrl/player?prettyPrint=false"
                } else {
                    "$youtubeBaseUrl/player?prettyPrint=false"
                }
                val req = Request.Builder()
                    .url(playerEndpoint)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .header("User-Agent", profile.userAgent)
                    .header("X-YouTube-Client-Name", profile.clientIdHeader)
                    .header("X-YouTube-Client-Version", profile.clientVersion)
                    .apply {
                        if (profile.clientName == "ANDROID_MUSIC") {
                            header("Origin", "https://music.youtube.com")
                            header("Referer", "https://music.youtube.com/")
                        }
                    }
                    .build()

                fastClient.newCall(req).execute().use { resp ->
                    if (resp.code == 403 || resp.code == 429) {
                        hardBlocks++
                        if (hardBlocks >= 2) {
                            playerBlockedUntilMs = System.currentTimeMillis() + blockCooldownMs
                        }
                        return@runCatching emptyList()
                    }
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val raw = resp.body?.string().orEmpty()
                    if (raw.isBlank()) return@runCatching emptyList()
                    val root = JSONObject(raw)

                    val status = root.optJSONObject("playabilityStatus")?.optString("status")
                    if (status != null && !status.equals("OK", ignoreCase = true)) {
                        if (status.equals("LOGIN_REQUIRED", ignoreCase = true)) {
                            hardBlocks++
                            if (hardBlocks >= 2) {
                                playerBlockedUntilMs = System.currentTimeMillis() + blockCooldownMs
                            }
                        }
                        return@runCatching emptyList()
                    }

                    val lengthSec = root.optJSONObject("videoDetails")
                        ?.optString("lengthSeconds")
                        ?.toLongOrNull() ?: 0L
                    if (expectedDurationSec >= 70L && lengthSec in 1L..54L) {
                        return@runCatching emptyList()
                    }

                    val adaptive = root.optJSONObject("streamingData")
                        ?.optJSONArray("adaptiveFormats")
                        ?: return@runCatching emptyList()

                    buildList {
                        for (i in 0 until adaptive.length()) {
                            val fmt = adaptive.optJSONObject(i) ?: continue
                            val url = fmt.optString("url").takeIf { it.startsWith("http") } ?: continue
                            val mime = fmt.optString("mimeType")
                            if (!mime.startsWith("audio/", ignoreCase = true)) continue
                            val bitrate = fmt.optInt("bitrate", 0)
                            val codecPref = when {
                                mime.contains("mp4", ignoreCase = true) -> 3
                                mime.contains("opus", ignoreCase = true) || mime.contains("webm", ignoreCase = true) -> 2
                                else -> 1
                            }
                            add(
                                CandidateFormat(
                                    url = url,
                                    bitrate = bitrate,
                                    mime = mime,
                                    score = codecPref * 1_000_000 + bitrate
                                )
                            )
                        }
                    }.sortedByDescending { it.score }.take(3)
                }
            }.getOrElse {
                // Timeouts / dropped connections on a flaky mobile network are not a YouTube block.
                // Counting them used to switch the whole YouTube player off for minutes.
                emptyList()
            }

            val referer = if (profile.isEmbedded) "https://www.youtube.com/" else null
            for (cand in candidates) {
                if (!streamProbe.isPlayable(cand.url, profile.userAgent, referer)) continue
                val kbps = (cand.bitrate / 1000).coerceAtLeast(64)
                val isOpus = cand.mime.contains("opus", true) || cand.mime.contains("webm", true)
                return@withContext ResolvedStream(
                    url = cand.url,
                    qualityLabel = "YTMusic ${if (isOpus) "OPUS" else "AAC"} $kbps kbps",
                    format = if (isOpus) "webm" else "m4a",
                    isPreviewOnly = false,
                    userAgent = profile.userAgent,
                    referer = referer
                )
            }
        }
        null
    }

    private fun parseSearchResults(rawJson: String, regionCode: String, limit: Int): List<Track> {
        val root = JSONObject(rawJson)
        val itemsOut = mutableListOf<Track>()

        val tabs = root.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")
            ?: return emptyList()

        for (i in 0 until tabs.length()) {
            val tabContent = tabs.optJSONObject(i)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?: continue
            val sections = tabContent.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: continue
            for (s in 0 until sections.length()) {
                val shelfContents = sections.optJSONObject(s)
                    ?.optJSONObject("musicShelfRenderer")
                    ?.optJSONArray("contents")
                    ?: continue
                for (c in 0 until shelfContents.length()) {
                    val renderer = shelfContents.optJSONObject(c)
                        ?.optJSONObject("musicResponsiveListItemRenderer")
                        ?: continue
                    parseMusicItemRenderer(renderer, regionCode)?.let { itemsOut.add(it) }
                    if (itemsOut.size >= limit) return itemsOut
                }
            }
        }
        return itemsOut
    }

    private fun parsePlaylistSearchResults(
        rawJson: String,
        regionCode: String,
        limit: Int
    ): List<RemoteCollection> {
        val root = JSONObject(rawJson)
        val out = mutableListOf<RemoteCollection>()
        val isTr = regionCode.equals("TR", ignoreCase = true)

        val tabs = root.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")
            ?: return emptyList()

        for (i in 0 until tabs.length()) {
            val sections = tabs.optJSONObject(i)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: continue
            for (s in 0 until sections.length()) {
                val shelfContents = sections.optJSONObject(s)
                    ?.optJSONObject("musicShelfRenderer")
                    ?.optJSONArray("contents")
                    ?: continue
                for (c in 0 until shelfContents.length()) {
                    val renderer = shelfContents.optJSONObject(c)
                        ?.optJSONObject("musicResponsiveListItemRenderer")
                        ?: continue
                    val browseId = renderer.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        ?.takeIf { it.isNotBlank() }
                        ?: continue
                    val flexColumns = renderer.optJSONArray("flexColumns") ?: continue
                    val title = extractRunsText(flexColumns.optJSONObject(0)).takeIf { it.isNotBlank() } ?: continue
                    val subtitleRuns = extractAllRuns(flexColumns.optJSONObject(1))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && it != "•" }
                    val subtitle = subtitleRuns.joinToString(" • ").ifBlank { "YouTube Music" }

                    val thumbnails = renderer.optJSONObject("thumbnail")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                    val rawCover = thumbnails?.optJSONObject((thumbnails.length() - 1).coerceAtLeast(0))?.optString("url")
                    val coverUrl = rawCover?.replace("w60-h60", "w544-h544")
                        ?.replace("w120-h120", "w544-h544")

                    out.add(
                        RemoteCollection(
                            id = browseId,
                            title = title,
                            subtitle = subtitle,
                            coverUrl = coverUrl,
                            trackCount = 0,
                            type = RemoteCollectionType.YTMUSIC_PLAYLIST,
                            region = if (isTr) "TR" else "GLOBAL",
                            accentHex = if (isTr) 0xFF1DB954 else 0xFFE11D48
                        )
                    )
                    if (out.size >= limit) return out
                }
            }
        }
        return out
    }

    private fun parseBrowsePlaylistTracks(
        rawJson: String,
        regionCode: String,
        limit: Int
    ): List<Track> {
        val root = JSONObject(rawJson)
        val out = mutableListOf<Track>()

        val singleColumn = root.optJSONObject("contents")?.optJSONObject("singleColumnBrowseResultsRenderer")
        val twoColumn = root.optJSONObject("contents")?.optJSONObject("twoColumnBrowseResultsRenderer")

        val sectionContainers = mutableListOf<JSONArray>()
        singleColumn?.optJSONArray("tabs")?.let { tabs ->
            for (i in 0 until tabs.length()) {
                tabs.optJSONObject(i)?.optJSONObject("tabRenderer")?.optJSONObject("content")
                    ?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
                    ?.let { sectionContainers.add(it) }
            }
        }
        twoColumn?.optJSONObject("secondaryContents")?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
            ?.let { sectionContainers.add(it) }

        for (sections in sectionContainers) {
            for (s in 0 until sections.length()) {
                val sec = sections.optJSONObject(s) ?: continue
                val shelfContents = sec.optJSONObject("musicPlaylistShelfRenderer")?.optJSONArray("contents")
                    ?: sec.optJSONObject("musicShelfRenderer")?.optJSONArray("contents")
                    ?: continue
                for (c in 0 until shelfContents.length()) {
                    val renderer = shelfContents.optJSONObject(c)
                        ?.optJSONObject("musicResponsiveListItemRenderer")
                        ?: continue
                    parseMusicItemRenderer(renderer, regionCode)?.let { out.add(it) }
                    if (out.size >= limit) return out
                }
            }
        }
        return out
    }

    private fun parseNextRadioTracks(
        rawJson: String,
        seedVideoId: String,
        regionCode: String,
        limit: Int
    ): List<Track> {
        val root = JSONObject(rawJson)
        val out = mutableListOf<Track>()
        val tabs = root.optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs")
            ?: return emptyList()

        for (i in 0 until tabs.length()) {
            val contents = tabs.optJSONObject(i)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicQueueRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("playlistPanelRenderer")
                ?.optJSONArray("contents")
                ?: continue

            for (c in 0 until contents.length()) {
                val item = contents.optJSONObject(c)?.optJSONObject("playlistPanelVideoRenderer") ?: continue
                val vid = item.optString("videoId").takeIf { it.isNotBlank() && it != seedVideoId } ?: continue
                val title = extractPlainRuns(item.optJSONObject("title")).takeIf { it.isNotBlank() } ?: continue
                val byline = extractPlainRuns(item.optJSONObject("longBylineText"))
                    .ifBlank { extractPlainRuns(item.optJSONObject("shortBylineText")) }
                val artist = byline.split("•").firstOrNull()?.trim().orEmpty().ifBlank { "YouTube Music" }
                val lengthText = extractPlainRuns(item.optJSONObject("lengthText"))
                val durationMs = parseDurationMs(lengthText)
                if (durationMs in 1L..54_999L) continue

                val thumbs = item.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                val coverUrl = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
                    ?.replace("w60-h60", "w544-h544")
                    ?.replace("w120-h120", "w544-h544")

                out.add(
                    Track(
                        id = "ytm_$vid",
                        title = title,
                        artist = artist,
                        album = "Up Next Radyo",
                        genre = "YouTube Music",
                        region = if (regionCode.equals("TR", ignoreCase = true)) "TR" else "GLOBAL",
                        durationMs = durationMs,
                        coverUrl = coverUrl,
                        streamUrl = vid,
                        providerId = "ytmusic",
                        sourceType = SourceType.ONLINE_YTMUSIC,
                        isFullStream = true
                    )
                )
                if (out.size >= limit) return out
            }
        }
        return out
    }

    private fun extractPlainRuns(textObj: JSONObject?): String {
        val runs = textObj?.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun parseMusicItemRenderer(renderer: JSONObject, regionCode: String): Track? {
        val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: return null

        val flexColumns = renderer.optJSONArray("flexColumns") ?: return null
        val title = extractRunsText(flexColumns.optJSONObject(0)).takeIf { it.isNotBlank() } ?: return null
        val subtitleRuns = extractAllRuns(flexColumns.optJSONObject(1))

        val cleanParts = subtitleRuns.map { it.trim() }.filter { it.isNotEmpty() && it != "•" }
        val durationPart = cleanParts.lastOrNull { isDurationText(it) }
        val durationMs = parseDurationMs(durationPart)
        if (durationMs in 1L..54_999L) return null

        val metaParts = cleanParts.filterNot {
            isDurationText(it) || it.endsWith("plays", true) || it.endsWith("dinleme", true) || it.endsWith("görüntüleme", true)
        }
        val artist = metaParts.firstOrNull().orEmpty().ifBlank { "YouTube Music" }
        val album = metaParts.getOrNull(1).orEmpty().ifBlank { "YouTube Music" }

        val thumbnails = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
        val rawCover = thumbnails?.optJSONObject((thumbnails.length() - 1).coerceAtLeast(0))?.optString("url")
        val coverUrl = rawCover?.replace("w60-h60", "w544-h544")
            ?.replace("w120-h120", "w544-h544")

        return Track(
            id = "ytm_$videoId",
            title = title,
            artist = artist,
            album = album,
            genre = "YouTube Music",
            region = if (regionCode.equals("TR", ignoreCase = true)) "TR" else "GLOBAL",
            durationMs = durationMs,
            coverUrl = coverUrl,
            streamUrl = videoId,
            providerId = "ytmusic",
            sourceType = SourceType.ONLINE_YTMUSIC,
            isFullStream = true
        )
    }

    private fun extractRunsText(columnObj: JSONObject?): String {
        val runs = columnObj?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
            ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun extractAllRuns(columnObj: JSONObject?): List<String> {
        val runs: JSONArray = columnObj?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
            ?: return emptyList()
        return buildList {
            for (i in 0 until runs.length()) {
                val txt = runs.optJSONObject(i)?.optString("text").orEmpty()
                if (txt.isNotBlank()) add(txt)
            }
        }
    }

    private fun isDurationText(text: String): Boolean =
        text.matches(Regex("""^\d{1,2}(:\d{2}){1,2}$"""))

    private fun parseDurationMs(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val parts = text.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }
}
