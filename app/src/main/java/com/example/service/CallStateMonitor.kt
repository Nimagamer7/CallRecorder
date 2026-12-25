package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.data.model.CallSourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Creator Program-compliant call detector:
 * - SIM calls via TelephonyCallback / PhoneStateListener (READ_PHONE_STATE only; no READ_CALL_LOG).
 * - VoIP / internet calls via AudioManager mode transitions (MODE_IN_COMMUNICATION / MODE_IN_CALL).
 */
class CallStateMonitor(
    private val context: Context,
    private val onCallStarted: (CallSourceType) -> Unit,
    private val onCallEnded: (CallSourceType) -> Unit
) {
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var simCallbackApi31: Any? = null
    @Suppress("DEPRECATION")
    private var phoneStateListenerLegacy: PhoneStateListener? = null
    private var audioModeListenerApi31: Any? = null
    private var pollingJob: Job? = null
    private var endDebounceJob: Job? = null

    private var monitorSim = true
    private var monitorVoip = true
    private var activeCallSource: CallSourceType? = null
    private var started = false

    fun updateTriggers(simEnabled: Boolean, voipEnabled: Boolean) {
        monitorSim = simEnabled
        monitorVoip = voipEnabled
    }

    fun start(simEnabled: Boolean, voipEnabled: Boolean) {
        monitorSim = simEnabled
        monitorVoip = voipEnabled
        if (started) return
        started = true

        registerTelephonyMonitor()
        registerAudioModeMonitor()
    }

    fun stop() {
        if (!started) return
        started = false
        endDebounceJob?.cancel()
        endDebounceJob = null
        pollingJob?.cancel()
        pollingJob = null

        unregisterTelephonyMonitor()
        unregisterAudioModeMonitor()
        activeCallSource = null
    }

    private fun registerTelephonyMonitor() {
        val hasPhonePerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val tm = telephonyManager ?: return
        if (!hasPhonePerm) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    handleSimState(state)
                }
            }
            runCatching {
                tm.registerTelephonyCallback(context.mainExecutor, callback)
                simCallbackApi31 = callback
            }
        } else {
            @Suppress("DEPRECATION")
            val listener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (!phoneNumber.isNullOrBlank()) {
                        CallRecordingService.updateActivePhoneNumber(phoneNumber, context)
                    }
                    handleSimState(state)
                }
            }
            @Suppress("DEPRECATION")
            runCatching {
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                phoneStateListenerLegacy = listener
            }
        }
    }

    private fun unregisterTelephonyMonitor() {
        val tm = telephonyManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (simCallbackApi31 as? TelephonyCallback)?.let { cb ->
                runCatching { tm.unregisterTelephonyCallback(cb) }
            }
            simCallbackApi31 = null
        } else {
            @Suppress("DEPRECATION")
            phoneStateListenerLegacy?.let { listener ->
                runCatching { tm.listen(listener, PhoneStateListener.LISTEN_NONE) }
            }
            phoneStateListenerLegacy = null
        }
    }

    private fun registerAudioModeMonitor() {
        val mgr = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = AudioManager.OnModeChangedListener { mode ->
                handleAudioMode(mode)
            }
            runCatching {
                mgr.addOnModeChangedListener(context.mainExecutor, listener)
                audioModeListenerApi31 = listener
            }
            handleAudioMode(mgr.mode)
        } else {
            pollingJob = scope.launch {
                var lastMode = AudioManager.MODE_NORMAL
                while (isActive && started) {
                    val current = mgr.mode
                    if (current != lastMode) {
                        lastMode = current
                        handleAudioMode(current)
                    }
                    delay(1200L)
                }
            }
        }
    }

    private fun unregisterAudioModeMonitor() {
        val mgr = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (audioModeListenerApi31 as? AudioManager.OnModeChangedListener)?.let { listener ->
                runCatching { mgr.removeOnModeChangedListener(listener) }
            }
            audioModeListenerApi31 = null
        }
    }

    private fun handleSimState(state: Int) {
        if (!monitorSim) return
        when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                endDebounceJob?.cancel()
                if (activeCallSource != CallSourceType.SIM_CALL) {
                    activeCallSource = CallSourceType.SIM_CALL
                    onCallStarted(CallSourceType.SIM_CALL)
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (activeCallSource == CallSourceType.SIM_CALL) {
                    scheduleCallEnd(CallSourceType.SIM_CALL)
                }
            }
        }
    }

    private fun handleAudioMode(mode: Int) {
        when (mode) {
            AudioManager.MODE_IN_CALL -> {
                if (monitorSim && activeCallSource == null) {
                    endDebounceJob?.cancel()
                    activeCallSource = CallSourceType.SIM_CALL
                    onCallStarted(CallSourceType.SIM_CALL)
                }
            }
            AudioManager.MODE_IN_COMMUNICATION -> {
                if (monitorVoip && activeCallSource == null) {
                    endDebounceJob?.cancel()
                    activeCallSource = CallSourceType.VOIP_CALL
                    onCallStarted(CallSourceType.VOIP_CALL)
                }
            }
            AudioManager.MODE_NORMAL -> {
                val active = activeCallSource
                if (active == CallSourceType.VOIP_CALL) {
                    scheduleCallEnd(CallSourceType.VOIP_CALL)
                } else if (active == CallSourceType.SIM_CALL) {
                    val simIdle = runCatching {
                        telephonyManager?.callState == TelephonyManager.CALL_STATE_IDLE
                    }.getOrDefault(true)
                    if (simIdle) {
                        scheduleCallEnd(CallSourceType.SIM_CALL)
                    }
                }
            }
        }
    }

    private fun scheduleCallEnd(sourceType: CallSourceType) {
        endDebounceJob?.cancel()
        endDebounceJob = scope.launch {
            delay(1400L)
            if (activeCallSource == sourceType) {
                activeCallSource = null
                onCallEnded(sourceType)
            }
        }
    }
}
