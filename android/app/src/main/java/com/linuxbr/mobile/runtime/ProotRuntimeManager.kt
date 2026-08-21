package com.linuxbr.mobile.runtime

import android.content.Context
import com.linuxbr.mobile.download.DownloadProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ProotRuntime(val binary: File, val abi: String, val sha256: String, val verified: Boolean)

sealed interface ProotInstallResult {
    data class Success(val runtime: ProotRuntime) : ProotInstallResult
    data class Failure(val message: String) : ProotInstallResult
}

/** Baixa PRoot somente quando necessário e verifica HTTPS, ELF e arquitetura antes de habilitá-lo. */
class ProotRuntimeManager(private val context: Context) {
    private val runtimeDir = File(context.filesDir, "linuxbr/runtime").apply { mkdirs() }

    companion object {
        fun defaultUrlFor(abi: String): String? = when (abi) {
            "arm64-v8a" -> "https://skirsten.github.io/proot-portable-android-binaries/aarch64/proot"
            "armeabi-v7a" -> "https://skirsten.github.io/proot-portable-android-binaries/armv7/proot"
            "x86_64" -> "https://skirsten.github.io/proot-portable-android-binaries/x86_64/proot"
            "x86" -> "https://skirsten.github.io/proot-portable-android-binaries/x86/proot"
            else -> null
        }
    }

    fun installed(): ProotRuntime? {
        val binary = File(runtimeDir, "proot")
        val metadata = File(runtimeDir, "proot.properties")
        if (!binary.isFile || !binary.canExecute() || !metadata.isFile) return null
        val fields = metadata.readLines().mapNotNull { it.split('=', limit = 2).takeIf { pair -> pair.size == 2 }?.let { it[0] to it[1] } }.toMap()
        return ProotRuntime(binary, fields["abi"] ?: "unknown", fields["sha256"] ?: "", fields["verified"] == "true")
    }

    suspend fun install(
        abi: String,
        url: String? = defaultUrlFor(abi),
        expectedSha256: String? = null,
        onProgress: (DownloadProgress) -> Unit = {},
    ): ProotInstallResult = withContext(Dispatchers.IO) {
        val sourceUrl = url ?: return@withContext ProotInstallResult.Failure("ABI não suportada para PRoot")
        val uri = runCatching { URI(sourceUrl) }.getOrNull() ?: return@withContext ProotInstallResult.Failure("URL PRoot inválida")
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) return@withContext ProotInstallResult.Failure("PRoot deve usar uma fonte HTTPS")
        val temporary = File(runtimeDir, "proot.part")
        val binary = File(runtimeDir, "proot")
        val connection = runCatching { uri.toURL().openConnection() as HttpURLConnection }.getOrElse { return@withContext ProotInstallResult.Failure(it.message ?: "Falha de conexão") }
        try {
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = true
            connection.connect()
            if (connection.responseCode !in 200..299) return@withContext ProotInstallResult.Failure("Fonte PRoot retornou HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var received = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        onProgress(DownloadProgress("proot", received, total))
                    }
                }
            }
            if (!isExpectedElf(temporary, abi)) return@withContext ProotInstallResult.Failure("O arquivo baixado não é um ELF compatível com $abi")
            val hash = sha256(temporary)
            if (expectedSha256 != null && !hash.equals(expectedSha256, true)) return@withContext ProotInstallResult.Failure("Checksum PRoot não confere")
            binary.delete()
            if (!temporary.renameTo(binary) || !binary.setExecutable(true, false)) return@withContext ProotInstallResult.Failure("Não foi possível preparar o executável PRoot")
            val smoke = runCatching {
                val process = ProcessBuilder(binary.absolutePath, "--version").redirectErrorStream(true).start()
                process.waitFor(4, TimeUnit.SECONDS) && process.exitValue() == 0
            }.getOrDefault(false)
            File(runtimeDir, "proot.properties").writeText("abi=$abi\nsha256=$hash\nverified=$smoke\nsource=$sourceUrl\n")
            if (!smoke) return@withContext ProotInstallResult.Failure("PRoot foi baixado, mas falhou no teste de execução")
            ProotInstallResult.Success(ProotRuntime(binary, abi, hash, true))
        } catch (error: Exception) {
            temporary.delete()
            ProotInstallResult.Failure(error.message ?: "Falha ao instalar PRoot")
        } finally {
            connection.disconnect()
        }
    }

    private fun isExpectedElf(file: File, abi: String): Boolean {
        val header = ByteArray(20)
        val read = FileInputStream(file).use { it.read(header) }
        if (read < 20 || header[0] != 0x7f.toByte() || header[1] != 'E'.code.toByte() || header[2] != 'L'.code.toByte() || header[3] != 'F'.code.toByte()) return false
        val machine = (header[18].toInt() and 0xff) or ((header[19].toInt() and 0xff) shl 8)
        return when (abi) {
            "arm64-v8a" -> machine == 183
            "armeabi-v7a" -> machine == 40
            "x86" -> machine == 3
            "x86_64" -> machine == 62
            else -> false
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
