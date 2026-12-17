package com.example.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * Musify real-time YouTube search suggestions client (`suggestqueries.google.com`).
 */
class SearchSuggestionsClient(
    private val okHttpClient: OkHttpClient
) {
    suspend fun getSuggestions(query: String, limit: Int = 8): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=tr&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val raw = resp.body?.string().orEmpty()
                parseSuggestions(raw, limit)
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private val moshi: Moshi by lazy {
            Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        }
        private val rootAdapter by lazy {
            val type = Types.newParameterizedType(List::class.java, Any::class.java)
            moshi.adapter<List<Any>>(type)
        }

        fun parseSuggestions(rawJson: String, limit: Int = 8): List<String> {
            if (rawJson.isBlank()) return emptyList()
            return runCatching {
                val root = rootAdapter.fromJson(rawJson) ?: return@runCatching emptyList()
                val rawSuggestions = root.getOrNull(1) as? List<*> ?: return@runCatching emptyList()
                rawSuggestions
                    .mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                    .take(limit)
            }.getOrDefault(emptyList())
        }
    }
}
