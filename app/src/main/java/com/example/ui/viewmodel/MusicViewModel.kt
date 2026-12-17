package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.MusicRepository
import com.example.domain.model.AudioSettingsState
import com.example.domain.model.EqPreset
import com.example.domain.model.GenreCategory
import com.example.domain.model.LyricsResult
import com.example.domain.model.Playlist
import com.example.domain.model.RemoteCollection
import com.example.domain.model.SubsonicConfig
import com.example.domain.model.SubsonicTranscodeFormat
import com.example.domain.model.Track
import com.example.player.AudioFxController
import com.example.player.PlaybackState
import com.example.player.PlayerController
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class HomeFilter(val label: String) {
    ALL("Tümü"),
    TURKISH("Türkçe"),
    WORLD("Dünya"),
    RADIO("Canlı Radyo"),
    LOCAL("Yerel")
}

enum class SearchSourceFilter(val label: String) {
    ALL("Tümü"),
    SOUNDCLOUD("SoundCloud"),
    YTMUSIC("YouTube Music"),
    JIOSAAVN("JioSaavn (320k)"),
    PIPED("Piped / Invidious"),
    AUDIUS("Audius"),
    HEARTHIS("HearThis.at"),
    ARCHIVE("Archive.org"),
    RADIO("Canlı Radyo"),
    LOCAL("Yerel"),
    SUBSONIC("Navidrome")
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val selectedFilter: HomeFilter = HomeFilter.ALL,
    val featuredTurkish: List<Track> = emptyList(),
    val featuredGlobal: List<Track> = emptyList(),
    val ytmTurkishTracks: List<Track> = emptyList(),
    val ytmGlobalTracks: List<Track> = emptyList(),
    val ytmTurkishPlaylists: List<RemoteCollection> = emptyList(),
    val ytmGlobalPlaylists: List<RemoteCollection> = emptyList(),
    val turkishPlaylists: List<RemoteCollection> = emptyList(),
    val globalPlaylists: List<RemoteCollection> = emptyList(),
    val trendingAlbums: List<RemoteCollection> = emptyList(),
    val audiusPlaylists: List<RemoteCollection> = emptyList(),
    val archiveCollections: List<RemoteCollection> = emptyList(),
    val turkishRadios: List<Track> = emptyList(),
    val globalRadios: List<Track> = emptyList(),
    val subsonicAlbums: List<RemoteCollection> = emptyList(),
    val subsonicPlaylists: List<RemoteCollection> = emptyList(),
    val subsonicArtists: List<RemoteCollection> = emptyList(),
    val errorMessage: String? = null
)

data class SearchUiState(
    val query: String = "",
    val sourceFilter: SearchSourceFilter = SearchSourceFilter.ALL,
    val isSearching: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val results: List<Track> = emptyList(),
    val genreCategories: List<GenreCategory> = emptyList()
)

data class LibraryUiState(
    val likedTracks: List<Track> = emptyList(),
    val likedIds: Set<String> = emptySet(),
    val playlists: List<Playlist> = emptyList(),
    val localTracks: List<Track> = emptyList(),
    val subsonicTracks: List<Track> = emptyList(),
    val recentlyPlayed: List<Track> = emptyList(),
    val topPlayed: List<Track> = emptyList(),
    val totalPlayCount: Int = 0
)

data class ProvidersUiState(
    val enabledProviders: Set<String> = setOf(
        "soundcloud", "deezer", "itunes", "ytmusic", "jiosaavn", "audius", "hearthis", "piped", "archive"
    ),
    val subsonicConfig: SubsonicConfig = SubsonicConfig(),
    val turkishPriority: Boolean = true,
    val autoFetchLyrics: Boolean = true,
    val preferFullLength: Boolean = true,
    val skipSponsorBlock: Boolean = true,
    val isTestingSubsonic: Boolean = false,
    val subsonicStatus: String? = null
)

data class LyricsUiState(
    val isLoading: Boolean = false,
    val trackId: String? = null,
    val lyrics: LyricsResult? = null
)

data class CollectionDetailUiState(
    val isLoading: Boolean = false,
    val title: String = "",
    val subtitle: String = "",
    val coverUrl: String? = null,
    val tracks: List<Track> = emptyList()
)

