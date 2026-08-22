package com.linuxbr.mobile.terminal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.File
import java.util.UUID

class TerminalSessionManager {
    data class Session(
        val id: String,
        val label: String,
        val process: Process,
        val writer: OutputStreamWriter,
        val reader: BufferedReader,
        val environmentConfigured: Boolean,
        val requestedRootfs: File? = null,
        val commandMutex: Mutex = Mutex(),
    )
    data class CommandResult(val output: String, val exitCode: Int?, val timedOut: Boolean) {
        val succeeded: Boolean get() = !timedOut && exitCode == 0
    }

    companion object {
        fun smokePassed(processAlive: Boolean, output: String): Boolean =
            processAlive && output.contains("__LINUXBR_READY__") && output.contains("/home/linuxbr") &&
                (output.contains("/bin/sh") || output.contains("/usr/bin/sh"))

        fun linuxEnvironment(): Map<String, String> = mapOf(
            "HOME" to "/home/linuxbr",
            "PATH" to "/usr/local/bin:/usr/bin:/bin",
            "LANG" to "C.UTF-8",
            "TERM" to "xterm-256color",
            "TMPDIR" to "/tmp",
            "PROOT_TMP_DIR" to "/tmp",
            "XDG_RUNTIME_DIR" to "/tmp/runtime-linuxbr",
            "DISPLAY" to ":0",
        )

        fun exitCodeFrom(output: String): Int? = Regex("__LINUXBR_EXIT__:(\\d+)").find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private val sessions = LinkedHashMap<String, Session>()

    suspend fun createSession(rootfs: File? = null, proot: File? = null, bindMounts: Map<String, String> = emptyMap()): Session = withContext(Dispatchers.IO) {
        val linuxReady = rootfs?.isDirectory == true && proot?.isFile == true && proot.canExecute()
        val command = if (linuxReady) {
            buildList {
                add(proot!!.absolutePath)
                add("-0")
                add("-r")
                add(rootfs!!.absolutePath)
                bindMounts.forEach { (host, guest) ->
                    require(File(host).isDirectory && guest.startsWith('/') && !guest.contains("..")) { "Bind mount inválido" }
                    add("-b")
                    add("$host:$guest")
                }
                add("/bin/sh")
            }.toTypedArray()
        } else {
            arrayOf("sh")
        }
        val builder = ProcessBuilder(*command).redirectErrorStream(true)
        if (linuxReady) {
            File(rootfs, "home/linuxbr").apply { mkdirs() }
            File(rootfs, "tmp/runtime-linuxbr").apply { mkdirs() }
            val environment = builder.environment()
            environment.putAll(linuxEnvironment())
        }
        val process = builder.start()
        val writer = OutputStreamWriter(process.outputStream)
        val reader = BufferedReader(InputStreamReader(process.inputStream))
        val smokeOutput = if (linuxReady) {
            val dollar = '$'
            writer.append("printf '__LINUXBR_READY__:%s:%s\\n' \"${dollar}HOME\" \"${dollar}(command -v sh)\"\\n").flush()
            val output = StringBuilder()
            val deadline = System.currentTimeMillis() + 2_000L
            while (System.currentTimeMillis() < deadline) {
                if (reader.ready()) output.append(reader.readLine()).append('\n') else Thread.sleep(20L)
            }
            output.toString()
        } else ""
        val environmentConfigured = smokePassed(process.isAlive, smokeOutput)
        Session(
            id = UUID.randomUUID().toString(),
            label = if (environmentConfigured) "Linux rootfs ${sessions.size + 1}" else "Android host ${sessions.size + 1}",
            process = process,
            writer = writer,
            reader = reader,
            environmentConfigured = environmentConfigured,
            requestedRootfs = rootfs,
        ).also { sessions[it.id] = it }
    }

    suspend fun execute(session: Session, command: String): String = withContext(Dispatchers.IO) {
        session.commandMutex.withLock {
            session.writer.append(command).append('\n').flush()
            val output = StringBuilder()
            val deadline = System.currentTimeMillis() + 1_500L
            while (System.currentTimeMillis() < deadline) {
                if (session.reader.ready()) output.append(session.reader.readLine()).append('\n') else break
            }
            output.toString().ifBlank { "Comando enviado. O processo continua em execução." }
        }
    }

    suspend fun executeAndWait(session: Session, command: String, timeoutMillis: Long = 300_000L): CommandResult = withContext(Dispatchers.IO) {
        session.commandMutex.withLock {
            val marker = "__LINUXBR_EXIT__"
            session.writer.append("{\n").append(command).append("\n}; __linuxbr_status=\$?; printf '").append(marker).append(":%s\\n' \"\$__linuxbr_status\"\n").flush()
            val output = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMillis
            while (System.currentTimeMillis() < deadline) {
                if (session.reader.ready()) {
                    output.append(session.reader.readLine()).append('\n')
                    if (output.contains(marker)) break
                } else Thread.sleep(40L)
            }
            val text = output.toString()
            CommandResult(text, exitCodeFrom(text), !text.contains(marker))
        }
    }

    fun close(session: Session) {
        session.process.destroy()
        sessions.remove(session.id)
    }

    fun closeAll() { sessions.values.forEach { it.process.destroy() }; sessions.clear() }
}
