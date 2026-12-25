package com.example.di

import android.content.Context
import com.example.data.local.SedaYarDatabase
import com.example.data.local.SettingsRepository
import com.example.data.repository.RecordingRepository
import com.example.player.AudioPlayerManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database by lazy { SedaYarDatabase.getInstance(appContext) }

    val settingsRepository by lazy { SettingsRepository(appContext) }
    val recordingRepository by lazy { RecordingRepository(appContext, database.recordingDao()) }
    val audioPlayerManager by lazy { AudioPlayerManager() }
}
