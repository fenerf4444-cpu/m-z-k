package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.RemoteCollection
import com.example.domain.model.Track
import com.example.ui.components.TrackRow
import com.example.ui.theme.AnatolianAmber
import com.example.ui.theme.BackgroundObsidian
import com.example.ui.theme.CrimsonAccent
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.SpotifyEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.HomeFilter
import com.example.ui.viewmodel.HomeUiState
import java.util.Calendar

@Composable
fun HomeScreen(
    homeState: HomeUiState,
    recentlyPlayed: List<Track>,
    localTracks: List<Track>,
    likedCount: Int,
    likedIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onSelectFilter: (HomeFilter) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onMoreTrackClick: (Track) -> Unit,
    onOpenCollection: (RemoteCollection) -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenProviders: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Günaydın"
            in 12..17 -> "İyi Günler"
            in 18..22 -> "İyi Akşamlar"
            else -> "İyi Geceler"
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        EmeraldDeep.copy(alpha = 0.85f),
                        BackgroundObsidian,
                        BackgroundObsidian
                    )
                )
            )
            .testTag("home_screen"),
        contentPadding = PaddingValues(bottom = 140.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Yenile",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(
                        onClick = onOpenProviders,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_providers_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Kaynaklar ve Ayarlar",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        // Filter Chips Row
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 14.dp)
            ) {
                items(HomeFilter.entries) { filter ->
                    val selected = homeState.selectedFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectFilter(filter) },
                        label = {
                            Text(
                                text = filter.label,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SpotifyEmerald,
                            selectedLabelColor = BackgroundObsidian,
                            containerColor = SurfaceElevated,
                            labelColor = MaterialTheme.colorScheme.onBackground
                        ),
                        border = null,
                        shape = CircleShape,
                        modifier = Modifier.testTag("home_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        // Quick Picks Grid backed by real fetched playlists + Liked Songs
        if (homeState.selectedFilter != HomeFilter.LOCAL && homeState.selectedFilter != HomeFilter.RADIO) {
            item {
                val quickMixes = (homeState.turkishPlaylists.take(3) + homeState.globalPlaylists.take(2)).take(5)
                if (quickMixes.isNotEmpty() || likedCount > 0) {
                    QuickPicksGrid(
                        likedCount = likedCount,
                        collections = quickMixes,
                        onOpenLikedSongs = onOpenLikedSongs,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }

        if (homeState.isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = SpotifyEmerald)
                }
            }
        } else if (homeState.errorMessage != null && homeState.featuredTurkish.isEmpty() && homeState.featuredGlobal.isEmpty()) {
            item {
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = homeState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyEmerald)
                        ) {
                            Text("Tekrar Dene", color = BackgroundObsidian, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        // Recently Played
        if (recentlyPlayed.isNotEmpty() && homeState.selectedFilter == HomeFilter.ALL) {
            item {
                SectionHeader(title = "Son Çalınanlar")
                HorizontalTrackCarousel(
                    tracks = recentlyPlayed,
                    currentTrackId = currentTrackId,
                    onPlayTrack = { track -> onPlayTrack(track, recentlyPlayed) }
                )
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        // Turkish Focus Editorial Hero + Real Deezer Turkish Playlists + Turkish Tracks
        if (homeState.selectedFilter == HomeFilter.ALL || homeState.selectedFilter == HomeFilter.TURKISH) {
            val topTrPlaylist = homeState.turkishPlaylists.firstOrNull()
            if (topTrPlaylist != null) {
                item {
                    HeroEditorialBanner(
                        title = "Türkçe Müzik Odağı",
                        subtitle = topTrPlaylist.title + " • " + topTrPlaylist.subtitle,
                        drawableRes = R.drawable.img_banner_turkish_mix,
                        accentColor = SpotifyEmerald,
                        onClick = { onOpenCollection(topTrPlaylist) }
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            if (homeState.turkishPlaylists.isNotEmpty()) {
                item {
                    SectionHeader(title = "Kapsamlı Türkçe Çalma Listeleri")
                    HorizontalCollectionCarousel(
                        collections = homeState.turkishPlaylists,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.ytmTurkishPlaylists.isNotEmpty()) {
                item {
                    SectionHeader(title = "YouTube Music Türkçe Listeleri")
                    HorizontalCollectionCarousel(
                        collections = homeState.ytmTurkishPlaylists,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.ytmTurkishTracks.isNotEmpty()) {
                item {
                    SectionHeader(title = "YouTube Music Türkçe Hitleri")
                    HorizontalTrackCarousel(
                        tracks = homeState.ytmTurkishTracks,
                        currentTrackId = currentTrackId,
                        onPlayTrack = { track -> onPlayTrack(track, homeState.ytmTurkishTracks) }
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.featuredTurkish.isNotEmpty()) {
                item {
                    SectionHeader(title = "Türkçe Popüler Parçalar")
                    HorizontalTrackCarousel(
                        tracks = homeState.featuredTurkish,
                        currentTrackId = currentTrackId,
                        onPlayTrack = { track -> onPlayTrack(track, homeState.featuredTurkish) }
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }
        }

        // World Discovery + Global Playlists + Trending Albums + Audius Full-Length Playlists
        if (homeState.selectedFilter == HomeFilter.ALL || homeState.selectedFilter == HomeFilter.WORLD) {
            val topGlobalPlaylist = homeState.globalPlaylists.firstOrNull()
            if (topGlobalPlaylist != null) {
                item {
                    HeroEditorialBanner(
                        title = "Dünya Listeleri & Hit Şarkılar",
                        subtitle = topGlobalPlaylist.title + " • " + topGlobalPlaylist.subtitle,
                        drawableRes = R.drawable.img_banner_world_mix,
                        accentColor = AnatolianAmber,
                        onClick = { onOpenCollection(topGlobalPlaylist) }
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            if (homeState.globalPlaylists.isNotEmpty()) {
                item {
                    SectionHeader(title = "Dünya Editoryal Listeleri")
                    HorizontalCollectionCarousel(
                        collections = homeState.globalPlaylists,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.ytmGlobalPlaylists.isNotEmpty()) {
                item {
                    SectionHeader(title = "YouTube Music Dünya Listeleri")
                    HorizontalCollectionCarousel(
                        collections = homeState.ytmGlobalPlaylists,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.ytmGlobalTracks.isNotEmpty()) {
                item {
                    SectionHeader(title = "YouTube Music Dünya Hitleri")
                    HorizontalTrackCarousel(
                        tracks = homeState.ytmGlobalTracks,
                        currentTrackId = currentTrackId,
                        onPlayTrack = { track -> onPlayTrack(track, homeState.ytmGlobalTracks) }
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.featuredGlobal.isNotEmpty()) {
                item {
                    SectionHeader(title = "Dünya Top 50 Parçalar")
                    HorizontalTrackCarousel(
                        tracks = homeState.featuredGlobal,
                        currentTrackId = currentTrackId,
                        onPlayTrack = { track -> onPlayTrack(track, homeState.featuredGlobal) }
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.trendingAlbums.isNotEmpty()) {
                item {
                    SectionHeader(title = "Öne Çıkan Albümler")
                    HorizontalCollectionCarousel(
                        collections = homeState.trendingAlbums,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.audiusPlaylists.isNotEmpty()) {
                item {
                    SectionHeader(title = "Audius Çalma Listeleri")
                    HorizontalCollectionCarousel(
                        collections = homeState.audiusPlaylists,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }

            if (homeState.archiveCollections.isNotEmpty()) {
                item {
                    SectionHeader(title = "Internet Archive Albümleri")
                    HorizontalCollectionCarousel(
                        collections = homeState.archiveCollections,
                        onOpenCollection = onOpenCollection
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }
        }

        // OpenSubsonic / Navidrome Library or Quick Connect Banner
        if (homeState.selectedFilter == HomeFilter.ALL) {
            val hasNavidromeContent = homeState.subsonicPlaylists.isNotEmpty() ||
                homeState.subsonicAlbums.isNotEmpty() ||
                homeState.subsonicArtists.isNotEmpty()
            if (hasNavidromeContent) {
                if (homeState.subsonicPlaylists.isNotEmpty() || homeState.subsonicAlbums.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Navidrome / OpenSubsonic Kütüphanen")
                        HorizontalCollectionCarousel(
                            collections = homeState.subsonicPlaylists + homeState.subsonicAlbums,
                            onOpenCollection = onOpenCollection
                        )
                        Spacer(modifier = Modifier.height(22.dp))
                    }
                }
                if (homeState.subsonicArtists.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Navidrome Sanatçıları")
                        HorizontalCollectionCarousel(
                            collections = homeState.subsonicArtists,
                            onOpenCollection = onOpenCollection
                        )
                        Spacer(modifier = Modifier.height(22.dp))
                    }
                }
            } else {
                item {
                    NavidromeConnectBanner(onClick = onOpenProviders)
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }
        }

        // Live Turkish & Global Radio Stations
        if (homeState.selectedFilter == HomeFilter.ALL || homeState.selectedFilter == HomeFilter.RADIO) {
            if (homeState.turkishRadios.isNotEmpty()) {
                item {
                    SectionHeader(title = "Canlı Türkiye Radyoları (24/7)")
                    HorizontalTrackCarousel(
                        tracks = homeState.turkishRadios,
                        currentTrackId = currentTrackId,
                        isRadio = true,
                        onPlayTrack = { track -> onPlayTrack(track, homeState.turkishRadios) }
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }
            if (homeState.globalRadios.isNotEmpty() && homeState.selectedFilter == HomeFilter.RADIO) {
                item {
                    SectionHeader(title = "Dünya Müzik Radyoları")
                    homeState.globalRadios.forEach { station ->
                        TrackRow(
                            track = station,
                            isCurrentTrack = station.id == currentTrackId,
                            isPlaying = isPlaying,
                            isLiked = station.id in likedIds,
                            onClick = { onPlayTrack(station, homeState.globalRadios) },
                            onToggleLike = { onToggleLike(station) },
                            onMoreClick = { onMoreTrackClick(station) }
                        )
                    }
                }
            }
        }

        // Local tracks section
        if (homeState.selectedFilter == HomeFilter.LOCAL) {
            item { SectionHeader(title = "Cihazınızdaki Müzikler") }
            if (localTracks.isEmpty()) {
                item {
                    Text(
                        text = "Henüz cihaz klasörü taranmadı. Kitaplığın sekmesinden klasör seçebilirsiniz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            } else {
                items(localTracks, key = { it.id }) { track ->
                    TrackRow(
                        track = track,
                        isCurrentTrack = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        isLiked = track.id in likedIds,
                        onClick = { onPlayTrack(track, localTracks) },
                        onToggleLike = { onToggleLike(track) },
                        onMoreClick = { onMoreTrackClick(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickPicksGrid(
    likedCount: Int,
    collections: List<RemoteCollection>,
    onOpenLikedSongs: () -> Unit,
    onOpenCollection: (RemoteCollection) -> Unit
) {
    val rows = listOf(0, 1, 2)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { rowIdx ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (rowIdx == 0) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenLikedSongs),
                        color = SurfaceElevated
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.img_cover_liked_songs),
                                contentDescription = "Favorilerim",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = "Favorilerim ($likedCount)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                        }
                    }
                    collections.getOrNull(0)?.let { item ->
                        QuickPickRemoteTile(
                            collection = item,
                            onClick = { onOpenCollection(item) },
                            modifier = Modifier.weight(1f)
                        )
                    } ?: Spacer(Modifier.weight(1f))
                } else {
                    val leftIdx = rowIdx * 2 - 1
                    val rightIdx = rowIdx * 2
                    collections.getOrNull(leftIdx)?.let { item ->
                        QuickPickRemoteTile(
                            collection = item,
                            onClick = { onOpenCollection(item) },
                            modifier = Modifier.weight(1f)
                        )
                    } ?: Spacer(Modifier.weight(1f))

                    collections.getOrNull(rightIdx)?.let { item ->
                        QuickPickRemoteTile(
                            collection = item,
                            onClick = { onOpenCollection(item) },
                            modifier = Modifier.weight(1f)
                        )
                    } ?: Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun QuickPickRemoteTile(
    collection: RemoteCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        color = SurfaceElevated
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(Color(collection.accentHex).copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                if (!collection.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = collection.coverUrl,
                        contentDescription = collection.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = Color(collection.accentHex)
                    )
                }
            }
            Text(
                text = collection.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
    }
}

@Composable
private fun HeroEditorialBanner(
    title: String,
    subtitle: String,
    drawableRes: Int,
    accentColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(156.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.85f),
                            Color.Black.copy(alpha = 0.28f)
                        )
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accentColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Listeyi aç",
                    tint = BackgroundObsidian,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
private fun HorizontalCollectionCarousel(
    collections: List<RemoteCollection>,
    onOpenCollection: (RemoteCollection) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(collections, key = { "${it.type}_${it.id}" }) { col ->
            Column(
                modifier = Modifier
                    .width(148.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenCollection(col) }
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(140.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceHighlight),
                    contentAlignment = Alignment.Center
                ) {
                    if (!col.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = col.coverUrl,
                            contentDescription = col.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Album,
                            contentDescription = null,
                            tint = Color(col.accentHex),
                            modifier = Modifier.size(42.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = col.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = col.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HorizontalTrackCarousel(
    tracks: List<Track>,
    currentTrackId: String?,
    isRadio: Boolean = false,
    onPlayTrack: (Track) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(tracks, key = { it.id }) { track ->
            val isCurrent = track.id == currentTrackId
            Column(
                modifier = Modifier
                    .width(142.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onPlayTrack(track) }
                    .padding(4.dp)
                    .testTag("carousel_track_${track.id}")
            ) {
                Box(
                    modifier = Modifier
                        .size(134.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceHighlight),
                    contentAlignment = Alignment.Center
                ) {
                    if (!track.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = track.coverUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (isRadio) Icons.Filled.Radio else Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = if (isRadio) CrimsonAccent else TextSecondary,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    if (isRadio) {
                        Surface(
                            color = CrimsonAccent,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                        ) {
                            Text(
                                text = "CANLI",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(SpotifyEmerald),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = BackgroundObsidian,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCurrent) SpotifyEmerald else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NavidromeConnectBanner(onClick: () -> Unit) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("navidrome_home_cta")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AnatolianAmber.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudQueue,
                    contentDescription = null,
                    tint = AnatolianAmber,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Navidrome Sunucunu Bağla",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Kendi FLAC/MP3 arşivini Opus/RAW akışla ve Docker Compose rehberiyle dinle",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
