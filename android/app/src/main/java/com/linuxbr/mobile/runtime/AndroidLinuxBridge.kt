package com.linuxbr.mobile.runtime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import com.linuxbr.mobile.terminal.TerminalSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.Base64

class AndroidLinuxBridge(context: Context, sharedDirectory: File) {
    private val appContext = context.applicationContext
    private val bridgeDirectory = File(sharedDirectory, ".linuxbr").apply { mkdirs() }
    private val clipboardFile = File(bridgeDirectory, "clipboard.txt")
    private val microphoneFile = File(bridgeDirectory, "microphone.wav")
    private val inputQueueFile = File(bridgeDirectory, "input-queue.log")

    fun exportAndroidClipboard(): Boolean {
        val clipboard = appContext.getSystemService(ClipboardManager::class.java) ?: return false
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(appContext)?.toString() ?: return false
        clipboardFile.writeText(text)
        return true
    }

    fun importLinuxClipboard(): Boolean {
        if (!clipboardFile.isFile) return false
        val clipboard = appContext.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText("LinuxBR Linux", clipboardFile.readText()))
        return true
    }

    fun hasMicrophonePermission(): Boolean = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    suspend fun recordWav(seconds: Int = 5): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                throw SecurityException("Permissão de microfone não concedida")
            }
            val sampleRate = 44_100
            val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            require(minBuffer > 0) { "Microfone indisponível" }
            val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuffer * 2)
            try {
                require(recorder.state == AudioRecord.STATE_INITIALIZED) { "Não foi possível iniciar o microfone" }
                microphoneFile.outputStream().use { output ->
                    output.write(ByteArray(44))
                    val buffer = ByteArray(minBuffer)
                    var recording = false
                    try {
                        recorder.startRecording()
                        recording = true
                        val deadline = System.currentTimeMillis() + seconds.coerceIn(1, 60) * 1_000L
                        while (System.currentTimeMillis() < deadline) {
                            val count = recorder.read(buffer, 0, buffer.size)
                            if (count > 0) output.write(buffer, 0, count)
                        }
                    } finally {
                        if (recording) recorder.stop()
                    }
                }
                writeWavHeader(microphoneFile, sampleRate)
                microphoneFile
            } finally {
                recorder.release()
            }
        }
    }

    fun linuxPaths(): Map<String, String> = mapOf("clipboard" to "/mnt/shared/.linuxbr/clipboard.txt", "microphone" to "/mnt/shared/.linuxbr/microphone.wav")

    suspend fun sendCommand(session: TerminalSessionManager.Session, terminal: TerminalSessionManager, command: String): TerminalSessionManager.CommandResult {
        require(command.isNotBlank()) { "Comando vazio" }
        inputQueueFile.appendText("${System.currentTimeMillis()}\t$command\n")
        return terminal.executeAndWait(session, decodeAndRun(command))
    }

    suspend fun smokeTest(session: TerminalSessionManager.Session, terminal: TerminalSessionManager): TerminalSessionManager.CommandResult =
        sendCommand(session, terminal, "printf __LINUXBR_ANDROID_INPUT_OK__")

    private fun writeWavHeader(file: File, sampleRate: Int) {
        val dataSize = (file.length() - 44L).coerceAtLeast(0L).toInt()
        RandomAccessFile(file, "rw").use { wav ->
            wav.seek(0)
            wav.writeBytes("RIFF")
            wav.writeInt(Integer.reverseBytes(36 + dataSize))
            wav.writeBytes("WAVEfmt ")
            wav.writeInt(Integer.reverseBytes(16))
            wav.writeShort(java.lang.Short.reverseBytes(1).toInt())
            wav.writeShort(java.lang.Short.reverseBytes(1).toInt())
            wav.writeInt(Integer.reverseBytes(sampleRate))
            wav.writeInt(Integer.reverseBytes(sampleRate * 2))
            wav.writeShort(java.lang.Short.reverseBytes(2).toInt())
            wav.writeShort(java.lang.Short.reverseBytes(16).toInt())
            wav.writeBytes("data")
            wav.writeInt(Integer.reverseBytes(dataSize))
        }
    }

    companion object {
        fun smokePassed(result: TerminalSessionManager.CommandResult): Boolean =
            result.succeeded && result.output.contains("__LINUXBR_ANDROID_INPUT_OK__")

        fun decodeAndRun(command: String): String {
            val encoded = Base64.getEncoder().encodeToString(command.toByteArray(Charsets.UTF_8))
            return "printf '%s' '$encoded' | base64 -d | /bin/sh"
        }
    }
}
