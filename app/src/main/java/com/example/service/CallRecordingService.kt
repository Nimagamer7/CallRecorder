package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.SedaYarApp
import com.example.data.model.CallSourceType
import com.example.data.model.RecordingEngineState
import com.example.util.CallerInfoResolver
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CallRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var captureEngine: AudioCaptureEngine
    private lateinit var callStateMonitor: CallStateMonitor

    private var tickerJob: Job? = null
    private var settingsJob: Job? = null
    private var activeSourceType: CallSourceType = CallSourceType.MANUAL
    private var currentFileName: String = ""
    private var isMonitoringMode = false
    private var isCurrentlyRecording = false

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
        captureEngine = AudioCaptureEngine(applicationContext)
        callStateMonitor = CallStateMonitor(
            context = applicationContext,
            onCallStarted = { source ->
                if (isMonitoringMode && !isCurrentlyRecording) {
                    beginRecording(source)
                }
            },
            onCallEnded = { source ->
                if (isCurrentlyRecording && activeSourceType == source) {
                    finishRecording()
                }
            }
        )

        val container = (application as SedaYarApp).container
        settingsJob = serviceScope.launch {
            container.settingsRepository.settingsFlow.collectLatest { settings ->
                callStateMonitor.updateTriggers(settings.monitorSimCalls, settings.monitorVoipCalls)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_MONITORING -> startMonitoring()
            ACTION_STOP_MONITORING -> stopMonitoringAndMaybeSelf()
            ACTION_START_MANUAL -> {
                resetActiveCallerMeta()
                beginRecording(CallSourceType.MANUAL)
            }
            ACTION_EXTERNAL_CALL_START -> {
                val srcName = intent.getStringExtra(EXTRA_SOURCE_TYPE) ?: CallSourceType.VOIP_CALL.dbValue
                val label = intent.getStringExtra(EXTRA_CALLER_LABEL).orEmpty()
                if (label.isNotBlank()) activeContactName = label
                if (isMonitoringMode && !isCurrentlyRecording) {
                    beginRecording(CallSourceType.fromDb(srcName))
                }
            }
            ACTION_EXTERNAL_CALL_END -> {
                if (isCurrentlyRecording && activeSourceType != CallSourceType.MANUAL) {
                    finishRecording()
                }
            }
            ACTION_PAUSE_RESUME -> togglePauseResume()
            ACTION_STOP_RECORDING -> finishRecording()
        }
        return START_STICKY
    }

    private fun startMonitoring() {
        if (!hasMicPermission()) {
            _engineState.value = RecordingEngineState.Error("مجوز میکروفون صادر نشده است.")
            stopSelf()
            return
        }
        isMonitoringMode = true
        val promoted = promoteForeground(buildMonitoringNotification())
        if (!promoted) {
            _engineState.value = RecordingEngineState.Error("سیستم‌عامل اجازه اجرای سرویس در پس‌زمینه را نداد.")
            stopSelf()
            return
        }

        val container = (application as SedaYarApp).container
        serviceScope.launch {
            val settings = container.settingsRepository.getCurrentSettings()
            callStateMonitor.start(settings.monitorSimCalls, settings.monitorVoipCalls)
        }
        if (!isCurrentlyRecording) {
            _engineState.value = RecordingEngineState.Monitoring
        }
    }

    private fun stopMonitoringAndMaybeSelf() {
        isMonitoringMode = false
        callStateMonitor.stop()
        if (!isCurrentlyRecording) {
            _engineState.value = RecordingEngineState.Idle
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun beginRecording(sourceType: CallSourceType) {
        if (!hasMicPermission()) {
            _engineState.value = RecordingEngineState.Error("برای ضبط صدا، مجوز میکروفون لازم است.")
            return
        }
        if (isCurrentlyRecording) return

        activeSourceType = sourceType
        currentCallStartEpochMs = System.currentTimeMillis()
        val container = (application as SedaYarApp).container

        serviceScope.launch {
            val settings = container.settingsRepository.getCurrentSettings()
            val file = container.recordingRepository.createOutputFile(sourceType)
            currentFileName = file.name

            val initialNotif = buildRecordingNotification(
                sourceType = sourceType,
                elapsedMs = 0L,
                isPaused = false
            )
            if (!promoteForeground(initialNotif)) {
                _engineState.value = RecordingEngineState.Error("امکان شروع سرویس ضبط وجود ندارد.")
                return@launch
            }

            val ok = captureEngine.start(
                targetFile = file,
                settings = settings,
                onError = { msg ->
                    isCurrentlyRecording = false
                    _engineState.value = RecordingEngineState.Error(msg)
                }
            )
            if (!ok) {
                if (!isMonitoringMode) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    _engineState.value = RecordingEngineState.Monitoring
                }
                return@launch
            }

            isCurrentlyRecording = true
            startTicker()
        }
    }

    private fun togglePauseResume() {
        if (!isCurrentlyRecording) return
        val nowPaused = captureEngine.togglePause()
        val elapsed = captureEngine.currentElapsedMs()
        _engineState.value = RecordingEngineState.Recording(
            sourceType = activeSourceType,
            elapsedMs = elapsed,
            isPaused = nowPaused,
            currentAmplitude = if (nowPaused) 0.05f else captureEngine.latestAmplitude,
            activeEffectsLabel = captureEngine.activeEffectsSummary(),
            fileName = currentFileName
        )
        notifyUpdate(buildRecordingNotification(activeSourceType, elapsed, nowPaused))
    }

    private fun finishRecording() {
        if (!isCurrentlyRecording) {
            if (!isMonitoringMode) {
                _engineState.value = RecordingEngineState.Idle
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }

        tickerJob?.cancel()
        tickerJob = null
        val finishedSource = activeSourceType
        val callStartEpoch = currentCallStartEpochMs
        val capturedNumber = activePhoneNumber
        val capturedName = activeContactName
        isCurrentlyRecording = false
        resetActiveCallerMeta()

        serviceScope.launch {
            val result = captureEngine.stop()
            val container = (application as SedaYarApp).container
            if (result != null) {
                var finalNumber = capturedNumber
                var finalName = capturedName
                if (finishedSource == CallSourceType.SIM_CALL && (finalNumber.isBlank() || finalName.isBlank())) {
                    // Brief pause allows system CallLog to commit the finished call
                    delay(850L)
                    val resolved = CallerInfoResolver.lookupLatestCallSince(applicationContext, callStartEpoch)
                    if (finalNumber.isBlank()) finalNumber = resolved.phoneNumber
                    if (finalName.isBlank()) finalName = resolved.contactName
                }
                if (finalName.isBlank() && finalNumber.isNotBlank()) {
                    finalName = CallerInfoResolver.lookupContactName(applicationContext, finalNumber)
                }

                val labelPrefix = when (finishedSource) {
                    CallSourceType.SIM_CALL -> getString(R.string.source_sim)
                    CallSourceType.VOIP_CALL -> getString(R.string.source_voip)
                    CallSourceType.MANUAL -> getString(R.string.source_manual)
                }
                val displayPeer = finalName.ifBlank { finalNumber }
                val title = if (displayPeer.isNotBlank()) {
                    displayPeer
                } else {
                    "$labelPrefix · ${Formatters.formatTimeOnly(System.currentTimeMillis())}"
                }
                val newId = container.recordingRepository.insertRecording(
                    title = title,
                    file = result.file,
                    sourceType = finishedSource,
                    durationMs = result.durationMs,
                    sampleRate = result.sampleRate,
                    bitRate = result.bitRate,
                    waveform = result.waveform,
                    phoneNumber = finalNumber,
                    contactName = finalName
                )
                _recordingSavedEvents.emit(newId)
            }

            if (isMonitoringMode) {
                _engineState.value = RecordingEngineState.Monitoring
                notifyUpdate(buildMonitoringNotification())
            } else {
                _engineState.value = RecordingEngineState.Idle
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            var lastNotifUpdate = 0L
            while (isActive && isCurrentlyRecording) {
                val elapsed = captureEngine.currentElapsedMs()
                val paused = captureEngine.isPausedNow()
                _engineState.value = RecordingEngineState.Recording(
                    sourceType = activeSourceType,
                    elapsedMs = elapsed,
                    isPaused = paused,
                    currentAmplitude = if (paused) 0.05f else captureEngine.latestAmplitude,
                    activeEffectsLabel = captureEngine.activeEffectsSummary(),
                    fileName = currentFileName
                )
                val now = System.currentTimeMillis()
                if (now - lastNotifUpdate >= 1000L) {
                    notifyUpdate(buildRecordingNotification(activeSourceType, elapsed, paused))
                    lastNotifUpdate = now
                }
                delay(70L)
            }
        }
    }

    private fun promoteForeground(notification: Notification): Boolean {
        return runCatching {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIF_ID, notification, type)
            true
        }.getOrDefault(false)
    }

    private fun notifyUpdate(notification: Notification) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIF_ID, notification)
    }

    private fun buildMonitoringNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CallRecordingService::class.java).apply { action = ACTION_STOP_MONITORING },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_MONITOR)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.notif_monitoring_title))
            .setContentText(getString(R.string.notif_monitoring_text))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, getString(R.string.notif_stop), stopIntent)
            .build()
    }

    private fun buildRecordingNotification(
        sourceType: CallSourceType,
        elapsedMs: Long,
        isPaused: Boolean
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, CallRecordingService::class.java).apply { action = ACTION_PAUSE_RESUME },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, CallRecordingService::class.java).apply { action = ACTION_STOP_RECORDING },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val sourceLabel = when (sourceType) {
            CallSourceType.SIM_CALL -> getString(R.string.source_sim)
            CallSourceType.VOIP_CALL -> getString(R.string.source_voip)
            CallSourceType.MANUAL -> getString(R.string.source_manual)
        }
        val title = if (isPaused) {
            getString(R.string.notif_recording_paused_title)
        } else {
            getString(R.string.notif_recording_title)
        }
        val pauseLabel = if (isPaused) getString(R.string.notif_resume) else getString(R.string.notif_pause)

        return NotificationCompat.Builder(this, CHANNEL_RECORDING)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText("$sourceLabel · ${Formatters.formatDuration(elapsedMs)}")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, pauseLabel, pauseIntent)
            .addAction(0, getString(R.string.notif_stop), stopIntent)
            .build()
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        tickerJob?.cancel()
        settingsJob?.cancel()
        callStateMonitor.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_MONITOR = "sedayar_monitor_channel"
        const val CHANNEL_RECORDING = "sedayar_recording_channel"
        private const val NOTIF_ID = 4201

        const val ACTION_START_MONITORING = "com.example.action.START_MONITORING"
        const val ACTION_STOP_MONITORING = "com.example.action.STOP_MONITORING"
        const val ACTION_START_MANUAL = "com.example.action.START_MANUAL"
        const val ACTION_PAUSE_RESUME = "com.example.action.PAUSE_RESUME"
        const val ACTION_STOP_RECORDING = "com.example.action.STOP_RECORDING"
        const val ACTION_EXTERNAL_CALL_START = "com.example.action.EXTERNAL_CALL_START"
        const val ACTION_EXTERNAL_CALL_END = "com.example.action.EXTERNAL_CALL_END"
        const val EXTRA_SOURCE_TYPE = "extra_source_type"
        const val EXTRA_CALLER_LABEL = "extra_caller_label"

        @Volatile
        private var activePhoneNumber: String = ""

        @Volatile
        private var activeContactName: String = ""

        @Volatile
        private var currentCallStartEpochMs: Long = 0L

        private val _engineState = MutableStateFlow<RecordingEngineState>(RecordingEngineState.Idle)
        val engineState: StateFlow<RecordingEngineState> = _engineState.asStateFlow()

        private val _recordingSavedEvents = MutableSharedFlow<Long>(extraBufferCapacity = 4)
        val recordingSavedEvents: SharedFlow<Long> = _recordingSavedEvents.asSharedFlow()

        fun updateActivePhoneNumber(number: String, context: Context?) {
            val clean = number.trim()
            if (clean.isEmpty()) return
            activePhoneNumber = clean
            if (context != null && activeContactName.isBlank()) {
                val resolvedName = CallerInfoResolver.lookupContactName(context, clean)
                if (resolvedName.isNotBlank()) activeContactName = resolvedName
            }
        }

        fun updateCallerLabelIfActive(label: String) {
            val clean = label.trim()
            if (clean.isNotBlank() && activeContactName.isBlank()) {
                activeContactName = clean
            }
        }

        private fun resetActiveCallerMeta() {
            activePhoneNumber = ""
            activeContactName = ""
            currentCallStartEpochMs = System.currentTimeMillis()
        }

        fun notifyExternalCallStarted(context: Context, sourceType: CallSourceType, label: String) {
            if (_engineState.value !is RecordingEngineState.Monitoring) return
            val intent = Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_EXTERNAL_CALL_START
                putExtra(EXTRA_SOURCE_TYPE, sourceType.dbValue)
                putExtra(EXTRA_CALLER_LABEL, label)
            }
            runCatching { context.startService(intent) }
        }

        fun notifyExternalCallEnded(context: Context) {
            if (_engineState.value !is RecordingEngineState.Recording) return
            val intent = Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_EXTERNAL_CALL_END
            }
            runCatching { context.startService(intent) }
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java) ?: return
                val monitorChannel = NotificationChannel(
                    CHANNEL_MONITOR,
                    context.getString(R.string.notif_channel_monitor),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_monitor_desc)
                }
                val recordingChannel = NotificationChannel(
                    CHANNEL_RECORDING,
                    context.getString(R.string.notif_channel_recording),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_recording_desc)
                }
                manager.createNotificationChannel(monitorChannel)
                manager.createNotificationChannel(recordingChannel)
            }
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, CallRecordingService::class.java).apply {
                this.action = action
            }
            if (action == ACTION_START_MONITORING || action == ACTION_START_MANUAL) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
