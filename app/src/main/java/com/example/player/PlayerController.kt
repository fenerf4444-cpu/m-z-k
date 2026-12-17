package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.remote.NetworkModule
import com.example.data.remote.SkipSegment
import com.example.data.repository.MusicRepository
import com.example.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatMode {
    OFF, ALL, ONE
}

data class PlaybackState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val activeQualityLabel: String = "",
    val isPreviewOnly: Boolean = false,
    val sponsorSegmentsSkipped: Int = 0,
    val errorMessage: String? = null
)

class PlayerController(
    private val context: Context,
    private val repository: MusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var progressJob: Job? = null
    private var resolveJob: Job? = null
    private var retriedTrackId: String? = null
    private var retryCountForTrack: Int = 0
    private var lastResolvedUrl: String? = null
    private var bufferingStartedAtMs: Long = 0L
    private var activeSkipSegments: List<SkipSegment> = emptyList()
    private var lastSkippedSegmentEndMs: Long = -1L
    private var autoSkipMode: Boolean = false
    private var consecutiveAutoSkips: Int = 0

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /**
     * Always talks to the live shared player. If the playback service was destroyed (e.g. the
     * app was swiped away while paused) the old ExoPlayer is released; holding on to it meant
     * every later tap silently did nothing until the app process was killed.
     */
    private fun ensurePlayer(): ExoPlayer {
        val live = MelodiPlayerHolder.getOrCreate(context.applicationContext)
        val previous = player
        if (previous !== live) {
            previous?.removeListener(playerListener)
            live.addListener(playerListener)
            player = live
        }
        return live
    }

    private fun ensurePlaybackServiceRunning() {
        if (MelodiPlaybackService.isRunning) return
        runCatching {
            context.applicationContext.startService(
                Intent(context.applicationContext, MelodiPlaybackService::class.java)
            )
        }
    }

    /** Called when the UI becomes visible: refresh state immediately. */
    fun connect() {
        val p = ensurePlayer()
        if (_state.value.currentTrack != null) ensurePlaybackServiceRunning()
        syncFromPlayer(p)
        startProgressLoop()
    }

    /**
     * Called when the UI goes to the background. Playback, queue auto-advance, stream
     * resolution and stall recovery must keep running, so nothing is torn down here
     * (the previous version removed the player listener and cancelled the pending stream
     * resolution, which stopped music in the background and broke "next track").
     */
    fun disconnect() = Unit

    fun playTrack(
        track: Track,
        queueContext: List<Track> = listOf(track),
        autoSkipUnavailable: Boolean = false
    ) {
        autoSkipMode = autoSkipUnavailable
        consecutiveAutoSkips = 0
        val normalizedQueue = if (queueContext.any { it.id == track.id }) queueContext else listOf(track) + queueContext
        val index = normalizedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _state.update {
            it.copy(
                queue = normalizedQueue,
                currentIndex = index,
                currentTrack = track,
                isBuffering = true,
                errorMessage = null
            )
        }
        loadAndPlayIndex(index)

        if (normalizedQueue.size <= 1) {
            scope.launch {
                val related = runCatching { repository.getRelatedTracks(track) }.getOrDefault(emptyList())
                if (related.isNotEmpty()) {
                    _state.update { current ->
                        if (current.currentTrack?.id == track.id && current.queue.size <= 1) {
                            current.copy(queue = current.queue + related)
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    fun addToQueue(track: Track) {
        _state.update { current ->
            if (current.queue.isEmpty()) {
                current.copy(queue = listOf(track))
            } else {
                current.copy(queue = current.queue + track)
            }
        }
        if (_state.value.currentTrack == null) {
            playTrack(track, _state.value.queue)
        }
    }

    fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices || index == current.currentIndex) return
        val updated = current.queue.toMutableList().apply { removeAt(index) }
        val newIndex = if (index < current.currentIndex) current.currentIndex - 1 else current.currentIndex
        _state.update { it.copy(queue = updated, currentIndex = newIndex) }
    }

    fun togglePlayPause() {
        val p = ensurePlayer()
        if (p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING)) {
            p.pause()
        } else {
            val current = _state.value.currentTrack
            if ((p.playbackState == Player.STATE_IDLE || p.currentMediaItem == null) && current != null) {
                loadAndPlayIndex(_state.value.currentIndex.coerceAtLeast(0))
            } else {
                p.volume = 1.0f
                p.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        ensurePlayer().seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        skipNextInternal(fromAutoAdvance = false)
    }

    private fun skipNextInternal(fromAutoAdvance: Boolean) {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val nextIndex = when {
            s.shuffleEnabled && s.queue.size > 1 -> {
                (s.queue.indices.filter { it != s.currentIndex }).random()
            }
            s.currentIndex + 1 < s.queue.size -> s.currentIndex + 1
            s.repeatMode == RepeatMode.ALL -> 0
            else -> return
        }
        if (!fromAutoAdvance) consecutiveAutoSkips = 0
        loadAndPlayIndex(nextIndex, isAutoAdvancing = fromAutoAdvance)
    }

    fun skipPrevious() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        if ((player?.currentPosition ?: 0L) > 3500L) {
            seekTo(0L)
            return
        }
        val prevIndex = if (s.currentIndex - 1 >= 0) s.currentIndex - 1 else s.queue.lastIndex
        loadAndPlayIndex(prevIndex)
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    /**
     * Only explicitly force MimeTypes.APPLICATION_M3U8 for HLS streams (e.g., radio URLs without .m3u8 extension).
     * Leave progressive formats null so ExoPlayer DefaultExtractorsFactory uses byte-level container sniffing
     * instead of failing when provider format labels differ from actual container bytes.
     */
    private fun resolveHlsMimeType(url: String, format: String): String? {
        return if (format.equals("hls", ignoreCase = true) || url.contains(".m3u8", ignoreCase = true)) {
            MimeTypes.APPLICATION_M3U8
        } else {
            null
        }
    }

    private fun loadAndPlayIndex(
        index: Int,
        resumePositionMs: Long = 0L,
        isRetry: Boolean = false,
        isAutoAdvancing: Boolean = false
    ) {
        val queue = _state.value.queue
        if (index !in queue.indices) return
        val track = queue[index]
        if (!isRetry) {
            retriedTrackId = track.id
            retryCountForTrack = 0
            lastResolvedUrl = null
            activeSkipSegments = emptyList()
            lastSkippedSegmentEndMs = -1L
        }
        bufferingStartedAtMs = 0L
        // Start the MediaSession service now, while the request comes from a visible UI.
        // Resolution can take many seconds; if the user backgrounds the app meanwhile,
        // Android 8+ would refuse a plain startService() issued after resolving.
        ensurePlaybackServiceRunning()

        resolveJob?.cancel()
        resolveJob = scope.launch {
            _state.update {
                it.copy(
                    currentTrack = track,
                    currentIndex = index,
                    isBuffering = true,
                    positionMs = resumePositionMs,
                    durationMs = track.durationMs,
                    sponsorSegmentsSkipped = if (isRetry) it.sponsorSegmentsSkipped else 0,
                    errorMessage = null
                )
            }

            val resolved = repository.resolveStream(track, isRetry = isRetry)
            if (!isActive) return@launch
            if (resolved == null) {
                if ((autoSkipMode || isAutoAdvancing) && tryAutoSkipUnavailable(index)) {
                    return@launch
                }
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = "Bu parça şu an bu ağdan çalınamıyor. Farklı bir liste veya kaynak deneyin."
                    )
                }
                return@launch
            }
            lastResolvedUrl = resolved.url

            val p = ensurePlayer()
            ensurePlaybackServiceRunning() // no-op if already started below

            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .apply {
                    track.coverUrl?.let { setArtworkUri(Uri.parse(it)) }
                }
                .build()

            val mediaItem = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(resolved.url)
                .apply {
                    resolveHlsMimeType(resolved.url, resolved.format)?.let { setMimeType(it) }
                }
                .setMediaMetadata(metadata)
                .build()

            _state.update {
                it.copy(
                    activeQualityLabel = resolved.qualityLabel,
                    isPreviewOnly = resolved.isPreviewOnly
                )
            }

            MediaCacheManager.registerStreamUserAgent(resolved.url, resolved.userAgent, resolved.referer)
            bufferingStartedAtMs = System.currentTimeMillis()
            p.volume = 1.0f
            p.setMediaItem(mediaItem)
            if (resumePositionMs > 0L) {
                p.seekTo(resumePositionMs)
            }
            p.prepare()
            p.play()
            startProgressLoop()
            repository.recordPlay(track)

            if (!isRetry) {
                scope.launch {
                    val segs = runCatching { repository.getSponsorBlockSegments(track) }.getOrDefault(emptyList())
                    if (_state.value.currentTrack?.id == track.id) {
                        activeSkipSegments = segs
                    }
                }
            }
        }
    }

    private fun triggerRecoveryRetry(reasonUrl: String?) {
        val s = _state.value
        val current = s.currentTrack ?: return
        val isSameTrack = retriedTrackId == current.id
        val attempts = if (isSameTrack) retryCountForTrack else 0
        if (attempts >= 2) {
            bufferingStartedAtMs = 0L
            if (autoSkipMode && tryAutoSkipUnavailable(s.currentIndex)) {
                return
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Ses akışı başlatılamadı. Farklı bir parça veya kaynak deneyin."
                )
            }
            return
        }

        reasonUrl?.let { failedUrl ->
            NetworkModule.streamProbe.markFailed(failedUrl)
            MediaCacheManager.removeUrlFromCache(context, failedUrl)
        }
        retriedTrackId = current.id
        retryCountForTrack = attempts + 1
        repository.invalidateStreamCache(current.id)
        loadAndPlayIndex(
            index = s.currentIndex.coerceAtLeast(0),
            resumePositionMs = s.positionMs,
            isRetry = true
        )
    }

    private fun tryAutoSkipUnavailable(failedIndex: Int): Boolean {
        val s = _state.value
        if (s.queue.size <= 1 || consecutiveAutoSkips >= 3) return false
        val nextIdx = if (failedIndex + 1 < s.queue.size) {
            failedIndex + 1
        } else if (s.repeatMode == RepeatMode.ALL) {
            0
        } else {
            return false
        }
        consecutiveAutoSkips += 1
        loadAndPlayIndex(nextIdx, isAutoAdvancing = true)
        return true
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                bufferingStartedAtMs = 0L
                consecutiveAutoSkips = 0
            }
            _state.update {
                it.copy(
                    isPlaying = isPlaying,
                    isBuffering = if (isPlaying) false else it.isBuffering
                )
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) {
                bufferingStartedAtMs = 0L
                _state.update { it.copy(isBuffering = false) }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    if (bufferingStartedAtMs == 0L && p?.playWhenReady == true) {
                        bufferingStartedAtMs = System.currentTimeMillis()
                    }
                    _state.update { it.copy(isBuffering = true) }
                }
                Player.STATE_READY -> {
                    val dur = p?.duration?.takeIf { it > 0 } ?: _state.value.durationMs
                    val playing = p?.isPlaying == true
                    if (playing) bufferingStartedAtMs = 0L
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = playing,
                            durationMs = dur
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    bufferingStartedAtMs = 0L
                    val s = _state.value
                    when (s.repeatMode) {
                        RepeatMode.ONE -> {
                            p?.seekTo(0L)
                            p?.play()
                        }
                        else -> skipNextInternal(fromAutoAdvance = true)
                    }
                }
                Player.STATE_IDLE -> {
                    bufferingStartedAtMs = 0L
                    _state.update { it.copy(isPlaying = false) }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val s = _state.value
            val current = s.currentTrack
            val isSameTrack = current != null && retriedTrackId == current.id
            val attempts = if (isSameTrack) retryCountForTrack else 0
            val isRecoverable = current != null &&
                attempts < 2 &&
                (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)

            if (isRecoverable) {
                triggerRecoveryRetry(lastResolvedUrl)
                return
            }

            bufferingStartedAtMs = 0L
            if (autoSkipMode && tryAutoSkipUnavailable(s.currentIndex)) {
                return
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Ses akışına bağlanılamadı (${error.errorCodeName}). Farklı bir parça deneyin."
                )
            }
        }
    }

    private fun syncFromPlayer(p: ExoPlayer) {
        val dur = p.duration.takeIf { it > 0 } ?: _state.value.durationMs
        _state.update {
            it.copy(
                isPlaying = p.isPlaying,
                isBuffering = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady,
                positionMs = p.currentPosition.coerceAtLeast(0L),
                durationMs = dur
            )
        }
    }

    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val p = player?.takeIf { it === MelodiPlayerHolder.currentOrNull() }
                if (p != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0 } ?: _state.value.durationMs
                    val isStuckAtStart = p.playWhenReady &&
                        p.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                        pos == 0L &&
                        (p.playbackState == Player.STATE_BUFFERING ||
                            (p.playbackState == Player.STATE_READY && !p.isPlaying))

                    if (isStuckAtStart && bufferingStartedAtMs > 0L &&
                        System.currentTimeMillis() - bufferingStartedAtMs > 15_000L
                    ) {
                        triggerRecoveryRetry(lastResolvedUrl)
                    } else if (p.isPlaying) {
                        bufferingStartedAtMs = 0L
                        val hitSeg = activeSkipSegments.firstOrNull { seg ->
                            pos in seg.startMs until (seg.endMs - 800L) && lastSkippedSegmentEndMs != seg.endMs
                        }
                        if (hitSeg != null) {
                            lastSkippedSegmentEndMs = hitSeg.endMs
                            p.seekTo(hitSeg.endMs)
                            _state.update {
                                it.copy(
                                    isPlaying = true,
                                    isBuffering = false,
                                    positionMs = hitSeg.endMs,
                                    durationMs = dur,
                                    sponsorSegmentsSkipped = it.sponsorSegmentsSkipped + 1
                                )
                            }
                        } else {
                            _state.update {
                                it.copy(
                                    isPlaying = true,
                                    isBuffering = false,
                                    positionMs = pos,
                                    durationMs = dur
                                )
                            }
                        }
                    } else {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                isBuffering = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady,
                                positionMs = pos,
                                durationMs = dur
                            )
                        }
                    }
                }
                // Fast ticks while something is happening, slow ticks when idle to save battery.
                val busy = p != null && (p.isPlaying || p.playbackState == Player.STATE_BUFFERING)
                delay(if (busy) 250L else 1_000L)
            }
        }
    }
}
