package com.linuxbr.mobile

import com.linuxbr.mobile.data.RootfsValidator
import com.linuxbr.mobile.data.LinuxCatalog
import com.linuxbr.mobile.runtime.DesktopEnvironment
import com.linuxbr.mobile.runtime.LinuxPackageManager
import com.linuxbr.mobile.runtime.CompatibilityRuntime
import com.linuxbr.mobile.runtime.CompatibilityRuntimeManager
import com.linuxbr.mobile.runtime.TermuxX11Manager
import com.linuxbr.mobile.runtime.GraphicsBackend
import com.linuxbr.mobile.runtime.GraphicsRuntimeManager
import com.linuxbr.mobile.runtime.PerformanceMonitor
import com.linuxbr.mobile.runtime.RootfsBackupManager
import com.linuxbr.mobile.runtime.FpsMonitor
import com.linuxbr.mobile.runtime.AndroidLinuxBridge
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
        assertEquals(0, com.linuxbr.mobile.terminal.TerminalSessionManager.exitCodeFrom("saida\n__LINUXBR_EXIT__:0\n"))
        assertEquals(127, com.linuxbr.mobile.terminal.TerminalSessionManager.exitCodeFrom("__LINUXBR_EXIT__:127"))
    }

    @Test
    fun `sessao PRoot usa caminhos internos do rootfs`() {
        val environment = com.linuxbr.mobile.terminal.TerminalSessionManager.linuxEnvironment()
        assertEquals("/home/linuxbr", environment["HOME"])
        assertEquals("/usr/local/bin:/usr/bin:/bin", environment["PATH"])
    }

    @Test
    fun `catalogo oferece fonte HTTPS sob demanda para distros ARM64`() {
        assertEquals(setOf("ubuntu-arm64", "debian-arm64", "arch-arm64", "alpine-arm64"), LinuxCatalog.distributions.map { it.id }.toSet())
        LinuxCatalog.distributions.forEach { distro ->
            assertTrue("${distro.id} sem URL", DownloadManager.isAllowedHttpsUrl(requireNotNull(distro.downloadUrl)))
        }
    }

    @Test
    fun `instalador de desktop seleciona comandos reais por distribuicao`() {
        val script = LinuxPackageManager.installScript(LinuxPackageManager.desktopPackages(DesktopEnvironment.XFCE))
        assertTrue(script.contains("apt-get install -y xfce4"))
        assertTrue(script.contains("apk add --no-cache xfce4"))
        assertTrue(script.contains("pacman -Sy --noconfirm xfce4"))
        assertEquals("openbox", LinuxPackageManager.desktopCommand(DesktopEnvironment.OPENBOX))
        assertTrue(LinuxPackageManager.desktopStartScript(DesktopEnvironment.LXQT).contains("DISPLAY=:0"))
    }

    @Test
    fun `runtimes de compatibilidade respeitam ABI e baixam fontes sob demanda`() {
        assertTrue(CompatibilityRuntimeManager.isSupported(CompatibilityRuntime.BOX64, "arm64-v8a"))
        assertTrue(CompatibilityRuntimeManager.isSupported(CompatibilityRuntime.FEX, "arm64-v8a"))
        assertFalse(CompatibilityRuntimeManager.isSupported(CompatibilityRuntime.BOX86, "arm64-v8a"))
        val script = CompatibilityRuntimeManager.installScript(CompatibilityRuntime.BOX64)
        assertTrue(script.contains("git clone --depth=1 https://github.com/ptitSeb/box64.git"))
        assertTrue(script.contains("cmake --build"))
        assertEquals("command -v box64 && box64 --version", CompatibilityRuntimeManager.smokeCommand(CompatibilityRuntime.BOX64))
        assertEquals("fex", CompatibilityRuntimeManager.versionMarker(CompatibilityRuntime.FEX))
    }

    @Test
    fun `integracao X11 referencia pacote e fonte oficial`() {
        assertEquals("com.termux.x11", TermuxX11Manager.PACKAGE_NAME)
        assertTrue(DownloadManager.isAllowedHttpsUrl(TermuxX11Manager.RELEASE_URL))
        assertTrue(TermuxX11Manager.PACKAGE_NAME.startsWith("com.termux"))
    }

    @Test
    fun `perfil grafico exige ferramentas verificaveis`() {
        val manager = GraphicsRuntimeManager()
        val profile = manager.profile(GraphicsBackend.ZINK)
        assertTrue(manager.validationCommand(profile).contains("vulkaninfo"))
        assertTrue(manager.isValidated(profile, "OpenGL renderer string: Mesa\nVulkan Instance Version: 1.3"))
        assertFalse(manager.isValidated(profile, "/usr/bin/glxinfo\n/usr/bin/vulkaninfo"))
    }

    @Test
    fun `nomes de backup e carga de CPU sao determinísticos`() {
        assertEquals("arch-123.tar.gz", RootfsBackupManager.archiveName("arch", 123))
        assertEquals("arch" to 123L, RootfsBackupManager.parseArchiveName("arch-123.tar.gz"))
        assertEquals(null, RootfsBackupManager.parseArchiveName("backup.zip"))
        assertEquals(75f, PerformanceMonitor.cpuLoadPercent(25, 100))
        assertEquals(null, PerformanceMonitor.cpuLoadPercent(0, 0))
        assertEquals(60f, FpsMonitor.calculateFps(60, 1_000_000_000L), 0.001f)
        assertTrue(AndroidLinuxBridge.decodeAndRun("uname -a").contains("base64 -d | /bin/sh"))
    }
}
