package com.linuxbr.mobile

import com.linuxbr.mobile.runtime.ProotRuntimeManager
import com.linuxbr.mobile.runtime.RootfsArchiveFormat
import com.linuxbr.mobile.runtime.RootfsArchiveExtractor
import com.linuxbr.mobile.runtime.RootfsBackupManager
import com.linuxbr.mobile.runtime.RootfsManager
import com.linuxbr.mobile.runtime.AndroidLinuxBridge
import com.linuxbr.mobile.runtime.RootfsBackupResult
import com.linuxbr.mobile.runtime.RootfsInstallResult
import com.linuxbr.mobile.terminal.TerminalSessionManager
import com.linuxbr.mobile.data.RootfsValidator
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.runBlocking
import android.content.ContextWrapper
import java.util.zip.ZipEntry
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipOutputStream

class RootfsArchiveExtractorTest {
    private class FilesContext(private val root: File) : ContextWrapper(null) {
        override fun getFilesDir(): File = root
        override fun getApplicationContext() = this
    }
    @Test
    fun `extrai rootfs zip para diretorio controlado`() {
        val archive = File.createTempFile("linuxbr-rootfs", ".zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("bin/sh"))
            zip.write("#!/bin/sh\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("etc/os-release"))
            zip.write("NAME=Test\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("usr/bin/env"))
            zip.write("env".toByteArray())
            zip.closeEntry()
        }
        val destination = Files.createTempDirectory("linuxbr-rootfs-out").toFile()
        val result = RootfsArchiveExtractor().extract(archive, destination)
        assertEquals(3, result.files)
        assertTrue(File(destination, "bin/sh").isFile)
        archive.delete()
        destination.deleteRecursively()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `recusa zip com path traversal`() {
        val archive = File.createTempFile("linuxbr-unsafe", ".zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("../outside"))
            zip.write("blocked".toByteArray())
            zip.closeEntry()
        }
        RootfsArchiveExtractor().extract(archive, Files.createTempDirectory("linuxbr-rootfs-out").toFile())
    }

    @Test
    fun `mapeia fonte PRoot para ABIs suportadas`() {
        assertTrue(ProotRuntimeManager.defaultUrlFor("arm64-v8a")!!.contains("aarch64"))
        assertTrue(ProotRuntimeManager.defaultUrlFor("x86_64")!!.contains("x86_64"))
        assertFalse(ProotRuntimeManager.defaultUrlFor("riscv64") != null)
    }

    @Test
    fun `reconhece rootfs gzip baixado sem extensao original`() {
        val archive = File.createTempFile("linuxbr-download", ".download")
        GZIPOutputStream(archive.outputStream()).use { it.write("rootfs".toByteArray()) }
        assertEquals(RootfsArchiveFormat.TAR_GZ, RootfsArchiveExtractor.detect(archive))
        assertEquals("tar.gz", RootfsValidator().inspectFile(archive).format)
        archive.delete()
    }

    @Test
    fun `backup tar preserva arquivos e symlinks do rootfs`() {
        val source = Files.createTempDirectory("linuxbr-backup-source").toFile()
        val archive = File.createTempFile("linuxbr-backup", ".tar.gz")
        try {
            val etc = File(source, "etc").apply { mkdirs() }
            File(etc, "config").writeText("linuxbr")
            val bin = File(source, "bin").apply { mkdirs() }
            Files.createSymbolicLink(File(bin, "sh").toPath(), java.nio.file.Path.of("../usr/bin/sh"))
            RootfsBackupManager.writeArchive(source, archive)
            val entries = mutableMapOf<String, Boolean>()
            TarArchiveInputStream(GZIPInputStream(BufferedInputStream(archive.inputStream()))).use { input ->
                generateSequence { input.nextEntry as? org.apache.commons.compress.archivers.tar.TarArchiveEntry }
                    .forEach { entry -> entries[entry.name] = entry.isSymbolicLink }
            }
            assertEquals(false, entries["etc/config"])
            assertEquals(true, entries["bin/sh"])
        } finally {
            source.deleteRecursively()
            archive.delete()
        }
    }

    @Test
    fun `backup restaurado preserva arquivo e link simbólico`() {
        val source = Files.createTempDirectory("linuxbr-restore-source").toFile()
        val archive = File.createTempFile("linuxbr-restore", ".tar.gz")
        val destination = Files.createTempDirectory("linuxbr-restore-destination").toFile()
        try {
            File(source, "bin").mkdirs()
            File(source, "etc").mkdirs()
            File(source, "usr/bin").mkdirs()
            File(source, "etc/os-release").writeText("NAME=LinuxBR")
            File(source, "usr/bin/sh").writeText("shell")
            Files.createSymbolicLink(File(source, "bin/sh").toPath(), java.nio.file.Path.of("../usr/bin/sh"))
            RootfsBackupManager.writeArchive(source, archive)
            RootfsArchiveExtractor().extract(archive, destination)
            assertEquals("NAME=LinuxBR", File(destination, "etc/os-release").readText())
            assertTrue(Files.isSymbolicLink(File(destination, "bin/sh").toPath()))
        } finally {
            source.deleteRecursively()
            archive.delete()
            destination.deleteRecursively()
        }
    }

    @Test
    fun `rollback restaura rootfs anterior após falha de troca`() {
        val parent = Files.createTempDirectory("linuxbr-rollback").toFile()
        val destination = File(parent, "debian").apply { mkdirs() }
        val rollback = File(parent, ".rollback-debian").apply { mkdirs() }
        try {
            File(destination, "broken").writeText("novo")
            File(rollback, "stable").writeText("anterior")
            assertTrue(RootfsManager.restoreRollback(destination, rollback))
            assertEquals("anterior", File(destination, "stable").readText())
            assertFalse(File(destination, "broken").exists())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun `ponte Android Linux executa comando e retorna código de sucesso`() = runBlocking {
        val process = ProcessBuilder("/bin/sh").start()
        val session = TerminalSessionManager.Session(
            id = "test",
            label = "test",
            process = process,
            writer = OutputStreamWriter(process.outputStream),
            reader = BufferedReader(process.inputStream.reader()),
            environmentConfigured = true,
        )
        try {
            val result = TerminalSessionManager().executeAndWait(session, AndroidLinuxBridge.decodeAndRun("printf linuxbr-input"), 5_000L)
            assertTrue(result.succeeded)
            assertTrue(result.output.contains("linuxbr-input"))
            assertTrue(AndroidLinuxBridge.smokePassed(TerminalSessionManager.CommandResult("__LINUXBR_ANDROID_INPUT_OK__", 0, false)))
        } finally {
            process.destroyForcibly()
        }
    }

    @Test
    fun `backup manager restaura rootfs pelo fluxo gerenciado e recupera rollback`() = runBlocking {
        val filesDir = Files.createTempDirectory("linuxbr-managed-files").toFile()
        val source = Files.createTempDirectory("linuxbr-managed-source").toFile()
        val archive = File.createTempFile("linuxbr-managed", ".tar.gz")
        try {
            File(source, "bin").mkdirs()
            File(source, "etc").mkdirs()
            File(source, "usr/bin").mkdirs()
            File(source, "usr/bin/sh").writeText("shell")
            File(source, "etc/os-release").writeText("NAME=Original")
            Files.createSymbolicLink(File(source, "bin/sh").toPath(), java.nio.file.Path.of("../usr/bin/sh"))
            RootfsBackupManager.writeArchive(source, archive)
            val context = FilesContext(filesDir)
            val rootfs = RootfsManager(context)
            val backups = RootfsBackupManager(context, rootfs)
            assertTrue(rootfs.install("test", archive, "x86_64") is RootfsInstallResult.Success)
            val backup = (backups.backup("test") as RootfsBackupResult.Success).backup
            File(rootfs.get("test")!!.directory, "etc/os-release").writeText("NAME=Modified")
            assertTrue(backups.restore(backup, "x86_64") is RootfsInstallResult.Success)
            assertEquals("NAME=Original", File(rootfs.get("test")!!.directory, "etc/os-release").readText())
            val rootBase = File(filesDir, "linuxbr/rootfs")
            val failed = rootfs.install("test", archive, "x86_64", beforeActivation = {
                File(rootBase, "test").apply { mkdirs() }
                File(rootBase, "test/block-activation").writeText("force rename failure")
            })
            assertTrue(failed is RootfsInstallResult.Failure)
            assertTrue(File(rootBase, ".rollback-test").isDirectory)
            assertTrue(backups.recover("test"))
            assertEquals("NAME=Original", File(rootfs.get("test")!!.directory, "etc/os-release").readText())
        } finally {
            filesDir.deleteRecursively()
            source.deleteRecursively()
            archive.delete()
        }
    }

    @Test
    fun `rootfs importado é ambiente independente de outra distribuição instalada`() = runBlocking {
        val filesDir = Files.createTempDirectory("linuxbr-custom-files").toFile()
        val source = Files.createTempDirectory("linuxbr-custom-source").toFile()
        val archive = File.createTempFile("linuxbr-custom", ".tar.gz")
        try {
            File(source, "bin").mkdirs()
            File(source, "etc").mkdirs()
            File(source, "usr/bin").mkdirs()
            File(source, "usr/bin/sh").writeText("shell")
            RootfsBackupManager.writeArchive(source, archive)
            val manager = RootfsManager(FilesContext(filesDir))
            assertTrue(manager.install("debian-arm64", archive, "arm64-v8a") is RootfsInstallResult.Success)
            val customId = RootfsManager.customEnvironmentId(1_700_000_000_000L)
            assertTrue(manager.install(customId, archive, "arm64-v8a") is RootfsInstallResult.Success)
            assertEquals(setOf("debian-arm64", customId), manager.list().map { it.id }.toSet())
            assertEquals(customId, manager.get(customId)?.id)
            assertTrue(File(requireNotNull(manager.get(customId)).directory, "usr/bin/sh").isFile)
        } finally {
            filesDir.deleteRecursively()
            source.deleteRecursively()
            archive.delete()
        }
    }

    @Test
    fun `integracao opt in cria sessao PRoot e executa ponte Android Linux`() = runBlocking {
        val prootPath = System.getProperty("linuxbr.proot.bin") ?: return@runBlocking
        val proot = File(prootPath)
        assertTrue("Binário PRoot de integração não encontrado", proot.isFile && proot.canExecute())
        val rootfs = Files.createTempDirectory("linuxbr-proot-rootfs").toFile()
        val shared = Files.createTempDirectory("linuxbr-proot-shared").toFile()
        try {
            File(rootfs, "home/linuxbr").mkdirs()
            val terminal = TerminalSessionManager()
            val session = terminal.createSession(rootfs, proot, mapOf("/" to "/"))
            try {
                assertTrue("Sessão PRoot não ficou pronta", session.environmentConfigured)
                val bridge = AndroidLinuxBridge(FilesContext(rootfs), shared)
                val result = bridge.sendCommand(session, terminal, "printf __LINUXBR_ANDROID_INPUT_OK__")
                assertTrue(result.succeeded)
                assertTrue(AndroidLinuxBridge.smokePassed(result))
            } finally {
                terminal.close(session)
            }
        } finally {
            rootfs.deleteRecursively()
            shared.deleteRecursively()
        }
    }
}
