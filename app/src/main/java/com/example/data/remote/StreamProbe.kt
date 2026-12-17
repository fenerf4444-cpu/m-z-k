package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Verifies that a candidate audio stream URL actually responds with HTTP 200/206
 * and delivers real audio bytes or HLS manifest (#EXTM3U) using the exact
 * User-Agent / Referer headers ExoPlayer will send, while blacklisting URLs
 * that returned HTTP errors during probe or playback.
 */
class StreamProbe(
    baseClient: OkHttpClient
) {
    private val probeClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val failedUntilMs = ConcurrentHashMap<String, Long>()

    fun markFailed(url: String, ttlMs: Long = 10 * 60 * 1000L) {
        if (url.isBlank()) return
        failedUntilMs[url] = System.currentTimeMillis() + ttlMs
    }

    fun isBlacklisted(url: String): Boolean {
        val until = failedUntilMs[url] ?: return false
        if (System.currentTimeMillis() < until) return true
        failedUntilMs.remove(url)
        return false
    }

    suspend fun isPlayable(
        url: String,
        userAgent: String? = null,
        referer: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!url.startsWith("http", ignoreCase = true)) return@withContext false
        if (isBlacklisted(url)) return@withContext false

        val ok = probeRequest(url, userAgent, referer, useRange = true, isLiveRadio = false)
            ?: probeRequest(url, userAgent, referer, useRange = false, isLiveRadio = false)
            ?: false

        if (!ok) {
            markFailed(url, ttlMs = 3 * 60 * 1000L)
        }
        ok
    }

    suspend fun isLiveStreamPlayable(
        url: String,
        userAgent: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!url.startsWith("http", ignoreCase = true)) return@withContext false
        if (isBlacklisted(url)) return@withContext false

        val ok = probeRequest(url, userAgent, referer = null, useRange = false, isLiveRadio = true) ?: false
        if (!ok) {
            markFailed(url, ttlMs = 3 * 60 * 1000L)
        }
        ok
    }

    /**
     * Returns true if playable, false if rejected, or null if server returned 416/400 on Range
     * so caller may retry once without Range header.
     */
    private fun probeRequest(
        url: String,
        userAgent: String?,
        referer: String?,
        useRange: Boolean,
        isLiveRadio: Boolean
    ): Boolean? = runCatching {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .get()
        if (isLiveRadio) {
            reqBuilder.header("Icy-MetaData", "1")
        }
        if (useRange) {
            reqBuilder.header("Range", "bytes=0-16383")
        }
        if (!userAgent.isNullOrBlank()) {
            reqBuilder.header("User-Agent", userAgent)
        }
        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
        }

        probeClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (useRange && (resp.code == 416 || resp.code == 400)) {
                return@runCatching null
            }
            if (!resp.isSuccessful) return@runCatching false

            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            val isHlsMime = contentType.contains("mpegurl") ||
                contentType.contains("m3u") ||
                url.contains(".m3u8", ignoreCase = true)

            if (!isHlsMime && (
                    contentType.contains("text/html") ||
                        contentType.contains("application/json") ||
                        contentType.contains("application/xml")
                    )
            ) {
                return@runCatching false
            }

            val body = resp.body ?: return@runCatching false
            val stream = body.byteStream()
            val buf = ByteArray(1024)
            val bytesRead = stream.read(buf)
            if (bytesRead <= 0) return@runCatching false

            // Reject accidental HTML / plain-text error pages
            val snippet = String(buf, 0, bytesRead, Charsets.UTF_8).trimStart()
            if (snippet.startsWith("<!DOCTYPE", ignoreCase = true) ||
                snippet.startsWith("<html", ignoreCase = true)
            ) {
                return@runCatching false
            }
            if (contentType.contains("text/plain") && !isHlsMime && !snippet.startsWith("#EXTM3U")) {
                return@runCatching false
            }
            true
        }
    }.getOrDefault(false)
}
