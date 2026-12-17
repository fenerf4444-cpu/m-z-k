package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.domain.model.Track
import com.example.ui.components.MiniPlayer
import com.example.ui.components.PlaylistPickerSheet
import com.example.ui.navigation.FavoritesRoute
import com.example.ui.navigation.GenreDetailRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.LibraryRoute
import com.example.ui.navigation.PlaylistDetailRoute
import com.example.ui.navigation.ProvidersRoute
import com.example.ui.navigation.RemoteCollectionRoute
import com.example.ui.navigation.SearchRoute
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.FullPlayerSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ProvidersScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.TrackCollectionDetailScreen
import com.example.ui.theme.BackgroundObsidian
import com.example.ui.theme.MelodiTheme
import com.example.ui.theme.SpotifyEmerald
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MusicViewModel

class MainActivity : ComponentActivity() {

    private val app by lazy { application as MelodiApplication }

    override fun onStart() {
        super.onStart()
        app.playerController.connect()
    }

    override fun onStop() {
        app.playerController.disconnect()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MelodiTheme {
                val vm: MusicViewModel = viewModel(
                    factory = MusicViewModel.Factory(app.repository, app.playerController)
                )
                MelodiAppRoot(viewModel = vm)
            }
        }
    }
}

private data class TopNavItem(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

@Composable
private fun MelodiAppRoot(viewModel: MusicViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val providersState by viewModel.providersState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val audioFxState by viewModel.audioFxState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val collectionDetailState by viewModel.collectionDetailState.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    var showFullPlayer by remember { mutableStateOf(false) }
    var trackForPlaylistSheet by remember { mutableStateOf<Track?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    LaunchedEffect(playbackState.errorMessage) {
        val err = playbackState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
        viewModel.clearPlayerError()
    }

    val navItems = remember {
        listOf(
            TopNavItem(HomeRoute, "Ana Sayfa", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
            TopNavItem(SearchRoute, "Ara", Icons.Filled.Search, Icons.Outlined.Search, "nav_search"),
            TopNavItem(FavoritesRoute, "Favorilerim", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder, "nav_favorites"),
            TopNavItem(LibraryRoute, "Kitaplığın", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_library"),
            TopNavItem(ProvidersRoute, "Kaynaklar", Icons.Filled.Extension, Icons.Outlined.Extension, "nav_providers")
        )
    }

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundObsidian)
    ) {
        val useNavRail = maxWidth >= 720.dp

        Scaffold(
            containerColor = BackgroundObsidian,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useNavRail) {
                    Column {
                        if (playbackState.currentTrack != null) {
                            MiniPlayer(
                                playbackState = playbackState,
                                isLiked = playbackState.currentTrack?.id in libraryState.likedIds,
                                onOpenFullPlayer = { showFullPlayer = true },
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSkipNext = viewModel::skipNext,
                                onToggleLike = {
                                    playbackState.currentTrack?.let(viewModel::toggleLike)
                                }
                            )
                        }
                        NavigationBar(
                            containerColor = SurfaceDark.copy(alpha = 0.96f),
                            windowInsets = NavigationBarDefaults.windowInsets
                        ) {
                            navItems.forEach { item ->
                                val selected = currentDestination?.hasRoute(item.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SpotifyEmerald,
                                        selectedTextColor = Color.White,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary,
                                        indicatorColor = SpotifyEmerald.copy(alpha = 0.16f)
                                    ),
                                    modifier = Modifier.testTag(item.tag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = SurfaceDark,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        navItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = SpotifyEmerald,
                                    selectedTextColor = Color.White,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = SpotifyEmerald.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute
                    ) {
                        composable<HomeRoute> {
                            HomeScreen(
                                homeState = homeState,
                                recentlyPlayed = libraryState.recentlyPlayed,
                                localTracks = libraryState.localTracks,
                                likedCount = libraryState.likedTracks.size,
                                likedIds = libraryState.likedIds,
                                currentTrackId = playbackState.currentTrack?.id,
                                isPlaying = playbackState.isPlaying,
                                onSelectFilter = viewModel::setHomeFilter,
                                onPlayTrack = viewModel::playTrack,
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrackClick = { trackForPlaylistSheet = it },
                                onOpenCollection = { col ->
                                    viewModel.loadRemoteCollection(col)
                                    navController.navigate(
                                        RemoteCollectionRoute(
                                            id = col.id,
                                            title = col.title,
                                            subtitle = col.subtitle,
                                            coverUrl = col.coverUrl.orEmpty(),
                                            typeName = col.type.name,
                                            region = col.region,
                                            accentHex = col.accentHex
                                        )
                                    )
                                },
                                onOpenLikedSongs = {
                                    navigateTopLevel(FavoritesRoute)
                                },
                                onOpenProviders = { navigateTopLevel(ProvidersRoute) },
                                onRefresh = viewModel::loadHomeContent
                            )
                        }

                        composable<SearchRoute> {
                            SearchScreen(
                                searchState = searchState,
                                likedIds = libraryState.likedIds,
                                currentTrackId = playbackState.currentTrack?.id,
                                isPlaying = playbackState.isPlaying,
                                onQueryChange = viewModel::onSearchQueryChanged,
                                onSubmitSearch = { viewModel.submitSearch() },
                                onSelectSourceFilter = viewModel::setSearchSourceFilter,
                                onPlayTrack = viewModel::playTrack,
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrackClick = { trackForPlaylistSheet = it },
                                onOpenGenre = { genre ->
                                    viewModel.loadGenreTracks(genre.title, genre.query, genre.countryCode)
                                    navController.navigate(
                                        GenreDetailRoute(genre.title, genre.query, genre.countryCode, genre.colorHex)
                                    )
                                }
                            )
                        }

                        composable<FavoritesRoute> {
                            FavoritesScreen(
                                likedTracks = libraryState.likedTracks,
                                currentTrackId = playbackState.currentTrack?.id,
                                isPlaying = playbackState.isPlaying,
                                onPlayTrack = viewModel::playTrack,
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrackClick = { trackForPlaylistSheet = it }
                            )
                        }

                        composable<LibraryRoute> {
                            LibraryScreen(
                                libraryState = libraryState,
                                currentTrackId = playbackState.currentTrack?.id,
                                isPlaying = playbackState.isPlaying,
                                onPlayTrack = viewModel::playTrack,
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrackClick = { trackForPlaylistSheet = it },
                                onOpenLikedPlaylist = {
                                    navigateTopLevel(FavoritesRoute)
                                },
                                onOpenPlaylist = { pl ->
                                    navController.navigate(PlaylistDetailRoute(pl.id))
                                },
                                onCreatePlaylist = { name, desc ->
                                    viewModel.createPlaylist(name = name, description = desc)
                                },
                                onEditPlaylist = { id, name, desc ->
                                    viewModel.updatePlaylist(playlistId = id, name = name, description = desc)
                                },
                                onDeletePlaylist = viewModel::deletePlaylist,
                                onScanLocalFolder = viewModel::scanLocalFolder,
                                onScanLocalFiles = viewModel::scanLocalFiles
                            )
                        }

                        composable<ProvidersRoute> {
                            ProvidersScreen(
                                providersState = providersState,
                                audioFxState = audioFxState,
                                onToggleProvider = viewModel::toggleProvider,
                                onToggleTurkishPriority = viewModel::setTurkishPriority,
                                onToggleAutoLyrics = viewModel::setAutoFetchLyrics,
                                onTogglePreferFullLength = viewModel::setPreferFullLength,
                                onToggleSkipSponsorBlock = viewModel::setSkipSponsorBlock,
                                onTestAndSyncSubsonic = viewModel::testAndSyncSubsonic,
                                onToggleEq = viewModel::setEqEnabled,
                                onSelectEqPreset = viewModel::applyEqPreset,
                                onEqBandChange = viewModel::setEqBandLevel,
                                onBassBoostChange = viewModel::setBassBoost,
                                onLoudnessChange = viewModel::setLoudnessGain
                            )
                        }

                        composable<PlaylistDetailRoute> { entry ->
                            val route = entry.toRoute<PlaylistDetailRoute>()
                            val isLiked = route.playlistId == "__liked__"
                            val tracks by if (isLiked) {
                                remember(libraryState.likedTracks) {
                                    mutableStateOf(libraryState.likedTracks)
                                }
                            } else {
                                viewModel.observePlaylistTracks(route.playlistId)
                                    .collectAsStateWithLifecycle(initialValue = emptyList())
                            }
                            val playlistObj = libraryState.playlists.firstOrNull { it.id == route.playlistId }
                            val descPrefix = playlistObj?.description?.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
                            TrackCollectionDetailScreen(
                                title = if (isLiked) "Favorilerim" else (playlistObj?.name ?: "Çalma Listesi"),
                                subtitle = if (isLiked) "${tracks.size} favori şarkı" else "${descPrefix}${tracks.size} şarkı",
                                tracks = tracks,
                                isLikedCollection = isLiked,
                                isUserPlaylist = !isLiked && playlistObj != null,
                                playlistDescription = playlistObj?.description.orEmpty(),
                                likedIds = libraryState.likedIds,
                                currentTrackId = playbackState.currentTrack?.id,
                                isPlaying = playbackState.isPlaying,
                                onBack = { navController.popBackStack() },
                                onPlayTrack = viewModel::playTrack,
                                onPlayPlaylist = { tr, list ->
                                    viewModel.playTrack(tr, list, autoSkipUnavailable = true)
                                },
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrackClick = { trackForPlaylistSheet = it },
                                onEditPlaylist = { newName, newDesc ->
                                    viewModel.updatePlaylist(route.playlistId, newName, newDesc)
                                },
                                onDeletePlaylist = {
                                    viewModel.deletePlaylist(route.playlistId)
                                    navController.popBackStack()
                                },
                                onRemoveTrackFromPlaylist = { track ->
                                    viewModel.removeTrackFromPlaylist(route.playlistId, track.id)
                                }
                            )
                        }

                        composable<GenreDetailRoute> { entry ->
                            val route = entry.toRoute<GenreDetailRoute>()
                            TrackCollectionDetailScreen(
                                title = route.title,
                                subtitle = collectionDetailState.subtitle.ifBlank { "Türkçe & Dünya kataloğu" },
                                tracks = collectionDetailState.tracks,
                                isLoading = collectionDetailState.isLoading,
                                accentHex = route.accentHex,
                                likedIds = libraryState.likedIds,
                                currentTrackId = playbackState.currentTrack?.id,
                                isPlaying = playbackState.isPlaying,
                                onBack = { navController.popBackStack() },
                                onPlayTrack = viewModel::playTrack,
                                onPlayPlaylist = { tr, list ->
                                    viewModel.playTrack(tr, list, autoSkipUnavailable = true)
                                },
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrackClick = { trackForPlaylistSheet = it }
                            )
                        }

                        composable<RemoteCollectionRoute> { entry ->
                            val route = entry.toRoute<RemoteCollectionRoute>()
                            TrackCollectionDetailScreen(
                                title = route.title,
                                subtitle = collectionDetailState.subtitle.ifBlank { route.subtitle },
                                tracks = collectionDetailState.tracks,
                                coverUrl = route.coverUrl.takeIf { it.isNotBlank() },
                                isLoading = collectionDetailState.isLoading,
                                accentHex = route.accentHex,
                                likedIds = libraryState.likedIds,
                                currentTrackId = playbackState.currentTrack?.id,
                                isPlaying = playbackState.isPlaying,
                                onBack = { navController.popBackStack() },
                                onPlayTrack = viewModel::playTrack,
                                onPlayPlaylist = { tr, list ->
                                    viewModel.playTrack(tr, list, autoSkipUnavailable = true)
                                },
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrackClick = { trackForPlaylistSheet = it }
                            )
                        }
                    }

                    if (useNavRail && playbackState.currentTrack != null) {
                        MiniPlayer(
                            playbackState = playbackState,
                            isLiked = playbackState.currentTrack?.id in libraryState.likedIds,
                            onOpenFullPlayer = { showFullPlayer = true },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipNext = viewModel::skipNext,
                            onToggleLike = {
                                playbackState.currentTrack?.let(viewModel::toggleLike)
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(0.68f)
                                .padding(bottom = 12.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showFullPlayer && playbackState.currentTrack != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            FullPlayerSheet(
                playbackState = playbackState,
                lyricsState = lyricsState,
                audioFxState = audioFxState,
                isLiked = playbackState.currentTrack?.id in libraryState.likedIds,
                onCollapse = { showFullPlayer = false },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onSeekTo = viewModel::seekTo,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onToggleLike = {
                    playbackState.currentTrack?.let(viewModel::toggleLike)
                },
                onAddToPlaylistClick = { track -> trackForPlaylistSheet = track },
                onPlayQueueItem = { track -> viewModel.playTrack(track, playbackState.queue) },
                onRemoveQueueItem = viewModel::removeFromQueue,
                onRefreshLyrics = viewModel::refreshLyricsForCurrentTrack,
                onToggleEq = viewModel::setEqEnabled,
                onSelectEqPreset = viewModel::applyEqPreset,
                onEqBandChange = viewModel::setEqBandLevel,
                onBassBoostChange = viewModel::setBassBoost,
                onLoudnessChange = viewModel::setLoudnessGain
            )
        }

        trackForPlaylistSheet?.let { selectedTrack ->
            PlaylistPickerSheet(
                track = selectedTrack,
                playlists = libraryState.playlists,
                onDismiss = { trackForPlaylistSheet = null },
                onAddToQueue = viewModel::addToQueue,
                onSelectPlaylist = { pl, tr ->
                    viewModel.addTrackToPlaylist(pl.id, pl.name, tr)
                },
                onCreatePlaylistAndAdd = { name, tr ->
                    viewModel.createPlaylist(name = name, initialTrack = tr)
                }
            )
        }
    }
}
