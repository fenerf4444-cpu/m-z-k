package com.example.data.provider

import com.example.domain.model.LyricLine
import com.example.domain.model.LyricsResult
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.StreamingProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer

/**
 * Spotube / Nuclear Multi-Source Resolution Engine:
 * Strictly enforces FULL-LENGTH audio playback and NEVER falls back to 30-second previews.
 * Resolution order:
 *   1. Native full streams (Local SAF, Navidrome, SoundCloud, Audius, HearThis.at, Internet Archive, JioSaavn, Live Radio)
 *   2. Direct YouTube Music tracks via NewPipeExtractor (+ Invidious/Piped fallback, 6s cap)
 *   3. User's Navidrome/OpenSubsonic library match (if enabled, 3.5s cap)
 *   4. Parallel full-stream resolution across SoundCloud, YouTube Music, JioSaavn, Audius, and HearThis.at (8.5s cap)
 *   5. Invidious + Piped multi-node fallback (4.5s cap)
 */
class ProviderRegistry(
    private val metadataProviders: List<MetadataProvider>,
    private val streamingProviders: List<StreamingProvider>,
    private val ytMusicProvider: YouTubeMusicProvider? = null,
    private val soundCloudProvider: SoundCloudProvider? = null,
    private val pipedProvider: PipedStreamingProvider? = null,
    private val jioSaavnProvider: JioSaavnProvider? = null,
    private val audiusProvider: AudiusProvider? = null,
    private val hearThisProvider: HearThisProvider? = null,
    private val subsonicProvider: SubsonicProvider? = null
) {
    suspend fun searchAll(
        query: String,
        enabledProviderIds: Set<String>,
        limitPerProvider: Int = 25
    ): List<Track> = withContext(Dispatchers.IO) {
        val active = metadataProviders.filter { it.id in enabledProviderIds }
        val results = active.map { provider ->
            async { runCatching { provider.searchTracks(query, limitPerProvider) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
        results.distinctBy { "${foldDiacritics(it.title)}_${foldDiacritics(it.artist)}_${it.sourceType}" }
    }

    suspend fun getFeaturedTurkish(enabledProviderIds: Set<String>): List<Track> =
        withContext(Dispatchers.IO) {
            val all = metadataProviders
                .filter { it.id in enabledProviderIds }
                .map { p -> async { runCatching { p.getFeaturedTurkish(24) }.getOrDefault(emptyList()) } }
                .awaitAll()
                .flatten()
                .distinctBy { "${foldDiacritics(it.title)}_${foldDiacritics(it.artist)}" }
            prioritizeDirectStreams(all)
        }

    suspend fun getFeaturedGlobal(enabledProviderIds: Set<String>): List<Track> =
        withContext(Dispatchers.IO) {
            val all = metadataProviders
                .filter { it.id in enabledProviderIds }
                .map { p -> async { runCatching { p.getFeaturedGlobal(25) }.getOrDefault(emptyList()) } }
                .awaitAll()
                .flatten()
                .distinctBy { "${foldDiacritics(it.title)}_${foldDiacritics(it.artist)}" }
            prioritizeDirectStreams(all)
        }

    private fun prioritizeDirectStreams(tracks: List<Track>): List<Track> {
        val (direct, catalog) = tracks.partition {
            it.sourceType == SourceType.ONLINE_SOUNDCLOUD ||
                it.sourceType == SourceType.ONLINE_AUDIUS ||
                it.sourceType == SourceType.ONLINE_HEARTHIS ||
                it.sourceType == SourceType.ONLINE_JIOSAAVN ||
                it.sourceType == SourceType.ONLINE_ARCHIVE ||
                it.sourceType == SourceType.SUBSONIC
        }
        return direct + catalog
    }

    suspend fun getByGenre(
        genreQuery: String,
        countryCode: String,
        enabledProviderIds: Set<String>
    ): List<Track> = withContext(Dispatchers.IO) {
        val all = metadataProviders
            .filter { it.id in enabledProviderIds }
            .map { p -> async { runCatching { p.getByGenre(genreQuery, countryCode, 30) }.getOrDefault(emptyList()) } }
            .awaitAll()
            .flatten()
            .distinctBy { "${foldDiacritics(it.title)}_${foldDiacritics(it.artist)}" }
        prioritizeDirectStreams(all)
    }

    fun invalidateStreamCache(trackId: String) {
        ytMusicProvider?.invalidateTrackCache(trackId)
    }

    suspend fun resolveStream(
        track: Track,
        enabledProviderIds: Set<String>,
        isRetry: Boolean = false
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        // Stage 1: Native direct full-length streams
        if (track.sourceType == SourceType.LOCAL_SAF ||
            track.sourceType == SourceType.SUBSONIC ||
            track.sourceType == SourceType.ONLINE_SOUNDCLOUD ||
            track.sourceType == SourceType.ONLINE_AUDIUS ||
            track.sourceType == SourceType.ONLINE_HEARTHIS ||
            track.sourceType == SourceType.ONLINE_ARCHIVE ||
            track.sourceType == SourceType.ONLINE_JIOSAAVN ||
            track.sourceType == SourceType.LIVE_RADIO
        ) {
            streamingProviders
                .firstOrNull { it.id != "piped" && it.id != "ytmusic" && it.canResolve(track) }
                ?.resolveStream(track)
                ?.let { return@withContext it }

            if (track.sourceType == SourceType.LOCAL_SAF || track.sourceType == SourceType.LIVE_RADIO) {
                return@withContext null
            }
        }

        // Stage 1b: Direct YouTube Music track via InnerTube / NewPipe (+ Piped fallback)
        if (track.sourceType == SourceType.ONLINE_YTMUSIC && ytMusicProvider != null) {
            withTimeoutOrNull(6_000L) {
                runCatching { ytMusicProvider.resolveStream(track, isRetry) }.getOrNull()
            }?.let { return@withContext it }
        }

        // Stage 2a: User's own Navidrome/OpenSubsonic library match
        if ("subsonic" in enabledProviderIds && subsonicProvider != null) {
            val navidromeResolved = withTimeoutOrNull(3_500L) {
                val navidromeMatch = runCatching {
                    subsonicProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                        .firstOrNull { matchesTrackTokens(it, track) }
                }.getOrNull()
                if (navidromeMatch != null) subsonicProvider.resolveStream(navidromeMatch) else null
            }
            if (navidromeResolved != null) return@withContext navidromeResolved
        }

        // Stage 2b: Parallel full-stream resolution across SoundCloud, YouTube Music, JioSaavn, Audius, HearThis
        val parallelResolved = withTimeoutOrNull(8_500L) {
            val scJob = async {
                if ("soundcloud" in enabledProviderIds && soundCloudProvider != null &&
                    track.sourceType != SourceType.ONLINE_SOUNDCLOUD
                ) {
                    runCatching {
                        soundCloudProvider.findAndResolveMatch(track, ::matchesTrackTokens)
                    }.getOrNull()
                } else null
            }
            val ytmJob = async {
                if ("ytmusic" in enabledProviderIds && ytMusicProvider != null &&
                    track.sourceType != SourceType.ONLINE_YTMUSIC
                ) {
                    withTimeoutOrNull(5_000L) {
                        runCatching { ytMusicProvider.resolveStream(track, isRetry) }.getOrNull()
                    }
                } else null
            }
            val saavnJob = async {
                if ("jiosaavn" in enabledProviderIds && jioSaavnProvider != null &&
                    track.sourceType != SourceType.ONLINE_JIOSAAVN
                ) {
                    val match = runCatching {
                        jioSaavnProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                            .firstOrNull { matchesTrackTokens(it, track) }
                    }.getOrNull()
                    if (match != null) jioSaavnProvider.resolveStream(match) else null
                } else null
            }
            val audiusJob = async {
                if ("audius" in enabledProviderIds && audiusProvider != null &&
                    track.sourceType != SourceType.ONLINE_AUDIUS
                ) {
                    val match = runCatching {
                        audiusProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                            .firstOrNull { matchesTrackTokens(it, track) }
                    }.getOrNull()
                    if (match != null) audiusProvider.resolveStream(match) else null
                } else null
            }
            val hearThisJob = async {
                if (("hearthis" in enabledProviderIds || "audius" in enabledProviderIds) &&
                    hearThisProvider != null &&
                    track.sourceType != SourceType.ONLINE_HEARTHIS
                ) {
                    val match = runCatching {
                        hearThisProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                            .firstOrNull { matchesTrackTokens(it, track) }
                    }.getOrNull()
                    if (match != null) hearThisProvider.resolveStream(match) else null
                } else null
            }

            scJob.await() ?: ytmJob.await() ?: saavnJob.await() ?: audiusJob.await() ?: hearThisJob.await()
        }
        if (parallelResolved != null) return@withContext parallelResolved

        // Stage 2c: Concurrent Invidious + Piped multi-instance fallback
        if ("piped" in enabledProviderIds && pipedProvider != null) {
            val resolvedPiped = withTimeoutOrNull(4_500L) {
                runCatching { pipedProvider.resolveStream(track) }.getOrNull()
            }
            if (resolvedPiped != null) return@withContext resolvedPiped
        }

        null
    }

    internal fun matchesTrackTokens(candidate: Track, target: Track): Boolean {
        val cleanTargetTitle = normalizeTitle(target.title)
        val cleanCandTitle = normalizeTitle(candidate.title)
        if (cleanTargetTitle.isBlank() || cleanCandTitle.isBlank()) return false

        val compactTargetTitle = cleanTargetTitle.replace(" ", "")
        val compactCandTitle = cleanCandTitle.replace(" ", "")
        val titleDirectMatch = cleanCandTitle.contains(cleanTargetTitle) ||
            cleanTargetTitle.contains(cleanCandTitle) ||
            (compactTargetTitle.length >= 4 && compactCandTitle.contains(compactTargetTitle))

        val targetArtistTokens = foldDiacritics(target.artist)
            .split(Regex("""[\s,&•\-/]+"""))
            .filter { it.length >= 3 }
        val candCombined = foldDiacritics("${candidate.title} ${candidate.artist}")
        val artistMatches = targetArtistTokens.any { token -> candCombined.contains(token) }

        return if (titleDirectMatch && artistMatches) {
            true
        } else {
            val targetTitleTokens = cleanTargetTitle.split(" ").filter { it.length >= 3 }
            val matchedTitleTokens = targetTitleTokens.count { cleanCandTitle.contains(it) }
            artistMatches && targetTitleTokens.isNotEmpty() && matchedTitleTokens >= targetTitleTokens.size.coerceAtMost(2)
        }
    }

    private fun normalizeTitle(raw: String): String {
        val stripped = raw
            .replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ")
        return foldDiacritics(stripped)
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun foldDiacritics(raw: String): String {
        val turkishFolded = raw
            .replace('İ', 'i')
            .replace('I', 'i')
            .replace('ı', 'i')
            .replace('Ğ', 'g')
            .replace('ğ', 'g')
            .replace('Ü', 'u')
            .replace('ü', 'u')
            .replace('Ş', 's')
            .replace('ş', 's')
            .replace('Ö', 'o')
            .replace('ö', 'o')
            .replace('Ç', 'c')
            .replace('ç', 'c')
            .lowercase()
        val decomposed = Normalizer.normalize(turkishFolded, Normalizer.Form.NFD)
        return decomposed.replace(Regex("""\p{Mn}+"""), "")
    }
}

object LrcParser {
    private val lineRegex = Regex("""\[(\d{2}):(\d{2})\.(\d{2,3})]\s*(.*)""")

    fun parse(
        trackName: String,
        artistName: String,
        syncedLyrics: String?,
        plainLyrics: String?
    ): LyricsResult {
        val lines = syncedLyrics.orEmpty()
            .lines()
            .mapNotNull { line ->
                val match = lineRegex.matchEntire(line.trim()) ?: return@mapNotNull null
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = match.groupValues[3]
                val millis = if (fracStr.length == 2) (fracStr.toLongOrNull() ?: 0L) * 10L
                else (fracStr.toLongOrNull() ?: 0L)
                val text = match.groupValues[4].trim()
                if (text.isEmpty()) null
                else LyricLine(timeMs = (min * 60_000L) + (sec * 1_000L) + millis, text = text)
            }
            .sortedBy { it.timeMs }

        return LyricsResult(
            trackName = trackName,
            artistName = artistName,
            syncedLines = lines,
            plainLyrics = plainLyrics.orEmpty()
        )
    }
}