class MusicViewModel(
    private val repository: MusicRepository,
    private val playerController: PlayerController
) : ViewModel() {

    val playbackState: StateFlow<PlaybackState> = playerController.state
    val audioFxState: StateFlow<AudioSettingsState> = AudioFxController.state

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(
        SearchUiState(genreCategories = repository.getGenreCategories())
    )
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _collectionDetailState = MutableStateFlow(CollectionDetailUiState())
    val collectionDetailState: StateFlow<CollectionDetailUiState> = _collectionDetailState.asStateFlow()

    private val _subsonicTestState = MutableStateFlow<Pair<Boolean, String?>>(false to null)

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    val libraryState: StateFlow<LibraryUiState> = combine(
        repository.likedTracks,
        repository.likedTrackIds,
        repository.playlists,
        repository.localTracks,
        repository.subsonicTracks,
        repository.recentlyPlayed,
        repository.topPlayed,
        repository.totalPlayCount
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        LibraryUiState(
            likedTracks = values[0] as List<Track>,
            likedIds = values[1] as Set<String>,
            playlists = values[2] as List<Playlist>,
            localTracks = values[3] as List<Track>,
            subsonicTracks = values[4] as List<Track>,
            recentlyPlayed = values[5] as List<Track>,
            topPlayed = values[6] as List<Track>,
            totalPlayCount = values[7] as Int
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState())

    val providersState: StateFlow<ProvidersUiState> = combine(
        repository.enabledProviders,
        repository.subsonicConfig,
        repository.turkishPriority,
        repository.autoFetchLyrics,
        repository.preferFullLength,
        repository.skipSponsorBlock,
        _subsonicTestState
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val testState = values[6] as Pair<Boolean, String?>
        ProvidersUiState(
            enabledProviders = values[0] as Set<String>,
            subsonicConfig = values[1] as SubsonicConfig,
            turkishPriority = values[2] as Boolean,
            autoFetchLyrics = values[3] as Boolean,
            preferFullLength = values[4] as Boolean,
            skipSponsorBlock = values[5] as Boolean,
            isTestingSubsonic = testState.first,
            subsonicStatus = testState.second
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProvidersUiState())

    private var searchJob: Job? = null
    private var suggestionsJob: Job? = null

    init {
        loadHomeContent()
        observeTrackForLyrics()
    }

    fun loadHomeContent() {
        viewModelScope.launch {
            _homeState.update { it.copy(isLoading = true, errorMessage = null) }
            val trTracksDeferred = async { runCatching { repository.getFeaturedTurkish() }.getOrDefault(emptyList()) }
            val globalTracksDeferred = async { runCatching { repository.getFeaturedGlobal() }.getOrDefault(emptyList()) }
            val ytmTrDeferred = async { runCatching { repository.getYouTubeMusicTurkishHits() }.getOrDefault(emptyList()) }
            val ytmGlobalDeferred = async { runCatching { repository.getYouTubeMusicGlobalHits() }.getOrDefault(emptyList()) }
            val ytmTrPlDeferred = async { runCatching { repository.getYouTubeTurkishPlaylists() }.getOrDefault(emptyList()) }
            val ytmGlobalPlDeferred = async { runCatching { repository.getYouTubeGlobalPlaylists() }.getOrDefault(emptyList()) }
            val scTrPlDeferred = async { runCatching { repository.getSoundCloudTurkishPlaylists() }.getOrDefault(emptyList()) }
            val scGlobalPlDeferred = async { runCatching { repository.getSoundCloudGlobalPlaylists() }.getOrDefault(emptyList()) }
            val trPlaylistsDeferred = async { runCatching { repository.getTurkishEditorialPlaylists() }.getOrDefault(emptyList()) }
            val globalPlaylistsDeferred = async { runCatching { repository.getGlobalEditorialPlaylists() }.getOrDefault(emptyList()) }
            val albumsDeferred = async { runCatching { repository.getTrendingAlbums() }.getOrDefault(emptyList()) }
            val audiusPlaylistsDeferred = async { runCatching { repository.getAudiusTrendingPlaylists() }.getOrDefault(emptyList()) }
            val archiveCollectionsDeferred = async { runCatching { repository.getArchiveCollections() }.getOrDefault(emptyList()) }
            val trRadiosDeferred = async { runCatching { repository.getTurkishRadioStations() }.getOrDefault(emptyList()) }
            val globalRadiosDeferred = async { runCatching { repository.getGlobalRadioStations("pop") }.getOrDefault(emptyList()) }
            val subsonicCollectionsDeferred = async {
                runCatching { repository.loadSubsonicCollections() }
                    .getOrDefault(Triple(emptyList(), emptyList(), emptyList()))
            }

            val trTracks = trTracksDeferred.await()
            val globalTracks = globalTracksDeferred.await()
            val ytmTr = ytmTrDeferred.await()
            val ytmGlobal = ytmGlobalDeferred.await()
            val ytmTrPl = ytmTrPlDeferred.await()
            val ytmGlobalPl = ytmGlobalPlDeferred.await()
            val scTrPl = scTrPlDeferred.await()
            val scGlobalPl = scGlobalPlDeferred.await()
            val dzTrPlaylists = trPlaylistsDeferred.await()
            val dzGlobalPlaylists = globalPlaylistsDeferred.await()
            val trPlaylists = interleaveCollections(scTrPl, dzTrPlaylists)
            val globalPlaylists = interleaveCollections(scGlobalPl, dzGlobalPlaylists)
            val albums = albumsDeferred.await()
            val audiusPlaylists = audiusPlaylistsDeferred.await()
            val archiveCollections = archiveCollectionsDeferred.await()
            val trRadios = trRadiosDeferred.await()
            val globalRadios = globalRadiosDeferred.await()
            val (subAlbums, subPlaylists, subArtists) = subsonicCollectionsDeferred.await()

            val nothingLoaded = trTracks.isEmpty() && globalTracks.isEmpty() && ytmTr.isEmpty() &&
                ytmGlobal.isEmpty() && ytmTrPl.isEmpty() && trPlaylists.isEmpty() && trRadios.isEmpty() &&
                archiveCollections.isEmpty()
            _homeState.update {
                it.copy(
                    isLoading = false,
                    featuredTurkish = trTracks,
                    featuredGlobal = globalTracks,
                    ytmTurkishTracks = ytmTr,
                    ytmGlobalTracks = ytmGlobal,
                    ytmTurkishPlaylists = ytmTrPl,
                    ytmGlobalPlaylists = ytmGlobalPl,
                    turkishPlaylists = trPlaylists,
                    globalPlaylists = globalPlaylists,
                    trendingAlbums = albums,
                    audiusPlaylists = audiusPlaylists,
                    archiveCollections = archiveCollections,
                    turkishRadios = trRadios,
                    globalRadios = globalRadios,
                    subsonicAlbums = subAlbums,
                    subsonicPlaylists = subPlaylists,
                    subsonicArtists = subArtists,
                    errorMessage = if (nothingLoaded) {
                        "Ağ servislerine ulaşılamadı. İnternetinizi kontrol edin veya yerel dosyalarınızı dinleyin."
                    } else null
                )
            }
        }
    }

    private fun interleaveCollections(
        primary: List<RemoteCollection>,
        secondary: List<RemoteCollection>
    ): List<RemoteCollection> {
        if (primary.isEmpty()) return secondary
        if (secondary.isEmpty()) return primary
        val merged = mutableListOf<RemoteCollection>()
        // Lead with first 2 directly-playable SoundCloud playlists, then alternate cleanly
        val pIter = primary.iterator()
        val sIter = secondary.iterator()
        if (pIter.hasNext()) merged.add(pIter.next())
        if (pIter.hasNext()) merged.add(pIter.next())
        while (pIter.hasNext() || sIter.hasNext()) {
            if (sIter.hasNext()) merged.add(sIter.next())
            if (pIter.hasNext()) merged.add(pIter.next())
        }
        return merged.distinctBy { "${it.type}_${it.id}" }
    }

    fun setHomeFilter(filter: HomeFilter) {
        _homeState.update { it.copy(selectedFilter = filter) }
    }

    fun onSearchQueryChanged(query: String) {
        _searchState.update { it.copy(query = query) }
        searchJob?.cancel()
        suggestionsJob?.cancel()
        if (query.isBlank()) {
            _searchState.update { it.copy(results = emptyList(), suggestions = emptyList(), isSearching = false) }
            return
        }
        suggestionsJob = viewModelScope.launch {
            delay(150)
            val sugg = runCatching { repository.getSearchSuggestions(query) }.getOrDefault(emptyList())
            _searchState.update { it.copy(suggestions = sugg) }
        }
        searchJob = viewModelScope.launch {
            delay(350)
            executeSearch(query)
        }
    }

    fun submitSearch(query: String = _searchState.value.query) {
        if (query.isBlank()) return
        searchJob?.cancel()
        viewModelScope.launch { executeSearch(query) }
    }

    fun setSearchSourceFilter(filter: SearchSourceFilter) {
        _searchState.update { it.copy(sourceFilter = filter) }
        val q = _searchState.value.query
        if (q.isNotBlank()) submitSearch(q)
    }

    private suspend fun executeSearch(query: String) {
        _searchState.update { it.copy(isSearching = true) }
        val filter = _searchState.value.sourceFilter
        val results = when (filter) {
            SearchSourceFilter.LOCAL -> {
                libraryState.value.localTracks.filter {
                    it.title.contains(query, ignoreCase = true) ||
                        it.artist.contains(query, ignoreCase = true) ||
                        it.album.contains(query, ignoreCase = true)
                }
            }
            SearchSourceFilter.SOUNDCLOUD -> repository.searchTracks(query, overrideProviders = setOf("soundcloud"))
            SearchSourceFilter.YTMUSIC -> repository.searchTracks(query, overrideProviders = setOf("ytmusic"))
            SearchSourceFilter.JIOSAAVN -> repository.searchTracks(query, overrideProviders = setOf("jiosaavn"))
            SearchSourceFilter.PIPED -> repository.searchTracks(query, overrideProviders = setOf("piped"))
            SearchSourceFilter.AUDIUS -> repository.searchTracks(query, overrideProviders = setOf("audius"))
            SearchSourceFilter.HEARTHIS -> repository.searchTracks(query, overrideProviders = setOf("hearthis"))
            SearchSourceFilter.ARCHIVE -> repository.searchTracks(query, overrideProviders = setOf("archive"))
            SearchSourceFilter.SUBSONIC -> repository.searchTracks(query, overrideProviders = setOf("subsonic"))
            SearchSourceFilter.RADIO -> repository.searchRadioStations(query)
            SearchSourceFilter.ALL -> {
                val remote = repository.searchTracks(query)
                val localMatches = libraryState.value.localTracks.filter {
                    it.title.contains(query, ignoreCase = true) ||
                        it.artist.contains(query, ignoreCase = true)
                }
                (localMatches + remote).distinctBy { it.id }
            }
        }
        _searchState.update { it.copy(isSearching = false, results = results) }
    }

    fun loadGenreTracks(title: String, query: String, countryCode: String) {
        viewModelScope.launch {
            _collectionDetailState.update {
                CollectionDetailUiState(
                    isLoading = true,
                    title = title,
                    subtitle = "Gerçek Türkçe & Dünya kataloğu"
                )
            }
            val tracks = repository.getByGenre(query, countryCode)
            _collectionDetailState.update {
                CollectionDetailUiState(
                    isLoading = false,
                    title = title,
                    subtitle = "${tracks.size} parça",
                    tracks = tracks
                )
            }
        }
    }

    fun loadRemoteCollection(collection: RemoteCollection) {
        viewModelScope.launch {
            _collectionDetailState.update {
                CollectionDetailUiState(
                    isLoading = true,
                    title = collection.title,
                    subtitle = collection.subtitle,
                    coverUrl = collection.coverUrl
                )
            }
            val tracks = repository.loadRemoteCollectionTracks(collection)
            _collectionDetailState.update {
                CollectionDetailUiState(
                    isLoading = false,
                    title = collection.title,
                    subtitle = "${collection.subtitle} • ${tracks.size} parça",
                    coverUrl = collection.coverUrl,
                    tracks = tracks
                )
            }
        }
    }

    fun playTrack(
        track: Track,
        contextQueue: List<Track> = listOf(track),
        autoSkipUnavailable: Boolean = false
    ) {
        playerController.playTrack(track, contextQueue, autoSkipUnavailable)
    }

    fun addToQueue(track: Track) {
        playerController.addToQueue(track)
        _toastMessage.value = "\"${track.title}\" sıraya eklendi"
    }

    fun removeFromQueue(index: Int) = playerController.removeFromQueue(index)
    fun togglePlayPause() = playerController.togglePlayPause()
    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)
    fun skipNext() = playerController.skipNext()
    fun skipPrevious() = playerController.skipPrevious()
    fun toggleShuffle() = playerController.toggleShuffle()
    fun cycleRepeatMode() = playerController.cycleRepeatMode()
    fun clearPlayerError() = playerController.clearError()

    // Real Equalizer / DSP Controls
    fun setEqEnabled(enabled: Boolean) = AudioFxController.setEqEnabled(enabled)
    fun applyEqPreset(preset: EqPreset) = AudioFxController.applyPreset(preset)
    fun setEqBandLevel(bandIndex: Int, levelMb: Int) = AudioFxController.setBandLevel(bandIndex, levelMb)
    fun setBassBoost(strength: Int) = AudioFxController.setBassBoost(strength)
    fun setLoudnessGain(gainMb: Int) = AudioFxController.setLoudnessGain(gainMb)

    fun toggleLike(track: Track) {
        viewModelScope.launch { repository.toggleLike(track) }
    }

    fun createPlaylist(name: String, description: String = "", initialTrack: Track? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.createPlaylist(name, description)
            if (initialTrack != null) {
                repository.addTrackToPlaylist(id, initialTrack)
                _toastMessage.value = "\"$name\" listesine eklendi"
            } else {
                _toastMessage.value = "\"$name\" çalma listesi oluşturuldu"
            }
        }
    }

    fun updatePlaylist(playlistId: String, name: String, description: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updatePlaylist(playlistId, name, description)
            _toastMessage.value = "\"${name.trim()}\" listesi güncellendi"
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            _toastMessage.value = "Çalma listesi silindi"
        }
    }

    fun addTrackToPlaylist(playlistId: String, playlistName: String, track: Track) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, track)
            _toastMessage.value = "\"$playlistName\" listesine eklendi"
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, trackId)
            _toastMessage.value = "Şarkı çalma listesinden çıkarıldı"
        }
    }

    fun observePlaylistTracks(playlistId: String): Flow<List<Track>> =
        repository.observePlaylistTracks(playlistId)

    fun scanLocalFolder(uri: Uri) {
        viewModelScope.launch {
            _toastMessage.value = "Klasör taranıyor…"
            val count = repository.scanLocalFolder(uri)
            _toastMessage.value = if (count > 0) {
                "$count yerel ses dosyası kütüphaneye eklendi"
            } else {
                "Seçilen klasörde ses dosyası bulunamadı"
            }
        }
    }

    fun scanLocalFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = repository.scanLocalFiles(uris)
            _toastMessage.value = "$count yerel parça eklendi"
        }
    }

    fun toggleProvider(providerId: String, enabled: Boolean) {
        viewModelScope.launch { repository.toggleProvider(providerId, enabled) }
    }

    fun setTurkishPriority(enabled: Boolean) {
        viewModelScope.launch { repository.setTurkishPriority(enabled) }
    }

    fun setAutoFetchLyrics(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoFetchLyrics(enabled) }
    }

    fun setPreferFullLength(enabled: Boolean) {
        viewModelScope.launch { repository.setPreferFullLength(enabled) }
    }

    fun setSkipSponsorBlock(enabled: Boolean) {
        viewModelScope.launch { repository.setSkipSponsorBlock(enabled) }
    }

    fun testAndSyncSubsonic(
        url: String,
        username: String,
        password: String,
        maxBitRateKbps: Int,
        transcodeFormat: SubsonicTranscodeFormat
    ) {
        viewModelScope.launch {
            _subsonicTestState.value = true to "Navidrome sunucusuna bağlanılıyor…"
            val config = SubsonicConfig(
                serverUrl = url.trim(),
                username = username.trim(),
                password = password,
                enabled = true,
                maxBitRateKbps = maxBitRateKbps,
                transcodeFormat = transcodeFormat
            )
            val result = repository.testAndSyncSubsonic(config)
            result.fold(
                onSuccess = { syncData ->
                    _subsonicTestState.value = false to syncData.statusMessage
                    _homeState.update {
                        it.copy(
                            subsonicAlbums = syncData.albums,
                            subsonicPlaylists = syncData.playlists,
                            subsonicArtists = syncData.artists
                        )
                    }
                },
                onFailure = { err ->
                    _subsonicTestState.value = false to "Hata: ${err.localizedMessage ?: "Sunucuya erişilemedi"}"
                }
            )
        }
    }

    fun refreshLyricsForCurrentTrack() {
        val track = playbackState.value.currentTrack ?: return
        loadLyrics(track)
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    private fun observeTrackForLyrics() {
        viewModelScope.launch {
            playbackState
                .map { it.currentTrack }
                .distinctUntilChanged { a, b -> a?.id == b?.id }
                .collect { track ->
                    if (track == null) {
                        _lyricsState.value = LyricsUiState()
                    } else if (providersState.value.autoFetchLyrics) {
                        loadLyrics(track)
                    }
                }
        }
    }

    private fun loadLyrics(track: Track) {
        viewModelScope.launch {
            _lyricsState.value = LyricsUiState(isLoading = true, trackId = track.id)
            val result = repository.fetchLyrics(track)
            _lyricsState.value = LyricsUiState(
                isLoading = false,
                trackId = track.id,
                lyrics = result
            )
        }
    }

    class Factory(
        private val repository: MusicRepository,
        private val playerController: PlayerController
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MusicViewModel(repository, playerController) as T
        }
    }
}
