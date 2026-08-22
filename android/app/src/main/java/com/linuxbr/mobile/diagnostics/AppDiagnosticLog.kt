package com.linuxbr.mobile.diagnostics

import android.content.Context
import android.net.Uri
import android.os.Build
import com.linuxbr.mobile.BuildConfig
import com.linuxbr.mobile.runtime.ProotRuntimeManager
import com.linuxbr.mobile.runtime.RuntimeOperationStateStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Journal local de diagnóstico com rotação; nenhuma linha contém dados de usuário deliberadamente. */
object AppDiagnosticLog {
    private const val MAX_FILE_BYTES = 1_048_576L
    private const val MAX_ENTRIES = 1_500
    private lateinit var logFile: File
    private lateinit var oldLogFile: File
    private val entries = ArrayDeque<String>()
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        runCatching {
            val dir = File(context.filesDir, "linuxbr/diagnostics").apply { mkdirs() }
            logFile = File(dir, "linuxbr.log")
            oldLogFile = File(dir, "linuxbr.previous.log")
            if (logFile.exists()) logFile.readLines().takeLast(MAX_ENTRIES).forEach(entries::addLast)
            initialized = true
        }
    }

    fun info(tag: String, message: String, attributes: Map<String, String> = emptyMap()) = append("INFO", tag, message, attributes)
    fun warning(tag: String, message: String, attributes: Map<String, String> = emptyMap()) = append("WARN", tag, message, attributes)
    fun error(tag: String, throwable: Throwable, attributes: Map<String, String> = emptyMap()) = append(
        "ERROR",
        tag,
        "${throwable.javaClass.simpleName}: ${throwable.message ?: "sem mensagem"}",
        attributes + mapOf("stack" to throwable.stackTraceToString().take(1_024)),
    )

    @Synchronized
    fun append(level: String, tag: String, message: String, attributes: Map<String, String> = emptyMap()) {
        if (!initialized) return
        runCatching {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val metadata = attributes.entries.joinToString(separator = ", ", prefix = " | ") { "${it.key}=${it.value.replace('\n', ' ')}" }.takeIf { attributes.isNotEmpty() }.orEmpty()
            val line = "[$timestamp] [$level] [$tag] $message$metadata"
            entries.addLast(line)
            while (entries.size > MAX_ENTRIES) entries.removeFirst()
            if (logFile.exists() && logFile.length() > MAX_FILE_BYTES) {
                oldLogFile.delete()
                logFile.renameTo(oldLogFile)
            }
            logFile.appendText("$line\n")
        }
    }

    fun recent(limit: Int = 200): List<String> = entries.takeLast(limit.coerceIn(1, MAX_ENTRIES))

    fun isReady(): Boolean = initialized

    fun writeExport(context: Context, destination: Uri): Boolean = runCatching {
        context.contentResolver.openOutputStream(destination)?.bufferedWriter()?.use { output ->
            output.appendLine("LinuxBR Mobile ${BuildConfig.VERSION_NAME} — Relatório de diagnóstico")
            output.appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            output.appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
            AppCrashJournal.pending()?.let { crash ->
                output.appendLine("Falha pendente: ${crash.exceptionClass} em ${crash.timestamp}")
                output.appendLine("Mensagem: ${crash.message}")
            }
            RuntimeOperationStateStore(context).load()?.let { operation ->
                output.appendLine("Bootstrap: ${operation.operationId} • ${operation.stage} • ABI ${operation.abi}")
                output.appendLine("Bootstrap mensagem: ${operation.message}")
            }
            ProotRuntimeManager(context).installed()?.let { runtime ->
                output.appendLine("PRoot: ${runtime.abi} • ${runtime.binary.absolutePath} • verificado=${runtime.verified}")
            } ?: output.appendLine("PRoot: não disponível; consultar entradas RuntimeBootstrap/ProotRuntime abaixo.")
            output.appendLine("--- logs ---")
            recent(MAX_ENTRIES).forEach(output::appendLine)
        } ?: return false
        info("DiagnosticLog", "Relatório exportado pelo usuário")
        true
    }.getOrDefault(false)
}
