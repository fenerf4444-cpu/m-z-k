package com.example.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.example.data.remote.NetworkModule
import com.example.data.remote.NewPipeExtractorEngine
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Builds the Media3 DataSource.Factory backed by official OkHttpDataSource
 * (Android 6.0+ TLS 1.2 + modern root CA compatible, redirect aware)
 * with per-stream User-Agent / Referer headers and failed-URL tracking.
 */
@OptIn(UnstableApi::class)
object MediaCacheManager {
    private const val MAX_CACHE_BYTES = 256L * 1024L * 1024L
    private const val CACHE_DIR_NAME = "melodi_audio_cache"
    private const val DEFAULT_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

    @Volatile
    private var cacheInstance: SimpleCache? = null

    private data class StreamHeaderProfile(
        val userAgent: String?,
        val referer: String?
    )

    private val streamHeaders = ConcurrentHashMap<String, StreamHeaderProfile>()

    private val streamOkHttpClient by lazy {
        NetworkModule.okHttpClient.newBuilder()
            .addInterceptor { chain ->
                val original = chain.request()
                val url = original.url.toString()
                val ua = resolveUserAgentFor(url)
                val referer = resolveRefererFor(url)

                val reqBuilder = original.newBuilder()
                    .header("User-Agent", ua)
                    .header("Accept", "*/*")
                    .header("Accept-Encoding", "identity")
                if (!referer.isNullOrBlank()) {
                    reqBuilder.header("Referer", referer)
                }

                val response = chain.proceed(reqBuilder.build())
                if (!response.isSuccessful && response.code != 416) {
                    NetworkModule.streamProbe.markFailed(url)
                }
                response
            }
            .build()
    }

    fun registerStreamUserAgent(url: String, userAgent: String?, referer: String? = null) {
        if (!userAgent.isNullOrBlank() || !referer.isNullOrBlank()) {
            streamHeaders[url] = StreamHeaderProfile(userAgent, referer)
        }
    }

    fun resolveUserAgentFor(url: String): String {
        return streamHeaders[url]?.userAgent
            ?: NewPipeExtractorEngine.inferUserAgentFromUrl(url)
            ?: DEFAULT_UA
    }

    fun resolveRefererFor(url: String): String? {
        return streamHeaders[url]?.referer
            ?: if (url.contains("googlevideo.com") && url.contains("c=WEB")) "https://www.youtube.com/" else null
    }

    fun getSimpleCache(context: Context): SimpleCache {
        return cacheInstance ?: synchronized(this) {
            cacheInstance ?: run {
                val appCtx = context.applicationContext
                val dir = File(appCtx.cacheDir, CACHE_DIR_NAME)
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(appCtx)
                SimpleCache(dir, evictor, dbProvider).also { cacheInstance = it }
            }
        }
    }

    fun buildCacheDataSourceFactory(context: Context): DataSource.Factory {
        val appCtx = context.applicationContext
        val okHttpFactory = OkHttpDataSource.Factory(streamOkHttpClient)
            .setUserAgent(DEFAULT_UA)
        return DefaultDataSource.Factory(appCtx, okHttpFactory)
    }

    fun removeUrlFromCache(context: Context, url: String) {
        runCatching {
            cacheInstance?.removeResource(url)
        }
    }

    fun getCacheSizeBytes(context: Context): Long {
        val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) return 0L
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    fun clearCache(context: Context) {
        runCatching {
            cacheInstance?.let { cache ->
                cache.keys.toList().forEach { key -> cache.removeResource(key) }
            }
            val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }
}
