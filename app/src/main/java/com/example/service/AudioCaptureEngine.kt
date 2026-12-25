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
import com.example.data.model.AudioInputSource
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
    private var currentSampleRate: Int = 48000
    private var currentBitRate: Int = 192000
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

        onError("امکان دسترسی به میکروفون وجود ندارد.")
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
            MediaRecorder.AudioSource.MIC
        )
        val candidateRates = linkedSetOf(settings.qualityPreset.sampleRate, 44100, 16000)

        var audioRecord: AudioRecord? = null
        var chosenRate = settings.qualityPreset.sampleRate
        var chosenBufferSize = 0

        for (source in candidateSources) {
            for (rate in candidateRates) {
                val minBuf = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) continue
                val bufSize = (minBuf * 2).coerceAtLeast(4096)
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
                    audioRecord = recorder
                    chosenRate = rate
                    chosenBufferSize = bufSize
                    break
                } else {
                    runCatching { recorder?.release() }
                }
            }
            if (audioRecord != null) break
        }

        val record = audioRecord ?: return false
        currentSampleRate = chosenRate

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
        if (settings.echoCancellation && AcousticEchoCanceler.isAvailable()) {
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
        activeEffectsLabel = if (effectsLabels.isEmpty()) "AAC" else "AAC · ${effectsLabels.joinToString("+")}"

        val codecFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            chosenRate,
            1
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, settings.qualityPreset.bitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, chosenBufferSize * 2)
        }

        val codec = runCatching {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(codecFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
        }.getOrElse {
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { record.release() }
            return false
        }

        val muxer = runCatching {
            MediaMuxer(targetFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }.getOrElse {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { record.release() }
            return false
        }

        runCatching { record.startRecording() }.onFailure {
            runCatching { muxer.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { record.release() }
            return false
        }

        activeJob = scope.launch {
            encodeLoop(record, codec, muxer, chosenRate, chosenBufferSize, ns, aec, agc)
        }
        return true
    }

    private fun encodeLoop(
        record: AudioRecord,
        codec: MediaCodec,
        muxer: MediaMuxer,
        sampleRate: Int,
        bufferSize: Int,
        ns: NoiseSuppressor?,
        aec: AcousticEchoCanceler?,
        agc: AutomaticGainControl?
    ) {
        val pcmBuffer = ByteArray(bufferSize)
        val bufferInfo = MediaCodec.BufferInfo()
        var trackIndex = -1
        var muxerStarted = false
        var totalSamplesEncoded = 0L
        var lastWavePushMs = 0L

        try {
            while (isCapturing.get()) {
                if (isPaused.get()) {
                    Thread.sleep(40L)
                    continue
                }

                val readBytes = record.read(pcmBuffer, 0, pcmBuffer.size)
                if (readBytes <= 0) {
                    Thread.sleep(10L)
                    continue
                }

                val amp = calculateNormalizedRms(pcmBuffer, readBytes)
                latestAmplitude = (latestAmplitude * 0.45f + amp * 0.55f).coerceIn(0.05f, 1.0f)

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastWavePushMs >= 160L) {
                    waveformSamples.add(amp)
                    lastWavePushMs = nowMs
                }

                val inputIndex = codec.dequeueInputBuffer(10_000L)
                if (inputIndex >= 0) {
                    val inputBuf = codec.getInputBuffer(inputIndex)
                    if (inputBuf != null) {
                        inputBuf.clear()
                        val copySize = readBytes.coerceAtMost(inputBuf.remaining())
                        inputBuf.put(pcmBuffer, 0, copySize)
                        val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                        totalSamplesEncoded += copySize / 2
                        codec.queueInputBuffer(inputIndex, 0, copySize, ptsUs, 0)
                    }
                }

                val result = drainEncoder(codec, muxer, bufferInfo, trackIndex, muxerStarted, endOfStream = false)
                trackIndex = result.first
                muxerStarted = result.second
            }

            // Signal EOS cleanly
            val eosIndex = codec.dequeueInputBuffer(10_000L)
            if (eosIndex >= 0) {
                val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                codec.queueInputBuffer(eosIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            val finalState = drainEncoder(codec, muxer, bufferInfo, trackIndex, muxerStarted, endOfStream = true)
            muxerStarted = finalState.second
        } catch (_: Throwable) {
            // Safely finalize resources below
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        currentTrackIndex: Int,
        currentlyStarted: Boolean,
        endOfStream: Boolean
    ): Pair<Int, Boolean> {
        var trackIndex = currentTrackIndex
        var muxerStarted = currentlyStarted
        var loops = 0

        while (loops < 30) {
            loops++
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outputIndex >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outputIndex)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && muxerStarted && outBuf != null) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
        return trackIndex to muxerStarted
    }

    private fun calculateNormalizedRms(buffer: ByteArray, length: Int): Float {
        if (length < 2) return 0.05f
        var sumSquares = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val lo = buffer[i].toInt() and 0xFF
            val hi = buffer[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            count++
            i += 2
        }
        if (count == 0) return 0.05f
        val rms = sqrt(sumSquares / count).toFloat()
        // Boost quiet speech gently for expressive studio waveform bars
        return (rms * 3.4f).coerceIn(0.06f, 1.0f)
    }

    @Suppress("DEPRECATION")
    private fun startMediaRecorderFallback(targetFile: File, settings: RecordingSettings): Boolean {
        val sources = listOf(
            settings.inputSource.androidSource,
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
                activeEffectsLabel = "AAC"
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
}
