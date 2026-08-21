package com.linuxbr.mobile.terminal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.File
import java.util.UUID

class TerminalSessionManager {
    data class Session(val id: String, val label: String, val process: Process, val writer: OutputStreamWriter, val reader: BufferedReader, val environmentConfigured: Boolean)

    companion object {
        fun smokePassed(processAlive: Boolean, output: String): Boolean = processAlive && output.contains("__LINUXBR_READY__") && output.contains("/home/linuxbr") && output.contains("/bin/sh")
    }

    private val sessions = LinkedHashMap<String, Session>()

    suspend fun createSession(rootfs: File? = null, proot: File? = null): Session = withContext(Dispatchers.IO) {
        val linuxReady = rootfs?.isDirectory == true && proot?.isFile == true && proot.canExecute()
        val command = if (linuxReady) {
            arrayOf(proot!!.absolutePath, "-0", "-r", rootfs!!.absolutePath, "/bin/sh")
        } else {
            arrayOf("sh")
        }
        val builder = ProcessBuilder(*command).redirectErrorStream(true)
        if (linuxReady) {
            val home = File(rootfs, "home/linuxbr").apply { mkdirs() }
            val environment = builder.environment()
            environment["HOME"] = home.absolutePath
            environment["PATH"] = "${File(rootfs, "usr/local/bin").absolutePath}:${File(rootfs, "usr/bin").absolutePath}:${File(rootfs, "bin").absolutePath}"
            environment["LANG"] = "C.UTF-8"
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
        ).also { sessions[it.id] = it }
    }

    suspend fun execute(session: Session, command: String): String = withContext(Dispatchers.IO) {
        session.writer.append(command).append('\n').flush()
        val output = StringBuilder()
        val deadline = System.currentTimeMillis() + 1_500L
        while (System.currentTimeMillis() < deadline) {
            if (session.reader.ready()) output.append(session.reader.readLine()).append('\n') else break
        }
        output.toString().ifBlank { "Comando enviado. O processo continua em execução." }
    }

    fun close(session: Session) {
        session.process.destroy()
        sessions.remove(session.id)
    }

    fun closeAll() { sessions.values.forEach { it.process.destroy() }; sessions.clear() }
}
