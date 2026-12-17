package com.example

import com.example.data.local.PlaylistWithCountRow
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.provider.HearThisProvider
import com.example.data.provider.JioSaavnDecryptor
import com.example.data.provider.LrcParser
import com.example.data.provider.ProviderRegistry
import com.example.data.provider.RadioBrowserProvider
import com.example.data.provider.SoundCloudProvider
import com.example.data.remote.MultiSourceLyricsClient
import com.example.data.remote.NewPipeExtractorEngine
import com.example.data.remote.SearchSuggestionsClient
import com.example.data.remote.SponsorBlockClient
import com.example.data.remote.StreamProbe
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.StreamingProvider
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.Base64
import kotlin.concurrent.thread
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class MelodiProviderTest {

    @Test
    fun lrcParser_parsesSyncedTimestampsInOrder() {
        val raw = """
            [00:12.50] Yıllar geçse de üstünden
            [00:05.00] İlk satır
            [01:02.250] Üçüncü satır
        """.trimIndent()

        val result = LrcParser.parse("Test", "Sanatçı", raw, null)
        assertEquals(3, result.syncedLines.size)
        assertEquals(5_000L, result.syncedLines[0].timeMs)
        assertEquals("İlk satır", result.syncedLines[0].text)
        assertEquals(12_500L, result.syncedLines[1].timeMs)
        assertEquals(62_250L, result.syncedLines[2].timeMs)
    }

    @Test
    fun providerRegistry_resolvesMatchingStreamingProvider() = runTest {
        val fakeAudius = object : StreamingProvider {
            override val id = "audius"
            override val displayName = "Audius"
            override fun canResolve(track: Track) = track.sourceType == SourceType.ONLINE_AUDIUS
            override suspend fun resolveStream(track: Track) = ResolvedStream(
                url = "https://example.com/stream.mp3",
                qualityLabel = "MP3 320 kbps",
                format = "mp3",
                isPreviewOnly = false
            )
        }
        val registry = ProviderRegistry(emptyList(), listOf(fakeAudius))
        val track = Track(
            id = "audius_1",
            title = "Anatolian Synth",
            artist = "Istanbul Beats",
            sourceType = SourceType.ONLINE_AUDIUS,
            isFullStream = true
        )

        val resolved = registry.resolveStream(
            track = track,
            enabledProviderIds = setOf("audius")
        )
        assertNotNull(resolved)
        assertEquals("https://example.com/stream.mp3", resolved?.url)
        assertTrue(resolved?.isPreviewOnly == false)
    }

    @Test
    fun providerRegistry_neverFallsBackToPreviewWhenNoFullStreamAvailable() = runTest {
        val registry = ProviderRegistry(emptyList(), emptyList())
        val catalogTrack = Track(
            id = "deezer_123",
            title = "Gülpembe",
            artist = "Barış Manço",
            sourceType = SourceType.ONLINE_DEEZER,
            streamUrl = "https://cdnt-preview.dzcdn.net/30sec-preview.mp3",
            isFullStream = false
        )

        val resolved = registry.resolveStream(
            track = catalogTrack,
            enabledProviderIds = setOf("deezer", "piped")
        )
        assertEquals(null, resolved)
    }

    @Test
    fun jioSaavnDecryptor_decryptsMediaUrlAndUpgradesTo320Kbps() {
        val sampleUrl = "https://aac.saavncdn.com/123/abc_96.mp4"
        val keySpec = SecretKeySpec("38346591".toByteArray(Charsets.US_ASCII), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val encryptedBase64 = Base64.getEncoder().encodeToString(
            cipher.doFinal(sampleUrl.toByteArray(Charsets.UTF_8))
        )

        val decrypted320 = JioSaavnDecryptor.decryptMediaUrl(encryptedBase64, prefer320 = true)
        assertEquals("https://aac.saavncdn.com/123/abc_320.mp4", decrypted320)

        val decrypted160 = JioSaavnDecryptor.decryptMediaUrl(encryptedBase64, prefer320 = false)
        assertEquals("https://aac.saavncdn.com/123/abc_160.mp4", decrypted160)
    }

    @Test
    fun newPipeEngine_infersMatchingCdnUserAgentFromStreamUrl() {
        val vrUrl = "https://rr3---sn-4g5e6nsz.googlevideo.com/videoplayback?c=ANDROID_VR&mime=audio%2Fwebm"
        val iosUrl = "https://rr3---sn-4g5e6nsz.googlevideo.com/videoplayback?c=IOS&mime=audio%2Fmp4"
        val musicUrl = "https://rr3---sn-4g5e6nsz.googlevideo.com/videoplayback?c=ANDROID_MUSIC&mime=audio%2Fmp4"
        val webUrl = "https://rr3---sn-4g5e6nsz.googlevideo.com/videoplayback?c=WEB&mime=audio%2Fwebm"
        assertTrue(NewPipeExtractorEngine.inferUserAgentFromUrl(vrUrl)?.contains("vr.oculus") == true)
        assertTrue(NewPipeExtractorEngine.inferUserAgentFromUrl(iosUrl)?.contains("iPhone") == true)
        assertTrue(NewPipeExtractorEngine.inferUserAgentFromUrl(musicUrl)?.contains("music") == true)
        assertTrue(NewPipeExtractorEngine.inferUserAgentFromUrl(webUrl)?.contains("Mozilla/5.0") == true)
    }

    @Test
    fun sponsorBlockParser_extractsValidSkipSegmentsSortedByStartTime() {
        val json = """
            [
              {"segment": [180.5, 195.0], "category": "outro"},
              {"segment": [0.0, 14.25], "category": "intro"},
              {"segment": [50.0, 50.5], "category": "sponsor"}
            ]
        """.trimIndent()
        val segments = SponsorBlockClient.parseSkipSegments(json)
        assertEquals(2, segments.size)
        assertEquals("intro", segments[0].category)
        assertEquals(0L, segments[0].startMs)
        assertEquals(14_250L, segments[0].endMs)
        assertEquals("outro", segments[1].category)
    }

    @Test
    fun searchSuggestionsParser_extractsAutocompleteTerms() {
        val raw = """["tarkan",["tarkan kuzu kuzu","tarkan şımarık","tarkan dilli düdük"]]"""
        val suggestions = SearchSuggestionsClient.parseSuggestions(raw, limit = 5)
        assertEquals(3, suggestions.size)
        assertEquals("tarkan kuzu kuzu", suggestions[0])
    }

    @Test
    fun multiLyricsCleaner_stripsVideoTagsFromTitle() {
        assertEquals("Gülpembe", MultiSourceLyricsClient.cleanTrackTitle("Gülpembe (Official Audio)"))
        assertEquals("Kuzu Kuzu", MultiSourceLyricsClient.cleanTrackTitle("Kuzu Kuzu [Official Video]"))
    }

    @Test
    fun sourceType_badgesContainNoTamParcaLabel() {
        for (source in SourceType.entries) {
            val lower = source.badge.lowercase()
            assertFalse(lower.contains("tam parça"))
            assertFalse(lower.contains("tam akış"))
            assertFalse(lower.contains("tam albüm"))
        }
    }

    @Test
    fun streamProbe_accepts206AudioAndRejects403AndHtml() = runTest {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(start = true) {
            repeat(3) {
                server.accept().use { sock ->
                    val input = sock.getInputStream().bufferedReader()
                    val requestLine = input.readLine().orEmpty()
                    while (true) {
                        val line = input.readLine()
                        if (line.isNullOrEmpty()) break
                    }
                    val response = when {
                        requestLine.contains("/ok") ->
                            "HTTP/1.1 206 Partial Content\r\nContent-Type: audio/mp4\r\nContent-Length: 4\r\nConnection: close\r\n\r\nABCD"
                        requestLine.contains("/html") ->
                            "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: 6\r\nConnection: close\r\n\r\n<html>"
                        else ->
                            "HTTP/1.1 403 Forbidden\r\nContent-Type: text/plain\r\nContent-Length: 9\r\nConnection: close\r\n\r\nForbidden"
                    }
                    sock.getOutputStream().write(response.toByteArray(Charsets.US_ASCII))
                    sock.getOutputStream().flush()
                }
            }
        }

        try {
            val probe = StreamProbe(OkHttpClient())
            assertTrue(probe.isPlayable("http://127.0.0.1:$port/ok"))
            assertFalse(probe.isPlayable("http://127.0.0.1:$port/html"))
            assertFalse(probe.isPlayable("http://127.0.0.1:$port/forbidden"))
            // Failed URL should now be blacklisted without hitting server again
            assertTrue(probe.isBlacklisted("http://127.0.0.1:$port/forbidden"))
            assertFalse(probe.isPlayable("http://127.0.0.1:$port/forbidden"))
        } finally {
            worker.join(3000)
            server.close()
        }
    }

    @Test
    fun streamProbe_fallsBackToNonRangeGetOn416AndSupportsLiveRadio() = runTest {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(start = true) {
            repeat(3) {
                server.accept().use { sock ->
                    val input = sock.getInputStream().bufferedReader()
                    val requestLine = input.readLine().orEmpty()
                    var hasRange = false
                    while (true) {
                        val line = input.readLine()
                        if (line.isNullOrEmpty()) break
                        if (line.startsWith("Range:", ignoreCase = true)) hasRange = true
                    }
                    val response = when {
                        requestLine.contains("/norange") && hasRange ->
                            "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        requestLine.contains("/norange") || requestLine.contains("/live") ->
                            "HTTP/1.1 200 OK\r\nContent-Type: audio/mpeg\r\nContent-Length: 4\r\nConnection: close\r\n\r\nMP3!"
                        else ->
                            "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    }
                    sock.getOutputStream().write(response.toByteArray(Charsets.US_ASCII))
                    sock.getOutputStream().flush()
                }
            }
        }

        try {
            val probe = StreamProbe(OkHttpClient())
            assertTrue(probe.isPlayable("http://127.0.0.1:$port/norange"))
            assertTrue(probe.isLiveStreamPlayable("http://127.0.0.1:$port/live"))
        } finally {
            worker.join(3000)
            server.close()
        }
    }

    @Test
    fun newPipeEngine_usesRecordedClientUserAgentWhenPresent() {
        NewPipeExtractorEngine.recordClientUserAgent("ANDROID_CUSTOM", "CustomYouTubeAgent/9.9")
        val url = "https://rr1---sn-abc.googlevideo.com/videoplayback?c=ANDROID_CUSTOM&itag=140"
        assertEquals("CustomYouTubeAgent/9.9", NewPipeExtractorEngine.inferUserAgentFromUrl(url))
    }

    @Test
    fun roomEntityMapping_preservesTrackAndPlaylistFields() {
        val track = Track(
            id = "ytm_99",
            title = "Gülpembe",
            artist = "Barış Manço",
            album = "Sözüm Meclisten Dışarı",
            genre = "Anadolu Rock",
            region = "TR",
            durationMs = 295_000L,
            sourceType = SourceType.ONLINE_YTMUSIC,
            isFullStream = true
        )
        val entity = track.toEntity(isLiked = true, likedAt = 123456L, playCount = 3, lastPlayedAt = 223456L)
        assertTrue(entity.isLiked)
        assertEquals(123456L, entity.likedAt)
        assertEquals(track, entity.toDomain())

        val playlistRow = PlaylistWithCountRow(
            id = "pl_abc",
            name = "Yol Listesi",
            description = "Uzun yol klasikleri",
            coverUrl = null,
            isSmart = false,
            createdAt = 5000L,
            trackCount = 7
        )
        val domainPl = playlistRow.toDomain()
        assertEquals("Yol Listesi", domainPl.name)
        assertEquals("Uzun yol klasikleri", domainPl.description)
        assertEquals(7, domainPl.trackCount)
    }

    @Test
    fun hearThisProvider_parsesFullTracksAndFiltersSnippets() {
        val rawJson = """
            [
              {
                "id": "101",
                "title": "Anatolian Psychedelic Mix",
                "duration": "320",
                "genre": "Turkish Rock",
                "stream_url": "https://hearthis.at/track/101/stream",
                "artwork_url": "https://images.hearthis.at/101.jpg",
                "user": {"username": "DJ Anadolu"}
              },
              {
                "id": "102",
                "title": "Short Teaser",
                "duration": "30",
                "genre": "Pop",
                "stream_url": "https://hearthis.at/track/102/stream",
                "user": {"username": "Teaser"}
              }
            ]
        """.trimIndent()

        val provider = HearThisProvider(OkHttpClient())
        val tracks = provider.parseTracksJson(rawJson, region = "TR", limit = 10)
        assertEquals(1, tracks.size)
        assertEquals("ht_101", tracks[0].id)
        assertEquals("Anatolian Psychedelic Mix", tracks[0].title)
        assertEquals("DJ Anadolu", tracks[0].artist)
        assertEquals(320_000L, tracks[0].durationMs)
        assertEquals(SourceType.ONLINE_HEARTHIS, tracks[0].sourceType)
        assertTrue(tracks[0].isFullStream)
    }

    @Test
    fun streamProbe_acceptsHlsM3u8Manifests() = runTest {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(start = true) {
            server.accept().use { sock ->
                val input = sock.getInputStream().bufferedReader()
                while (true) {
                    val line = input.readLine()
                    if (line.isNullOrEmpty()) break
                }
                val body = "#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:6.0,\nseg0.ts\n"
                val response = "HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                sock.getOutputStream().write(response.toByteArray(Charsets.US_ASCII))
                sock.getOutputStream().flush()
            }
        }

        try {
            val probe = StreamProbe(OkHttpClient())
            assertTrue(probe.isLiveStreamPlayable("http://127.0.0.1:$port/playlist.m3u8"))
        } finally {
            worker.join(3000)
            server.close()
        }
    }

    @Test
    fun radioBrowserProvider_exposesMultiMirrorFailoverList() {
        assertTrue(RadioBrowserProvider.MIRRORS.size >= 3)
        assertTrue(RadioBrowserProvider.MIRRORS.first().startsWith("https://"))
    }

    @Test
    fun providerRegistry_matchesTrackTokensAccurately() {
        val registry = ProviderRegistry(emptyList(), emptyList())
        val target = Track(
            id = "dz_1",
            title = "Gülpembe (Remastered)",
            artist = "Barış Manço",
            sourceType = SourceType.ONLINE_DEEZER
        )
        val goodCandidate = Track(
            id = "ht_1",
            title = "Gülpembe",
            artist = "Barış Manço",
            sourceType = SourceType.ONLINE_HEARTHIS
        )
        val unrelatedCandidate = Track(
            id = "ht_2",
            title = "Unrelated Song",
            artist = "Other Artist",
            sourceType = SourceType.ONLINE_HEARTHIS
        )

        assertTrue(registry.matchesTrackTokens(goodCandidate, target))
        assertFalse(registry.matchesTrackTokens(unrelatedCandidate, target))
    }

    @Test
    fun providerRegistry_matchesTurkishDiacriticAndAsciiVariants() {
        val registry = ProviderRegistry(emptyList(), emptyList())
        val deezerTarget = Track(
            id = "dz_tr_1",
            title = "Senden Daha Güzel",
            artist = "Duman",
            sourceType = SourceType.ONLINE_DEEZER
        )
        val scAsciiCandidate = Track(
            id = "sc_1",
            title = "Duman - Senden Daha Guzel",
            artist = "TurkRock",
            sourceType = SourceType.ONLINE_SOUNDCLOUD,
            isFullStream = true
        )
        val izelTarget = Track(
            id = "dz_tr_2",
            title = "Işıklı Yol",
            artist = "İzel",
            sourceType = SourceType.ONLINE_DEEZER
        )
        val izelCandidate = Track(
            id = "sc_2",
            title = "Isikli Yol",
            artist = "Izel",
            sourceType = SourceType.ONLINE_SOUNDCLOUD,
            isFullStream = true
        )

        assertTrue(registry.matchesTrackTokens(scAsciiCandidate, deezerTarget))
        assertTrue(registry.matchesTrackTokens(izelCandidate, izelTarget))
    }

    @Test
    fun soundCloudProvider_filtersSnipAndEncryptedAndKeepsFullTracks() {
        val json = """
            {
              "collection": [
                {
                  "id": 1001,
                  "title": "Işıklı Yol",
                  "duration": 252128,
                  "full_duration": 252229,
                  "genre": "Pop",
                  "policy": "ALLOW",
                  "user": {"username": "İzel"},
                  "media": {
                    "transcodings": [
                      {
                        "url": "https://api-v2.soundcloud.com/media/1001/enc",
                        "preset": "abr_sq",
                        "format": {"protocol": "encrypted-hls", "mime_type": "application/vnd.apple.mpegurl"}
                      },
                      {
                        "url": "https://api-v2.soundcloud.com/media/1001/hls",
                        "preset": "aac_160k",
                        "format": {"protocol": "hls", "mime_type": "audio/mp4"}
                      },
                      {
                        "url": "https://api-v2.soundcloud.com/media/1001/prog",
                        "preset": "mp3_1_0",
                        "format": {"protocol": "progressive", "mime_type": "audio/mpeg"}
                      }
                    ]
                  }
                },
                {
                  "id": 1002,
                  "title": "Preview Only Snip",
                  "duration": 30000,
                  "full_duration": 210000,
                  "policy": "SNIP",
                  "user": {"username": "Artist"},
                  "media": {
                    "transcodings": [
                      {
                        "url": "https://api-v2.soundcloud.com/media/1002/prog",
                        "preset": "mp3_1_0",
                        "format": {"protocol": "progressive", "mime_type": "audio/mpeg"}
                      }
                    ]
                  }
                },
                {
                  "id": 1003,
                  "title": "Encrypted Only",
                  "duration": 200000,
                  "full_duration": 200000,
                  "policy": "ALLOW",
                  "user": {"username": "Artist"},
                  "media": {
                    "transcodings": [
                      {
                        "url": "https://api-v2.soundcloud.com/media/1003/enc",
                        "preset": "abr_sq",
                        "format": {"protocol": "encrypted-hls", "mime_type": "application/vnd.apple.mpegurl"}
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val provider = SoundCloudProvider(OkHttpClient())
        val tracks = provider.parseSearchTracksJson(json, region = "TR", limit = 10)
        assertEquals(1, tracks.size)
        assertEquals("sc_1001", tracks[0].id)
        assertEquals(SourceType.ONLINE_SOUNDCLOUD, tracks[0].sourceType)
        assertEquals("https://api-v2.soundcloud.com/media/1001/prog", tracks[0].streamUrl)
        assertTrue(tracks[0].isFullStream)
    }
}
