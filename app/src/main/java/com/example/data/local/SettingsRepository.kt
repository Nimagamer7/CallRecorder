package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppThemeMode
import com.example.data.model.AudioInputSource
import com.example.data.model.AudioQualityPreset
import com.example.data.model.RecordingSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sedayar_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AUTO_RECORD = booleanPreferencesKey("auto_record_enabled")
        val MONITOR_SIM = booleanPreferencesKey("monitor_sim_calls")
        val MONITOR_VOIP = booleanPreferencesKey("monitor_voip_calls")
        val QUALITY_PRESET = stringPreferencesKey("quality_preset")
        val INPUT_SOURCE = stringPreferencesKey("input_source")
        val NOISE_SUPPRESSION = booleanPreferencesKey("noise_suppression")
        val ECHO_CANCELLATION = booleanPreferencesKey("echo_cancellation")
        val AUTO_GAIN_CONTROL = booleanPreferencesKey("auto_gain_control")
        val SHOW_SPEAKER_TIP = booleanPreferencesKey("show_speaker_tip")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val settingsFlow: Flow<RecordingSettings> = context.settingsDataStore.data.map { prefs ->
        RecordingSettings(
            autoRecordEnabled = prefs[Keys.AUTO_RECORD] ?: false,
            monitorSimCalls = prefs[Keys.MONITOR_SIM] ?: true,
            monitorVoipCalls = prefs[Keys.MONITOR_VOIP] ?: true,
            qualityPreset = AudioQualityPreset.fromKey(prefs[Keys.QUALITY_PRESET] ?: AudioQualityPreset.ULTRA_CLEAR.key),
            inputSource = AudioInputSource.fromKey(prefs[Keys.INPUT_SOURCE] ?: AudioInputSource.VOICE_COMMUNICATION.key),
            noiseSuppression = prefs[Keys.NOISE_SUPPRESSION] ?: true,
            echoCancellation = prefs[Keys.ECHO_CANCELLATION] ?: true,
            autoGainControl = prefs[Keys.AUTO_GAIN_CONTROL] ?: true,
            showSpeakerTip = prefs[Keys.SHOW_SPEAKER_TIP] ?: true,
            themeMode = AppThemeMode.fromKey(prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.key)
        )
    }

    suspend fun getCurrentSettings(): RecordingSettings = settingsFlow.first()

    suspend fun setAutoRecordEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_RECORD] = enabled }
    }

    suspend fun setMonitorSimCalls(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.MONITOR_SIM] = enabled }
    }

    suspend fun setMonitorVoipCalls(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.MONITOR_VOIP] = enabled }
    }

    suspend fun setQualityPreset(preset: AudioQualityPreset) {
        context.settingsDataStore.edit { it[Keys.QUALITY_PRESET] = preset.key }
    }

    suspend fun setInputSource(source: AudioInputSource) {
        context.settingsDataStore.edit { it[Keys.INPUT_SOURCE] = source.key }
    }

    suspend fun setNoiseSuppression(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.NOISE_SUPPRESSION] = enabled }
    }

    suspend fun setEchoCancellation(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.ECHO_CANCELLATION] = enabled }
    }

    suspend fun setAutoGainControl(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_GAIN_CONTROL] = enabled }
    }

    suspend fun setShowSpeakerTip(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_SPEAKER_TIP] = enabled }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }
}
