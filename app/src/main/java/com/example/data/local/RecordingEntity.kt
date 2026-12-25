package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val filePath: String,
    val sourceType: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val sampleRate: Int,
    val bitRate: Int,
    val createdAt: Long,
    val isFavorite: Boolean = false,
    val notes: String = "",
    val tag: String = "NONE",
    val waveformSamples: String = "",
    val phoneNumber: String = "",
    val contactName: String = ""
)
