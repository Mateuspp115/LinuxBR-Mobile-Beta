package com.linuxbr.mobile

import com.linuxbr.mobile.data.RootfsValidator
import com.linuxbr.mobile.download.DownloadManager
import com.linuxbr.mobile.download.GitHubReleaseResolver
import com.linuxbr.mobile.download.ReleaseAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DownloadAndRootfsTest {
    @Test
    fun `download aceita somente HTTPS com host`() {
        assertTrue(DownloadManager.isAllowedHttpsUrl("https://example.org/file.tar.gz"))
        assertFalse(DownloadManager.isAllowedHttpsUrl("http://example.org/file.tar.gz"))
        assertFalse(DownloadManager.isAllowedHttpsUrl("https:///file.tar.gz"))
    }

    @Test
    fun `resolver escolhe asset compatível com ABI`() {
        val resolver = GitHubReleaseResolver()
        val assets = listOf(
            ReleaseAsset("tool-x86_64.tar.gz", "https://example.org/x86", 1),
            ReleaseAsset("tool-aarch64.tar.gz", "https://example.org/arm64", 1),
        )
        assertEquals("tool-aarch64.tar.gz", resolver.chooseForAbi(assets, "arm64-v8a")?.name)
        assertEquals("tool-x86_64.tar.gz", resolver.chooseForAbi(assets, "x86_64")?.name)
    }

    @Test
    fun `rootfs tar gz ARM64 é reconhecido sem Context Android`() {
        val file = File.createTempFile("rootfs-aarch64", ".tar.gz")
        file.writeText("aarch64")
        val inspection = RootfsValidator().inspectFile(file)
        assertTrue(inspection.valid)
        assertEquals("tar.gz", inspection.format)
        assertEquals("ARM64", inspection.architecture)
        file.delete()
    }

    @Test
    fun `smoke test exige processo vivo HOME e shell`() {
        assertTrue(com.linuxbr.mobile.terminal.TerminalSessionManager.smokePassed(true, "__LINUXBR_READY__:/home/linuxbr:/bin/sh"))
        assertFalse(com.linuxbr.mobile.terminal.TerminalSessionManager.smokePassed(true, "__LINUXBR_READY__:/data:/bin/sh"))
        assertFalse(com.linuxbr.mobile.terminal.TerminalSessionManager.smokePassed(false, "__LINUXBR_READY__:/home/linuxbr:/bin/sh"))
    }

    @Test
    fun `sessao PRoot usa caminhos internos do rootfs`() {
        val environment = com.linuxbr.mobile.terminal.TerminalSessionManager.linuxEnvironment()
        assertEquals("/home/linuxbr", environment["HOME"])
        assertEquals("/usr/local/bin:/usr/bin:/bin", environment["PATH"])
    }
}
