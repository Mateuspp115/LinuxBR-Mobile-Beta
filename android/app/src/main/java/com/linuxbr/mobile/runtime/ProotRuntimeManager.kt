package com.linuxbr.mobile.runtime

import android.content.Context
import android.os.Build
import com.linuxbr.mobile.diagnostics.AppDiagnosticLog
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

private data class ProotSmokeTest(
    val passed: Boolean,
    val completed: Boolean,
    val exitCode: Int?,
    val output: String,
    val exception: String?,
)

sealed interface ProotInstallResult {
    data class Success(val runtime: ProotRuntime) : ProotInstallResult
    data class Failure(val message: String) : ProotInstallResult
}

/** Baixa PRoot somente quando necessário e verifica HTTPS, hash, ELF e arquitetura antes de habilitá-lo. */
class ProotRuntimeManager(private val context: Context) {
    private val runtimeDir = File(context.filesDir, "linuxbr/runtime").apply { mkdirs() }
    private val metadataFile = File(runtimeDir, "proot.properties")

    internal fun contextForBootstrap(): Context = context

    companion object {
        fun defaultUrlFor(abi: String): String? = when (abi) {
            "arm64-v8a" -> "https://skirsten.github.io/proot-portable-android-binaries/aarch64/proot"
            "armeabi-v7a" -> "https://skirsten.github.io/proot-portable-android-binaries/armv7/proot"
            "x86_64" -> "https://skirsten.github.io/proot-portable-android-binaries/x86_64/proot"
            "x86" -> "https://skirsten.github.io/proot-portable-android-binaries/x86/proot"
            else -> null
        }

        fun trustedSha256For(abi: String): String? = when (abi) {
            "arm64-v8a" -> "c902f35b3bce4013d2e78e3bf360b606523d55ab7b907578938577b243bfca38"
            "armeabi-v7a" -> "b1c480fc72563cc2cd7e2b0d13699b03084ec55e6ae2e71e3ceeeaea85929831"
            "x86_64" -> "8cda1248b1fd6cedd7c7f8ed5173db64ef335798b7726adc8d0684b2141faa7b"
            "x86" -> "d037bd16c948fcfc14271684b08c6660e8f08b55487a63a752a657f9fee68461"
            else -> null
        }

        internal fun prefersNativeBundledRuntime(deviceAbis: Array<String>?, requestedAbi: String): Boolean =
            deviceAbis?.firstOrNull() == requestedAbi

        internal fun filesDirFallbackIsForbidden(deviceAbis: Array<String>?, requestedAbi: String): Boolean =
            prefersNativeBundledRuntime(deviceAbis, requestedAbi)
    }

    fun installed(): ProotRuntime? {
        if (!metadataFile.isFile) return null
        val fields = metadataFile.readLines().mapNotNull { it.split('=', limit = 2).takeIf { pair -> pair.size == 2 }?.let { pair -> pair[0] to pair[1] } }.toMap()
        val abi = fields["abi"] ?: return null
        val nativeBinary = nativeBundledBinary(abi)
        if (filesDirFallbackIsForbidden(Build.SUPPORTED_ABIS, abi) && nativeBinary == null) {
            AppDiagnosticLog.warning("ProotRuntime", "PRoot nativo obrigatório não foi encontrado; fallback em filesDir bloqueado.", mapOf("abi" to abi, "nativeLibraryDir" to (context.applicationInfo.nativeLibraryDir ?: "ausente")))
            return null
        }
        val binary = nativeBinary ?: File(runtimeDir, "proot")
        if (!binary.isFile || !binary.canExecute()) return null
        return ProotRuntime(binary, abi, fields["sha256"] ?: "", fields["verified"] == "true")
    }

