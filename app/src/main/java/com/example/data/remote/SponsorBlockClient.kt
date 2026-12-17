package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class SkipSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String
)

@JsonClass(generateAdapter = true)
data class SponsorBlockSegmentDto(
    @Json(name = "segment") val segment: List<Double> = emptyList(),
    @Json(name = "category") val category: String? = null
)

/**
 * Musify SponsorBlock integration (`https://sponsor.ajay.app`):
 * Fetches non-music segments (intro, outro, sponsor, music_offtopic) for YouTube tracks
 * so music videos play seamlessly like studio audio.
 */
class SponsorBlockClient(
    private val okHttpClient: OkHttpClient
) {
    private val cache = ConcurrentHashMap<String, List<SkipSegment>>()
    private val categoriesJson =
        """["sponsor","selfpromo","interaction","intro","outro","music_offtopic"]"""

    suspend fun getSkipSegments(videoId: String): List<SkipSegment> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext emptyList()
        cache[videoId]?.let { return@withContext it }

        val segments = runCatching {
            val encodedCats = URLEncoder.encode(categoriesJson, "UTF-8")
            val encodedVid = URLEncoder.encode(videoId, "UTF-8")
            val url = "https://sponsor.ajay.app/api/skipSegments?videoID=$encodedVid&categories=$encodedCats"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "MelodiAndroid/1.0")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val raw = resp.body?.string().orEmpty()
                parseSkipSegments(raw)
            }
        }.getOrDefault(emptyList())

        cache[videoId] = segments
        segments
    }

    companion object {
        private val moshi: Moshi by lazy {
            Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        }
        private val listAdapter by lazy {
            val type = Types.newParameterizedType(List::class.java, SponsorBlockSegmentDto::class.java)
            moshi.adapter<List<SponsorBlockSegmentDto>>(type)
        }

        fun parseSkipSegments(rawJson: String): List<SkipSegment> {
            if (rawJson.isBlank()) return emptyList()
            return runCatching {
                val list = listAdapter.fromJson(rawJson).orEmpty()
                list.mapNotNull { dto ->
                    if (dto.segment.size < 2) return@mapNotNull null
                    val startMs = (dto.segment[0] * 1000.0).toLong()
                    val endMs = (dto.segment[1] * 1000.0).toLong()
                    if (startMs >= 0L && endMs > startMs + 1500L) {
                        SkipSegment(
                            startMs = startMs,
                            endMs = endMs,
                            category = dto.category ?: "music_offtopic"
                        )
                    } else null
                }.sortedBy { it.startMs }
            }.getOrDefault(emptyList())
        }
    }
}
