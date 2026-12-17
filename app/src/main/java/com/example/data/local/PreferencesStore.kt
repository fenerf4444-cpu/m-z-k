package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.SubsonicConfig
import com.example.domain.model.SubsonicTranscodeFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.melodiDataStore by preferencesDataStore(name = "melodi_prefs")

class PreferencesStore(private val context: Context) {
    private object Keys {
        val ENABLED_PROVIDERS = stringSetPreferencesKey("enabled_providers")
        val SUBSONIC_URL = stringPreferencesKey("subsonic_url")
        val SUBSONIC_USER = stringPreferencesKey("subsonic_user")
        val SUBSONIC_PASS = stringPreferencesKey("subsonic_pass")
        val SUBSONIC_ENABLED = booleanPreferencesKey("subsonic_enabled")
        val SUBSONIC_MAX_BITRATE = intPreferencesKey("subsonic_max_bitrate")
        val SUBSONIC_FORMAT = stringPreferencesKey("subsonic_format")
        val TURKISH_PRIORITY = booleanPreferencesKey("turkish_priority")
        val AUTO_FETCH_LYRICS = booleanPreferencesKey("auto_fetch_lyrics")
        val PREFER_FULL_LENGTH = booleanPreferencesKey("prefer_full_length")
        val SKIP_SPONSORBLOCK = booleanPreferencesKey("skip_sponsorblock")
        val PROVIDERS_SCHEMA_VERSION = intPreferencesKey("providers_schema_version")
    }

    private val currentProvidersSchema = 4

    private val defaultProviders = setOf(
        "deezer", "itunes", "ytmusic", "jiosaavn", "audius", "hearthis", "soundcloud", "piped", "archive"
    )

    val enabledProvidersFlow: Flow<Set<String>> = context.melodiDataStore.data.map { prefs ->
        val stored = prefs[Keys.ENABLED_PROVIDERS] ?: defaultProviders
        val schema = prefs[Keys.PROVIDERS_SCHEMA_VERSION] ?: 1
        if (schema < currentProvidersSchema) {
            stored + setOf("ytmusic", "jiosaavn", "archive", "hearthis", "soundcloud")
        } else {
            stored
        }
    }

    val subsonicConfigFlow: Flow<SubsonicConfig> = context.melodiDataStore.data.map { prefs ->
        val fmtName = prefs[Keys.SUBSONIC_FORMAT] ?: SubsonicTranscodeFormat.RAW.name
        val fmt = runCatching { SubsonicTranscodeFormat.valueOf(fmtName) }
            .getOrDefault(SubsonicTranscodeFormat.RAW)
        SubsonicConfig(
            serverUrl = prefs[Keys.SUBSONIC_URL] ?: "",
            username = prefs[Keys.SUBSONIC_USER] ?: "",
            password = prefs[Keys.SUBSONIC_PASS] ?: "",
            enabled = prefs[Keys.SUBSONIC_ENABLED] ?: false,
            maxBitRateKbps = prefs[Keys.SUBSONIC_MAX_BITRATE] ?: 0,
            transcodeFormat = fmt
        )
    }

    val turkishPriorityFlow: Flow<Boolean> = context.melodiDataStore.data.map { prefs ->
        prefs[Keys.TURKISH_PRIORITY] ?: true
    }

    val autoFetchLyricsFlow: Flow<Boolean> = context.melodiDataStore.data.map { prefs ->
        prefs[Keys.AUTO_FETCH_LYRICS] ?: true
    }

    val preferFullLengthFlow: Flow<Boolean> = context.melodiDataStore.data.map { prefs ->
        prefs[Keys.PREFER_FULL_LENGTH] ?: true
    }

    val skipSponsorBlockFlow: Flow<Boolean> = context.melodiDataStore.data.map { prefs ->
        prefs[Keys.SKIP_SPONSORBLOCK] ?: true
    }

    suspend fun toggleProvider(providerId: String, enabled: Boolean) {
        context.melodiDataStore.edit { prefs ->
            val current = (prefs[Keys.ENABLED_PROVIDERS] ?: defaultProviders).toMutableSet()
            if ((prefs[Keys.PROVIDERS_SCHEMA_VERSION] ?: 1) < currentProvidersSchema) {
                current.addAll(setOf("ytmusic", "jiosaavn", "archive", "hearthis", "soundcloud"))
                prefs[Keys.PROVIDERS_SCHEMA_VERSION] = currentProvidersSchema
            }
            if (enabled) current.add(providerId) else current.remove(providerId)
            if (current.isEmpty()) current.add("audius")
            prefs[Keys.ENABLED_PROVIDERS] = current
        }
    }

    suspend fun saveSubsonicConfig(config: SubsonicConfig) {
        context.melodiDataStore.edit { prefs ->
            prefs[Keys.SUBSONIC_URL] = config.serverUrl.trim()
            prefs[Keys.SUBSONIC_USER] = config.username.trim()
            prefs[Keys.SUBSONIC_PASS] = config.password
            prefs[Keys.SUBSONIC_ENABLED] = config.enabled
            prefs[Keys.SUBSONIC_MAX_BITRATE] = config.maxBitRateKbps
            prefs[Keys.SUBSONIC_FORMAT] = config.transcodeFormat.name
            val providers = (prefs[Keys.ENABLED_PROVIDERS] ?: defaultProviders).toMutableSet()
            if (config.enabled && config.isValid) providers.add("subsonic")
            else providers.remove("subsonic")
            prefs[Keys.ENABLED_PROVIDERS] = providers
        }
    }

    suspend fun setTurkishPriority(enabled: Boolean) {
        context.melodiDataStore.edit { it[Keys.TURKISH_PRIORITY] = enabled }
    }

    suspend fun setAutoFetchLyrics(enabled: Boolean) {
        context.melodiDataStore.edit { it[Keys.AUTO_FETCH_LYRICS] = enabled }
    }

    suspend fun setPreferFullLength(enabled: Boolean) {
        context.melodiDataStore.edit { it[Keys.PREFER_FULL_LENGTH] = enabled }
    }

    suspend fun setSkipSponsorBlock(enabled: Boolean) {
        context.melodiDataStore.edit { it[Keys.SKIP_SPONSORBLOCK] = enabled }
    }
}
