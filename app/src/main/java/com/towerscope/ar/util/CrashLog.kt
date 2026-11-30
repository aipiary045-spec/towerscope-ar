package com.towerscope.ar.util

import android.content.Context
import android.util.Log
import com.towerscope.ar.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the most recent crash on disk so it can be read back on the next launch
 * instead of vanishing with the process. There is no crash reporting backend, so
 * this file plus the version line is the only record a field crash leaves.
 */
object CrashLog {

    private const val FILE_NAME = "last-crash.txt"
    private const val TAG = "TowerScope"

    /** Chains onto whatever handler is installed so the system still reports the crash. */
    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { record(appContext, error) }
                .onFailure { Log.e(TAG, "could not record crash", it) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun record(context: Context, error: Throwable) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val body = buildString {
            appendLine("$stamp · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            append(Log.getStackTraceString(error))
        }
        File(context.filesDir, FILE_NAME).writeText(body)
    }

    /** Full trace of the last crash, or null when the app has not crashed since install. */
    fun last(context: Context): String? = runCatching {
        File(context.filesDir, FILE_NAME)
            .takeIf { it.isFile }
            ?.readText()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** First line only: timestamp, version and exception type. */
    fun lastSummary(context: Context): String? =
        last(context)?.lineSequence()?.firstOrNull()
}
