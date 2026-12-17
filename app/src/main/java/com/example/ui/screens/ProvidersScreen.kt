package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.example.domain.model.AudioSettingsState
import com.example.domain.model.EqPreset
import com.example.domain.model.SubsonicTranscodeFormat
import com.example.player.MediaCacheManager
import com.example.ui.components.EqualizerPanel
import com.example.ui.theme.AnatolianAmber
import com.example.ui.theme.BackgroundObsidian
import com.example.ui.theme.SpotifyEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.ProvidersUiState

@Composable
fun ProvidersScreen(
    providersState: ProvidersUiState,
    audioFxState: AudioSettingsState,
    onToggleProvider: (String, Boolean) -> Unit,
    onToggleTurkishPriority: (Boolean) -> Unit,
    onToggleAutoLyrics: (Boolean) -> Unit,
    onTogglePreferFullLength: (Boolean) -> Unit,
    onToggleSkipSponsorBlock: (Boolean) -> Unit,
    onTestAndSyncSubsonic: (String, String, String, Int, SubsonicTranscodeFormat) -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectEqPreset: (EqPreset) -> Unit,
    onEqBandChange: (Int, Int) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onLoudnessChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var serverUrl by remember { mutableStateOf(providersState.subsonicConfig.serverUrl) }
    var username by remember { mutableStateOf(providersState.subsonicConfig.username) }
    var password by remember { mutableStateOf(providersState.subsonicConfig.password) }
    var maxBitRate by remember { mutableIntStateOf(providersState.subsonicConfig.maxBitRateKbps) }
    var transcodeFormat by remember { mutableStateOf(providersState.subsonicConfig.transcodeFormat) }
    var showDockerGuide by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var cacheSizeBytes by remember { mutableStateOf(MediaCacheManager.getCacheSizeBytes(context)) }

    LaunchedEffect(providersState.subsonicConfig) {
        if (serverUrl.isBlank() && providersState.subsonicConfig.serverUrl.isNotBlank()) {
            serverUrl = providersState.subsonicConfig.serverUrl
        }
        if (username.isBlank() && providersState.subsonicConfig.username.isNotBlank()) {
            username = providersState.subsonicConfig.username
        }
        if (password.isBlank() && providersState.subsonicConfig.password.isNotBlank()) {
            password = providersState.subsonicConfig.password
        }
        maxBitRate = providersState.subsonicConfig.maxBitRateKbps
        transcodeFormat = providersState.subsonicConfig.transcodeFormat
    }

    val bitrateOptions = listOf(
        0 to "Orijinal / FLAC",
        320 to "320 kbps",
        192 to "192 kbps",
        128 to "128 kbps"
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundObsidian)
            .testTag("providers_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Kaynaklar & Ses Motoru",
                style = MaterialTheme.typography.headlineLarge
            )
            Text(
                text = "Spotube, Nuclear, Navidrome ve Feishin mimarisiyle modüler veri ve yüksek kaliteli ses akışı.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            EqualizerPanel(
                audioState = audioFxState,
                onToggleEq = onToggleEq,
                onSelectPreset = onSelectEqPreset,
                onBandChange = onEqBandChange,
                onBassBoostChange = onBassBoostChange,
                onLoudnessChange = onLoudnessChange
            )
        }

        item {
            Text(
                text = "Aktif Müzik Sağlayıcıları",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.PlayCircle,
                title = "YouTube Music (InnerTube + NewPipeExtractor)",
                subtitle = "Cihaz içi çözümleme ile Türkçe ve dünya kataloğundan Opus/M4A ses akışı",
                checked = "ytmusic" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("ytmusic", it) },
                tag = "toggle_provider_ytmusic"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.PlayCircle,
                title = "SoundCloud (Türkçe & Dünya Listeleri)",
                subtitle = "Türkçe pop, rock, rap ve global listelerden tam süre MP3/AAC ses akışı",
                checked = "soundcloud" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("soundcloud", it) },
                tag = "toggle_provider_soundcloud"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.Album,
                title = "Deezer Katalog & Editoryal Listeler",
                subtitle = "Gerçek Türkçe & Dünya listeleri, albümler ve sanatçı katalogları",
                checked = "deezer" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("deezer", it) },
                tag = "toggle_provider_deezer"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.HighQuality,
                title = "JioSaavn (320 kbps AAC)",
                subtitle = "320 kbps M4A ses akışı ve şarkı sözü desteği",
                checked = "jiosaavn" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("jiosaavn", it) },
                tag = "toggle_provider_jiosaavn"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.HighQuality,
                title = "Piped & Invidious Yedek Akış Motoru",
                subtitle = "Çoklu sunucudan yüksek bit hızlı (Opus/M4A) yedek akış",
                checked = "piped" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("piped", it) },
                tag = "toggle_provider_piped"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.Extension,
                title = "Audius Open Stream (320 kbps)",
                subtitle = "Dinamik keşif ağıyla bağımsız sanatçılardan 320 kbps ses akışı",
                checked = "audius" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("audius", it) },
                tag = "toggle_provider_audius"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.GraphicEq,
                title = "HearThis.at Open Stream",
                subtitle = "Türkçe ve global DJ setleri, rock ve elektronik tam süre ses akışı",
                checked = "hearthis" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("hearthis", it) },
                tag = "toggle_provider_hearthis"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.LibraryMusic,
                title = "Archive.org Ses Arşivi",
                subtitle = "Türkçe halk, tasavvuf, klasik ve dünya müziklerinden MP3/FLAC kayıtlar",
                checked = "archive" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("archive", it) },
                tag = "toggle_provider_archive"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.GraphicEq,
                title = "iTunes TR & Global Katalog",
                subtitle = "Ek metadata ve hızlı sanatçı keşfi",
                checked = "itunes" in providersState.enabledProviders,
                onCheckedChange = { onToggleProvider("itunes", it) },
                tag = "toggle_provider_itunes"
            )
        }

        item {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CloudQueue,
                            contentDescription = null,
                            tint = AnatolianAmber
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "OpenSubsonic / Navidrome Sunucusu",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Albümler, listeler, scrobble ve transcoding bitrate kontrolü",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Sunucu Adresi (Örn: http://192.168.1.20:4533)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("subsonic_url_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Kullanıcı Adı") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("subsonic_user_input")
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Şifre") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("subsonic_pass_input")
                        )
                    }

                    Text(
                        text = "Transcoding Formatı (Navidrome)",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SubsonicTranscodeFormat.entries) { fmt ->
                            FilterChip(
                                selected = transcodeFormat == fmt,
                                onClick = { transcodeFormat = fmt },
                                label = { Text(fmt.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AnatolianAmber,
                                    selectedLabelColor = BackgroundObsidian,
                                    containerColor = BackgroundObsidian,
                                    labelColor = Color.White
                                ),
                                border = null,
                                shape = CircleShape
                            )
                        }
                    }

                    Text(
                        text = "Maksimum Bit Hızı",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(bitrateOptions) { (kbps, label) ->
                            FilterChip(
                                selected = maxBitRate == kbps,
                                onClick = { maxBitRate = kbps },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SpotifyEmerald,
                                    selectedLabelColor = BackgroundObsidian,
                                    containerColor = BackgroundObsidian,
                                    labelColor = Color.White
                                ),
                                border = null,
                                shape = CircleShape
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onTestAndSyncSubsonic(
                                serverUrl,
                                username,
                                password,
                                maxBitRate,
                                transcodeFormat
                            )
                        },
                        enabled = serverUrl.isNotBlank() && username.isNotBlank() && !providersState.isTestingSubsonic,
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyEmerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("subsonic_sync_btn")
                    ) {
                        if (providersState.isTestingSubsonic) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = BackgroundObsidian
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = "Bağlantıyı Test Et ve Senkronize Et",
                            color = BackgroundObsidian,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    providersState.subsonicStatus?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (msg.startsWith("Hata")) MaterialTheme.colorScheme.tertiary else SpotifyEmerald
                        )
                    }

                    // Expandable Navidrome Docker Compose Guide
                    Surface(
                        color = BackgroundObsidian.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDockerGuide = !showDockerGuide }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Code,
                                        contentDescription = null,
                                        tint = SpotifyEmerald,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Navidrome Docker Compose Hızlı Kurulum (4533)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(
                                    imageVector = if (showDockerGuide) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (showDockerGuide) "Daralt" else "Genişlet",
                                    tint = TextSecondary
                                )
                            }
                            AnimatedVisibility(visible = showDockerGuide) {
                                Column(
                                    modifier = Modifier.padding(top = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Kendi müzik arşivini (MP3, FLAC, Opus) ev sunucunda çalıştırıp telefonundan http://<SUNUCU_IP>:4533 ile bağlanabilirsin:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                    Surface(
                                        color = Color(0xFF0A0F0C),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = """
                                                services:
                                                  navidrome:
                                                    image: navidrome/navidrome:latest
                                                    container_name: navidrome
                                                    ports:
                                                      - "4533:4533"
                                                    restart: unless-stopped
                                                    environment:
                                                      ND_SCANSCHEDULE: 1h
                                                      ND_LOGLEVEL: info
                                                    volumes:
                                                      - ./navidrome-data:/data
                                                      - /muzik/klasorun:/music:ro
                                            """.trimIndent(),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace
                                            ),
                                            color = SpotifyEmerald,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                    Text(
                                        text = "docker compose up -d komutunun ardından tarayıcıdan ilk admin hesabını oluşturup yukarıya bilgilerini gir.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Çalma & Sözler Tercihleri",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.HighQuality,
                title = "Yüksek Kaliteli Hi-Fi Akışı",
                subtitle = "Navidrome, YouTube Music, Invidious/Piped, JioSaavn, Audius ve Archive.org öncelikli çalar",
                checked = providersState.preferFullLength,
                onCheckedChange = onTogglePreferFullLength,
                tag = "toggle_prefer_full_length"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.Storage,
                title = "Türkçe Müzik Odağı",
                subtitle = "Ana sayfada ve keşiflerde Türkçe listelere öncelik ver",
                checked = providersState.turkishPriority,
                onCheckedChange = onToggleTurkishPriority,
                tag = "toggle_turkish_priority"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.Lyrics,
                title = "Otomatik Çoklu Sözler (LRCLIB + Lyrics.ovh)",
                subtitle = "Şarkı başladığında zaman damgalı ve tam şarkı sözlerini otomatik getir",
                checked = providersState.autoFetchLyrics,
                onCheckedChange = onToggleAutoLyrics,
                tag = "toggle_auto_lyrics"
            )
        }

        item {
            ProviderToggleCard(
                icon = Icons.Filled.PlayCircle,
                title = "SponsorBlock Müzik Dışı Bölüm Atlama",
                subtitle = "YouTube müzik videolarındaki konuşma, intro ve sponsor kısımlarını otomatik atla",
                checked = providersState.skipSponsorBlock,
                onCheckedChange = onToggleSkipSponsorBlock,
                tag = "toggle_sponsorblock"
            )
        }

        item {
            val cacheMb = "%.1f MB".format(cacheSizeBytes / (1024f * 1024f))
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Cached,
                        contentDescription = null,
                        tint = SpotifyEmerald,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Çevrimdışı Ses Önbelleği (Media3)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Kullanılan: $cacheMb / 512 MB (Tekrar çalmalarda internet harcamaz)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            MediaCacheManager.clearCache(context)
                            cacheSizeBytes = MediaCacheManager.getCacheSizeBytes(context)
                        },
                        modifier = Modifier.testTag("clear_audio_cache_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Önbelleği temizle",
                            tint = AnatolianAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Temizle", color = AnatolianAmber)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SpotifyEmerald,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BackgroundObsidian,
                    checkedTrackColor = SpotifyEmerald
                ),
                modifier = Modifier.testTag(tag)
            )
        }
    }
}
