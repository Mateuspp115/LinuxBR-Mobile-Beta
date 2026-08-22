package com.linuxbr.mobile.diagnostics

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PendingCrash(
    val message: String,
    val exceptionClass: String,
    val threadName: String,
    val timestamp: String,
    val appVersion: String,
    val stackTrace: String,
    val consecutiveCount: Int,
)

/**
 * Journal local e redundante de falhas. O handler apenas registra e delega ao Android;
 * ele nunca abre tela, dorme a thread ou encerra o processo manualmente.
 */
object AppCrashJournal {
    private const val PREFS = "linuxbr_crash_journal"
    private const val KEY_PENDING = "pending"
    private const val KEY_MESSAGE = "message"
    private const val KEY_EXCEPTION = "exception"
    private const val KEY_THREAD = "thread"
    private const val KEY_TIMESTAMP = "timestamp"
    private const val KEY_VERSION = "version"
    private const val KEY_STACK = "stack"
    private const val KEY_COUNT = "count"
    private const val FILE_NAME = "latest_crash.txt"
    private const val MAX_STACK_CHARS = 8_192

    private lateinit var preferences: SharedPreferences
    private lateinit var journalFile: File
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        runCatching {
            preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            journalFile = File(context.filesDir, "linuxbr/diagnostics/$FILE_NAME").apply { parentFile?.mkdirs() }
            initialized = true
        }
    }

    @Synchronized
    fun record(throwable: Throwable, threadName: String, appVersion: String) {
        if (!initialized) return
        runCatching {
            val stack = StringWriter().also { writer -> throwable.printStackTrace(PrintWriter(writer)) }.toString().take(MAX_STACK_CHARS)
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val message = throwable.message ?: "Falha sem mensagem (${throwable.javaClass.simpleName})"
            val count = preferences.getInt(KEY_COUNT, 0) + 1
            preferences.edit()
                .putBoolean(KEY_PENDING, true)
                .putString(KEY_MESSAGE, message)
                .putString(KEY_EXCEPTION, throwable.javaClass.name)
                .putString(KEY_THREAD, threadName)
                .putString(KEY_TIMESTAMP, timestamp)
                .putString(KEY_VERSION, appVersion)
                .putString(KEY_STACK, stack)
                .putInt(KEY_COUNT, count)
                .commit()
            writeFile(PendingCrash(message, throwable.javaClass.name, threadName, timestamp, appVersion, stack, count))
        }
    }

    fun pending(): PendingCrash? {
        if (!initialized || !preferences.getBoolean(KEY_PENDING, false)) return null
        return PendingCrash(
            message = preferences.getString(KEY_MESSAGE, "Falha sem mensagem") ?: "Falha sem mensagem",
            exceptionClass = preferences.getString(KEY_EXCEPTION, "") ?: "",
            threadName = preferences.getString(KEY_THREAD, "") ?: "",
            timestamp = preferences.getString(KEY_TIMESTAMP, "") ?: "",
            appVersion = preferences.getString(KEY_VERSION, "") ?: "",
            stackTrace = preferences.getString(KEY_STACK, "") ?: "",
            consecutiveCount = preferences.getInt(KEY_COUNT, 1),
        )
    }

    fun clearPending() {
        if (!initialized) return
        runCatching {
            preferences.edit().putBoolean(KEY_PENDING, false).putInt(KEY_COUNT, 0).apply()
            journalFile.delete()
        }
    }

    fun journalFile(): File? = if (initialized) journalFile else null

    fun isReady(): Boolean = initialized

    private fun writeFile(crash: PendingCrash) {
        val temporary = File(journalFile.parentFile, "$FILE_NAME.part")
        temporary.writeText(
            buildString {
                appendLine("version=${crash.appVersion}")
                appendLine("timestamp=${crash.timestamp}")
                appendLine("thread=${crash.threadName}")
                appendLine("exception=${crash.exceptionClass}")
                appendLine("count=${crash.consecutiveCount}")
                appendLine("message=${crash.message}")
                appendLine("--- stack ---")
                append(crash.stackTrace)
            },
        )
        if (journalFile.exists()) journalFile.delete()
        temporary.renameTo(journalFile)
    }
}
