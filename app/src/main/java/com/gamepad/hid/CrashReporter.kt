package com.gamepad.hid

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight uncaught exception recorder storing the most recent crash stack trace
 * in internal storage (`filesDir/last_crash.txt`) so device-specific issues can be
 * viewed and copied cleanly on the next launch.
 */
object CrashReporter {
    private const val CRASH_FILE_NAME = "last_crash.txt"
    private const val MAX_TRACE_CHARS = 32_768
    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrash(appContext, thread, throwable)
            } catch (_: Throwable) {
                // Never throw from inside the crash handler itself.
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun formatCrashReport(
        threadName: String,
        throwable: Throwable,
        manufacturer: String = Build.MANUFACTURER ?: "unknown",
        model: String = Build.MODEL ?: "unknown",
        sdkInt: Int = Build.VERSION.SDK_INT,
        appVersion: String = BuildConfig.VERSION_NAME,
        timestampMs: Long = System.currentTimeMillis(),
    ): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(timestampMs))
        val header = buildString {
            appendLine("Time: $stamp")
            appendLine("App: v$appVersion (SDK $sdkInt)")
            appendLine("Device: $manufacturer $model")
            appendLine("Thread: $threadName")
            appendLine("---")
        }
        return (header + sw.toString()).take(MAX_TRACE_CHARS)
    }

    private fun writeCrash(context: Context, thread: Thread, throwable: Throwable) {
        val file = File(context.filesDir, CRASH_FILE_NAME)
        val report = formatCrashReport(thread.name, throwable)
        file.writeText(report, Charsets.UTF_8)
    }

    fun readLastCrash(context: Context): String? = try {
        val file = File(context.filesDir, CRASH_FILE_NAME)
        if (file.exists() && file.length() > 0L) {
            file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }

    fun clearLastCrash(context: Context) {
        try {
            val file = File(context.filesDir, CRASH_FILE_NAME)
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Throwable) {
        }
    }
}
