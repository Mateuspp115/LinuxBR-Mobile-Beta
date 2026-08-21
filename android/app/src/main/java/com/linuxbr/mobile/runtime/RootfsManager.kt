package com.linuxbr.mobile.runtime

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.util.Properties
import java.util.UUID

data class InstalledRootfs(
    val id: String,
    val directory: File,
    val architecture: String,
    val checksum: String,
    val installedAt: Long,
)

sealed interface RootfsInstallResult {
    data class Success(val rootfs: InstalledRootfs, val extraction: RootfsExtractionResult) : RootfsInstallResult
    data class Failure(val message: String) : RootfsInstallResult
}

/** Gerencia o ciclo de vida de rootfs extraídos no armazenamento privado do aplicativo. */
class RootfsManager(private val context: Context) {
    private val base = File(context.filesDir, "linuxbr/rootfs").apply { mkdirs() }
    private val archiveExtractor = RootfsArchiveExtractor()

    suspend fun install(
        id: String,
        source: File,
        architecture: String,
        expectedSha256: String? = null,
        beforeActivation: () -> Unit = {},
        onProgress: (RootfsExtractionProgress) -> Unit = {},
    ): RootfsInstallResult = withContext(Dispatchers.IO) {
        if (!id.matches(Regex("[a-zA-Z0-9._-]{1,48}"))) return@withContext RootfsInstallResult.Failure("Identificador de distribuição inválido")
        val actualHash = sha256(source)
        if (expectedSha256 != null && !actualHash.equals(expectedSha256.trim(), ignoreCase = true)) {
            return@withContext RootfsInstallResult.Failure("Checksum SHA-256 não confere")
        }
        val staging = File(base, ".install-${id}-${UUID.randomUUID()}")
        val destination = File(base, id)
        val rollback = File(base, ".rollback-$id")
        runCatching {
            val extraction = archiveExtractor.extract(source, staging, onProgress)
            validateLayout(staging)
            File(staging, "etc").mkdirs()
            File(staging, "etc/resolv.conf").takeIf { !it.exists() }?.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
            File(staging, "home/linuxbr").apply { if (!exists() && !mkdirs()) error("Não foi possível preparar HOME do Linux") }
            writeMetadata(staging, id, architecture, actualHash)
            if (rollback.exists()) rollback.deleteRecursively()
            if (destination.exists() && !destination.renameTo(rollback)) error("Não foi possível preparar rollback")
            beforeActivation()
            if (!staging.renameTo(destination)) {
                rollback.takeIf { it.exists() }?.renameTo(destination)
                error("Não foi possível concluir a instalação")
            }
            rollback.deleteRecursively()
            val record = InstalledRootfs(id, destination, architecture, actualHash, System.currentTimeMillis())
            RootfsInstallResult.Success(record, extraction)
        }.getOrElse { error ->
            staging.deleteRecursively()
            RootfsInstallResult.Failure(error.message ?: "Falha ao instalar rootfs")
        }
    }

    fun get(id: String): InstalledRootfs? {
        val directory = File(base, id)
        val metadata = File(directory, ".linuxbr.properties")
        if (!directory.isDirectory || !metadata.isFile) return null
        val props = Properties().apply { FileInputStream(metadata).use(::load) }
        return InstalledRootfs(
            id = props.getProperty("id", id),
            directory = directory,
            architecture = props.getProperty("architecture", "unknown"),
            checksum = props.getProperty("checksum", ""),
            installedAt = props.getProperty("installedAt", "0").toLongOrNull() ?: 0L,
        )
    }

    fun list(): List<InstalledRootfs> = base.listFiles()?.filter(File::isDirectory)?.mapNotNull { get(it.name) }.orEmpty()

    fun remove(id: String): Boolean = File(base, id).takeIf { it.isDirectory }?.deleteRecursively() ?: false

    fun recover(id: String): Boolean {
        val rollback = File(base, ".rollback-$id")
        val destination = File(base, id)
        return restoreRollback(destination, rollback)
    }

    companion object {
        fun customEnvironmentId(timestamp: Long): String = "custom-$timestamp"

        fun restoreRollback(destination: File, rollback: File): Boolean {
        if (!rollback.isDirectory) return false
        destination.deleteRecursively()
        return rollback.renameTo(destination)
        }
    }

    private fun validateLayout(rootfs: File) {
        val hasShell = rootfsEntry(rootfs, "bin/sh") || rootfsEntry(rootfs, "usr/bin/sh")
        require(hasShell && File(rootfs, "etc").isDirectory && File(rootfs, "usr").isDirectory) { "O arquivo extraído não possui layout de rootfs Linux válido" }
    }

    private fun rootfsEntry(rootfs: File, path: String): Boolean {
        val entry = File(rootfs, path)
        return entry.exists() || runCatching { Files.isSymbolicLink(entry.toPath()) }.getOrDefault(false)
    }

    private fun writeMetadata(rootfs: File, id: String, architecture: String, checksum: String) {
        Properties().apply {
            setProperty("id", id)
            setProperty("architecture", architecture)
            setProperty("checksum", checksum)
            setProperty("installedAt", System.currentTimeMillis().toString())
            File(rootfs, ".linuxbr.properties").outputStream().use { stream ->
                store(stream, "LinuxBR rootfs metadata")
            }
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
