package com.example.data.model

import android.media.MediaRecorder

enum class CallSourceType(val dbValue: String) {
    SIM_CALL("SIM_CALL"),
    VOIP_CALL("VOIP_CALL"),
    MANUAL("MANUAL");

    companion object {
        fun fromDb(value: String): CallSourceType =
            entries.firstOrNull { it.dbValue == value } ?: MANUAL
    }
}

enum class AudioQualityPreset(
    val key: String,
    val sampleRate: Int,
    val bitRate: Int
) {
    ULTRA_CLEAR("ULTRA_CLEAR", 48000, 192000),
    BALANCED("BALANCED", 44100, 128000),
    COMPACT("COMPACT", 32000, 64000);

    companion object {
        fun fromKey(key: String): AudioQualityPreset =
            entries.firstOrNull { it.key == key } ?: ULTRA_CLEAR
    }
}

enum class AudioInputSource(
    val key: String,
    val androidSource: Int
) {
    VOICE_CALL("VOICE_CALL", MediaRecorder.AudioSource.VOICE_CALL),
    VOICE_COMMUNICATION("VOICE_COMMUNICATION", MediaRecorder.AudioSource.VOICE_COMMUNICATION),
    MIC("MIC", MediaRecorder.AudioSource.MIC),
    VOICE_RECOGNITION("VOICE_RECOGNITION", MediaRecorder.AudioSource.VOICE_RECOGNITION),
    UNPROCESSED("UNPROCESSED", MediaRecorder.AudioSource.UNPROCESSED);

    companion object {
        fun fromKey(key: String): AudioInputSource =
            entries.firstOrNull { it.key == key } ?: VOICE_COMMUNICATION
    }
}

enum class AppThemeMode(val key: String) {
    DARK("DARK"),
    LIGHT("LIGHT"),
    SYSTEM("SYSTEM");

    companion object {
        fun fromKey(key: String): AppThemeMode =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

enum class RecordingTag(val key: String) {
    NONE("NONE"),
    WORK("WORK"),
    PERSONAL("PERSONAL"),
    IMPORTANT("IMPORTANT"),
    FOLLOW_UP("FOLLOW_UP");

    companion object {
        fun fromKey(key: String): RecordingTag =
            entries.firstOrNull { it.key == key } ?: NONE
    }
}

enum class RecordingFilter {
    ALL, SIM_CALL, VOIP_CALL, MANUAL, FAVORITES
}

data class RecordingSettings(
    val autoRecordEnabled: Boolean = false,
    val monitorSimCalls: Boolean = true,
    val monitorVoipCalls: Boolean = true,
    val qualityPreset: AudioQualityPreset = AudioQualityPreset.ULTRA_CLEAR,
    val inputSource: AudioInputSource = AudioInputSource.VOICE_COMMUNICATION,
    val noiseSuppression: Boolean = true,
    val echoCancellation: Boolean = true,
    val autoGainControl: Boolean = true,
    val showSpeakerTip: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.DARK
)

sealed interface RecordingEngineState {
    data object Idle : RecordingEngineState
    data object Monitoring : RecordingEngineState
    data class Recording(
        val sourceType: CallSourceType,
        val elapsedMs: Long,
        val isPaused: Boolean,
        val currentAmplitude: Float,
        val activeEffectsLabel: String,
        val fileName: String
    ) : RecordingEngineState
    data class Error(val message: String) : RecordingEngineState
}

data class PlaybackUiState(
    val activeRecordingId: Long? = null,
    val title: String = "",
    val sourceType: CallSourceType = CallSourceType.MANUAL,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f
)

data class RecordingItem(
    val id: Long,
    val title: String,
    val filePath: String,
    val sourceType: CallSourceType,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val sampleRate: Int,
    val bitRate: Int,
    val createdAt: Long,
    val isFavorite: Boolean,
    val notes: String,
    val tag: RecordingTag,
    val waveform: List<Float>,
    val phoneNumber: String = "",
    val contactName: String = ""
)
