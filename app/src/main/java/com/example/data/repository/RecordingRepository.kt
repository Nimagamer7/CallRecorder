package com.example.data.repository

import android.content.Context
import com.example.data.local.RecordingDao
import com.example.data.local.RecordingEntity
import com.example.data.model.CallSourceType
import com.example.data.model.RecordingItem
import com.example.data.model.RecordingTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecordingRepository(
    private val context: Context,
    private val recordingDao: RecordingDao
) {
    val recordingsDir: File by lazy {
        File(context.filesDir, "recordings").apply { mkdirs() }
    }

    val allRecordings: Flow<List<RecordingItem>> =
        recordingDao.getAllRecordings().map { list -> list.map { it.toDomain() } }

    fun observeById(id: Long): Flow<RecordingItem?> =
        recordingDao.observeRecordingById(id).map { it?.toDomain() }

    fun createOutputFile(sourceType: CallSourceType): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val prefix = when (sourceType) {
            CallSourceType.SIM_CALL -> "sim"
            CallSourceType.VOIP_CALL -> "voip"
            CallSourceType.MANUAL -> "manual"
        }
        return File(recordingsDir, "sedayar_${prefix}_${stamp}.m4a")
    }

    suspend fun insertRecording(
        title: String,
        file: File,
        sourceType: CallSourceType,
        durationMs: Long,
        sampleRate: Int,
        bitRate: Int,
        waveform: List<Float>,
        phoneNumber: String = "",
        contactName: String = ""
    ): Long = withContext(Dispatchers.IO) {
        val entity = RecordingEntity(
            title = title,
            filePath = file.absolutePath,
            sourceType = sourceType.dbValue,
            durationMs = durationMs,
            fileSizeBytes = if (file.exists()) file.length() else 0L,
            sampleRate = sampleRate,
            bitRate = bitRate,
            createdAt = System.currentTimeMillis(),
            waveformSamples = compressWaveform(waveform, targetBins = 72),
            phoneNumber = phoneNumber.trim(),
            contactName = contactName.trim()
        )
        recordingDao.insertRecording(entity)
    }

    suspend fun toggleFavorite(id: Long, isFavorite: Boolean) {
        recordingDao.updateFavorite(id, isFavorite)
    }

    suspend fun updateDetails(id: Long, title: String, notes: String, tag: RecordingTag) {
        recordingDao.updateDetails(id, title.trim(), notes.trim(), tag.key)
    }

    suspend fun deleteRecording(id: Long) = withContext(Dispatchers.IO) {
        val entity = recordingDao.getRecordingById(id)
        if (entity != null) {
            runCatching {
                val file = File(entity.filePath)
                if (file.exists()) file.delete()
            }
            recordingDao.deleteById(id)
        }
    }

    private fun compressWaveform(raw: List<Float>, targetBins: Int): String {
        if (raw.isEmpty()) return ""
        val bins = if (raw.size <= targetBins) {
            raw
        } else {
            val step = raw.size.toFloat() / targetBins
            List(targetBins) { index ->
                val start = (index * step).toInt().coerceIn(0, raw.lastIndex)
                val end = (((index + 1) * step).toInt()).coerceIn(start + 1, raw.size)
                raw.subList(start, end).maxOrNull() ?: 0.08f
            }
        }
        return bins.joinToString(",") { value ->
            String.format(Locale.US, "%.2f", value.coerceIn(0.05f, 1.0f))
        }
    }

    private fun RecordingEntity.toDomain(): RecordingItem {
        val parsedWave = if (waveformSamples.isBlank()) {
            emptyList()
        } else {
            waveformSamples.split(",").mapNotNull { it.toFloatOrNull() }
        }
        return RecordingItem(
            id = id,
            title = title,
            filePath = filePath,
            sourceType = CallSourceType.fromDb(sourceType),
            durationMs = durationMs,
            fileSizeBytes = fileSizeBytes,
            sampleRate = sampleRate,
            bitRate = bitRate,
            createdAt = createdAt,
            isFavorite = isFavorite,
            notes = notes,
            tag = RecordingTag.fromKey(tag),
            waveform = parsedWave,
            phoneNumber = phoneNumber,
            contactName = contactName
        )
    }
}
