package com.linuxbr.mobile

import com.linuxbr.mobile.runtime.ProotRuntimeManager
import com.linuxbr.mobile.runtime.RootfsArchiveFormat
import com.linuxbr.mobile.runtime.RootfsArchiveExtractor
import com.linuxbr.mobile.data.RootfsValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipOutputStream

class RootfsArchiveExtractorTest {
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
}
