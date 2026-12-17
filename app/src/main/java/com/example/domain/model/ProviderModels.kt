package com.example.domain.model

data class ResolvedStream(
    val url: String,
    val qualityLabel: String,
    val format: String,
    val isPreviewOnly: Boolean = false,
    val userAgent: String? = null,
    val referer: String? = null
)

enum class SubsonicTranscodeFormat(val apiValue: String, val label: String) {
    RAW("raw", "Orijinal (FLAC/MP3)"),
    OPUS("opus", "Opus (Düşük Veri)"),
    MP3("mp3", "MP3 (Evrensel)")
}

data class SubsonicConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val enabled: Boolean = false,
    val maxBitRateKbps: Int = 0, // 0 = Original/Lossless, 320 / 192 / 128
    val transcodeFormat: SubsonicTranscodeFormat = SubsonicTranscodeFormat.RAW
) {
    val isValid: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
}

enum class EqPreset(val displayName: String, val bandLevelsMb: List<Int>) {
    HIFI_WARM("Hi-Fi Stüdyo", listOf(250, 120, 0, 180, 280)),
    BASS_BOOST("Derin Bas", listOf(550, 320, 50, 0, 100)),
    TURKISH_POP("Türkçe Pop", listOf(180, 100, 220, 160, 240)),
    ROCK_ANADOLU("Anadolu Rock", listOf(320, 140, -60, 260, 350)),
    ACOUSTIC("Akustik & Vokal", listOf(80, 160, 320, 220, 120)),
    FLAT("Düz (Flat)", listOf(0, 0, 0, 0, 0))
}

data class AudioSettingsState(
    val eqEnabled: Boolean = true,
    val activePreset: EqPreset = EqPreset.HIFI_WARM,
    val bandLevelsMb: List<Int> = EqPreset.HIFI_WARM.bandLevelsMb,
    val bandFrequenciesHz: List<Int> = listOf(60, 230, 910, 3600, 14000),
    val bassBoostStrength: Int = 350,
    val loudnessGainMb: Int = 250,
    val preferFullLengthAudio: Boolean = true
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
