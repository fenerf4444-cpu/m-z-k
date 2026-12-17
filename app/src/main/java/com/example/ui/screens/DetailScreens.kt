package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.Track
import com.example.ui.components.TrackRow
import com.example.ui.theme.BackgroundObsidian
import com.example.ui.theme.SpotifyEmerald
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextSecondary

@Composable
fun TrackCollectionDetailScreen(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    coverUrl: String? = null,
    isLoading: Boolean = false,
    accentHex: Long = 0xFF1DB954,
    isLikedCollection: Boolean = false,
    isUserPlaylist: Boolean = false,
    playlistDescription: String = "",
    likedIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayPlaylist: ((Track, List<Track>) -> Unit)? = null,
    onToggleLike: (Track) -> Unit,
    onMoreTrackClick: (Track) -> Unit,
    onEditPlaylist: ((String, String) -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    onRemoveTrackFromPlaylist: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accentColor = Color(accentHex)
    var showEditDialog by remember { mutableStateOf(false) }

    if (showEditDialog && onEditPlaylist != null) {
        var editName by remember(title) { mutableStateOf(title) }
        var editDesc by remember(playlistDescription) { mutableStateOf(playlistDescription) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = SurfaceDark,
            title = { Text("Çalma Listesini Düzenle", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        placeholder = { Text("Liste adı") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_edit_playlist_name")
                    )
                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        placeholder = { Text("Açıklama (isteğe bağlı)") },
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_edit_playlist_desc")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editName.isNotBlank()) {
                            onEditPlaylist(editName.trim(), editDesc.trim())
                            showEditDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyEmerald)
                ) {
                    Text("Kaydet", color = BackgroundObsidian, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("İptal", color = TextSecondary)
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.42f),
                        BackgroundObsidian,
                        BackgroundObsidian
                    )
                )
            ),
        contentPadding = PaddingValues(bottom = 140.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("detail_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Geri",
                        tint = Color.White
                    )
                }

                if (isUserPlaylist) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (onEditPlaylist != null) {
                            IconButton(
                                onClick = { showEditDialog = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_edit_playlist_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Listeyi düzenle",
                                    tint = Color.White
                                )
                            }
                        }
                        if (onDeletePlaylist != null) {
                            IconButton(
                                onClick = onDeletePlaylist,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_delete_playlist_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Listeyi sil",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLikedCollection -> {
                            Image(
                                painter = painterResource(id = R.drawable.img_cover_liked_songs),
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        !coverUrl.isNullOrBlank() -> {
                            AsyncImage(
                                model = coverUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Filled.LibraryMusic,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(64.dp)
                            )
                        }
                    }
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                ) {
                    Button(
                        onClick = {
                            tracks.firstOrNull()?.let { (onPlayPlaylist ?: onPlayTrack)(it, tracks) }
                        },
                        enabled = tracks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyEmerald),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = BackgroundObsidian
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Çal", color = BackgroundObsidian, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            if (tracks.isNotEmpty()) {
                                val shuffled = tracks.shuffled()
                                (onPlayPlaylist ?: onPlayTrack)(shuffled.first(), shuffled)
                            }
                        },
                        enabled = tracks.isNotEmpty(),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = null,
                            tint = SpotifyEmerald
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Karıştır", color = Color.White)
                    }
                }
            }
        }

        if (isLoading) {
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
        } else if (tracks.isEmpty()) {
            item {
                Text(
                    text = if (isUserPlaylist) {
                        "Bu çalma listesi henüz boş. Şarkıların sağındaki üç noktaya dokunarak buraya şarkı ekleyebilirsin."
                    } else {
                        "Bu listede henüz şarkı yok."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                )
            }
        } else {
            items(tracks, key = { it.id }) { track ->
                TrackRow(
                    track = track,
                    isCurrentTrack = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    isLiked = track.id in likedIds,
                    onClick = { onPlayTrack(track, tracks) },
                    onToggleLike = { onToggleLike(track) },
                    onMoreClick = { onMoreTrackClick(track) },
                    onRemoveFromPlaylist = if (isUserPlaylist && onRemoveTrackFromPlaylist != null) {
                        { onRemoveTrackFromPlaylist(track) }
                    } else {
                        null
                    }
                )
            }
        }
    }
}
