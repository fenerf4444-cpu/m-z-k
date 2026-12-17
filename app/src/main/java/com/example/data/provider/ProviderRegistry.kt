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
import java.text.Normalizer

/**
 * Spotube / Nuclear Multi-Source Resolution Engine:
 * Strictly enforces FULL-LENGTH audio playback and NEVER falls back to 30-second previews.
 * Resolution order:
 *   1. Native full streams (Local SAF, Navidrome, SoundCloud, Audius, HearThis.at, Internet Archive, JioSaavn, Live Radio)
 *   2. Direct YouTube Music tracks via InnerTube / NewPipeExtractor (+ Piped fallback, 20s cap)
 *   3. Concurrent race across Navidrome, YouTube Music, SoundCloud, JioSaavn, Audius, HearThis.at and Piped
 *      (25s cap, priority order kept with a short grace window). See [StreamRace].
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
    private companion object {
        const val NATIVE_TIMEOUT_MS = 15_000L
        const val YTMUSIC_DIRECT_TIMEOUT_MS = 20_000L
        const val PARALLEL_TIMEOUT_MS = 25_000L
        const val PRIORITY_GRACE_MS = 1_500L
    }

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
    ): ResolvedStream? {
        // Stage 1: Native direct full-length streams (the track's own provider).
        if (track.sourceType == SourceType.LOCAL_SAF ||
            track.sourceType == SourceType.SUBSONIC ||
            track.sourceType == SourceType.ONLINE_SOUNDCLOUD ||
            track.sourceType == SourceType.ONLINE_AUDIUS ||
            track.sourceType == SourceType.ONLINE_HEARTHIS ||
            track.sourceType == SourceType.ONLINE_ARCHIVE ||
            track.sourceType == SourceType.ONLINE_JIOSAAVN ||
            track.sourceType == SourceType.LIVE_RADIO
        ) {
            val native = streamingProviders
                .firstOrNull { it.id != "piped" && it.id != "ytmusic" && it.canResolve(track) }
            if (native != null) {
                StreamRace.withDeadline(NATIVE_TIMEOUT_MS) { native.resolveStream(track) }
                    ?.let { return it }
            }

            if (track.sourceType == SourceType.LOCAL_SAF || track.sourceType == SourceType.LIVE_RADIO) {
                return null
            }
        }

        // Stage 1b: Direct YouTube Music track via InnerTube / NewPipe (+ Piped fallback).
        // Mobile networks + first-time NewPipe player JS download easily exceed a few seconds,
        // so this gets a generous budget instead of the old 6 s cut-off.
        if (track.sourceType == SourceType.ONLINE_YTMUSIC && ytMusicProvider != null) {
            StreamRace.withDeadline(YTMUSIC_DIRECT_TIMEOUT_MS) {
                ytMusicProvider.resolveStream(track, isRetry)
            }?.let { return it }
        }

        // Stage 2: Race every enabled full-length source; best-priority success wins.
        val candidates = buildList<suspend () -> ResolvedStream?> {
            if ("subsonic" in enabledProviderIds && subsonicProvider != null) {
                add {
                    val match = subsonicProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                        .firstOrNull { matchesTrackTokens(it, track) }
                    match?.let { subsonicProvider.resolveStream(it) }
                }
            }
            if ("ytmusic" in enabledProviderIds && ytMusicProvider != null &&
                track.sourceType != SourceType.ONLINE_YTMUSIC
            ) {
                add { ytMusicProvider.resolveStream(track, isRetry) }
            }
            if ("soundcloud" in enabledProviderIds && soundCloudProvider != null &&
                track.sourceType != SourceType.ONLINE_SOUNDCLOUD
            ) {
                add { soundCloudProvider.findAndResolveMatch(track, ::matchesTrackTokens) }
            }
            if ("jiosaavn" in enabledProviderIds && jioSaavnProvider != null &&
                track.sourceType != SourceType.ONLINE_JIOSAAVN
            ) {
                add {
                    val match = jioSaavnProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                        .firstOrNull { matchesTrackTokens(it, track) }
                    match?.let { jioSaavnProvider.resolveStream(it) }
                }
            }
            if ("audius" in enabledProviderIds && audiusProvider != null &&
                track.sourceType != SourceType.ONLINE_AUDIUS
            ) {
                add {
                    val match = audiusProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                        .firstOrNull { matchesTrackTokens(it, track) }
                    match?.let { audiusProvider.resolveStream(it) }
                }
            }
            if (("hearthis" in enabledProviderIds || "audius" in enabledProviderIds) &&
                hearThisProvider != null &&
                track.sourceType != SourceType.ONLINE_HEARTHIS
            ) {
                add {
                    val match = hearThisProvider.searchTracks("${track.title} ${track.artist}", limit = 5)
                        .firstOrNull { matchesTrackTokens(it, track) }
                    match?.let { hearThisProvider.resolveStream(it) }
                }
            }
            if ("piped" in enabledProviderIds && pipedProvider != null) {
                add { pipedProvider.resolveStream(track) }
            }
        }

        return StreamRace.firstByPriority(
            totalTimeoutMs = PARALLEL_TIMEOUT_MS,
            graceMs = PRIORITY_GRACE_MS,
            candidates = candidates
        )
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
