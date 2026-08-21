package com.linuxbr.mobile.runtime

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import java.io.BufferedOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

data class RootfsBackup(val distributionId: String, val archive: File, val createdAt: Long)

sealed interface RootfsBackupResult {
    data class Success(val backup: RootfsBackup) : RootfsBackupResult
    data class Failure(val message: String) : RootfsBackupResult
}

class RootfsBackupManager(private val context: Context, private val rootfsManager: RootfsManager) {
    private val directory = File(context.filesDir, "linuxbr/backups").apply { mkdirs() }

    suspend fun backup(id: String): RootfsBackupResult = withContext(Dispatchers.IO) {
        val rootfs = rootfsManager.get(id) ?: return@withContext RootfsBackupResult.Failure("Distribuição não instalada")
        val createdAt = System.currentTimeMillis()
        val archive = File(directory, archiveName(id, createdAt))
        runCatching {
            writeArchive(rootfs.directory, archive)
            RootfsBackupResult.Success(RootfsBackup(id, archive, createdAt))
        }.getOrElse { error ->
            archive.delete()
            RootfsBackupResult.Failure(error.message ?: "Falha ao criar backup")
        }
    }

    suspend fun restore(backup: RootfsBackup, architecture: String): RootfsInstallResult =
        rootfsManager.install(backup.distributionId, backup.archive, architecture)

    fun recover(id: String): Boolean = rootfsManager.recover(id)

    fun list(id: String? = null): List<RootfsBackup> = directory.listFiles()?.filter { file ->
        file.isFile && file.name.endsWith(".tar.gz") && (id == null || file.name.startsWith("$id-"))
    }?.mapNotNull { file ->
        parseArchiveName(file.name, file.lastModified())?.let { (distributionId, createdAt) -> RootfsBackup(distributionId, file, createdAt) }
    }?.sortedByDescending { it.createdAt }.orEmpty()

    companion object {
        fun archiveName(id: String, createdAt: Long): String = "$id-$createdAt.tar.gz"

        fun parseArchiveName(name: String, fallbackTime: Long = 0L): Pair<String, Long>? {
            val prefix = name.removeSuffix(".tar.gz")
            if (prefix == name) return null
            val separator = prefix.lastIndexOf('-')
            if (separator <= 0) return null
            return prefix.substring(0, separator) to (prefix.substring(separator + 1).toLongOrNull() ?: fallbackTime)
        }

        fun writeArchive(source: File, archive: File) {
            require(source.isDirectory) { "Diretório do rootfs não encontrado" }
            TarArchiveOutputStream(GZIPOutputStream(BufferedOutputStream(archive.outputStream()))).use { tar ->
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                Files.walk(source.toPath()).use { paths ->
                    paths.sorted().forEach { path ->
                        if (path == source.toPath()) return@forEach
                        val name = source.toPath().relativize(path).toString().replace(File.separatorChar, '/')
                        when {
                            Files.isSymbolicLink(path) -> {
                                val entry = TarArchiveEntry(name, TarConstants.LF_SYMLINK)
                                entry.linkName = Files.readSymbolicLink(path).toString()
                                tar.putArchiveEntry(entry)
                                tar.closeArchiveEntry()
                            }
                            Files.isDirectory(path) -> {
                                val entry = TarArchiveEntry("$name/")
                                tar.putArchiveEntry(entry)
                                tar.closeArchiveEntry()
                            }
                            Files.isRegularFile(path) -> {
                                val entry = TarArchiveEntry(path.toFile(), name)
                                tar.putArchiveEntry(entry)
                                Files.newInputStream(path).use { input -> input.copyTo(tar) }
                                tar.closeArchiveEntry()
                            }
                        }
                    }
                }
                tar.finish()
            }
        }
    }
}
