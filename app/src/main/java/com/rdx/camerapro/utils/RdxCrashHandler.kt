package com.rdx.camerapro.utils

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RdxCrashHandler {
    private const val TAG = "RDXCrashHandler"
    private const val LOG_FILE = "rdx_last_crash.log"

    fun install(context: Context) {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val stackTrace = Log.getStackTraceString(throwable)
                val logFile = File(context.cacheDir, LOG_FILE)
                logFile.writeText("[$timestamp] Thread=${thread.name}\n$stackTrace\n")
                Log.e(TAG, "Captured crash: ${throwable.message}")
            } catch (_: Exception) {
                // Swallow secondary failure during crash handling
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    fun getLastCrashLog(context: Context): String? {
        return try {
            val file = File(context.cacheDir, LOG_FILE)
            if (file.exists()) file.readText() else null
        } catch (_: Exception) {
            null
        }
    }
}
