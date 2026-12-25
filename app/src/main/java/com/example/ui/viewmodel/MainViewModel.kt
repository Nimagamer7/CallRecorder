package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SedaYarApp
import com.example.data.model.AppThemeMode
import com.example.data.model.AudioInputSource
import com.example.data.model.AudioQualityPreset
import com.example.data.model.PlaybackUiState
import com.example.data.model.RecordingEngineState
import com.example.data.model.RecordingFilter
import com.example.data.model.RecordingItem
import com.example.data.model.RecordingSettings
import com.example.data.model.RecordingTag
import com.example.service.CallRecordingService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RecordingStats(
    val count: Int = 0,
    val totalDurationMs: Long = 0L,
    val totalBytes: Long = 0L
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SedaYarApp).container
    private val recordingRepository = container.recordingRepository
    private val settingsRepository = container.settingsRepository
    private val playerManager = container.audioPlayerManager

    val settings: StateFlow<RecordingSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecordingSettings())

    val allRecordings: StateFlow<List<RecordingItem>> = recordingRepository.allRecordings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val engineState: StateFlow<RecordingEngineState> = CallRecordingService.engineState

    val recordingSavedEvents: SharedFlow<Long> = CallRecordingService.recordingSavedEvents

    val playbackState: StateFlow<PlaybackUiState> = playerManager.state

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(RecordingFilter.ALL)
    val selectedFilter: StateFlow<RecordingFilter> = _selectedFilter.asStateFlow()

    val filteredRecordings: StateFlow<List<RecordingItem>> = combine(
        allRecordings,
        _searchQuery,
        _selectedFilter
    ) { items, query, filter ->
        val normalized = query.trim().lowercase()
        items.filter { item ->
            val matchesFilter = when (filter) {
                RecordingFilter.ALL -> true
                RecordingFilter.SIM_CALL -> item.sourceType.name == "SIM_CALL"
                RecordingFilter.VOIP_CALL -> item.sourceType.name == "VOIP_CALL"
                RecordingFilter.MANUAL -> item.sourceType.name == "MANUAL"
                RecordingFilter.FAVORITES -> item.isFavorite
            }
            if (!matchesFilter) return@filter false
            if (normalized.isEmpty()) return@filter true
            item.title.lowercase().contains(normalized) ||
                item.notes.lowercase().contains(normalized) ||
                item.tag.key.lowercase().contains(normalized) ||
                item.phoneNumber.lowercase().contains(normalized) ||
                item.contactName.lowercase().contains(normalized)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stats: StateFlow<RecordingStats> = combine(allRecordings) { arrays ->
        val items = arrays[0]
        RecordingStats(
            count = items.size,
            totalDurationMs = items.sumOf { it.durationMs },
            totalBytes = items.sumOf { it.fileSizeBytes }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecordingStats())

    fun observeRecording(id: Long): Flow<RecordingItem?> = recordingRepository.observeById(id)

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedFilter(filter: RecordingFilter) {
        _selectedFilter.value = filter
    }

    fun setAutoRecordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoRecordEnabled(enabled)
        }
        val app = getApplication<Application>()
        if (enabled) {
            CallRecordingService.sendAction(app, CallRecordingService.ACTION_START_MONITORING)
        } else {
            CallRecordingService.sendAction(app, CallRecordingService.ACTION_STOP_MONITORING)
        }
    }

    fun startManualRecording() {
        CallRecordingService.sendAction(
            getApplication(),
            CallRecordingService.ACTION_START_MANUAL
        )
    }

    fun togglePauseRecording() {
        CallRecordingService.sendAction(
            getApplication(),
            CallRecordingService.ACTION_PAUSE_RESUME
        )
    }

    fun stopActiveRecording() {
        CallRecordingService.sendAction(
            getApplication(),
            CallRecordingService.ACTION_STOP_RECORDING
        )
    }

    fun syncMonitoringIfNeeded() {
        val current = settings.value
        val engine = engineState.value
        if (current.autoRecordEnabled && engine is RecordingEngineState.Idle) {
            CallRecordingService.sendAction(
                getApplication(),
                CallRecordingService.ACTION_START_MONITORING
            )
        }
    }

    fun togglePlay(item: RecordingItem) = playerManager.togglePlay(item)

    fun seekTo(positionMs: Long) = playerManager.seekTo(positionMs)

    fun skipBy(deltaMs: Long) = playerManager.skipBy(deltaMs)

    fun setPlaybackSpeed(speed: Float) = playerManager.setSpeed(speed)

    fun pausePlayback() = playerManager.pause()

    fun toggleFavorite(item: RecordingItem) {
        viewModelScope.launch {
            recordingRepository.toggleFavorite(item.id, !item.isFavorite)
        }
    }

    fun updateRecordingDetails(id: Long, title: String, notes: String, tag: RecordingTag) {
        viewModelScope.launch {
            recordingRepository.updateDetails(id, title, notes, tag)
        }
    }

    fun deleteRecording(id: Long) {
        playerManager.stopIfPlaying(id)
        viewModelScope.launch {
            recordingRepository.deleteRecording(id)
        }
    }

    fun setMonitorSimCalls(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setMonitorSimCalls(enabled) }
    }

    fun setMonitorVoipCalls(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setMonitorVoipCalls(enabled) }
    }

    fun setQualityPreset(preset: AudioQualityPreset) {
        viewModelScope.launch { settingsRepository.setQualityPreset(preset) }
    }

    fun setInputSource(source: AudioInputSource) {
        viewModelScope.launch { settingsRepository.setInputSource(source) }
    }

    fun setNoiseSuppression(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setNoiseSuppression(enabled) }
    }

    fun setEchoCancellation(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setEchoCancellation(enabled) }
    }

    fun setAutoGainControl(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoGainControl(enabled) }
    }

    fun setShowSpeakerTip(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowSpeakerTip(enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    override fun onCleared() {
        playerManager.release()
        super.onCleared()
    }
}
