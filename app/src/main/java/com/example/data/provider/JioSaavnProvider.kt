package com.example.data.provider

import com.example.data.remote.StreamProbe
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.StreamingProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * JioSaavn Unofficial API provider (Melodify / SpotiFlyer pattern).
 * Fetches full-length tracks via `search.getResults` and decrypts `encrypted_media_url`
 * using DES/ECB/PKCS5Padding for 320/160 kbps AAC/M4A full streams.
 */
class JioSaavnProvider(
    private val okHttpClient: OkHttpClient,
    private val streamProbe: StreamProbe = StreamProbe(okHttpClient)
) : MetadataProvider, StreamingProvider {

    override val id: String = "jiosaavn"
    override val displayName: String = "JioSaavn (320 kbps)"
    override val description: String = "Asya, Hint ve uluslararası katalogdan 320 kbps yüksek kaliteli AAC akışı"

    override suspend fun searchTracks(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.jiosaavn.com/api.php?__call=search.getResults&q=$encoded&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=$limit"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .get()
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@withContext emptyList()
                val root = JSONObject(raw)
                val results = root.optJSONArray("results") ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val item = results.optJSONObject(i) ?: continue
                        parseTrack(item)?.let { add(it) }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun getFeaturedTurkish(limit: Int): List<Track> = emptyList()

    override suspend fun getFeaturedGlobal(limit: Int): List<Track> =
        searchTracks("English Top Hits", limit.coerceAtMost(15))

    override suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int): List<Track> {
        if (countryCode.equals("TR", ignoreCase = true)) return emptyList()
        return searchTracks(genreQuery, limit)
    }

    suspend fun fetchLyrics(trackId: String): String? = withContext(Dispatchers.IO) {
        val cleanId = trackId.removePrefix("saavn_")
        runCatching {
            val url = "https://www.jiosaavn.com/api.php?__call=lyrics.getLyrics&lyrics_id=$cleanId&ctx=web6dot0&api_version=4&_format=json&_marker=0"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val lyrics = json.optString("lyrics")
                    .replace("<br>", "\n")
                    .replace("<br/>", "\n")
                    .trim()
                lyrics.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    override fun canResolve(track: Track): Boolean =
        track.sourceType == SourceType.ONLINE_JIOSAAVN && !track.streamUrl.isNullOrBlank()

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val primaryUrl = track.streamUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return null
        val candidates = listOf(
            primaryUrl,
            primaryUrl.replace("_320.mp4", "_160.mp4"),
            primaryUrl.replace("_320.mp4", "_96.mp4").replace("_160.mp4", "_96.mp4")
        ).distinct()

        for (candidate in candidates) {
            if (!streamProbe.isPlayable(candidate)) continue
            val quality = when {
                candidate.contains("_320.") -> "JioSaavn AAC 320 kbps"
                candidate.contains("_160.") -> "JioSaavn AAC 160 kbps"
                else -> "JioSaavn AAC 96 kbps"
            }
            return ResolvedStream(
                url = candidate,
                qualityLabel = quality,
                format = "m4a",
                isPreviewOnly = false
            )
        }
        return null
    }

    private fun parseTrack(item: JSONObject): Track? {
        val id = item.optString("id").takeIf { it.isNotBlank() } ?: return null
        val title = decodeHtmlEntities(item.optString("title")).takeIf { it.isNotBlank() } ?: return null
        val more = item.optJSONObject("more_info") ?: return null
        val encrypted = more.optString("encrypted_media_url").takeIf { it.isNotBlank() } ?: return null
        val is320Available = more.optString("320kbps").equals("true", ignoreCase = true)
        val streamUrl = JioSaavnDecryptor.decryptMediaUrl(encrypted, prefer320 = is320Available)
            ?: return null

        val primaryArtists = more.optJSONObject("artistMap")?.optJSONArray("primary_artists")
        val artist = buildList {
            if (primaryArtists != null) {
                for (i in 0 until primaryArtists.length()) {
                    val name = primaryArtists.optJSONObject(i)?.optString("name")?.trim()
                    if (!name.isNullOrBlank()) add(decodeHtmlEntities(name))
                }
            }
        }.distinct().joinToString(", ").ifBlank {
            decodeHtmlEntities(item.optString("subtitle").ifBlank { "JioSaavn" })
        }

        val album = decodeHtmlEntities(more.optString("album")).ifBlank { "JioSaavn" }
        val durationSec = more.optString("duration").toLongOrNull() ?: 0L
        if (durationSec in 1L..54L) return null // Reject clips shorter than 55s

        val cover = item.optString("image")
            .takeIf { it.isNotBlank() }
            ?.replace("150x150", "500x500")
            ?.replace("50x50", "500x500")

        return Track(
            id = "saavn_$id",
            title = title,
            artist = artist,
            album = album,
            genre = "JioSaavn",
            region = "GLOBAL",
            durationMs = durationSec * 1000L,
            coverUrl = cover,
            streamUrl = streamUrl,
            providerId = this.id,
            sourceType = SourceType.ONLINE_JIOSAAVN,
            isFullStream = true
        )
    }

    private fun decodeHtmlEntities(input: String): String =
        input.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .trim()
}

object JioSaavnDecryptor {
    private const val DES_KEY = "38346591"

    fun decryptMediaUrl(encryptedMediaUrl: String, prefer320: Boolean = true): String? {
        return runCatching {
            val encryptedBytes = decodeBase64(encryptedMediaUrl.trim())
            val keySpec = SecretKeySpec(DES_KEY.toByteArray(Charsets.US_ASCII), "DES")
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            val decrypted = String(cipher.doFinal(encryptedBytes), Charsets.UTF_8).trim()
            if (!decrypted.startsWith("http", ignoreCase = true)) return null

            if (prefer320) {
                decrypted.replace("_96.mp4", "_320.mp4").replace("_160.mp4", "_320.mp4")
            } else {
                decrypted.replace("_96.mp4", "_160.mp4")
            }
        }.getOrNull()
    }

    // Pure Kotlin RFC-4648 Base64 decoder (works identically on API 23+ and JVM unit tests)
    private fun decodeBase64(input: String): ByteArray {
        val clean = input.filter { !it.isWhitespace() }
        val table = IntArray(256) { -1 }
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        for (i in alphabet.indices) table[alphabet[i].code] = i

        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            if (ch == '=') break
            val v = if (ch.code < 256) table[ch.code] else -1
            if (v < 0) continue
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer shr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
