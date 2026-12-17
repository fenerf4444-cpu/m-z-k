package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.example.data.local.MelodiDatabase
import com.example.data.local.PreferencesStore
import com.example.data.provider.ArchiveOrgProvider
import com.example.data.provider.AudiusProvider
import com.example.data.provider.DeezerProvider
import com.example.data.provider.HearThisProvider
import com.example.data.provider.ITunesProvider
import com.example.data.provider.JioSaavnProvider
import com.example.data.provider.LocalSafScanner
import com.example.data.provider.PipedStreamingProvider
import com.example.data.provider.ProviderRegistry
import com.example.data.provider.RadioBrowserProvider
import com.example.data.provider.SoundCloudProvider
import com.example.data.provider.SubsonicProvider
import com.example.data.provider.YouTubeMusicProvider
import com.example.data.remote.NetworkModule
import com.example.data.remote.TlsCompat
import com.example.data.repository.MusicRepository
import com.example.domain.model.SubsonicConfig
import com.example.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MelodiApplication : Application(), ImageLoaderFactory {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var latestSubsonicConfig: SubsonicConfig = SubsonicConfig()

    lateinit var repository: MusicRepository
        private set

    lateinit var playerController: PlayerController
        private set

    override fun onCreate() {
        super.onCreate()
        // Must run before NetworkModule.okHttpClient is constructed so Android 6.0 (API 23)
        // gets TLS 1.2 + modern Let's Encrypt / Google Trust Services root CAs.
        TlsCompat.initialize(this)

        val db = MelodiDatabase.getInstance(this)
        val prefs = PreferencesStore(this)

        appScope.launch {
            prefs.subsonicConfigFlow.collectLatest { config ->
                latestSubsonicConfig = config
            }
        }

        val deezerProvider = DeezerProvider(NetworkModule.deezerApi)
        val itunesProvider = ITunesProvider(NetworkModule.itunesApi)
        val ytMusicProvider = YouTubeMusicProvider(
            innerTube = NetworkModule.innerTubeService,
            newPipeEngine = NetworkModule.newPipeEngine,
            pipedFallback = NetworkModule.pipedClient
        )
        val soundCloudProvider = SoundCloudProvider(NetworkModule.okHttpClient, NetworkModule.streamProbe, NetworkModule.moshi)
        val jioSaavnProvider = JioSaavnProvider(NetworkModule.okHttpClient, NetworkModule.streamProbe)
        val audiusProvider = AudiusProvider(NetworkModule.okHttpClient, NetworkModule.moshi, NetworkModule.streamProbe)
        val hearThisProvider = HearThisProvider(NetworkModule.okHttpClient, NetworkModule.streamProbe, NetworkModule.moshi)
        val archiveProvider = ArchiveOrgProvider(NetworkModule.okHttpClient, NetworkModule.moshi, NetworkModule.streamProbe)
        val pipedProvider = PipedStreamingProvider(NetworkModule.pipedClient)
        val radioProvider = RadioBrowserProvider(NetworkModule.radioBrowserApi, NetworkModule.streamProbe)
        val subsonicProvider = SubsonicProvider(NetworkModule.subsonicClient) { latestSubsonicConfig }
        val localScanner = LocalSafScanner(this)

        val registry = ProviderRegistry(
            metadataProviders = listOf(
                ytMusicProvider, soundCloudProvider, deezerProvider, itunesProvider,
                jioSaavnProvider, audiusProvider, hearThisProvider, archiveProvider, pipedProvider, subsonicProvider
            ),
            streamingProviders = listOf(
                localScanner, subsonicProvider, radioProvider, soundCloudProvider,
                jioSaavnProvider, audiusProvider, hearThisProvider, archiveProvider, ytMusicProvider, pipedProvider
            ),
            ytMusicProvider = ytMusicProvider,
            soundCloudProvider = soundCloudProvider,
            pipedProvider = pipedProvider,
            jioSaavnProvider = jioSaavnProvider,
            audiusProvider = audiusProvider,
            hearThisProvider = hearThisProvider,
            subsonicProvider = subsonicProvider
        )

        repository = MusicRepository(
            dao = db.musicDao(),
            prefs = prefs,
            registry = registry,
            deezerProvider = deezerProvider,
            audiusProvider = audiusProvider,
            archiveProvider = archiveProvider,
            radioProvider = radioProvider,
            localScanner = localScanner,
            subsonicClient = NetworkModule.subsonicClient,
            lyricsApi = NetworkModule.lyricsApi,
            jioSaavnProvider = jioSaavnProvider,
            ytMusicProvider = ytMusicProvider,
            soundCloudProvider = soundCloudProvider,
            sponsorBlockClient = NetworkModule.sponsorBlockClient,
            searchSuggestionsClient = NetworkModule.searchSuggestionsClient,
            multiLyricsClient = NetworkModule.multiSourceLyricsClient
        )

        playerController = PlayerController(this, repository)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { NetworkModule.okHttpClient }
            .crossfade(true)
            .build()
    }
}
