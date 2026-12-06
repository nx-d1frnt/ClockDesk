package com.nxd1frnt.clockdesk2.utils

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Persists the most recent crash report in app-internal storage so both the
 * `:crash` process and the main process can safely read/update it.
 */
object CrashReportStore {

    private const val FILE_NAME = "last_crash.json"
    private const val RAPID_CRASH_WINDOW_MS = 20_000L
    private const val MAX_RAPID_CRASHES_FOR_AUTO_RESTART = 2

    data class SavedCrash(
        val stackTrace: String,
        val threadName: String,
        val exceptionClass: String,
        val exceptionMessage: String,
        val timestampMs: Long,
        val unacknowledged: Boolean,
        val consecutiveRapidCrashes: Int
    )

    fun saveCrash(
        context: Context,
        stackTrace: String,
        threadName: String,
        exceptionClass: String,
        exceptionMessage: String,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        val previous = readRaw(context)
        val rapidCount = if (previous != null && (nowMs - previous.timestampMs) in 0 until RAPID_CRASH_WINDOW_MS) {
            previous.consecutiveRapidCrashes + 1
        } else {
            1
        }

        val json = JSONObject().apply {
            put("stackTrace", stackTrace)
            put("threadName", threadName)
            put("exceptionClass", exceptionClass)
            put("exceptionMessage", exceptionMessage)
            put("timestampMs", nowMs)
            put("unacknowledged", true)
            put("consecutiveRapidCrashes", rapidCount)
        }

        writeRaw(context, json)
        return rapidCount
    }

    fun shouldAutoRestart(consecutiveRapidCrashes: Int, timeoutSeconds: Int): Boolean {
        return timeoutSeconds > 0 && consecutiveRapidCrashes < MAX_RAPID_CRASHES_FOR_AUTO_RESTART
    }

    fun getUnacknowledgedCrash(context: Context): SavedCrash? {
        val saved = readRaw(context) ?: return null
        return if (saved.unacknowledged) saved else null
    }

    fun markAcknowledged(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return
        try {
            val json = JSONObject(file.readText())
            if (json.optBoolean("unacknowledged", false)) {
                json.put("unacknowledged", false)
                writeRaw(context, json)
            }
        } catch (_: Exception) {
        }
    }

    private fun readRaw(context: Context): SavedCrash? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return null
        return try {
            val json = JSONObject(file.readText())
            SavedCrash(
                stackTrace = json.optString("stackTrace", ""),
                threadName = json.optString("threadName", "Unknown"),
                exceptionClass = json.optString("exceptionClass", "Unknown"),
                exceptionMessage = json.optString("exceptionMessage", "No message"),
                timestampMs = json.optLong("timestampMs", 0L),
                unacknowledged = json.optBoolean("unacknowledged", false),
                consecutiveRapidCrashes = json.optInt("consecutiveRapidCrashes", 1)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun writeRaw(context: Context, json: JSONObject) {
        try {
            val file = File(context.filesDir, FILE_NAME)
            file.writeText(json.toString())
        } catch (_: Exception) {
        }
    }
}
