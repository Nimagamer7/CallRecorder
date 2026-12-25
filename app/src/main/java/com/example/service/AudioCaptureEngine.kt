package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import com.example.data.model.RecordingSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

data class CaptureResult(
    val file: File,
    val durationMs: Long,
    val sampleRate: Int,
    val bitRate: Int,
    val waveform: List<Float>,
    val activeEffectsLabel: String
)

class AudioCaptureEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isCapturing = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)

    private var activeJob: Job? = null
    private var mediaRecorderFallback: MediaRecorder? = null
    private var outputFile: File? = null
    private var currentSampleRate: Int = 44100
    private var currentBitRate: Int = 128000
    private var activeEffectsLabel: String = ""
    private val waveformSamples = CopyOnWriteArrayList<Float>()

    private var accumulatedActiveMs: Long = 0L
    private var segmentStartMs: Long = 0L

    @Volatile
    var latestAmplitude: Float = 0.05f
        private set

    fun activeEffectsSummary(): String = activeEffectsLabel

    fun currentElapsedMs(): Long {
        if (!isCapturing.get()) return 0L
        return if (isPaused.get()) {
            accumulatedActiveMs
        } else {
            accumulatedActiveMs + (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
        }
    }

    fun isPausedNow(): Boolean = isPaused.get()

    @SuppressLint("MissingPermission")
    fun start(
        targetFile: File,
        settings: RecordingSettings,
        onError: (String) -> Unit
    ): Boolean {
        if (isCapturing.get()) return false
        outputFile = targetFile
        currentSampleRate = settings.qualityPreset.sampleRate
        currentBitRate = settings.qualityPreset.bitRate
        waveformSamples.clear()
        accumulatedActiveMs = 0L
        segmentStartMs = System.currentTimeMillis()
        isPaused.set(false)
        latestAmplitude = 0.05f

        val startedPcm = startAudioRecordPipeline(targetFile, settings)
        if (startedPcm) {
            isCapturing.set(true)
            return true
        }

        val startedFallback = startMediaRecorderFallback(targetFile, settings)
        if (startedFallback) {
            isCapturing.set(true)
            return true
        }

        onError("امکان دسترسی به منبع صدای تماس وجود ندارد.")
        return false
    }

    fun togglePause(): Boolean {
        if (!isCapturing.get()) return false
        val nowPaused = !isPaused.get()
        if (nowPaused) {
            accumulatedActiveMs += (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
            isPaused.set(true)
            latestAmplitude = 0.05f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { mediaRecorderFallback?.pause() }
            }
        } else {
            segmentStartMs = System.currentTimeMillis()
            isPaused.set(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { mediaRecorderFallback?.resume() }
            }
        }
        return nowPaused
    }

    suspend fun stop(): CaptureResult? = withContext(Dispatchers.IO) {
        if (!isCapturing.getAndSet(false)) return@withContext null

        val totalDuration = if (isPaused.get()) {
            accumulatedActiveMs
        } else {
            accumulatedActiveMs + (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
        }
        isPaused.set(false)
        latestAmplitude = 0.05f

        activeJob?.join()
        activeJob = null

        mediaRecorderFallback?.let { recorder ->
            runCatching { recorder.stop() }
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
            mediaRecorderFallback = null
        }

        val file = outputFile ?: return@withContext null
        outputFile = null

        if (!file.exists() || file.length() < 512L || totalDuration < 400L) {
            runCatching { file.delete() }
            return@withContext null
        }

        CaptureResult(
            file = file,
            durationMs = totalDuration,
            sampleRate = currentSampleRate,
            bitRate = currentBitRate,
            waveform = waveformSamples.toList(),
            activeEffectsLabel = activeEffectsLabel
        )
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecordPipeline(targetFile: File, settings: RecordingSettings): Boolean {
        val candidateSources = linkedSetOf(
            settings.inputSource.androidSource,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )

        // Probe sources and automatically skip any source that returns exact digital silence
        var selectedRecord: AudioRecord? = null
        var chosenSource = settings.inputSource.androidSource
        var chosenRate = settings.qualityPreset.sampleRate
        var chosenBufferSize = 0
        var lastSilentFallback: Triple<AudioRecord, Int, Int>? = null
        var lastSilentSource = settings.inputSource.androidSource

        for (source in candidateSources) {
            // VOICE_COMMUNICATION is widely locked to 16kHz/48kHz on OEM ROMs
            val candidateRates = if (source == MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
                linkedSetOf(16000, settings.qualityPreset.sampleRate, 44100)
            } else {
                linkedSetOf(settings.qualityPreset.sampleRate, 44100, 16000)
            }

            val opened = openInitializedAudioRecord(source, candidateRates) ?: continue
            val (recorder, rate, bufSize) = opened

            val startedOk = runCatching { recorder.startRecording() }.isSuccess
            if (!startedOk || recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                runCatching { recorder.release() }
                continue
            }

            // Probe ~240ms to verify this source actually emits non-zero PCM samples
            val hasNonZeroSignal = probeForNonZeroSignal(recorder, bufSize)
            if (hasNonZeroSignal) {
                lastSilentFallback?.first?.let {
                    runCatching { it.stop() }
                    runCatching { it.release() }
                }
                lastSilentFallback = null
                selectedRecord = recorder
                chosenSource = source
                chosenRate = rate
                chosenBufferSize = bufSize
                Log.i(TAG, "Selected live AudioRecord source=${sourceName(source)} rate=$rate")
                break
            } else {
                Log.w(TAG, "Source ${sourceName(source)} @ $rate returned exact digital silence, trying fallback")
                if (lastSilentFallback == null) {
                    lastSilentFallback = opened
                    lastSilentSource = source
                } else {
                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                }
            }
        }

        // If every source returned digital zeros (e.g., quiet hardware line), keep first valid one
        val record = selectedRecord ?: lastSilentFallback?.also {
            chosenSource = lastSilentSource
            chosenRate = it.second
            chosenBufferSize = it.third
        }?.first ?: return false

        currentSampleRate = chosenRate
        val targetBitRate = if (chosenRate <= 16000) {
            settings.qualityPreset.bitRate.coerceAtMost(96000)
        } else {
            settings.qualityPreset.bitRate
        }
        currentBitRate = targetBitRate

        val effectsLabels = mutableListOf<String>()
        var ns: NoiseSuppressor? = null
        var aec: AcousticEchoCanceler? = null
        var agc: AutomaticGainControl? = null

        val sessionId = record.audioSessionId
        if (settings.noiseSuppression && NoiseSuppressor.isAvailable()) {
            ns = runCatching {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
            if (ns != null) effectsLabels.add("NS")
        }
        // Only enable AEC on VOICE_COMMUNICATION; enabling AEC on MIC/VOICE_RECOGNITION can mute speech
        if (
            settings.echoCancellation &&
            chosenSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION &&
            AcousticEchoCanceler.isAvailable()
        ) {
            aec = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
            if (aec != null) effectsLabels.add("AEC")
        }
        if (settings.autoGainControl && AutomaticGainControl.isAvailable()) {
            agc = runCatching {
                AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
            if (agc != null) effectsLabels.add("AGC")
        }

        val srcTag = sourceName(chosenSource)
        activeEffectsLabel = if (effectsLabels.isEmpty()) {
            "$srcTag · AAC"
        } else {
            "$srcTag · AAC · ${effectsLabels.joinToString("+")}"
        }

        val codecFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            chosenRate,
            1
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, targetBitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, chosenBufferSize * 2)
        }

        val codec = runCatching {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(codecFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
        }.getOrElse {
            Log.e(TAG, "MediaCodec AAC init failed", it)
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { record.stop() }
            runCatching { record.release() }
            return false
        }

        val muxer = runCatching {
            MediaMuxer(targetFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }.getOrElse {
            Log.e(TAG, "MediaMuxer init failed", it)
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { record.stop() }
            runCatching { record.release() }
            return false
        }

        val applySoftGain = settings.autoGainControl && agc == null
        activeJob = scope.launch {
            encodeLoop(record, codec, muxer, chosenRate, chosenBufferSize, applySoftGain, ns, aec, agc)
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun openInitializedAudioRecord(
        source: Int,
        candidateRates: Set<Int>
    ): Triple<AudioRecord, Int, Int>? {
        for (rate in candidateRates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val bufSize = ((minBuf * 2).coerceAtLeast(4096)) and 1.inv()
            val recorder = runCatching {
                AudioRecord(
                    source,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
            }.getOrNull()
            if (recorder != null && recorder.state == AudioRecord.STATE_INITIALIZED) {
                return Triple(recorder, rate, bufSize)
            } else {
                runCatching { recorder?.release() }
            }
        }
        return null
    }

    private fun probeForNonZeroSignal(record: AudioRecord, bufferSize: Int): Boolean {
        val probeBuf = ByteArray(bufferSize.coerceAtMost(4096) and 1.inv())
        repeat(6) {
            val read = record.read(probeBuf, 0, probeBuf.size)
            if (read >= 2) {
                var i = 0
                while (i + 1 < read) {
                    val sample = ((probeBuf[i + 1].toInt() shl 8) or (probeBuf[i].toInt() and 0xFF)).toShort()
                    if (abs(sample.toInt()) > 2) {
                        return true
                    }
                    i += 2
                }
            } else {
                Thread.sleep(20L)
            }
        }
        return false
    }

    private fun encodeLoop(
        record: AudioRecord,
        codec: MediaCodec,
        muxer: MediaMuxer,
        sampleRate: Int,
        bufferSize: Int,
        applySoftGain: Boolean,
        ns: NoiseSuppressor?,
        aec: AcousticEchoCanceler?,
        agc: AutomaticGainControl?
    ) {
        val pcmBuffer = ByteArray(bufferSize and 1.inv())
        val bufferInfo = MediaCodec.BufferInfo()
        val muxState = MuxerState()
        var totalSamplesEncoded = 0L
        var lastWavePushMs = 0L

        try {
            while (isCapturing.get()) {
                if (isPaused.get()) {
                    Thread.sleep(40L)
                    continue
                }

                val rawRead = record.read(pcmBuffer, 0, pcmBuffer.size)
                val readBytes = rawRead and 1.inv()
                if (readBytes <= 0) {
                    Thread.sleep(10L)
                    continue
                }

                if (applySoftGain) {
                    applyGentleGain(pcmBuffer, readBytes, gain = 1.6f)
                }

                val amp = calculateNormalizedRms(pcmBuffer, readBytes)
                latestAmplitude = (latestAmplitude * 0.4f + amp * 0.6f).coerceIn(0.05f, 1.0f)

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastWavePushMs >= 160L) {
                    waveformSamples.add(amp)
                    lastWavePushMs = nowMs
                }

                // Queue ALL aligned bytes without dropping samples
                var offset = 0
                while (offset < readBytes && isCapturing.get()) {
                    val inputIndex = codec.dequeueInputBuffer(10_000L)
                    if (inputIndex >= 0) {
                        val inputBuf = codec.getInputBuffer(inputIndex)
                        if (inputBuf != null) {
                            inputBuf.clear()
                            val remaining = inputBuf.remaining() and 1.inv()
                            val chunkSize = (readBytes - offset).coerceAtMost(remaining) and 1.inv()
                            if (chunkSize > 0) {
                                inputBuf.put(pcmBuffer, offset, chunkSize)
                                val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                                totalSamplesEncoded += chunkSize / 2
                                codec.queueInputBuffer(inputIndex, 0, chunkSize, ptsUs, 0)
                                offset += chunkSize
                            } else {
                                break
                            }
                        } else {
                            break
                        }
                    } else {
                        drainEncoder(codec, muxer, bufferInfo, muxState, endOfStream = false)
                    }
                }

                drainEncoder(codec, muxer, bufferInfo, muxState, endOfStream = false)
            }

            // Signal EOS cleanly and flush all remaining encoded AAC frames
            val eosIndex = codec.dequeueInputBuffer(20_000L)
            if (eosIndex >= 0) {
                val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                codec.queueInputBuffer(eosIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainEncoder(codec, muxer, bufferInfo, muxState, endOfStream = true)
        } catch (t: Throwable) {
            Log.e(TAG, "Error during PCM encode loop", t)
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxState.started) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private class MuxerState(
        var trackIndex: Int = -1,
        var started: Boolean = false,
        var lastPtsUs: Long = -1L
    )

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        state: MuxerState,
        endOfStream: Boolean
    ) {
        var tryAgainCount = 0
        while (true) {
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    tryAgainCount++
                    if (tryAgainCount >= 25) break
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!state.started) {
                        state.trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        state.started = true
                    }
                }
                outputIndex >= 0 -> {
                    tryAgainCount = 0
                    val outBuf = codec.getOutputBuffer(outputIndex)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && state.started && outBuf != null) {
                        if (bufferInfo.presentationTimeUs <= state.lastPtsUs) {
                            bufferInfo.presentationTimeUs = state.lastPtsUs + 1L
                        }
                        state.lastPtsUs = bufferInfo.presentationTimeUs
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        runCatching {
                            muxer.writeSampleData(state.trackIndex, outBuf, bufferInfo)
                        }.onFailure {
                            Log.w(TAG, "writeSampleData failed", it)
                        }
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun applyGentleGain(buffer: ByteArray, length: Int, gain: Float) {
        var i = 0
        while (i + 1 < length) {
            val sample = ((buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xFF)).toShort().toInt()
            val boosted = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            buffer[i] = (boosted and 0xFF).toByte()
            buffer[i + 1] = ((boosted shr 8) and 0xFF).toByte()
            i += 2
        }
    }

    private fun calculateNormalizedRms(buffer: ByteArray, length: Int): Float {
        if (length < 2) return 0.05f
        var sumSquares = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xFF)).toShort().toInt()
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            count++
            i += 2
        }
        if (count == 0) return 0.05f
        val rms = sqrt(sumSquares / count).toFloat()
        return (rms * 3.8f).coerceIn(0.06f, 1.0f)
    }

    private fun sourceName(source: Int): String = when (source) {
        MediaRecorder.AudioSource.VOICE_CALL -> "VOICE_CALL"
        MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "VOICE_COMM"
        MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_REC"
        MediaRecorder.AudioSource.UNPROCESSED -> "RAW"
        else -> "MIC"
    }

    @Suppress("DEPRECATION")
    private fun startMediaRecorderFallback(targetFile: File, settings: RecordingSettings): Boolean {
        val sources = linkedSetOf(
            settings.inputSource.androidSource,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }
            val ok = runCatching {
                recorder.setAudioSource(source)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioSamplingRate(settings.qualityPreset.sampleRate.coerceAtMost(44100))
                recorder.setAudioEncodingBitRate(settings.qualityPreset.bitRate)
                recorder.setOutputFile(targetFile.absolutePath)
                recorder.prepare()
                recorder.start()
            }.isSuccess

            if (ok) {
                mediaRecorderFallback = recorder
                activeEffectsLabel = "${sourceName(source)} · AAC"
                activeJob = scope.launch {
                    while (isActive && isCapturing.get()) {
                        if (!isPaused.get()) {
                            val amp = runCatching {
                                (recorder.maxAmplitude / 22000f).coerceIn(0.06f, 1.0f)
                            }.getOrDefault(0.06f)
                            latestAmplitude = amp
                            waveformSamples.add(amp)
                        }
                        delay(160L)
                    }
                }
                return true
            } else {
                runCatching { recorder.release() }
            }
        }
        return false
    }

    companion object {
        private const val TAG = "AudioCaptureEngine"
    }
}
