package com.example.player

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import com.example.data.model.PlaybackUiState
import com.example.data.model.RecordingItem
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
import java.io.File

class AudioPlayerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun togglePlay(item: RecordingItem) {
        val current = _state.value
        if (current.activeRecordingId == item.id && mediaPlayer != null) {
            if (current.isPlaying) pause() else resume()
            return
        }
        startNew(item)
    }

    fun startNew(item: RecordingItem) {
        stopInternal()
        val file = File(item.filePath)
        if (!file.exists()) {
            _state.value = PlaybackUiState()
            return
        }

        val speed = _state.value.speed
        val player = MediaPlayer()
        val prepared = runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            player.setDataSource(file.absolutePath)
            player.prepare()
            player.setVolume(1.0f, 1.0f)
            player.start()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && speed != 1.0f) {
                runCatching {
                    player.playbackParams = PlaybackParams().setSpeed(speed)
                }
            }
        }.isSuccess

        if (!prepared) {
            runCatching { player.release() }
            _state.value = PlaybackUiState()
            return
        }

        player.setOnCompletionListener {
            progressJob?.cancel()
            _state.update {
                it.copy(isPlaying = false, positionMs = it.durationMs)
            }
        }

        mediaPlayer = player
        _state.value = PlaybackUiState(
            activeRecordingId = item.id,
            title = item.title,
            sourceType = item.sourceType,
            isPlaying = true,
            positionMs = 0L,
            durationMs = player.duration.toLong().coerceAtLeast(item.durationMs),
            speed = speed
        )
        startProgressLoop()
    }

    fun pause() {
        val player = mediaPlayer ?: return
        runCatching { player.pause() }
        progressJob?.cancel()
        _state.update { it.copy(isPlaying = false) }
    }

    fun resume() {
        val player = mediaPlayer ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                player.playbackParams = PlaybackParams().setSpeed(_state.value.speed)
            }
            if (player.currentPosition >= player.duration - 150) {
                player.seekTo(0)
            }
            player.start()
        }
        _state.update { it.copy(isPlaying = true) }
        startProgressLoop()
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, player.duration.toLong().coerceAtLeast(0L))
        runCatching { player.seekTo(clamped.toInt()) }
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipBy(deltaMs: Long) {
        val currentPos = _state.value.positionMs
        seekTo(currentPos + deltaMs)
    }

    fun setSpeed(speed: Float) {
        _state.update { it.copy(speed = speed) }
        val player = mediaPlayer ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && player.isPlaying) {
            runCatching {
                player.playbackParams = PlaybackParams().setSpeed(speed)
            }
        }
    }

    fun stopIfPlaying(recordingId: Long) {
        if (_state.value.activeRecordingId == recordingId) {
            stopInternal()
        }
    }

    fun release() {
        stopInternal()
    }

    private fun stopInternal() {
        progressJob?.cancel()
        progressJob = null
        mediaPlayer?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.reset() }
            runCatching { it.release() }
        }
        mediaPlayer = null
        _state.value = PlaybackUiState(speed = _state.value.speed)
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val player = mediaPlayer ?: break
                val playing = runCatching { player.isPlaying }.getOrDefault(false)
                if (!playing) break
                val pos = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
                _state.update { it.copy(positionMs = pos) }
                delay(80L)
            }
        }
    }
}
