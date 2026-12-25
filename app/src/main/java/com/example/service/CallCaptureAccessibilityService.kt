package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.model.CallSourceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional user-enabled AccessibilityService focused strictly on SIM dialer
 * call state detection and visible caller label extraction on-device.
 */
class CallCaptureAccessibilityService : AccessibilityService() {

    private var lastReportedPackage: String = ""
    private var lastSimCallActive: Boolean = false
    private val knownDialerHints = listOf(
        "incallui",
        "dialer",
        "telecom",
        "phone",
        "miui.voiceassist",
        "com.android.contacts",
        "com.xiaomi"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString()?.lowercase().orEmpty()
        if (pkg.isEmpty() || pkg == packageName) return

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val isInSimCall = audioManager?.mode == AudioManager.MODE_IN_CALL
        val isDialerPackage = knownDialerHints.any { pkg.contains(it) }

        if (isDialerPackage) {
            lastReportedPackage = pkg
            val callerCandidate = extractCallerHint(rootInActiveWindow)
            if (callerCandidate.isNotBlank()) {
                _detectedCallerLabel.value = callerCandidate
            }
        }

        if (isInSimCall && !lastSimCallActive) {
            lastSimCallActive = true
            CallRecordingService.notifyExternalCallStarted(
                applicationContext,
                CallSourceType.SIM_CALL,
                _detectedCallerLabel.value
            )
        } else if (!isInSimCall && lastSimCallActive) {
            lastSimCallActive = false
            CallRecordingService.notifyExternalCallEnded(applicationContext)
            _detectedCallerLabel.value = ""
        } else if (isInSimCall && isDialerPackage && _detectedCallerLabel.value.isNotBlank()) {
            CallRecordingService.updateCallerLabelIfActive(_detectedCallerLabel.value)
        }
    }

    private fun extractCallerHint(root: AccessibilityNodeInfo?): String {
        if (root == null) return ""
        val idCandidates = listOf(
            "contactgrid_contact_name",
            "caller_name",
            "contact_name",
            "call_screen_name",
            "name",
            "title"
        )
        for (suffix in idCandidates) {
            val nodes = runCatching {
                root.findAccessibilityNodeInfosByViewId("${lastReportedPackage}:id/$suffix")
            }.getOrNull().orEmpty()
            for (node in nodes) {
                val txt = node.text?.toString()?.trim().orEmpty()
                if (isReasonableCallerLabel(txt)) return txt
            }
        }
        return ""
    }

    private fun isReasonableCallerLabel(text: String): Boolean {
        if (text.length !in 3..42) return false
        val lower = text.lowercase()
        val ignored = listOf(
            "mute", "speaker", "hold", "keypad", "dial", "calling",
            "ringing", "connected", "end call", "record", "bluetooth",
            "بی‌صدا", "بلندگو", "صفحه‌کلید", "در حال تماس", "پایان تماس", "انتظار"
        )
        if (ignored.any { lower.contains(it) }) return false
        if (text.matches(Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$"))) return false
        return true
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        _isConnected.value = false
        super.onDestroy()
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _detectedCallerLabel = MutableStateFlow("")
        val detectedCallerLabel: StateFlow<String> = _detectedCallerLabel.asStateFlow()

        fun isServiceEnabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, CallCaptureAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = ComponentName.unflattenFromString(splitter.next())
                if (component == expected) return true
            }
            return false
        }
    }
}
