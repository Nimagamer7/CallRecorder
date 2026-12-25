package com.example

import android.app.Application
import com.example.di.AppContainer
import com.example.service.CallRecordingService

class SedaYarApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CallRecordingService.ensureChannels(this)
    }
}
