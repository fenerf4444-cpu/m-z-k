package com.example.player

import android.content.Context
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory

/**
 * Shared in-process ExoPlayer holder used by both PlayerController (UI/queue)
 * and MelodiPlaybackService (MediaSession/lockscreen/notification).
 * Eliminates MediaController Binder/IPC race conditions while keeping media session active.
 */
@OptIn(UnstableApi::class)
object MelodiPlayerHolder {

    @Volatile
    private var exoPlayer: ExoPlayer? = null
    private var appContext: Context? = null

    fun getOrCreate(context: Context): ExoPlayer {
        val existing = exoPlayer
        if (existing != null) return existing

        return synchronized(this) {
            exoPlayer ?: run {
                val ctx = context.applicationContext
                appContext = ctx

                val audioAttributes = AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build()

                val trackSelector = DefaultTrackSelector(ctx)

                val loadControl = DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 15_000,
                        /* maxBufferMs = */ 50_000,
                        /* bufferForPlaybackMs = */ 500,
                        /* bufferForPlaybackAfterRebufferMs = */ 1_000
                    )
                    .build()

                val extractorsFactory = DefaultExtractorsFactory()
                    .setConstantBitrateSeekingEnabled(true)

                // DefaultMediaSourceFactory automatically includes HlsMediaSource
                // when media3-exoplayer-hls is present on classpath.
                val mediaSourceFactory = DefaultMediaSourceFactory(
                    MediaCacheManager.buildCacheDataSourceFactory(ctx),
                    extractorsFactory
                )

                val player = ExoPlayer.Builder(ctx)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .setTrackSelector(trackSelector)
                    .setLoadControl(loadControl)
                    .setAudioAttributes(audioAttributes, false)
                    .setHandleAudioBecomingNoisy(true)
                    .build()

                player.volume = 1.0f
                requestAudioFocusBestEffort(ctx)
                AudioFxController.attachToSession(player.audioSessionId)
                player.addListener(object : Player.Listener {
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        AudioFxController.attachToSession(audioSessionId)
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) {
                            appContext?.let { requestAudioFocusBestEffort(it) }
                        }
                    }
                })

                exoPlayer = player
                player
            }
        }
    }

    @Suppress("DEPRECATION")
    fun requestAudioFocusBestEffort(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    fun release() {
        synchronized(this) {
            AudioFxController.releaseEffects()
            runCatching { exoPlayer?.release() }
            exoPlayer = null
        }
    }
}
