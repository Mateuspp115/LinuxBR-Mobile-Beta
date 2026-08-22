package com.linuxbr.mobile.runtime

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class BundledRootfsProgress(val message: String, val copiedBytes: Long, val totalBytes: Long)

sealed interface BundledRootfsResult {
    data class Success(val rootfs: InstalledRootfs, val reused: Boolean) : BundledRootfsResult
    data class Failure(val message: String) : BundledRootfsResult
}

/** Instala o minirootfs Alpine oficial que acompanha o APK exclusivamente em ARM64. */
class BundledDefaultRootfsManager(private val context: Context, private val rootfsManager: RootfsManager = RootfsManager(context)) {
    companion object {
        const val ASSET_NAME = "linuxbr_default_alpine_arm64.rootfs"
        const val ENVIRONMENT_ID = "alpine-arm64"
        const val VERSION = "3.24.1"
        const val EXPECTED_SHA256 = "f55a90f69052c5bd6f92cb09a8f47065970830b194c917a006fb94028e721259"
    }

    private val bundleDir = File(context.filesDir, "linuxbr/bootstrap")
    private val archive = File(bundleDir, ASSET_NAME)

    suspend fun install(abi: String, onProgress: (BundledRootfsProgress) -> Unit = {}): BundledRootfsResult = withContext(Dispatchers.IO) {
        if (abi != "arm64-v8a") return@withContext BundledRootfsResult.Failure("O ambiente Alpine incluído é ARM64; escolha uma distribuição compatível para $abi.")
        rootfsManager.get(ENVIRONMENT_ID)?.let { existing ->
            if (existing.architecture == abi && File(existing.directory, "bin/sh").exists()) return@withContext BundledRootfsResult.Success(existing, true)
        }
        runCatching {
            bundleDir.mkdirs()
            copyAsset(onProgress)
            require(sha256(archive) == EXPECTED_SHA256) { "Checksum do rootfs Alpine incluído não confere." }
            when (val installed = rootfsManager.install(ENVIRONMENT_ID, archive, abi, EXPECTED_SHA256, onProgress = { progress ->
                onProgress(BundledRootfsProgress("Extraindo Alpine ARM64: ${progress.entryName}", progress.extractedBytes, archive.length()))
            })) {
                is RootfsInstallResult.Success -> {
                    HybridComponentStateStore(context).markInstalled("alpine-arm64", installed.rootfs.id, VERSION)
                    BundledRootfsResult.Success(installed.rootfs, false)
                }
                is RootfsInstallResult.Failure -> BundledRootfsResult.Failure(installed.message)
            }
        }.getOrElse { BundledRootfsResult.Failure(it.message ?: "Não foi possível preparar o Alpine ARM64 incluído.") }
    }

    private fun copyAsset(onProgress: (BundledRootfsProgress) -> Unit) {
        val total = runCatching { context.assets.open(ASSET_NAME).available().toLong() }.getOrDefault(-1L)
        val temporary = File(bundleDir, "$ASSET_NAME.part")
        context.assets.open(ASSET_NAME).use { input ->
            temporary.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    copied += count
                    onProgress(BundledRootfsProgress("Copiando Alpine ARM64 incluído.", copied, total))
                }
            }
        }
        if (archive.exists()) archive.delete()
        require(temporary.renameTo(archive)) { "Não foi possível finalizar a cópia do rootfs incluído." }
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
