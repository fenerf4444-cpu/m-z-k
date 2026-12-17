package com.example.data.repository

import android.net.Uri
import com.example.data.local.MusicDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackCrossRef
import com.example.data.local.PreferencesStore
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.provider.ArchiveOrgProvider
import com.example.data.provider.AudiusProvider
import com.example.data.provider.DeezerProvider
import com.example.data.provider.JioSaavnProvider
import com.example.data.provider.LocalSafScanner
import com.example.data.provider.LrcParser
import com.example.data.provider.ProviderRegistry
import com.example.data.provider.RadioBrowserProvider
import com.example.data.provider.SoundCloudProvider
import com.example.data.provider.YouTubeMusicProvider
import com.example.data.remote.LyricsApiService
import com.example.data.remote.MultiSourceLyricsClient
import com.example.data.remote.SearchSuggestionsClient
import com.example.data.remote.SkipSegment
import com.example.data.remote.SponsorBlockClient
import com.example.data.remote.SubsonicClient
import com.example.domain.model.GenreCategory
import com.example.domain.model.LyricsResult
import com.example.domain.model.Playlist
import com.example.domain.model.RemoteCollection
import com.example.domain.model.RemoteCollectionType
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.SubsonicConfig
import com.example.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class MusicRepository(
    private val dao: MusicDao,
    private val prefs: PreferencesStore,
    private val registry: ProviderRegistry,
    private val deezerProvider: DeezerProvider,
    private val audiusProvider: AudiusProvider,
    private val archiveProvider: ArchiveOrgProvider,
    private val radioProvider: RadioBrowserProvider,
    private val localScanner: LocalSafScanner,
    private val subsonicClient: SubsonicClient,
    private val lyricsApi: LyricsApiService,
    private val jioSaavnProvider: JioSaavnProvider? = null,
    private val ytMusicProvider: YouTubeMusicProvider? = null,
    private val soundCloudProvider: SoundCloudProvider? = null,
    private val sponsorBlockClient: SponsorBlockClient? = null,
    private val searchSuggestionsClient: SearchSuggestionsClient? = null,
    private val multiLyricsClient: MultiSourceLyricsClient? = null
) {
    val likedTracks: Flow<List<Track>> = dao.observeLikedTracks().map { list -> list.map { it.toDomain() } }
    val likedTrackIds: Flow<Set<String>> = dao.observeLikedTrackIds().map { it.toSet() }
    val recentlyPlayed: Flow<List<Track>> = dao.observeRecentlyPlayed().map { list -> list.map { it.toDomain() } }
    val topPlayed: Flow<List<Track>> = dao.observeTopPlayed().map { list -> list.map { it.toDomain() } }
    val localTracks: Flow<List<Track>> = dao.observeLocalTracks().map { list -> list.map { it.toDomain() } }
    val subsonicTracks: Flow<List<Track>> = dao.observeSubsonicTracks().map { list -> list.map { it.toDomain() } }
    val totalPlayCount: Flow<Int> = dao.observeTotalPlayCount()
    val playlists: Flow<List<Playlist>> = dao.observePlaylists().map { rows -> rows.map { it.toDomain() } }

    val enabledProviders: Flow<Set<String>> = prefs.enabledProvidersFlow
    val subsonicConfig: Flow<SubsonicConfig> = prefs.subsonicConfigFlow
    val turkishPriority: Flow<Boolean> = prefs.turkishPriorityFlow
    val autoFetchLyrics: Flow<Boolean> = prefs.autoFetchLyricsFlow
    val preferFullLength: Flow<Boolean> = prefs.preferFullLengthFlow
    val skipSponsorBlock: Flow<Boolean> = prefs.skipSponsorBlockFlow

    fun observePlaylistTracks(playlistId: String): Flow<List<Track>> =
        dao.observeTracksForPlaylist(playlistId).map { list -> list.map { it.toDomain() } }

    suspend fun searchTracks(query: String, overrideProviders: Set<String>? = null): List<Track> {
        val active = overrideProviders ?: enabledProviders.first()
        return registry.searchAll(query, active)
    }

    suspend fun getFeaturedTurkish(): List<Track> {
        val active = enabledProviders.first()
        return registry.getFeaturedTurkish(active)
    }

    suspend fun getFeaturedGlobal(): List<Track> {
        val active = enabledProviders.first()
        return registry.getFeaturedGlobal(active)
    }

    suspend fun getByGenre(genreQuery: String, countryCode: String): List<Track> {
        val active = enabledProviders.first()
        return registry.getByGenre(genreQuery, countryCode, active)
    }

    suspend fun getTurkishEditorialPlaylists(): List<RemoteCollection> =
        deezerProvider.getTurkishPlaylists()

    suspend fun getGlobalEditorialPlaylists(): List<RemoteCollection> =
        deezerProvider.getGlobalPlaylists()

    suspend fun getTrendingAlbums(): List<RemoteCollection> =
        deezerProvider.getTrendingAlbums()

    suspend fun getAudiusTrendingPlaylists(): List<RemoteCollection> =
        audiusProvider.getTrendingPlaylists()

    suspend fun getArchiveCollections(): List<RemoteCollection> =
        archiveProvider.getFeaturedCollections()

    suspend fun getYouTubeMusicTurkishHits(): List<Track> =
        ytMusicProvider?.getFeaturedTurkish(18) ?: emptyList()

    suspend fun getYouTubeMusicGlobalHits(): List<Track> =
        ytMusicProvider?.getFeaturedGlobal(18) ?: emptyList()

    suspend fun getYouTubeTurkishPlaylists(): List<RemoteCollection> =
        ytMusicProvider?.getTurkishPlaylists() ?: emptyList()

    suspend fun getYouTubeGlobalPlaylists(): List<RemoteCollection> =
        ytMusicProvider?.getGlobalPlaylists() ?: emptyList()

    suspend fun getSoundCloudTurkishPlaylists(): List<RemoteCollection> =
        soundCloudProvider?.getTurkishPlaylists() ?: emptyList()

    suspend fun getSoundCloudGlobalPlaylists(): List<RemoteCollection> =
        soundCloudProvider?.getGlobalPlaylists() ?: emptyList()

    suspend fun getSearchSuggestions(query: String): List<String> =
        searchSuggestionsClient?.getSuggestions(query, limit = 8) ?: emptyList()

    suspend fun getSponsorBlockSegments(track: Track): List<SkipSegment> {
        val enabled = runCatching { skipSponsorBlock.first() }.getOrDefault(true)
        if (!enabled) return emptyList()
        val videoId = when (track.sourceType) {
            SourceType.ONLINE_YTMUSIC, SourceType.ONLINE_PIPED -> {
                track.streamUrl?.takeIf { it.isNotBlank() && !it.startsWith("http") }
                    ?: track.id.removePrefix("ytm_").removePrefix("piped_")
            }
            else -> null
        } ?: return emptyList()
        return sponsorBlockClient?.getSkipSegments(videoId) ?: emptyList()
    }

    suspend fun getRelatedTracks(seedTrack: Track): List<Track> {
        if (seedTrack.sourceType == SourceType.LIVE_RADIO || seedTrack.sourceType == SourceType.LOCAL_SAF) {
            return emptyList()
        }
        val ytm = ytMusicProvider
        if ((seedTrack.sourceType == SourceType.ONLINE_YTMUSIC || seedTrack.sourceType == SourceType.ONLINE_PIPED) &&
            ytm != null
        ) {
            val videoId = seedTrack.streamUrl?.takeIf { it.isNotBlank() && !it.startsWith("http") }
                ?: seedTrack.id.removePrefix("ytm_").removePrefix("piped_")
            val upNext = runCatching { ytm.getUpNextRadio(videoId, seedTrack.region) }.getOrDefault(emptyList())
            if (upNext.isNotEmpty()) return upNext.take(10)
        }
        val query = "${seedTrack.artist} ${seedTrack.genre}".trim()
        val active = enabledProviders.first()
        val candidates = registry.searchAll(query, active, limitPerProvider = 10)
        return candidates.filter { it.id != seedTrack.id && !it.title.equals(seedTrack.title, ignoreCase = true) }
            .take(10)
    }

    suspend fun getTurkishRadioStations(): List<Track> =
        radioProvider.getTurkishStations()

    suspend fun getGlobalRadioStations(tag: String = "pop"): List<Track> =
        radioProvider.getGlobalMusicStations(tag)

    suspend fun searchRadioStations(query: String): List<Track> =
        radioProvider.searchStations(query)

    suspend fun loadRemoteCollectionTracks(collection: RemoteCollection): List<Track> {
        val cfg = subsonicConfig.first()
        return when (collection.type) {
            RemoteCollectionType.DEEZER_PLAYLIST -> {
                val id = collection.id.toLongOrNull() ?: return emptyList()
                deezerProvider.getPlaylistTracks(id, collection.region)
            }
            RemoteCollectionType.DEEZER_ALBUM -> {
                val id = collection.id.toLongOrNull() ?: return emptyList()
                deezerProvider.getAlbumTracks(id, collection.region)
            }
            RemoteCollectionType.YTMUSIC_PLAYLIST -> {
                ytMusicProvider?.getPlaylistTracks(collection.id, collection.region) ?: emptyList()
            }
            RemoteCollectionType.SOUNDCLOUD_PLAYLIST -> {
                soundCloudProvider?.getPlaylistTracks(collection.id, collection.region) ?: emptyList()
            }
            RemoteCollectionType.AUDIUS_PLAYLIST -> audiusProvider.getPlaylistTracks(collection.id)
            RemoteCollectionType.ARCHIVE_ITEM -> archiveProvider.getItemTracks(collection.id, collection.region)
            RemoteCollectionType.SUBSONIC_ALBUM -> subsonicClient.getAlbumTracks(cfg, collection.id)
            RemoteCollectionType.SUBSONIC_PLAYLIST -> subsonicClient.getPlaylistTracks(cfg, collection.id)
            RemoteCollectionType.SUBSONIC_ARTIST -> subsonicClient.getArtistTracks(cfg, collection.id)
            RemoteCollectionType.RADIO_CATEGORY -> {
                if (collection.region == "TR") getTurkishRadioStations()
                else getGlobalRadioStations(collection.id)
            }
        }
    }

    suspend fun resolveStream(track: Track, isRetry: Boolean = false): ResolvedStream? {
        val active = enabledProviders.first()
        return registry.resolveStream(track, active, isRetry)
    }

    fun invalidateStreamCache(trackId: String) {
        registry.invalidateStreamCache(trackId)
    }

    suspend fun toggleLike(track: Track) {
        val existing = dao.getTrackById(track.id)
        val nextLiked = if (existing == null) {
            dao.upsertTrack(track.toEntity(isLiked = true, likedAt = System.currentTimeMillis()))
            true
        } else {
            val toggled = !existing.isLiked
            dao.updateLikeStatus(track.id, toggled, if (toggled) System.currentTimeMillis() else 0L)
            toggled
        }
        if (track.sourceType == SourceType.SUBSONIC) {
            val cfg = subsonicConfig.first()
            subsonicClient.setStarred(cfg, track.id.removePrefix("subsonic_"), nextLiked)
        }
    }

    suspend fun recordPlay(track: Track) {
        val existing = dao.getTrackById(track.id)
        val now = System.currentTimeMillis()
        if (existing == null) {
            dao.upsertTrack(track.toEntity(playCount = 1, lastPlayedAt = now))
        } else {
            dao.recordPlay(track.id, now)
        }
        if (track.sourceType == SourceType.SUBSONIC) {
            val cfg = subsonicConfig.first()
            subsonicClient.scrobble(cfg, track.id.removePrefix("subsonic_"))
        }
    }

    suspend fun createPlaylist(name: String, description: String = ""): String {
        val id = "pl_${UUID.randomUUID().toString().take(8)}"
        dao.upsertPlaylist(
            PlaylistEntity(
                id = id,
                name = name.trim(),
                description = description.trim(),
                coverUrl = null
            )
        )
        return id
    }

    suspend fun updatePlaylist(playlistId: String, name: String, description: String = "") {
        dao.updatePlaylist(playlistId, name.trim(), description.trim())
    }

    suspend fun deletePlaylist(playlistId: String) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: Track) {
        if (dao.getTrackById(track.id) == null) {
            dao.upsertTrack(track.toEntity())
        }
        dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = playlistId, trackId = track.id))
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        dao.removeTrackFromPlaylist(playlistId, trackId)
    }

    suspend fun scanLocalFolder(treeUri: Uri): Int {
        val scanned = localScanner.scanFolderTree(treeUri)
        if (scanned.isNotEmpty()) {
            val entities = scanned.map { track ->
                val existing = dao.getTrackById(track.id)
                track.toEntity(
                    isLiked = existing?.isLiked ?: false,
                    likedAt = existing?.likedAt ?: 0L,
                    playCount = existing?.playCount ?: 0,
                    lastPlayedAt = existing?.lastPlayedAt ?: 0L
                )
            }
            dao.upsertTracks(entities)
        }
        return scanned.size
    }

    suspend fun scanLocalFiles(uris: List<Uri>): Int {
        val scanned = localScanner.scanSingleFiles(uris)
        if (scanned.isNotEmpty()) {
            val entities = scanned.map { track ->
                val existing = dao.getTrackById(track.id)
                track.toEntity(
                    isLiked = existing?.isLiked ?: false,
                    likedAt = existing?.likedAt ?: 0L,
                    playCount = existing?.playCount ?: 0,
                    lastPlayedAt = existing?.lastPlayedAt ?: 0L
                )
            }
            dao.upsertTracks(entities)
        }
        return scanned.size
    }

    data class SubsonicSyncData(
        val statusMessage: String,
        val albums: List<RemoteCollection>,
        val playlists: List<RemoteCollection>,
        val artists: List<RemoteCollection>
    )

    suspend fun testAndSyncSubsonic(config: SubsonicConfig): Result<SubsonicSyncData> {
        val pingResult = subsonicClient.ping(config)
        if (pingResult.isSuccess) {
            val enabledCfg = config.copy(enabled = true)
            prefs.saveSubsonicConfig(enabledCfg)
            val songs = subsonicClient.getRandomSongs(enabledCfg, size = 60)
            val starred = subsonicClient.getStarredSongs(enabledCfg)
            val mergedSongs = (starred + songs).distinctBy { it.id }
            if (mergedSongs.isNotEmpty()) {
                dao.upsertTracks(
                    mergedSongs.map { tr ->
                        val isStar = starred.any { it.id == tr.id }
                        tr.toEntity(isLiked = isStar, likedAt = if (isStar) System.currentTimeMillis() else 0L)
                    }
                )
            }
            val albums = subsonicClient.getAlbums(enabledCfg)
            val playlists = subsonicClient.getPlaylists(enabledCfg)
            val artists = subsonicClient.getArtists(enabledCfg)
            return Result.success(
                SubsonicSyncData(
                    statusMessage = "${pingResult.getOrNull()} • ${mergedSongs.size} parça, ${albums.size} albüm, ${playlists.size} liste, ${artists.size} sanatçı",
                    albums = albums,
                    playlists = playlists,
                    artists = artists
                )
            )
        }
        return Result.failure(pingResult.exceptionOrNull() ?: IllegalStateException("Bağlantı hatası"))
    }

    suspend fun loadSubsonicCollections(): Triple<List<RemoteCollection>, List<RemoteCollection>, List<RemoteCollection>> {
        val cfg = subsonicConfig.first()
        if (!cfg.enabled || !cfg.isValid) {
            return Triple(emptyList(), emptyList(), emptyList())
        }
        return Triple(
            subsonicClient.getAlbums(cfg),
            subsonicClient.getPlaylists(cfg),
            subsonicClient.getArtists(cfg)
        )
    }

    suspend fun toggleProvider(providerId: String, enabled: Boolean) =
        prefs.toggleProvider(providerId, enabled)

    suspend fun setTurkishPriority(enabled: Boolean) = prefs.setTurkishPriority(enabled)
    suspend fun setAutoFetchLyrics(enabled: Boolean) = prefs.setAutoFetchLyrics(enabled)
    suspend fun setPreferFullLength(enabled: Boolean) = prefs.setPreferFullLength(enabled)
    suspend fun setSkipSponsorBlock(enabled: Boolean) = prefs.setSkipSponsorBlock(enabled)

    suspend fun fetchLyrics(track: Track): LyricsResult? = withContext(Dispatchers.IO) {
        if (track.sourceType == SourceType.LIVE_RADIO) return@withContext null
        // Check Navidrome server lyrics first if track is from Navidrome
        if (track.sourceType == SourceType.SUBSONIC) {
            val cfg = subsonicConfig.first()
            val subLyrics = subsonicClient.getLyrics(cfg, track.artist, track.title)
            if (!subLyrics.isNullOrBlank()) {
                return@withContext LrcParser.parse(track.title, track.artist, subLyrics, subLyrics)
            }
        }
        if (multiLyricsClient != null) {
            multiLyricsClient.fetchLyrics(track.title, track.artist, track.durationMs)?.let {
                return@withContext it
            }
        } else {
            runCatching {
                val matches = lyricsApi.searchLyrics(
                    trackName = track.title,
                    artistName = track.artist
                )
                val best = matches.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
                    ?: matches.firstOrNull { !it.plainLyrics.isNullOrBlank() }
                if (best != null) {
                    return@withContext LrcParser.parse(
                        trackName = best.trackName ?: track.title,
                        artistName = best.artistName ?: track.artist,
                        syncedLyrics = best.syncedLyrics,
                        plainLyrics = best.plainLyrics
                    )
                }
            }
        }
        if (track.sourceType == SourceType.ONLINE_JIOSAAVN && jioSaavnProvider != null) {
            val saavnLyrics = jioSaavnProvider.fetchLyrics(track.id)
            if (!saavnLyrics.isNullOrBlank()) {
                return@withContext LrcParser.parse(track.title, track.artist, null, saavnLyrics)
            }
        }
        null
    }

    fun getGenreCategories(): List<GenreCategory> = listOf(
        GenreCategory("g_tr_pop", "Türkçe Pop", "Tarkan Sezen Aksu Mabel Matiz", "TR", 0xFF1DB954),
        GenreCategory("g_anadolu", "Anadolu Rock", "Barış Manço Cem Karaca Duman", "TR", 0xFFD97706),
        GenreCategory("g_tr_rap", "Türkçe Rap", "Ezhel Sagopa Kajmer Ceza", "TR", 0xFFDC2626),
        GenreCategory("g_arabesk", "Arabesk & Fantezi", "Müslüm Gürses İbrahim Tatlıses Orhan Gencebay", "TR", 0xFF9333EA),
        GenreCategory("g_turku", "Halk & Türkü", "Neşet Ertaş Aşık Veysel Selda Bağcan", "TR", 0xFFB45309),
        GenreCategory("g_tsm", "Türk Sanat Müziği", "Zeki Müren Müzeyyen Senar Emel Sayın", "TR", 0xFF7C2D12),
        GenreCategory("g_90s_tr", "90'lar Türkçe Nostalji", "Mustafa Sandal Kenan Doğulu Sertab Erener", "TR", 0xFF0F766E),
        GenreCategory("g_tr_alt", "Türkçe Alternatif", "Mor ve Ötesi Kalben Yüzyüzeyken Konuşuruz", "TR", 0xFF0D9488),
        GenreCategory("g_global_pop", "Dünya Pop", "Taylor Swift The Weeknd Dua Lipa", "US", 0xFF2563EB),
        GenreCategory("g_electronic", "Elektronik & Dans", "Daft Punk Disclosure Fred again", "US", 0xFF0891B2),
        GenreCategory("g_rock_global", "Global Rock & Metal", "Queen Arctic Monkeys Nirvana Metallica", "US", 0xFFBE123C),
        GenreCategory("g_hiphop_global", "Global Hip-Hop & R&B", "Kendrick Lamar Drake SZA Travis Scott", "US", 0xFF6D28D9),
        GenreCategory("g_latin", "Latin & Reggaeton", "Bad Bunny Karol G Shakira J Balvin", "US", 0xFFEA580C),
        GenreCategory("g_kpop", "K-Pop & Asya", "BTS BLACKPINK NewJeans Arijit Singh", "US", 0xFFDB2777),
        GenreCategory("g_jazz", "Caz & Soul & Klasik", "Miles Davis Amy Winehouse Ludovico Einaudi", "US", 0xFF4F46E5)
    )
}
