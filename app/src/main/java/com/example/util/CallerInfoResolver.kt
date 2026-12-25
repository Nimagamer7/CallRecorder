package com.example.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class CallerInfo(
    val phoneNumber: String = "",
    val contactName: String = ""
)

object CallerInfoResolver {

    fun lookupContactName(context: Context, phoneNumber: String): String {
        val cleanNumber = phoneNumber.trim()
        if (cleanNumber.isEmpty()) return ""
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return ""

        return runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(cleanNumber)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }

    fun lookupLatestCallSince(context: Context, sinceTimestampMs: Long): CallerInfo {
        val hasCallLog = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCallLog) return CallerInfo()

        val number = runCatching {
            val projection = arrayOf(
                CallLog.Calls.NUMBER,
                CallLog.Calls.DATE,
                CallLog.Calls.CACHED_NAME
            )
            val selection = "${CallLog.Calls.DATE} >= ?"
            val selectionArgs = arrayOf((sinceTimestampMs - 15_000L).coerceAtLeast(0L).toString())
            val sortOrder = "${CallLog.Calls.DATE} DESC"

            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val rawNumber = cursor.getString(0).orEmpty().trim()
                    val cachedName = cursor.getString(2).orEmpty().trim()
                    return@runCatching rawNumber to cachedName
                }
                "" to ""
            } ?: ("" to "")
        }.getOrDefault("" to "")

        val resolvedNumber = number.first
        val resolvedName = number.second.ifBlank {
            if (resolvedNumber.isNotBlank()) lookupContactName(context, resolvedNumber) else ""
        }
        return CallerInfo(phoneNumber = resolvedNumber, contactName = resolvedName)
    }
}
