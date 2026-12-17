package com.example.data.remote

import android.net.Uri
import com.example.data.provider.LrcParser
import com.example.domain.model.LyricsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Multi-source lyrics resolver combining:
 * 1. LRCLIB exact duration-matched synced lyrics (`api/get`)
 * 2. LRCLIB fuzzy search (`api/search`)
 * 3. Musify `api.lyrics.ovh` fallback
 */
class MultiSourceLyricsClient(
    private val lyricsApi: LyricsApiService,
    private val okHttpClient: OkHttpClient
) {
    suspend fun fetchLyrics(
        title: String,
        artist: String,
        durationMs: Long
    ): LyricsResult? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanTrackTitle(title)
        val cleanArtist = artist.split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty().ifBlank { artist }
        val durSec = (durationMs / 1000L).toInt().takeIf { it > 15 }

        // 1. LRCLIB exact match
        runCatching {
            val exact = lyricsApi.getExactLyrics(
                trackName = cleanTitle,
                artistName = cleanArtist,
                durationSec = durSec
            )
            if (!exact.syncedLyrics.isNullOrBlank() || !exact.plainLyrics.isNullOrBlank()) {
                return@withContext LrcParser.parse(
                    trackName = exact.trackName ?: title,
                    artistName = exact.artistName ?: artist,
                    syncedLyrics = exact.syncedLyrics,
                    plainLyrics = exact.plainLyrics
                )
            }
        }

        // 2. LRCLIB fuzzy search
        runCatching {
            val matches = lyricsApi.searchLyrics(
                trackName = cleanTitle,
                artistName = cleanArtist
            )
            val best = matches.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
                ?: matches.firstOrNull { !it.plainLyrics.isNullOrBlank() }
            if (best != null) {
                return@withContext LrcParser.parse(
                    trackName = best.trackName ?: title,
                    artistName = best.artistName ?: artist,
                    syncedLyrics = best.syncedLyrics,
                    plainLyrics = best.plainLyrics
                )
            }
        }

        // 3. Musify api.lyrics.ovh fallback
        fetchFromLyricsOvh(cleanArtist, cleanTitle)?.let { plain ->
            return@withContext LrcParser.parse(
                trackName = title,
                artistName = artist,
                syncedLyrics = null,
                plainLyrics = plain
            )
        }

        null
    }

    private fun fetchFromLyricsOvh(artist: String, title: String): String? = runCatching {
        val encArtist = Uri.encode(artist)
        val encTitle = Uri.encode(title)
        val req = Request.Builder()
            .url("https://api.lyrics.ovh/v1/$encArtist/$encTitle")
            .header("User-Agent", "MelodiAndroid/1.0")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) return@runCatching null
            JSONObject(raw).optString("lyrics").trim().takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    companion object {
        fun cleanTrackTitle(raw: String): String {
            return raw
                .replace(Regex("""\s*\((Official|Audio|Video|Lyrics|Remastered|Live)[^)]*\)""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*\[(Official|Audio|Video|Lyrics|Remastered|Live)[^\]]*]""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { raw }
        }
    }
}
