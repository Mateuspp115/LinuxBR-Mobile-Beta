package com.linuxbr.mobile

import com.linuxbr.mobile.data.RootfsValidator
import com.linuxbr.mobile.data.LinuxCatalog
import com.linuxbr.mobile.data.HubCatalog
import com.linuxbr.mobile.data.HubCompatibility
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
import com.linuxbr.mobile.runtime.ProotRuntimeManager
import com.linuxbr.mobile.runtime.RootfsManager
import com.linuxbr.mobile.runtime.LinuxEnvironmentState
import com.linuxbr.mobile.runtime.LinuxEnvironmentStateCodec
import com.linuxbr.mobile.runtime.LinuxEnvironmentResolver
import com.linuxbr.mobile.runtime.InstalledRootfs
import com.linuxbr.mobile.runtime.LinuxEnvironmentStateStore
import com.linuxbr.mobile.runtime.LinuxEnvironmentStartup
import com.linuxbr.mobile.runtime.LinuxEnvironmentLaunchResolver
import com.linuxbr.mobile.runtime.LinuxSessionFactory
import com.linuxbr.mobile.runtime.ProotRuntime
import com.linuxbr.mobile.runtime.RuntimeHealthEngine
import com.linuxbr.mobile.runtime.RuntimeBootstrapGate
import com.linuxbr.mobile.runtime.RuntimeOperationStage
import com.linuxbr.mobile.runtime.RuntimeOperationState
import com.linuxbr.mobile.runtime.RuntimeOperationStateCodec
import com.linuxbr.mobile.runtime.RuntimeOperationStateStore
import com.linuxbr.mobile.runtime.RuntimeOperationRetryPolicy
import com.linuxbr.mobile.runtime.InstallationOrchestrator
import com.linuxbr.mobile.runtime.RuntimeInstallationResult
import com.linuxbr.mobile.runtime.SharedStorageBridge
import com.linuxbr.mobile.runtime.RuntimeInstallationWorker
import com.linuxbr.mobile.runtime.RuntimeMaintenanceWorker
import com.linuxbr.mobile.download.DownloadManager
import com.linuxbr.mobile.download.GitHubReleaseResolver
import com.linuxbr.mobile.download.ReleaseAsset
import com.linuxbr.mobile.ui.FutureSurfaceCatalog
import com.linuxbr.mobile.ui.SetupSurfaceState
import com.linuxbr.mobile.ui.SetupSurfaceStateMapper
import com.linuxbr.mobile.runtime.BundledBootstrapManager
import com.linuxbr.mobile.runtime.BundledDriverManager
import com.linuxbr.mobile.hardware.DeviceDiagnostics
import com.linuxbr.mobile.runtime.HybridComponentCatalog
import com.linuxbr.mobile.runtime.ComponentDelivery
import com.linuxbr.mobile.runtime.ComponentInstallState
import com.linuxbr.mobile.runtime.HybridComponentStateStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import android.content.SharedPreferences
import android.content.ContextWrapper
import android.content.Context
import androidx.work.Data
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.ProgressUpdater
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import java.lang.reflect.Proxy
import java.io.File
import java.util.UUID
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.EmptyCoroutineContext

