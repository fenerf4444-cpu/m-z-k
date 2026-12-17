package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.AudioSettingsState
import com.example.domain.model.EqPreset
import com.example.domain.model.Track
import com.example.player.PlaybackState
import com.example.player.RepeatMode
import com.example.ui.components.EqualizerPanel
import com.example.ui.theme.AnatolianAmber
import com.example.ui.theme.BackgroundObsidian
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.SpotifyEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.LyricsUiState

private enum class PlayerPanel { COVER, LYRICS, QUEUE, EQ }

@Composable
fun FullPlayerSheet(
    playbackState: PlaybackState,
    lyricsState: LyricsUiState,
    audioFxState: AudioSettingsState,
    isLiked: Boolean,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylistClick: (Track) -> Unit,
    onPlayQueueItem: (Track) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onRefreshLyrics: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectEqPreset: (EqPreset) -> Unit,
    onEqBandChange: (Int, Int) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onLoudnessChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCollapse)

    val track = playbackState.currentTrack ?: return
    var activePanel by remember { mutableStateOf(PlayerPanel.COVER) }

    val artworkScale by animateFloatAsState(
        targetValue = if (playbackState.isPlaying) 1f else 0.92f,
        animationSpec = spring(),
        label = "artScale"
    )

    val gradientTop = if (track.region == "TR") Color(0xFF143A28) else Color(0xFF1E2942)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(gradientTop, BackgroundObsidian, BackgroundObsidian)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("full_player_sheet")
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onCollapse,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("full_player_collapse")
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Küçült",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "ŞİMDİ ÇALINIYOR",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Text(
                    text = playbackState.activeQualityLabel.ifBlank { track.sourceType.label },
                    style = MaterialTheme.typography.labelMedium,
                    color = SpotifyEmerald
                )
            }

            IconButton(
                onClick = { onAddToPlaylistClick(track) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = "Listeye ekle",
                    tint = Color.White
                )
            }
        }

        // Mode Switcher Pills: Cover | Synced Lyrics | Queue | EQ
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            item {
                FilterChip(
                    selected = activePanel == PlayerPanel.COVER,
                    onClick = { activePanel = PlayerPanel.COVER },
                    label = { Text("Kapak") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyEmerald,
                        selectedLabelColor = BackgroundObsidian,
                        containerColor = SurfaceElevated.copy(alpha = 0.7f),
                        labelColor = Color.White
                    ),
                    border = null,
                    shape = CircleShape
                )
            }
            item {
                FilterChip(
                    selected = activePanel == PlayerPanel.LYRICS,
                    onClick = {
                        activePanel = PlayerPanel.LYRICS
                        if (lyricsState.lyrics == null && !lyricsState.isLoading) {
                            onRefreshLyrics()
                        }
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Sözler") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyEmerald,
                        selectedLabelColor = BackgroundObsidian,
                        containerColor = SurfaceElevated.copy(alpha = 0.7f),
                        labelColor = Color.White
                    ),
                    border = null,
                    shape = CircleShape
                )
            }
            item {
                FilterChip(
                    selected = activePanel == PlayerPanel.QUEUE,
                    onClick = { activePanel = PlayerPanel.QUEUE },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Sıra (${playbackState.queue.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyEmerald,
                        selectedLabelColor = BackgroundObsidian,
                        containerColor = SurfaceElevated.copy(alpha = 0.7f),
                        labelColor = Color.White
                    ),
                    border = null,
                    shape = CircleShape
                )
            }
            item {
                FilterChip(
                    selected = activePanel == PlayerPanel.EQ,
                    onClick = { activePanel = PlayerPanel.EQ },
                    leadingIcon = {
                        Icon(Icons.Filled.Equalizer, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Ekolayzır") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyEmerald,
                        selectedLabelColor = BackgroundObsidian,
                        containerColor = SurfaceElevated.copy(alpha = 0.7f),
                        labelColor = Color.White
                    ),
                    border = null,
                    shape = CircleShape,
                    modifier = Modifier.testTag("full_player_eq_chip")
                )
            }
        }

        // Center Content Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            when (activePanel) {
                PlayerPanel.COVER -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .aspectRatio(1f)
                            .scale(artworkScale)
                            .clip(RoundedCornerShape(16.dp))
                            .background(SurfaceElevated),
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
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(84.dp)
                            )
                        }
                    }
                }

                PlayerPanel.LYRICS -> {
                    LyricsPanel(
                        lyricsState = lyricsState,
                        positionMs = playbackState.positionMs,
                        onSeekTo = onSeekTo
                    )
                }

                PlayerPanel.QUEUE -> {
                    QueuePanel(
                        queue = playbackState.queue,
                        currentIndex = playbackState.currentIndex,
                        onSelectTrack = onPlayQueueItem,
                        onRemoveItem = onRemoveQueueItem
                    )
                }

                PlayerPanel.EQ -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        EqualizerPanel(
                            audioState = audioFxState,
                            onToggleEq = onToggleEq,
                            onSelectPreset = onSelectEqPreset,
                            onBandChange = onEqBandChange,
                            onBassBoostChange = onBassBoostChange,
                            onLoudnessChange = onLoudnessChange
                        )
                    }
                }
            }
        }

        // Track Title + Artist + Heart
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleLike,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("full_player_like")
            ) {
                Icon(
                    imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = "Beğen",
                    tint = if (isLiked) SpotifyEmerald else Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        if (playbackState.activeQualityLabel.isNotBlank()) {
            val sbBadge = if (playbackState.sponsorSegmentsSkipped > 0) " • SponsorBlock Aktif" else ""
            Text(
                text = "${playbackState.activeQualityLabel}$sbBadge",
                style = MaterialTheme.typography.labelSmall,
                color = SpotifyEmerald,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        if (!playbackState.errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clickable(onClick = onTogglePlayPause)
                    .testTag("full_player_error_banner")
            ) {
                Text(
                    text = "${playbackState.errorMessage} (Tekrar denemek için dokun)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Seek Slider & Timestamps
        val duration = playbackState.durationMs.coerceAtLeast(1L)
        var draggingPosition by remember { mutableStateOf<Float?>(null) }
        val sliderValue = draggingPosition
            ?: (playbackState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

        Slider(
            value = sliderValue,
            onValueChange = { draggingPosition = it },
            onValueChangeFinished = {
                draggingPosition?.let { frac ->
                    onSeekTo((frac * duration).toLong())
                }
                draggingPosition = null
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = SpotifyEmerald,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTimeMs(
                    draggingPosition?.let { (it * duration).toLong() } ?: playbackState.positionMs
                ),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Text(
                text = formatTimeMs(playbackState.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Main Transport Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(
                onClick = onToggleShuffle,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = "Karıştır",
                    tint = if (playbackState.shuffleEnabled) SpotifyEmerald else TextSecondary
                )
            }

            IconButton(
                onClick = onSkipPrevious,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = "Önceki",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onTogglePlayPause)
                    .testTag("full_player_play_pause"),
                contentAlignment = Alignment.Center
            ) {
                if (playbackState.isBuffering) {
                    CircularProgressIndicator(
                        color = BackgroundObsidian,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (playbackState.isPlaying) "Duraklat" else "Oynat",
                        tint = BackgroundObsidian,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            IconButton(
                onClick = onSkipNext,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = "Sonraki",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }

            IconButton(
                onClick = onCycleRepeat,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                        Icons.Filled.RepeatOne
                    } else {
                        Icons.Filled.Repeat
                    },
                    contentDescription = "Tekrarla",
                    tint = if (playbackState.repeatMode != RepeatMode.OFF) SpotifyEmerald else TextSecondary
                )
            }
        }
    }
}

@Composable
private fun LyricsPanel(
    lyricsState: LyricsUiState,
    positionMs: Long,
    onSeekTo: (Long) -> Unit
) {
    Surface(
        color = EmeraldDeep.copy(alpha = 0.55f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        when {
            lyricsState.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SpotifyEmerald)
                }
            }
            lyricsState.lyrics == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Bu parça için senkronize şarkı sözü bulunamadı.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary
                    )
                }
            }
            lyricsState.lyrics.syncedLines.isNotEmpty() -> {
                val lines = lyricsState.lyrics.syncedLines
                val activeIdx = lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
                val listState = rememberLazyListState()

                LaunchedEffect(activeIdx) {
                    if (activeIdx in lines.indices) {
                        listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(lines) { idx, line ->
                        val isActive = idx == activeIdx
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            color = if (isActive) Color.White else Color.White.copy(alpha = 0.42f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSeekTo(line.timeMs) }
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                ) {
                    item {
                        Text(
                            text = lyricsState.lyrics.plainLyrics,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuePanel(
    queue: List<Track>,
    currentIndex: Int,
    onSelectTrack: (Track) -> Unit,
    onRemoveItem: (Int) -> Unit
) {
    Surface(
        color = SurfaceElevated.copy(alpha = 0.85f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(queue) { index, item ->
                val isCurrent = index == currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isCurrent) SpotifyEmerald.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { onSelectTrack(item) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isCurrent) SpotifyEmerald else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isCurrent) {
                        IconButton(onClick = { onRemoveItem(index) }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Sıradan çıkar",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
