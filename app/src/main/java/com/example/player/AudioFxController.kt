package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import com.example.domain.model.AudioSettingsState
import com.example.domain.model.EqPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Manages Android AudioEffect DSP (5-band Equalizer, BassBoost, LoudnessEnhancer)
 * lazily only when EQ is actually enabled, avoiding audio HAL interference when disabled.
 * Compatible with Android 6.0 (API 23+).
 */
object AudioFxController {

    private val _state = MutableStateFlow(AudioSettingsState())
    val state: StateFlow<AudioSettingsState> = _state.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var pendingSessionId: Int = 0
    private var attachedSessionId: Int = 0

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        pendingSessionId = audioSessionId
        if (_state.value.eqEnabled && attachedSessionId != audioSessionId) {
            createEffectsForSession(audioSessionId)
            applyCurrentState()
        }
    }

    private fun createEffectsForSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        releaseNativeHandles()
        attachedSessionId = audioSessionId

        runCatching {
            val eq = Equalizer(0, audioSessionId)
            val bands = eq.numberOfBands.toInt().coerceIn(1, 5)
            val freqs = (0 until bands).map { idx ->
                (eq.getCenterFreq(idx.toShort()) / 1000).coerceAtLeast(30)
            }
            equalizer = eq
            _state.update { it.copy(bandFrequenciesHz = freqs) }
        }

        runCatching {
            bassBoost = BassBoost(0, audioSessionId)
        }

        runCatching {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId)
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        _state.update { it.copy(eqEnabled = enabled) }
        if (enabled) {
            if (pendingSessionId > 0 && attachedSessionId != pendingSessionId) {
                createEffectsForSession(pendingSessionId)
            }
            applyCurrentState()
        } else {
            releaseNativeHandles()
        }
    }

    fun applyPreset(preset: EqPreset) {
        _state.update {
            it.copy(
                eqEnabled = true,
                activePreset = preset,
                bandLevelsMb = preset.bandLevelsMb
            )
        }
        if (pendingSessionId > 0 && attachedSessionId != pendingSessionId) {
            createEffectsForSession(pendingSessionId)
        }
        applyCurrentState()
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        _state.update { current ->
            val mutable = current.bandLevelsMb.toMutableList()
            if (bandIndex in mutable.indices) {
                mutable[bandIndex] = levelMb.coerceIn(-1200, 1200)
            }
            current.copy(
                eqEnabled = true,
                bandLevelsMb = mutable
            )
        }
        if (pendingSessionId > 0 && attachedSessionId != pendingSessionId) {
            createEffectsForSession(pendingSessionId)
        }
        applyCurrentState()
    }

    fun setBassBoost(strength: Int) {
        _state.update { it.copy(bassBoostStrength = strength.coerceIn(0, 1000)) }
        if (_state.value.eqEnabled) {
            applyCurrentState()
        }
    }

    fun setLoudnessGain(gainMb: Int) {
        _state.update { it.copy(loudnessGainMb = gainMb.coerceIn(0, 1500)) }
        if (_state.value.eqEnabled) {
            applyCurrentState()
        }
    }

    private fun applyCurrentState() {
        val s = _state.value
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = s.eqEnabled
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                val numBands = eq.numberOfBands.toInt()
                for (i in 0 until numBands) {
                    val desired = s.bandLevelsMb.getOrElse(i) { 0 }.coerceIn(minLevel, maxLevel)
                    eq.setBandLevel(i.toShort(), desired.toShort())
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = s.eqEnabled && s.bassBoostStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(s.bassBoostStrength.toShort())
                }
            }
        }
        runCatching {
            loudnessEnhancer?.let { le ->
                le.enabled = s.eqEnabled && s.loudnessGainMb > 0
                le.setTargetGain(s.loudnessGainMb)
            }
        }
    }

    private fun releaseNativeHandles() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        attachedSessionId = 0
    }

    fun releaseEffects() {
        releaseNativeHandles()
        pendingSessionId = 0
    }
}
