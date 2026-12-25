package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Legacy receiver for API 24-28 outgoing SIM number detection.
 * On API 29+, CallRecordingService resolves numbers via READ_CALL_LOG.
 */
class OutgoingCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != Intent.ACTION_NEW_OUTGOING_CALL) return
        val number = intent.getStringExtra(Intent.EXTRA_PHONE_NUMBER)?.trim().orEmpty()
        if (number.isNotEmpty()) {
            CallRecordingService.updateActivePhoneNumber(number, context)
        }
    }
}