class DownloadAndRootfsTest {
    private fun memoryPreferences(): SharedPreferences {
        val values = mutableMapOf<String, Any?>()
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "putString", "putLong" -> { values[args[0] as String] = args[1]; proxy }
                "remove" -> { values.remove(args[0] as String); proxy }
                "apply" -> null
                "commit" -> true
                else -> proxy
            }
        } as SharedPreferences.Editor
        return Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args[0] as String] as? String ?: args[1] as String?
                "getLong" -> values[args[0] as String] as? Long ?: args[1] as Long
                "edit" -> editor
                "contains" -> values.containsKey(args[0] as String)
                "getAll" -> values.toMap()
                else -> null
            }
        } as SharedPreferences
    }

    private fun filesystemContext(root: File) = object : ContextWrapper(null) {
        private val preferences = memoryPreferences()
        override fun getApplicationContext() = this
        override fun getFilesDir(): File = root
        override fun getExternalFilesDir(type: String?): File = File(root, "external").apply { mkdirs() }
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = preferences
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> unusedWorkerDependency(type: Class<T>): T = Proxy.newProxyInstance(
        type.classLoader,
        arrayOf(type),
    ) { _, method, _ ->
        when (method.returnType) {
            Boolean::class.javaPrimitiveType -> false
            Int::class.javaPrimitiveType -> 0
            else -> null
        }
    } as T

    private val noOpWorkerFactory = object : WorkerFactory() {
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
            error("A fábrica não deve ser chamada por este teste")
    }

    private fun workerParameters(input: Data): WorkerParameters = WorkerParameters(
        UUID.randomUUID(),
        input,
        emptySet(),
        WorkerParameters.RuntimeExtras(),
        0,
        0,
        Executor { runnable -> runnable.run() },
        EmptyCoroutineContext,
        unusedWorkerDependency(androidx.work.impl.utils.taskexecutor.TaskExecutor::class.java),
        noOpWorkerFactory,
        unusedWorkerDependency(ProgressUpdater::class.java),
        unusedWorkerDependency(ForegroundUpdater::class.java),
    )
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
        assertEquals(null, resolver.chooseForAbi(assets, "armeabi-v7a"))
        assertEquals(null, resolver.chooseForAbi(assets, "riscv64"))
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
    fun `rootfs zstd não é aceito sem extrator correspondente`() {
        val file = File.createTempFile("rootfs-aarch64", ".tar.zst")
        file.writeText("zstd")
        val inspection = RootfsValidator().inspectFile(file)
        assertFalse(inspection.valid)
        assertEquals("tar.zst não suportado", inspection.format)
        file.delete()
    }

    @Test
    fun `PRoot possui hash confiável para cada ABI suportada`() {
        listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86").forEach { abi ->
            assertTrue(ProotRuntimeManager.trustedSha256For(abi)?.matches(Regex("[0-9a-f]{64}")) == true)
        }
        assertEquals(null, ProotRuntimeManager.trustedSha256For("riscv64"))
    }

    @Test
    fun `smoke test exige processo vivo HOME e shell`() {
        assertTrue(com.linuxbr.mobile.terminal.TerminalSessionManager.smokePassed(true, "__LINUXBR_READY__:/home/linuxbr:/bin/sh"))
        assertTrue(com.linuxbr.mobile.terminal.TerminalSessionManager.smokePassed(true, "__LINUXBR_READY__:/home/linuxbr:/usr/bin/sh"))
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
        assertEquals("xterm-256color", environment["TERM"])
        assertEquals("/tmp", environment["TMPDIR"])
        assertEquals("/tmp", environment["PROOT_TMP_DIR"])
        assertEquals("/tmp/runtime-linuxbr", environment["XDG_RUNTIME_DIR"])
        assertEquals(":0", environment["DISPLAY"])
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
        assertTrue(CompatibilityRuntimeManager.isSupported(CompatibilityRuntime.BOX86, "arm64-v8a"))
        assertTrue(CompatibilityRuntimeManager.requirement(CompatibilityRuntime.BOX86, "arm64-v8a").requiresArmhfMultiarch)
        assertTrue(CompatibilityRuntimeManager.requirement(CompatibilityRuntime.FEX, "arm64-v8a").requiresExternalX86Rootfs)
        val script = CompatibilityRuntimeManager.installScript(CompatibilityRuntime.BOX64)
        assertTrue(script.contains("git clone --depth=1 https://github.com/ptitSeb/box64.git"))
        assertTrue(script.contains("cmake --build"))
        assertEquals("command -v box64 && box64 --version", CompatibilityRuntimeManager.smokeCommand(CompatibilityRuntime.BOX64))
        assertEquals("fex", CompatibilityRuntimeManager.versionMarker(CompatibilityRuntime.FEX))
        assertTrue(CompatibilityRuntimeManager.installScript(CompatibilityRuntime.FEX).contains("CC=clang CXX=clang++"))
        assertTrue(CompatibilityRuntimeManager.installScript(CompatibilityRuntime.FEX).contains("clang llvm lld"))
        assertTrue(CompatibilityRuntimeManager.installScript(CompatibilityRuntime.BOX86).contains("dpkg --add-architecture armhf"))
        assertTrue(CompatibilityRuntimeManager.installScript(CompatibilityRuntime.BOX86).contains("-DARM64=1"))
    }

    @Test
    fun `integracao X11 referencia pacote e fonte oficial`() {
        assertEquals("com.termux.x11", TermuxX11Manager.PACKAGE_NAME)
        assertEquals("com.termux", TermuxX11Manager.TERMUX_PACKAGE_NAME)
        assertTrue(DownloadManager.isAllowedHttpsUrl(TermuxX11Manager.RELEASE_URL))
        assertTrue(TermuxX11Manager.PACKAGE_NAME.startsWith("com.termux"))
        assertFalse(TermuxX11Manager.ROOTFS_CAN_START_COMPANION)
        assertTrue(TermuxX11Manager.rootfsSocketCheck(":1").contains("test -S /tmp/.X11-unix/X1"))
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

    @Test
    fun `rootfs importado recebe identificador independente do catálogo`() {
        assertEquals("custom-1700000000000", RootfsManager.customEnvironmentId(1_700_000_000_000L))
    }

    @Test
    fun `estado estruturado reativa ambiente importado fora do catálogo`() {
        val source = LinuxEnvironmentState(
            id = "custom-1700000000000",
            architecture = "arm64-v8a",
            rootfsPath = "/data/user/0/com.linuxbr.mobile/files/linuxbr/rootfs/custom-1700000000000",
            rootfsChecksum = "abc123",
            createdAt = 10L,
            updatedAt = 20L,
        )
        assertEquals(source, LinuxEnvironmentStateCodec.decode(LinuxEnvironmentStateCodec.encode(source)))
        assertEquals(null, LinuxEnvironmentStateCodec.decode("id=custom-only"))
    }

    @Test
    fun `rootfs efetivo da sessão segue ambiente importado ativo`() {
        val catalogRootfs = InstalledRootfs("debian-arm64", File("/tmp/debian"), "arm64-v8a", "catalog", 1L)
        val importedRootfs = InstalledRootfs("custom-1700000000000", File("/tmp/custom"), "arm64-v8a", "imported", 2L)
        val resolved = LinuxEnvironmentResolver.resolve("custom-1700000000000", listOf(catalogRootfs, importedRootfs))
        assertEquals(importedRootfs, resolved)
        assertEquals(null, LinuxEnvironmentResolver.resolve("missing", listOf(catalogRootfs, importedRootfs)))
    }

    @Test
    fun `inicialização restaura ambiente persistido antes da sessão`() {
        val catalogRootfs = InstalledRootfs("debian-arm64", File("/tmp/debian"), "arm64-v8a", "catalog", 1L)
        val importedRootfs = InstalledRootfs("custom-1700000000000", File("/tmp/custom"), "arm64-v8a", "imported", 2L)
        val state = LinuxEnvironmentState("custom-1700000000000", "arm64-v8a", "/tmp/custom", "imported", 2L, 3L)
        assertEquals("custom-1700000000000", LinuxEnvironmentResolver.restoreAtStartup(state, listOf(catalogRootfs, importedRootfs)))
        assertEquals(null, LinuxEnvironmentResolver.restoreAtStartup(state.copy(id = "missing"), listOf(catalogRootfs, importedRootfs)))
    }

    @Test
    fun `estado ativo persiste e restaura via preferences`() {
        val store = LinuxEnvironmentStateStore(memoryPreferences())
        val rootfs = InstalledRootfs("custom-1700000000000", File("/tmp/custom"), "arm64-v8a", "imported", 99L)
        store.save(rootfs)
        assertEquals("custom-1700000000000", store.load()?.id)
        assertEquals("arm64-v8a", store.load()?.architecture)
        assertEquals("imported", store.load()?.rootfsChecksum)
        store.clear()
        assertEquals(null, store.load())
    }

    @Test
    fun `bootstrap restaura rootfs importado persistido antes da sessão`() {
        val store = LinuxEnvironmentStateStore(memoryPreferences())
        val catalogRootfs = InstalledRootfs("debian-arm64", File("/tmp/debian"), "arm64-v8a", "catalog", 1L)
        val importedRootfs = InstalledRootfs("custom-1700000000000", File("/tmp/custom"), "arm64-v8a", "imported", 2L)
        store.save(importedRootfs)
        assertEquals("custom-1700000000000", LinuxEnvironmentStartup(store).restoreActiveId(listOf(catalogRootfs, importedRootfs)))
    }

    @Test
    fun `ambiente persistido tem prioridade sobre seleção divergente do catálogo`() {
        val catalogRootfs = InstalledRootfs("debian-arm64", File("/tmp/debian"), "arm64-v8a", "catalog", 1L)
        val importedRootfs = InstalledRootfs("custom-1700000000000", File("/tmp/custom"), "arm64-v8a", "imported", 2L)
        val environments = listOf(catalogRootfs, importedRootfs)
        assertEquals(
            importedRootfs.id,
            LinuxEnvironmentLaunchResolver.activeId(importedRootfs.id, catalogRootfs.id, environments),
        )
        assertEquals(catalogRootfs.id, LinuxEnvironmentLaunchResolver.activeId(null, catalogRootfs.id, environments))
    }

    @Test
    fun `estado operacional persistido preserva estágio e progresso`() {
        val state = RuntimeOperationState(
            operationId = "rootfs-debian-arm64",
            distributionId = "debian-arm64",
            abi = "arm64-v8a",
            stage = RuntimeOperationStage.DOWNLOADING_ROOTFS,
            message = "Baixando rootfs sob demanda.",
            downloadedBytes = 50L,
            totalBytes = 100L,
            activeEnvironmentId = "custom-1700000000000",
            updatedAt = 42L,
        )
        assertEquals(state, RuntimeOperationStateCodec.decode(RuntimeOperationStateCodec.encode(state)))
        val store = RuntimeOperationStateStore(memoryPreferences())
        store.save(state)
        assertEquals(RuntimeOperationStage.DOWNLOADING_ROOTFS, store.load()?.stage)
        assertEquals(0.5f, store.load()?.progressFraction)
    }

    @Test
    fun `falhas temporárias respeitam limite de retry e estado persistido`() {
        assertTrue(RuntimeOperationRetryPolicy.shouldRetry("Falha de conexão temporária", 0, 2))
        assertTrue(RuntimeOperationRetryPolicy.shouldRetry("HTTP 503", 1, 2))
        assertFalse(RuntimeOperationRetryPolicy.shouldRetry("HTTP 503", 2, 2))
        assertFalse(RuntimeOperationRetryPolicy.shouldRetry("Checksum SHA-256 não confere", 0, 2))
        val store = RuntimeOperationStateStore(memoryPreferences())
        store.save(RuntimeOperationState("rootfs-custom", "custom", "arm64-v8a", RuntimeOperationStage.FAILED, "Checksum SHA-256 não confere"))
        assertEquals(RuntimeOperationStage.FAILED, store.load()?.stage)
    }

    @Test
    fun `orquestrador importa arquivo e persiste estados pronto e falho`() = runBlocking {
        val sandbox = kotlin.io.path.createTempDirectory("linuxbr-orchestrator").toFile()
        try {
            val context = filesystemContext(sandbox)
            val runtimeDir = File(sandbox, "linuxbr/runtime").apply { mkdirs() }
            File(runtimeDir, "proot").apply { writeText("stub"); setExecutable(true) }
            File(runtimeDir, "proot.properties").writeText("abi=arm64-v8a\nsha256=trusted\nverified=true\n")
            val archive = File(sandbox, "import.zip")
            ZipOutputStream(archive.outputStream()).use { zip ->
                listOf("etc/", "usr/", "usr/bin/", "home/", "home/linuxbr/").forEach { name ->
                    zip.putNextEntry(ZipEntry(name)); zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("usr/bin/sh"))
                zip.write("shell".toByteArray())
                zip.closeEntry()
            }
            val operationStore = RuntimeOperationStateStore(memoryPreferences())
            val environmentStore = LinuxEnvironmentStateStore(memoryPreferences())
            val orchestrator = InstallationOrchestrator(
                ProotRuntimeManager(context),
                DownloadManager(context),
                RootfsManager(context),
                environmentStore,
                SharedStorageBridge(context),
                operationStore,
            )
            val success = orchestrator.installImportedArchive("arm64-v8a", "custom-integration", archive)
            assertTrue(success is RuntimeInstallationResult.Success)
            assertEquals(RuntimeOperationStage.READY, operationStore.load()?.stage)
            assertEquals("custom-integration", environmentStore.load()?.id)
            val failure = orchestrator.installImportedArchive("arm64-v8a", "custom-missing", File(sandbox, "missing.zip"))
            assertTrue(failure is RuntimeInstallationResult.Failure)
            assertEquals(RuntimeOperationStage.FAILED, operationStore.load()?.stage)
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `workers persistem falhas de entrada inválida`() = runBlocking {
        val sandbox = kotlin.io.path.createTempDirectory("linuxbr-worker").toFile()
        try {
            val context = filesystemContext(sandbox)
            val installationResult = RuntimeInstallationWorker(context, workerParameters(Data.EMPTY)).doWork()
            assertEquals("ABI ausente.", installationResult.outputData.getString("message"))
            assertEquals(RuntimeOperationStage.FAILED, RuntimeOperationStateStore(context).load()?.stage)
            val maintenanceInput = Data.Builder().putString("abi", "arm64-v8a").putString("action", "INVALID").build()
            val maintenanceResult = RuntimeMaintenanceWorker(context, workerParameters(maintenanceInput)).doWork()
            assertEquals("Operação desconhecida.", maintenanceResult.outputData.getString("message"))
            assertEquals(RuntimeOperationStage.FAILED, RuntimeOperationStateStore(context).load()?.stage)
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `worker de instalação importada persiste estado pronto`() = runBlocking {
        val sandbox = kotlin.io.path.createTempDirectory("linuxbr-install-worker").toFile()
        try {
            val context = filesystemContext(sandbox)
            val runtimeDir = File(sandbox, "linuxbr/runtime").apply { mkdirs() }
            File(runtimeDir, "proot").apply { writeText("stub"); setExecutable(true) }
            File(runtimeDir, "proot.properties").writeText("abi=arm64-v8a\nsha256=trusted\nverified=true\n")
            val archive = File(sandbox, "worker-import.zip")
            ZipOutputStream(archive.outputStream()).use { zip ->
                listOf("etc/", "usr/", "usr/bin/", "home/", "home/linuxbr/").forEach { name ->
                    zip.putNextEntry(ZipEntry(name)); zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("usr/bin/sh")); zip.write("shell".toByteArray()); zip.closeEntry()
            }
            val input = Data.Builder()
                .putString("abi", "arm64-v8a")
                .putString("archivePath", archive.absolutePath)
                .putString("targetId", "custom-worker")
                .build()
            val result = RuntimeInstallationWorker(context, workerParameters(input)).doWork()
            assertTrue(result.outputData.getString("message")?.contains("Runtime base pronto") == true)
            assertEquals(RuntimeOperationStage.READY, RuntimeOperationStateStore(context).load()?.stage)
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `worker de backup persiste estado pronto`() = runBlocking {
        val sandbox = kotlin.io.path.createTempDirectory("linuxbr-backup-worker").toFile()
        try {
            val context = filesystemContext(sandbox)
            val rootfsDirectory = File(sandbox, "linuxbr/rootfs/custom-backup").apply { mkdirs() }
            File(rootfsDirectory, "bin").mkdirs()
            File(rootfsDirectory, "bin/sh").writeText("shell")
            File(rootfsDirectory, ".linuxbr.properties").writeText("id=custom-backup\narchitecture=arm64-v8a\nchecksum=test\ninstalledAt=1\n")
            LinuxEnvironmentStateStore(context).save(InstalledRootfs("custom-backup", rootfsDirectory, "arm64-v8a", "test", 1L))
            val input = Data.Builder().putString("abi", "arm64-v8a").putString("action", "BACKUP").putString("selection", "active").build()
            val result = RuntimeMaintenanceWorker(context, workerParameters(input)).doWork()
            assertTrue(result.outputData.getString("message")?.startsWith("Backup criado") == true)
            assertEquals(RuntimeOperationStage.READY, RuntimeOperationStateStore(context).load()?.stage)
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `saúde exige PRoot rootfs ativo e armazenamento compartilhado`() {
        val rootfsDirectory = kotlin.io.path.createTempDirectory("linuxbr-health-rootfs").toFile()
        val sharedDirectory = kotlin.io.path.createTempDirectory("linuxbr-health-shared").toFile()
        val binary = File.createTempFile("linuxbr-health-proot", ".bin")
        try {
            File(rootfsDirectory, "bin").mkdirs()
            File(rootfsDirectory, "bin/sh").writeText("shell")
            binary.setExecutable(true)
            val rootfs = InstalledRootfs("debian-arm64", rootfsDirectory, "arm64-v8a", "checksum", 1L)
            val health = RuntimeHealthEngine.assess(
                ProotRuntime(binary, "arm64-v8a", "hash", true),
                rootfs,
                rootfs.id,
                sharedDirectory,
            )
            assertTrue(health.ready)
            assertFalse(RuntimeHealthEngine.assess(ProotRuntime(binary, "arm64-v8a", "hash", true), rootfs, "other", sharedDirectory).ready)
        } finally {
            rootfsDirectory.deleteRecursively()
            sharedDirectory.deleteRecursively()
            binary.delete()
        }
    }

    @Test
    fun `guarda de bootstrap exige saúde completa e perfil gráfico pronto`() {
        val complete = com.linuxbr.mobile.runtime.RuntimeHealth(true, true, true, true, "pronto")
        val missingRootfs = com.linuxbr.mobile.runtime.RuntimeHealth(true, false, false, true, "rootfs ausente")
        assertTrue(RuntimeBootstrapGate.canOpenHub(complete, true))
        assertFalse(RuntimeBootstrapGate.canOpenHub(complete, false))
        assertFalse(RuntimeBootstrapGate.canOpenHub(missingRootfs, true))
    }

    @Test
    fun `superfície de preparação traduz estados reais do runtime para UI`() {
        val complete = com.linuxbr.mobile.runtime.RuntimeHealth(true, true, true, true, "pronto")
        val pending = com.linuxbr.mobile.runtime.RuntimeHealth(false, false, false, false, "PRoot ausente")
        assertEquals(SetupSurfaceState.READY, SetupSurfaceStateMapper.resolve(complete, true, null).state)
        assertEquals(SetupSurfaceState.BLOCKED, SetupSurfaceStateMapper.resolve(pending, false, null).state)

        val inProgress = RuntimeOperationState("rootfs-debian", "debian-arm64", "arm64-v8a", RuntimeOperationStage.DOWNLOADING_ROOTFS, "Baixando", 20L, 100L)
        val failed = inProgress.copy(stage = RuntimeOperationStage.FAILED, message = "Falha temporária")
        assertEquals(SetupSurfaceState.IN_PROGRESS, SetupSurfaceStateMapper.resolve(pending, false, inProgress).state)
        assertEquals(0.2f, SetupSurfaceStateMapper.resolve(pending, false, inProgress).progressFraction)
        assertEquals(SetupSurfaceState.RECOVERABLE_ERROR, SetupSurfaceStateMapper.resolve(pending, false, failed).state)
        assertTrue(SetupSurfaceStateMapper.resolve(pending, false, failed).canRetry)

        val unpacking = inProgress.copy(stage = RuntimeOperationStage.EXTRACTING_BUNDLE, message = "Descompactando recursos essenciais.")
        assertEquals(SetupSurfaceState.IN_PROGRESS, SetupSurfaceStateMapper.resolve(pending, false, unpacking).state)
    }

    @Test
    fun `catálogo de superfícies futuras mantém áreas de produto identificáveis`() {
        assertEquals(setOf("backup-restore", "performance-profile", "runtime-diagnostics"), FutureSurfaceCatalog.environmentOperations.map { it.id }.toSet())
        assertTrue(FutureSurfaceCatalog.environmentOperations.all { it.title.isNotBlank() && it.description.isNotBlank() })
    }

    @Test
    fun `bundle essencial usa somente caminho PRoot da ABI selecionada`() {
        assertEquals("proot/arm64-v8a/proot", BundledBootstrapManager.prootPathFor("arm64-v8a"))
        assertEquals("proot/x86/proot", BundledBootstrapManager.prootPathFor("x86"))
        assertTrue(BundledBootstrapManager.ASSET_NAME.endsWith(".zip"))
    }

    @Test
    fun `catálogo Turnip empacotado restringe driver a Adreno 6xx arm64`() {
        val compatible = DeviceDiagnostics("arm64-v8a", "ARM64 nativo", "Teste", 8, 8192, 4096, "Adreno (TM) 640", true, "Android", "kernel", 20.0, 32.0, false)
        val incompatibleGpu = compatible.copy(gpu = "Mali-G78")
        val incompatibleAbi = compatible.copy(abi = "armeabi-v7a")
        assertTrue(BundledDriverManager.supportsTurnip(compatible))
        assertFalse(BundledDriverManager.supportsTurnip(incompatibleGpu))
        assertFalse(BundledDriverManager.supportsTurnip(incompatibleAbi))
        assertEquals(setOf("25.0.0", "26.1.0"), BundledDriverManager.turnipDrivers.map { it.version }.toSet())
    }

    @Test
    fun `catálogo híbrido declara fonte atualização e entrega dos componentes`() {
        val turnip = requireNotNull(HybridComponentCatalog.find("turnip-current"))
        val proot = requireNotNull(HybridComponentCatalog.find("proot"))
        val box64 = requireNotNull(HybridComponentCatalog.find("box64"))
        assertEquals(ComponentDelivery.BUNDLED, turnip.delivery)
        assertTrue(turnip.sha256?.length == 64)
        assertTrue(turnip.sourceUrl.contains("github.com"))
        assertEquals(ComponentDelivery.BUNDLED, proot.delivery)
        assertEquals(ComponentDelivery.ON_DEMAND, box64.delivery)
        assertTrue(HybridComponentCatalog.definitions.all { it.licenseUrl.isNotBlank() && it.supportedAbis.isNotEmpty() })
    }

    @Test
    fun `contratos de gráficos e desktop preservam comandos verificáveis`() {
        val graphics = GraphicsRuntimeManager()
        assertTrue(graphics.isValidated(graphics.profile(GraphicsBackend.VULKAN), "Vulkan Instance Version: 1.3"))
        assertTrue(graphics.isValidated(graphics.profile(GraphicsBackend.OPENGL), "OpenGL renderer string: Mesa"))
        assertFalse(graphics.isValidated(graphics.profile(GraphicsBackend.ZINK), "OpenGL renderer string: Mesa"))
        assertEquals("startxfce4", LinuxPackageManager.desktopCommand(DesktopEnvironment.XFCE))
        assertEquals("startlxqt", LinuxPackageManager.desktopCommand(DesktopEnvironment.LXQT))
        assertEquals("openbox", LinuxPackageManager.desktopCommand(DesktopEnvironment.OPENBOX))
    }

    @Test
    fun `estado híbrido persiste instalação invalidação e isolamento por ambiente`() {
        val root = kotlin.io.path.createTempDirectory("linuxbr-components").toFile()
        try {
            val store = HybridComponentStateStore(filesystemContext(root))
            val current = requireNotNull(HybridComponentCatalog.find("turnip-current"))
            store.markInstalled(current.id, "debian-a", current.version)
            val installed = requireNotNull(store.state(current.id, "debian-a"))
            assertEquals(ComponentInstallState.INSTALLED, installed.state)
            assertEquals(current.version, installed.version)
            assertEquals(ComponentInstallState.AVAILABLE, store.status(current, "debian-b"))
            store.markInvalid(current.id, "debian-a", current.version)
            assertEquals(ComponentInstallState.INVALID, store.state(current.id, "debian-a")?.state)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `factory cria sessão com rootfs importado ativo e não com catálogo`() {
        runBlocking {
            val catalogDirectory = kotlin.io.path.createTempDirectory("linuxbr-catalog").toFile()
            val customDirectory = kotlin.io.path.createTempDirectory("linuxbr-custom").toFile()
            val prootStub = File.createTempFile("linuxbr-proot", ".sh").apply {
                writeText(
                    "#!/bin/sh\n" +
                        "[ \"\$1\" = \"-0\" ] && [ \"\$2\" = \"-r\" ] && [ -d \"\$3/home/linuxbr\" ] && [ \"\$HOME\" = \"/home/linuxbr\" ] || exit 126\n" +
                        "printf '__LINUXBR_READY__:%s:/bin/sh\\n' \"\$HOME\"\n" +
                        "exec /bin/sh\n",
                )
                setExecutable(true)
            }
            val manager = com.linuxbr.mobile.terminal.TerminalSessionManager()
            try {
                val catalogRootfs = InstalledRootfs("debian-arm64", catalogDirectory, "arm64-v8a", "catalog", 1L)
                val importedRootfs = InstalledRootfs("custom-1700000000000", customDirectory, "arm64-v8a", "imported", 2L)
                val store = LinuxEnvironmentStateStore(memoryPreferences())
                store.save(importedRootfs)
                val activeId = LinuxEnvironmentLaunchResolver.activeId(
                    LinuxEnvironmentStartup(store).restoreActiveId(listOf(catalogRootfs, importedRootfs)),
                    catalogRootfs.id,
                    listOf(catalogRootfs, importedRootfs),
                )
                val session = LinuxSessionFactory(manager).createForActiveEnvironment(
                    activeId,
                    listOf(catalogRootfs, importedRootfs),
                    prootStub,
                ) { emptyMap() }
                assertEquals(customDirectory, session?.requestedRootfs)
                assertTrue("Sessão deve passar pelo PRoot controlado", session?.environmentConfigured == true)
                session?.let(manager::close)
            } finally {
                catalogDirectory.deleteRecursively()
                customDirectory.deleteRecursively()
                prootStub.delete()
            }
        }
    }

    @Test
    fun `comandos concorrentes usam fila da mesma sessão`() = runBlocking {
        val manager = com.linuxbr.mobile.terminal.TerminalSessionManager()
        val session = manager.createSession()
        try {
            val results = awaitAll(
                async { manager.executeAndWait(session, "printf first; sleep 0.1; printf done") },
                async { manager.executeAndWait(session, "printf second") },
            )
            assertTrue("Resultados: ${results.joinToString { "${it.exitCode}:${it.timedOut}:${it.output}" }}", results.all { it.succeeded })
            assertTrue(results[0].output.contains("firstdone"))
            assertTrue(results[1].output.contains("second"))
            assertFalse(results[0].output.contains("second"))
        } finally {
            manager.close(session)
        }
    }

    @Test
    fun `hub oculta aplicativos gráficos até desktop ser configurado`() {
        val profile = HubCompatibility(
            linuxReady = true,
            desktopConfigured = false,
            abi = "arm64-v8a",
            gpuFamily = "Adreno",
        )

        val terminal = HubCatalog.applications.first { it.id == "terminal" }
        val files = HubCatalog.applications.first { it.id == "arquivos" }

        assertTrue(profile.supports(terminal))
        assertFalse(profile.supports(files))
    }

    @Test
    fun `catálogo versionado seleciona ativo de driver marcado e compatível`() {
        val resolver = GitHubReleaseResolver()
        val selected = resolver.chooseForCatalog(
            listOf(
                ReleaseAsset("turnip-vulkan-arm64.zip", "https://example.org/turnip-arm64.zip", 12L),
                ReleaseAsset("turnip-vulkan-x86_64.zip", "https://example.org/turnip-x86_64.zip", 12L),
                ReleaseAsset("notes.txt", "https://example.org/notes.txt", 12L),
            ),
            "arm64-v8a",
            setOf("turnip"),
        )

        assertEquals("turnip-vulkan-arm64.zip", selected?.name)
    }

    @Test
    fun `rootfs padrão Alpine ARM64 possui contrato de bundle rastreável`() {
        val alpine = requireNotNull(HybridComponentCatalog.find("alpine-arm64"))
        assertEquals(com.linuxbr.mobile.runtime.BundledDefaultRootfsManager.VERSION, alpine.version)
        assertEquals(ComponentDelivery.BUNDLED, alpine.delivery)
        assertEquals(com.linuxbr.mobile.runtime.BundledDefaultRootfsManager.EXPECTED_SHA256, alpine.sha256)
        assertEquals(setOf("arm64-v8a"), alpine.supportedAbis)
        assertTrue(alpine.sourceUrl.startsWith("https://dl-cdn.alpinelinux.org/"))
    }

    @Test
    fun `bootstrap prefere PRoot nativo somente para a ABI principal do aparelho`() {
        assertTrue(com.linuxbr.mobile.runtime.ProotRuntimeManager.prefersNativeBundledRuntime(arrayOf("arm64-v8a", "armeabi-v7a"), "arm64-v8a"))
        assertFalse(com.linuxbr.mobile.runtime.ProotRuntimeManager.prefersNativeBundledRuntime(arrayOf("arm64-v8a", "armeabi-v7a"), "armeabi-v7a"))
        assertFalse(com.linuxbr.mobile.runtime.ProotRuntimeManager.prefersNativeBundledRuntime(emptyArray(), "arm64-v8a"))
        assertFalse(com.linuxbr.mobile.runtime.ProotRuntimeManager.prefersNativeBundledRuntime(null, "arm64-v8a"))
    }

    @Test
    fun `bootstrap bloqueia fallback em filesDir quando PRoot nativo é obrigatório`() {
        assertTrue(com.linuxbr.mobile.runtime.ProotRuntimeManager.filesDirFallbackIsForbidden(arrayOf("arm64-v8a", "armeabi-v7a"), "arm64-v8a"))
        assertFalse(com.linuxbr.mobile.runtime.ProotRuntimeManager.filesDirFallbackIsForbidden(arrayOf("arm64-v8a", "armeabi-v7a"), "armeabi-v7a"))
        assertFalse(com.linuxbr.mobile.runtime.ProotRuntimeManager.filesDirFallbackIsForbidden(null, "arm64-v8a"))
    }

    @Test
    fun `bootstrap incluído só pode sinalizar pronto quando a saúde do runtime estiver completa`() {
        val incomplete = com.linuxbr.mobile.runtime.RuntimeHealth(
            prootReady = true,
            rootfsReady = true,
            activeEnvironmentReady = true,
            sharedStorageReady = false,
            diagnosis = "Armazenamento compartilhado indisponível.",
        )
        assertFalse(incomplete.ready)
        assertTrue(com.linuxbr.mobile.runtime.RuntimeBootstrapGate.canOpenHub(incomplete, defaultDriverReady = true).not())
    }
}
