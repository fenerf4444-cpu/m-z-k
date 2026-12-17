package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.Playlist
import com.example.domain.model.Track
import com.example.ui.components.TrackRow
import com.example.ui.theme.AnatolianAmber
import com.example.ui.theme.BackgroundObsidian
import com.example.ui.theme.SpotifyEmerald
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.LibraryUiState

enum class LibraryTab(val label: String) {
    PLAYLISTS("Listeler"),
    LIKED("Favorilerim"),
    LOCAL("Yerel Dosyalar"),
    STATS("İstatistikler")
}

@Composable
fun LibraryScreen(
    libraryState: LibraryUiState,
    currentTrackId: String?,
    isPlaying: Boolean,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onMoreTrackClick: (Track) -> Unit,
    onOpenLikedPlaylist: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onEditPlaylist: (String, String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onScanLocalFolder: (Uri) -> Unit,
    onScanLocalFiles: (List<Uri>) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(LibraryTab.PLAYLISTS) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<Playlist?>(null) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) onScanLocalFolder(uri)
    }

    val filesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onScanLocalFiles(uris)
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = SurfaceDark,
            title = { Text("Yeni Çalma Listesi", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = { Text("Liste adını yazın…") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_playlist_name_input")
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        placeholder = { Text("Açıklama (isteğe bağlı)") },
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_playlist_desc_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreatePlaylist(name.trim(), description.trim())
                            showCreateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyEmerald),
                    modifier = Modifier.testTag("dialog_create_playlist_confirm")
                ) {
                    Text("Oluştur", color = BackgroundObsidian, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("İptal", color = TextSecondary)
                }
            }
        )
    }

    editingPlaylist?.let { pl ->
        var editName by remember(pl.id) { mutableStateOf(pl.name) }
        var editDesc by remember(pl.id) { mutableStateOf(pl.description) }
        AlertDialog(
            onDismissRequest = { editingPlaylist = null },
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
                            .testTag("dialog_edit_playlist_name_input")
                    )
                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        placeholder = { Text("Açıklama (isteğe bağlı)") },
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_edit_playlist_desc_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editName.isNotBlank()) {
                            onEditPlaylist(pl.id, editName.trim(), editDesc.trim())
                            editingPlaylist = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyEmerald),
                    modifier = Modifier.testTag("dialog_edit_playlist_confirm")
                ) {
                    Text("Kaydet", color = BackgroundObsidian, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingPlaylist = null }) {
                    Text("İptal", color = TextSecondary)
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundObsidian)
            .testTag("library_screen"),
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
                    text = "Kitaplığın",
                    style = MaterialTheme.typography.headlineLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("scan_folder_icon_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = "Klasör Tara",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("create_playlist_icon_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Yeni Çalma Listesi",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                items(LibraryTab.entries) { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SpotifyEmerald,
                            selectedLabelColor = BackgroundObsidian,
                            containerColor = SurfaceElevated,
                            labelColor = MaterialTheme.colorScheme.onBackground
                        ),
                        border = null,
                        shape = CircleShape
                    )
                }
            }
        }

        when (activeTab) {
            LibraryTab.PLAYLISTS -> {
                item {
                    // Pinned Liked Songs Card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenLikedPlaylist)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("liked_songs_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_cover_liked_songs),
                            contentDescription = "Favorilerim",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Favorilerim",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Sabit • ${libraryState.likedTracks.size} şarkı",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }
                }

                items(libraryState.playlists, key = { it.id }) { playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPlaylist(playlist) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("playlist_row_${playlist.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LibraryMusic,
                                contentDescription = null,
                                tint = SpotifyEmerald,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val descPrefix = playlist.description.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
                            Text(
                                text = "${descPrefix}${playlist.trackCount} şarkı",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        IconButton(
                            onClick = { editingPlaylist = playlist },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("edit_playlist_${playlist.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Listeyi düzenle",
                                tint = TextSecondary
                            )
                        }
                        IconButton(
                            onClick = { onDeletePlaylist(playlist.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("delete_playlist_${playlist.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Listeyi sil",
                                tint = TextSecondary
                            )
                        }
                    }
                }
            }

            LibraryTab.LIKED -> {
                if (libraryState.likedTracks.isEmpty()) {
                    item {
                        EmptyLibraryNotice(
                            title = "Henüz beğendiğin bir şarkı yok",
                            subtitle = "Şarkıların yanındaki kalp simgesine dokunarak koleksiyonunu oluştur."
                        )
                    }
                } else {
                    items(libraryState.likedTracks, key = { it.id }) { track ->
                        TrackRow(
                            track = track,
                            isCurrentTrack = track.id == currentTrackId,
                            isPlaying = isPlaying,
                            isLiked = true,
                            onClick = { onPlayTrack(track, libraryState.likedTracks) },
                            onToggleLike = { onToggleLike(track) },
                            onMoreClick = { onMoreTrackClick(track) }
                        )
                    }
                }
            }

            LibraryTab.LOCAL -> {
                item {
                    Surface(
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Cihaz Kütüphanesi (SAF)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "MP3, FLAC, M4A ve OGG müzik dosyalarınızı klasör seçerek güvenle tarayın.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { folderPicker.launch(null) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyEmerald),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FolderOpen,
                                        contentDescription = null,
                                        tint = BackgroundObsidian,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Klasör Tara", color = BackgroundObsidian, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { filesPicker.launch(arrayOf("audio/*")) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AudioFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Dosya Seç")
                                }
                            }
                        }
                    }
                }

                if (libraryState.localTracks.isEmpty()) {
                    item {
                        EmptyLibraryNotice(
                            title = "Yerel parça bulunamadı",
                            subtitle = "Yukarıdaki Klasör Tara butonuna basarak cihazındaki müzikleri ekle."
                        )
                    }
                } else {
                    items(libraryState.localTracks, key = { it.id }) { track ->
                        TrackRow(
                            track = track,
                            isCurrentTrack = track.id == currentTrackId,
                            isPlaying = isPlaying,
                            isLiked = track.id in libraryState.likedIds,
                            onClick = { onPlayTrack(track, libraryState.localTracks) },
                            onToggleLike = { onToggleLike(track) },
                            onMoreClick = { onMoreTrackClick(track) }
                        )
                    }
                }
            }

            LibraryTab.STATS -> {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StatTile(
                            label = "Toplam Çalma",
                            value = libraryState.totalPlayCount.toString(),
                            accent = SpotifyEmerald,
                            modifier = Modifier.weight(1f)
                        )
                        StatTile(
                            label = "Yerel + Sunucu",
                            value = (libraryState.localTracks.size + libraryState.subsonicTracks.size).toString(),
                            accent = AnatolianAmber,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (libraryState.topPlayed.isNotEmpty()) {
                    item {
                        Text(
                            text = "En Çok Dinlediklerin",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    items(libraryState.topPlayed, key = { it.id }) { track ->
                        TrackRow(
                            track = track,
                            isCurrentTrack = track.id == currentTrackId,
                            isPlaying = isPlaying,
                            isLiked = track.id in libraryState.likedIds,
                            onClick = { onPlayTrack(track, libraryState.topPlayed) },
                            onToggleLike = { onToggleLike(track) },
                            onMoreClick = { onMoreTrackClick(track) }
                        )
                    }
                } else {
                    item {
                        EmptyLibraryNotice(
                            title = "Henüz dinleme verisi yok",
                            subtitle = "Şarkı dinledikçe Koel tarzı kişisel istatistiklerin burada birikecek."
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.BarChart,
                contentDescription = null,
                tint = accent
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun EmptyLibraryNotice(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.LibraryMusic,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(40.dp)
        )
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
    }
}