    suspend fun install(
        abi: String,
        url: String? = defaultUrlFor(abi),
        expectedSha256: String? = null,
        onProgress: (DownloadProgress) -> Unit = {},
    ): ProotInstallResult = withContext(Dispatchers.IO) {
        val sourceUrl = url ?: return@withContext ProotInstallResult.Failure("ABI não suportada para PRoot")
        val uri = runCatching { URI(sourceUrl) }.getOrNull() ?: return@withContext ProotInstallResult.Failure("URL PRoot inválida")
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) return@withContext ProotInstallResult.Failure("PRoot deve usar uma fonte HTTPS")
        val expectedHash = expectedSha256 ?: trustedSha256For(abi)
            ?: return@withContext ProotInstallResult.Failure("Não existe hash confiável registrado para esta ABI")
        bundledNativeRuntime(abi, expectedHash)?.let { return@withContext it }
        val temporary = File(runtimeDir, "proot.part")
        val binary = File(runtimeDir, "proot")
        val connection = runCatching { openSecureConnection(uri) }
            .getOrElse { return@withContext ProotInstallResult.Failure(it.message ?: "Falha de conexão") }
        try {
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
            if (!hash.equals(expectedHash, true)) return@withContext ProotInstallResult.Failure("Checksum PRoot não confere")
            binary.delete()
            if (!temporary.renameTo(binary) || !binary.setExecutable(true, false)) return@withContext ProotInstallResult.Failure("Não foi possível preparar o executável PRoot")
            val smoke = runCatching {
                val process = ProcessBuilder(binary.absolutePath, "--version").redirectErrorStream(true).start()
                process.waitFor(4, TimeUnit.SECONDS) && process.exitValue() == 0
            }.getOrDefault(false)
            metadataFile.writeText("abi=$abi\nsha256=$hash\nverified=$smoke\nsource=$sourceUrl\n")
            if (!smoke) return@withContext ProotInstallResult.Failure("PRoot foi baixado, mas falhou no teste de execução")
            ProotInstallResult.Success(ProotRuntime(binary, abi, hash, true))
        } catch (error: Exception) {
            temporary.delete()
            ProotInstallResult.Failure(error.message ?: "Falha ao instalar PRoot")
        } finally {
            connection.disconnect()
        }
    }

    fun installFromBundled(source: File, abi: String, expectedSha256: String): ProotInstallResult {
        if (!source.isFile || !isExpectedElf(source, abi)) return ProotInstallResult.Failure("O PRoot empacotado não é um ELF compatível com $abi.")
        val hash = sha256(source)
        if (!hash.equals(expectedSha256, true)) return ProotInstallResult.Failure("Checksum do PRoot empacotado não confere.")
        bundledNativeRuntime(abi, expectedSha256)?.let { return it }
        val binary = File(runtimeDir, "proot")
        val temporary = File(runtimeDir, "proot.bundled.part")
        return runCatching {
            source.copyTo(temporary, overwrite = true)
            if (binary.exists()) binary.delete()
            require(temporary.renameTo(binary) && binary.setExecutable(true, false)) { "Não foi possível preparar o PRoot empacotado." }
            val smoke = ProcessBuilder(binary.absolutePath, "--version").redirectErrorStream(true).start().let { process ->
                process.waitFor(4, TimeUnit.SECONDS) && process.exitValue() == 0
            }
            metadataFile.writeText("abi=$abi\nsha256=$hash\nverified=$smoke\nsource=bundled-files-fallback\n")
            if (!smoke) ProotInstallResult.Failure("PRoot empacotado falhou no teste de execução.") else ProotInstallResult.Success(ProotRuntime(binary, abi, hash, true))
        }.getOrElse { error ->
            temporary.delete()
            ProotInstallResult.Failure(error.message ?: "Falha ao instalar PRoot empacotado.")
        }
    }

    /** Android 15 pode montar filesDir como noexec; o bundle acompanha o PRoot como biblioteca nativa executável. */
    private fun nativeBundledBinary(abi: String): File? {
        if (!prefersNativeBundledRuntime(Build.SUPPORTED_ABIS, abi)) return null
        val libraryDirectory = runCatching { context.applicationInfo.nativeLibraryDir }.getOrNull() ?: return null
        return File(libraryDirectory, "liblinuxbr_proot.so").takeIf(File::isFile)
    }

    private fun bundledNativeRuntime(abi: String, expectedHash: String): ProotInstallResult? {
        if (!prefersNativeBundledRuntime(Build.SUPPORTED_ABIS, abi)) return null
        val libraryDirectory = runCatching { context.applicationInfo.nativeLibraryDir }.getOrNull()
        val binary = nativeBundledBinary(abi) ?: run {
            val message = "PRoot nativo obrigatório para $abi não foi encontrado em ${libraryDirectory ?: "nativeLibraryDir indisponível"}; o LinuxBR bloqueou o fallback em filesDir para evitar error=13."
            AppDiagnosticLog.warning("ProotRuntime", message, mapOf("abi" to abi, "nativeLibraryDir" to (libraryDirectory ?: "ausente")))
            return ProotInstallResult.Failure(message)
        }
        val actualHash = sha256(binary)
        if (!actualHash.equals(expectedHash, true)) {
            val message = "O PRoot nativo incluído não confere com o hash confiável para $abi."
            AppDiagnosticLog.warning("ProotRuntime", message, mapOf("abi" to abi, "path" to binary.absolutePath, "actualSha256" to actualHash))
            return ProotInstallResult.Failure(message)
        }
        val smoke = smokeTest(binary)
        metadataFile.writeText("abi=$abi\nsha256=$actualHash\nverified=${smoke.passed}\nsource=bundled-native-library\n")
        val attributes = mapOf(
            "abi" to abi,
            "path" to binary.absolutePath,
            "source" to "bundled-native-library",
            "nativeLibraryDir" to (libraryDirectory ?: "ausente"),
            "canExecute" to binary.canExecute().toString(),
            "size" to binary.length().toString(),
            "smokeCompleted" to smoke.completed.toString(),
            "smokeExitCode" to (smoke.exitCode?.toString() ?: "none"),
            "smokeOutput" to smoke.output,
            "smokeException" to (smoke.exception ?: "none"),
        )
        return if (smoke.passed) {
            AppDiagnosticLog.info("ProotRuntime", "PRoot nativo validado.", attributes)
            ProotInstallResult.Success(ProotRuntime(binary, abi, actualHash, true))
        } else {
            val message = "O PRoot nativo incluído não passou no smoke test para $abi."
            AppDiagnosticLog.warning("ProotRuntime", message, attributes)
            ProotInstallResult.Failure(message)
        }
    }

    private fun smokeTest(binary: File): ProotSmokeTest = runCatching {
        val process = ProcessBuilder(binary.absolutePath, "--version").redirectErrorStream(true).start()
        val completed = process.waitFor(4, TimeUnit.SECONDS)
        val output = process.inputStream.bufferedReader().use { it.readText().take(512) }
        val exitCode = if (completed) process.exitValue() else null
        if (!completed) process.destroyForcibly()
        ProotSmokeTest(completed && exitCode == 0, completed, exitCode, output, null)
    }.getOrElse { error ->
        ProotSmokeTest(false, false, null, "", "${error.javaClass.simpleName}: ${error.message ?: "sem mensagem"}")
    }

    private fun openSecureConnection(initial: URI): HttpURLConnection {
        var current = initial
        repeat(5) {
            require(current.scheme.equals("https", ignoreCase = true) && !current.host.isNullOrBlank()) { "Redirecionamento PRoot não HTTPS" }
            val connection = current.toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = false
            when (val status = connection.responseCode) {
                in 200..299 -> return connection
                in 300..399 -> {
                    val location = connection.getHeaderField("Location") ?: run {
                        connection.disconnect()
                        error("Redirecionamento PRoot sem destino")
                    }
                    val next = current.resolve(location)
                    connection.disconnect()
                    require(next.scheme.equals("https", ignoreCase = true) && !next.host.isNullOrBlank()) { "Redirecionamento PRoot não HTTPS" }
                    current = next
                }
                else -> {
                    connection.disconnect()
                    error("Fonte PRoot retornou HTTP $status")
                }
            }
        }
        error("Número máximo de redirecionamentos PRoot excedido")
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
