package com.linuxbr.mobile.runtime

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipInputStream

data class BundledBootstrapProgress(
    val message: String,
    val completedBytes: Long,
    val totalBytes: Long,
)

sealed interface BundledBootstrapResult {
    data class Success(val runtime: ProotRuntime, val extractedBytes: Long) : BundledBootstrapResult
    data class Failure(val message: String) : BundledBootstrapResult
}

/**
 * Prepara apenas ativos próprios do APK. O pacote inclui PRoot por ABI e licença;
 * rootfs, drivers e runtimes de terceiros continuam sob demanda.
 */
class BundledBootstrapManager(private val context: Context) {
    companion object {
        const val ASSET_NAME = "linuxbr_bootstrap.zip"
        private const val MAX_EXTRACTED_BYTES = 12L * 1024L * 1024L
        fun prootPathFor(abi: String) = "proot/$abi/proot"
    }

    private val bootstrapDir = File(context.filesDir, "linuxbr/bootstrap")
    private val stagedBundle = File(bootstrapDir, ASSET_NAME)
    private val marker = File(bootstrapDir, "prepared.properties")

    suspend fun prepare(abi: String, onProgress: (BundledBootstrapProgress) -> Unit = {}): BundledBootstrapResult = withContext(Dispatchers.IO) {
        runCatching {
            val expectedHash = ProotRuntimeManager.trustedSha256For(abi)
                ?: return@withContext BundledBootstrapResult.Failure("A ABI $abi não possui PRoot empacotado confiável.")
            val installed = ProotRuntimeManager(context).installed()
            if (installed?.verified == true && installed.abi == abi) {
                return@withContext BundledBootstrapResult.Success(installed, 0L)
            }
            bootstrapDir.mkdirs()
            copyAsset(onProgress)
            val extracted = extractSelectedAbi(abi, expectedHash, onProgress)
            when (val installation = ProotRuntimeManager(context).installFromBundled(extracted, abi, expectedHash)) {
                is ProotInstallResult.Success -> {
                    marker.writeText("bundle=1\nabi=$abi\nsha256=${installation.runtime.sha256}\n")
                    BundledBootstrapResult.Success(installation.runtime, extracted.length())
                }
                is ProotInstallResult.Failure -> BundledBootstrapResult.Failure(installation.message)
            }
        }.getOrElse { error -> BundledBootstrapResult.Failure(error.message ?: "Não foi possível preparar o pacote essencial.") }
    }

    private fun copyAsset(onProgress: (BundledBootstrapProgress) -> Unit) {
        val total = runCatching { context.assets.open(ASSET_NAME).available().toLong() }.getOrDefault(-1L)
        val temporary = File(bootstrapDir, "$ASSET_NAME.part")
        context.assets.open(ASSET_NAME).use { input ->
            temporary.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    copied += count
                    onProgress(BundledBootstrapProgress("Copiando pacote essencial do aplicativo.", copied, total))
                }
            }
        }
        if (stagedBundle.exists()) stagedBundle.delete()
        require(temporary.renameTo(stagedBundle)) { "Não foi possível finalizar a cópia do pacote essencial." }
    }

    private fun extractSelectedAbi(abi: String, expectedHash: String, onProgress: (BundledBootstrapProgress) -> Unit): File {
        val prootDestination = File(bootstrapDir, prootPathFor(abi))
        val manifestDestination = File(bootstrapDir, "proot/manifest.properties")
        val licenseDestination = File(bootstrapDir, "licenses/PROOT-GPL-2.0.txt")
        val allowed = setOf(prootPathFor(abi), "proot/manifest.properties", "bootstrap.properties", "NOTICE.md", "licenses/PROOT-GPL-2.0.txt")
        var extracted = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(stagedBundle))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && entry.name in allowed) {
                    val destination = safeDestination(bootstrapDir, entry.name)
                    destination.parentFile?.mkdirs()
                    FileOutputStream(destination).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            extracted += count
                            require(extracted <= MAX_EXTRACTED_BYTES) { "Pacote essencial excede o limite de extração." }
                            output.write(buffer, 0, count)
                            onProgress(BundledBootstrapProgress("Descompactando recursos essenciais.", extracted, stagedBundle.length()))
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        require(prootDestination.isFile) { "O pacote não contém PRoot para $abi." }
        require(manifestDestination.isFile && licenseDestination.isFile) { "O pacote essencial está incompleto." }
        val manifest = Properties().apply { manifestDestination.inputStream().use(::load) }
        require(manifest.getProperty("$abi.sha256") == expectedHash) { "Manifesto do pacote não confere com o hash confiável de PRoot." }
        require(sha256(prootDestination) == expectedHash) { "Checksum do PRoot empacotado não confere." }
        return prootDestination
    }

    private fun safeDestination(root: File, entryName: String): File {
        val normalized = entryName.replace('\\', '/')
        require(normalized.isNotBlank() && !normalized.startsWith('/') && normalized.split('/').none { it == ".." }) { "Entrada de pacote insegura: $entryName" }
        val rootPath = root.canonicalFile
        val target = File(rootPath, normalized).canonicalFile
        require(target.path == rootPath.path || target.path.startsWith(rootPath.path + File.separator)) { "Entrada fora do pacote: $entryName" }
        return target
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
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
