package com.linuxbr.mobile.ui

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import coil.load
import coil.size.Precision
import coil.size.Scale
import com.linuxbr.mobile.R
import com.linuxbr.mobile.BuildConfig
import com.linuxbr.mobile.diagnostics.AppCrashJournal
import com.linuxbr.mobile.diagnostics.AppDiagnosticLog
import com.linuxbr.mobile.diagnostics.PendingCrash
import com.linuxbr.mobile.diagnostics.RuntimeSelfTestEngine
import com.linuxbr.mobile.diagnostics.RuntimeSelfTestResult
import com.linuxbr.mobile.diagnostics.RuntimeSelfTestStatus
import com.linuxbr.mobile.diagnostics.RuntimeSelfTestStore
import com.linuxbr.mobile.data.HubApplication
import com.linuxbr.mobile.data.HubCatalog
import com.linuxbr.mobile.data.HubCompatibility
import com.linuxbr.mobile.data.LinuxCatalog
import com.linuxbr.mobile.data.LinuxDistribution
import com.linuxbr.mobile.data.RemoteComponent
import com.linuxbr.mobile.data.RootfsValidator
import com.linuxbr.mobile.data.VersionedComponentSource
import com.linuxbr.mobile.download.DownloadManager
import com.linuxbr.mobile.download.DownloadResult
import com.linuxbr.mobile.download.GitHubReleaseResolver
import com.linuxbr.mobile.download.ReleaseAsset
import com.linuxbr.mobile.hardware.DeviceDiagnostics
import com.linuxbr.mobile.hardware.DeviceDiagnosticsReader
import com.linuxbr.mobile.runtime.LinuxEnvironmentLaunchResolver
import com.linuxbr.mobile.runtime.LinuxEnvironmentResolver
import com.linuxbr.mobile.runtime.LinuxEnvironmentStartup
import com.linuxbr.mobile.runtime.LinuxEnvironmentStateStore
import com.linuxbr.mobile.runtime.ProotRuntimeManager
import com.linuxbr.mobile.runtime.RootfsManager
import com.linuxbr.mobile.runtime.RuntimeHealthEngine
import com.linuxbr.mobile.runtime.RuntimeBootstrapGate
import com.linuxbr.mobile.runtime.RuntimeInstallationWorker
import com.linuxbr.mobile.runtime.RuntimeOperationStateStore
import com.linuxbr.mobile.runtime.SharedStorageBridge
import com.linuxbr.mobile.runtime.LinuxSessionFactory
import com.linuxbr.mobile.runtime.GraphicsBackend
import com.linuxbr.mobile.runtime.RuntimeMaintenanceWorker
import com.linuxbr.mobile.runtime.BundledDriverManager
import com.linuxbr.mobile.runtime.ComponentInstallState
import com.linuxbr.mobile.runtime.HybridComponentCatalog
import com.linuxbr.mobile.runtime.HybridComponentStateStore
import com.linuxbr.mobile.terminal.TerminalSessionManager
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {
    private enum class Destination { HUB, LINUX, SETTINGS, INSTALL }

    private lateinit var diagnostics: DeviceDiagnostics
    private lateinit var downloads: DownloadManager
    private lateinit var releases: GitHubReleaseResolver
    private lateinit var rootfsManager: RootfsManager
    private lateinit var prootManager: ProotRuntimeManager
    private lateinit var environments: LinuxEnvironmentStateStore
    private lateinit var operations: RuntimeOperationStateStore
    private lateinit var storageBridge: SharedStorageBridge
    private lateinit var terminalManager: TerminalSessionManager
    private lateinit var sessionFactory: LinuxSessionFactory
    private var activeEnvironmentId: String? = null
    private var selectedDistribution: LinuxDistribution? = null
    private var terminalSession: TerminalSessionManager.Session? = null
    private var importedRootfs: File? = null
    private var pendingLogExport = false
    private val rootfsImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::handleImportedRootfs)
    }
    private val diagnosticExportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && pendingLogExport) {
            val saved = AppDiagnosticLog.writeExport(this, uri)
            toast(if (saved) "Relatório de diagnóstico salvo." else "Não foi possível salvar o relatório de diagnóstico.")
        }
        pendingLogExport = false
    }

    private val background = LinuxbrUiTokens.background
    private val surface = LinuxbrUiTokens.surface
    private val surfaceHigh = LinuxbrUiTokens.surfaceHigh
    private val text = LinuxbrUiTokens.textPrimary
    private val muted = LinuxbrUiTokens.textSecondary
    private val accent = LinuxbrUiTokens.actionPrimary
    private val success = LinuxbrUiTokens.statusSuccess
    private val warning = LinuxbrUiTokens.statusWarning
    private val error = LinuxbrUiTokens.statusError

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            diagnostics = DeviceDiagnosticsReader.read(this)
            downloads = DownloadManager(this)
            releases = GitHubReleaseResolver()
            rootfsManager = RootfsManager(this)
            prootManager = ProotRuntimeManager(this)
            environments = LinuxEnvironmentStateStore(this)
            operations = RuntimeOperationStateStore(this)
            storageBridge = SharedStorageBridge(this)
            terminalManager = TerminalSessionManager()
            sessionFactory = LinuxSessionFactory(terminalManager)
            selectedDistribution = preferences().getString("selected_distribution", null)?.let { id -> LinuxCatalog.distributions.firstOrNull { it.id == id } }
            val installed = rootfsManager.list()
            val restored = LinuxEnvironmentStartup(environments).restoreActiveId(installed)
                ?: preferences().getString("active_environment_id", null)
            activeEnvironmentId = LinuxEnvironmentLaunchResolver.activeId(restored, selectedDistribution?.id, installed)
            showSplash()
        }.onFailure { error ->
            AppDiagnosticLog.error("MainActivity", error)
            showLaunchRecovery(error)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveLandscape()
    }

    override fun onDestroy() {
        if (::terminalManager.isInitialized) terminalManager.closeAll()
        super.onDestroy()
    }

    private fun routeStart() {
        when {
            AppCrashJournal.pending() != null -> showCrashRecovery(requireNotNull(AppCrashJournal.pending()))
            !preferences().getBoolean("scope_acknowledged", false) -> showWelcome()
            !isBootstrapComplete() -> showSystemInstaller()
            else -> showHub()
        }
    }

    private fun showSplash() {
        val darkMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_NO
        val splashBackground = if (darkMode) Color.BLACK else Color.WHITE
        val root = FrameLayout(this).apply { setBackgroundColor(splashBackground) }
        val starColor = Color.rgb(83, 117, 255)
        listOf(0.08f to 0.16f, 0.22f to 0.73f, 0.72f to 0.18f, 0.86f to 0.68f, 0.58f to 0.82f, 0.39f to 0.28f).forEachIndexed { index, (x, y) ->
            val size = if (index % 2 == 0) dp(7) else dp(4)
            root.addView(View(this).apply {
                background = rounded(starColor, 99)
                alpha = 0.35f
                animate().alpha(0.95f).setDuration(650L + index * 110L).setStartDelay(index * 85L).withEndAction {
                    animate().alpha(0.28f).setDuration(750L).start()
                }.start()
            }, FrameLayout.LayoutParams(size, size).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = (resources.displayMetrics.widthPixels * x).toInt()
                topMargin = (resources.displayMetrics.heightPixels * y).toInt()
            })
        }
        val logo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = "Logo LinuxBR Mobile centralizada"
            background = null
            setPadding(0, 0, 0, 0)
            load(R.drawable.linuxbr_mobile_logo_transparent) {
                crossfade(false)
                size(dp(216))
                precision(Precision.EXACT)
                scale(Scale.FIT)
                placeholder(R.drawable.linuxbr_mobile_logo_transparent)
                error(R.drawable.linuxbr_mobile_logo_transparent)
                allowHardware(false)
            }
            alpha = 0f
            animate().alpha(1f).setDuration(380L).setStartDelay(130L).start()
        }
        root.addView(logo, FrameLayout.LayoutParams(dp(216), dp(216), Gravity.CENTER))
        root.addView(label("LinuxBR Mobile", 19f, if (darkMode) text else background).apply { typeface = Typeface.DEFAULT_BOLD }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM).apply { bottomMargin = dp(44) })
        setContentView(root)
        lifecycleScope.launch {
            preloadNonCriticalData()
            root.postDelayed({ routeStart() }, 3_000L)
        }
    }

    private suspend fun preloadNonCriticalData() {
        runCatching {
            rootfsManager.list()
            HubCatalog.applications.size
            HubCatalog.versionedComponents.size
        }
    }

    private fun showWelcome() {
        renderFullscreen("LinuxBR Mobile") { body ->
            introCard(body, "Antes de começar", "LinuxBR Mobile prepara ambientes Linux no Android com downloads sob demanda. PRoot, rootfs, drivers e runtimes não são incluídos no APK.", warning)
            introCard(body, "Modo paisagem", "O hub foi desenhado para telas horizontais, com acesso rápido a Aplicativos, Linux e Configurações.", accent)
            addButton(body, "Continuar para instalação do sistema", true) {
                preferences().edit().putBoolean("scope_acknowledged", true).apply()
                showSystemInstaller()
            }
        }
    }

    private fun showCrashRecovery(crash: PendingCrash) {
        renderFullscreen("Recuperação do aplicativo") { body ->
            introCard(body, "Uma falha anterior foi registrada", "O LinuxBR preservou um relatório local antes do encerramento. Você pode salvá-lo para análise ou limpar o aviso e continuar a preparação.", error)
            val details = card(body)
            details.addView(statusChip("Falha ${crash.consecutiveCount} registrada", error))
            details.addView(label("${crash.exceptionClass.substringAfterLast('.')} • ${crash.timestamp}\n${crash.message}", 14f, muted).apply { setPadding(0, dp(LinuxbrUiTokens.spaceSm), 0, 0) })
            addButton(body, "Salvar relatório de diagnóstico", true) { requestDiagnosticExport() }
            addButton(body, "Limpar aviso e continuar") {
                AppCrashJournal.clearPending()
                AppDiagnosticLog.info("CrashRecovery", "Aviso de crash confirmado pelo usuário")
                routeStart()
            }
        }
    }

    private fun showLaunchRecovery(error: Throwable) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(22), dp(28), dp(22))
            setBackgroundColor(this@MainActivity.background)
            gravity = Gravity.CENTER
        }
        root.addView(label("LinuxBR Mobile", 26f, text).apply { typeface = Typeface.DEFAULT_BOLD })
        root.addView(label("A inicialização encontrou um problema, mas o relatório local foi preservado. Tente abrir novamente ou salve o diagnóstico.", 15f, muted).apply { setPadding(0, dp(16), 0, dp(16)) })
        val action = Button(this).apply {
            text = "Salvar relatório de diagnóstico"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(accent, LinuxbrUiTokens.radiusSm)
            setOnClickListener { requestDiagnosticExport() }
        }
        root.addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(LinuxbrUiTokens.touchTarget)))
        val retry = Button(this).apply {
            text = "Tentar abrir novamente"
            isAllCaps = false
            setTextColor(accent)
            background = rounded(surfaceHigh, LinuxbrUiTokens.radiusSm)
            setOnClickListener { recreate() }
        }
        root.addView(retry, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(LinuxbrUiTokens.touchTarget)).apply { setMargins(0, dp(LinuxbrUiTokens.spaceSm), 0, 0) })
        setContentView(root)
    }

    private fun requestDiagnosticExport() {
        pendingLogExport = true
        diagnosticExportLauncher.launch("linuxbr-diagnostico-${System.currentTimeMillis()}.txt")
    }

    private fun showSystemInstaller() {
        renderFullscreen("Instalando arquivos do sistema") { body ->
            val health = RuntimeHealthEngine.assess(prootManager.installed(), activeRootfs(), activeEnvironmentId, storageBridge.sourceDirectory())
            val operation = operations.load()
            val driverReady = preferences().getBoolean("default_driver_ready", false) ||
                (operation?.operationId == "maintenance-graphics" && operation.stage.name == "READY")
            if (driverReady) preferences().edit().putBoolean("default_driver_ready", true).apply()
            val setup = SetupSurfaceStateMapper.resolve(health, driverReady, operation)
            introCard(body, setup.title, setup.detail, setupColor(setup.state))
            val progress = card(body)
            progress.addView(statusChip(setup.title, setupColor(setup.state)))
            progress.addView(label("1. PRoot: ${if (health.prootReady) "pronto" else "pendente"}\n2. Rootfs Linux: ${if (health.rootfsReady) "pronto" else "pendente"}\n3. Perfil gráfico: ${if (driverReady) "pronto" else "pendente"}", 14f, muted).apply { setPadding(0, dp(8), 0, 0) })
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                isIndeterminate = setup.indeterminate
                this.progress = (setup.progressFraction * 100).toInt()
            }
            progress.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply { setMargins(0, dp(12), 0, 0) })
            if (operation != null) {
                val percentage = if (operation.totalBytes > 0L) " • ${(operation.progressFraction * 100).toInt()}% de ${formatSize(operation.totalBytes)}" else ""
                progress.addView(label("${operation.stage}: ${operation.message}$percentage", 13f, muted).apply { setPadding(0, dp(10), 0, 0) })
            } else if (!setup.state.equals(SetupSurfaceState.READY)) {
                skeletonRow(progress)
            }
            if (!health.prootReady && !preferences().getBoolean("bootstrap_started", false)) {
                preferences().edit().putBoolean("bootstrap_started", true).apply()
                RuntimeInstallationWorker.enqueueBundledBootstrap(this, diagnostics.abi)
            }
            if (!health.prootReady && operation?.stage?.name == "FAILED") {
                if (BuildConfig.DEBUG) {
                    progress.addView(label("Diagnóstico de depuração ativo: esta falha foi registrada e pode ser exportada abaixo.", 13f, warning).apply { setPadding(0, dp(10), 0, 0) })
                }
                addButton(body, "Salvar diagnóstico de instalação", true) {
                    AppDiagnosticLog.warning("InstallerUi", "Usuário exportou falha de instalação.", mapOf("operation" to operation.operationId, "abi" to operation.abi, "message" to operation.message))
                    requestDiagnosticExport()
                }
                addButton(body, "Tentar preparar recursos essenciais novamente", true) {
                    preferences().edit().putBoolean("bootstrap_started", true).apply()
                    RuntimeInstallationWorker.enqueueBundledBootstrap(this, diagnostics.abi)
                    showSystemInstaller()
                }
            }
            if (!health.rootfsReady && health.prootReady) {
                LinuxCatalog.distributions.firstOrNull { it.id == "debian-arm64" && it.architecture == diagnostics.abi }?.let { distro ->
                    if (!preferences().getBoolean("essential_rootfs_started", false)) {
                        preferences().edit().putBoolean("essential_rootfs_started", true).putString("selected_distribution", distro.id).apply()
                        selectedDistribution = distro
                        RuntimeInstallationWorker.enqueueDistribution(this, diagnostics.abi, distro.id)
                    }
                    addButton(body, "Reiniciar download do perfil essencial (${distro.name})") {
                        RuntimeInstallationWorker.enqueueDistribution(this, diagnostics.abi, distro.id)
                        showSystemInstaller()
                    }
                }
            } else if (!preferences().getBoolean("default_driver_started", false)) {
                preferences().edit().putBoolean("default_driver_started", true).apply()
                RuntimeMaintenanceWorker.enqueueGraphics(this, diagnostics.abi, GraphicsBackend.OPENGL)
            }
            if (health.ready && driverReady) {
                preferences().edit().putBoolean("system_bootstrap_complete", true).apply()
                addButton(body, "Abrir hub", true) { showHub() }
            } else {
                addButton(body, "Atualizar progresso") { showSystemInstaller() }
                body.postDelayed({
                    if (!isFinishing && !isDestroyed && !preferences().getBoolean("system_bootstrap_complete", false)) showSystemInstaller()
                }, 2_500L)
            }
        }
    }

    private fun showHub() {
        if (!isBootstrapComplete()) {
            showSystemInstaller()
            return
        }
        renderShell("Hub de aplicativos", Destination.HUB) { body ->
            val compatibility = currentCompatibility()
            val health = RuntimeHealthEngine.assess(prootManager.installed(), activeRootfs(), activeEnvironmentId, storageBridge.sourceDirectory())
            introCard(body, if (health.ready) "Ambiente pronto" else "Configuração pendente", health.diagnosis, if (health.ready) success else warning)
            statusStrip(body, "Ambiente ativo", activeRootfs()?.id ?: "Nenhum rootfs selecionado", if (health.ready) success else warning)
            section(body, "Lojas conectadas")
            val stores = card(body)
            stores.addView(label("Repositórios Linux", 16f, accent))
            stores.addView(label("Aplicativos Linux compatíveis são instalados diretamente no rootfs ativo pelo gerenciador de pacotes da distribuição.", 13f, muted).apply { setPadding(0, dp(4), 0, dp(8)) })
            stores.addView(label("GitHub Releases", 16f, accent))
            stores.addView(label("Drivers e runtimes mostram versões publicadas pelos repositórios selecionados e baixam o ativo escolhido sem abrir o navegador.", 13f, muted).apply { setPadding(0, dp(4), 0, 0) })
            section(body, "Aplicativos compatíveis")
            val visible = HubCatalog.applications.filter { compatibility.supports(it) }
            if (visible.isEmpty()) {
                introCard(body, "Nenhum aplicativo disponível", "Instale o runtime essencial e um rootfs Linux; configure um desktop para liberar aplicativos gráficos.", warning)
            } else visible.forEach { applicationCard(body, it) }
            section(body, "Acesso rápido")
            horizontalActions(body, "Linux", { showLinux() }, "Configurações", { showSettings() })
        }
    }

    private fun showLinux() {
        renderShell("Linux", Destination.LINUX) { body ->
            activeRootfs()?.let { environment ->
                introCard(body, "Ambiente ativo", "${environment.id} • ${environment.architecture}", success)
                addButton(body, "Abrir terminal Linux", true) { showTerminal() }
            } ?: emptyState(body, "Nenhum ambiente ativo", "Escolha uma distribuição abaixo ou importe um rootfs compatível para preparar uma sessão Linux.", "Ir para instalação") { showSystemInstaller() }
            section(body, "Distribuições")
            LinuxCatalog.distributions.filter { it.architecture == diagnostics.abi }.forEach { distro ->
                val box = card(body)
                box.addView(label(distro.name, 18f, accent))
                box.addView(label("${distro.version} • ${distro.sizeLabel}", 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
                box.addView(label(distro.compatibility, 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
                addButton(box, "Baixar e instalar ${distro.name}", selectedDistribution?.id == distro.id) {
                    selectedDistribution = distro
                    preferences().edit().putString("selected_distribution", distro.id).apply()
                    RuntimeInstallationWorker.enqueueDistribution(this, diagnostics.abi, distro.id)
                    toast("Instalação de ${distro.name} agendada.")
                }
            }
            section(body, "Ambientes instalados")
            val installed = rootfsManager.list()
            if (installed.isEmpty()) emptyState(body, "Sem ambientes instalados", "Quando uma distribuição terminar a instalação, ela ficará disponível nesta área.")
            installed.forEach { environment ->
                addButton(body, if (environment.id == activeEnvironmentId) "${environment.id} (ativo)" else "Usar ${environment.id}") {
                    activateEnvironment(environment.id)
                    showLinux()
                }
            }
            addButton(body, "Importar rootfs por arquivo") {
                rootfsImportLauncher.launch(arrayOf("*/*"))
            }
        }
    }

    private fun showSettings() {
        renderShell("Configurações", Destination.SETTINGS) { body ->
            introCard(body, "Perfil do dispositivo", "${diagnostics.architecture} • ${diagnostics.abi}\nGPU: ${diagnostics.gpu} (${diagnostics.gpuFamily})", accent)
            val backend = spinner(body, "Backend gráfico", listOf("Automático — ${diagnostics.recommendedGraphicsBackend}", "Vulkan", "OpenGL", "Zink", "VirGL"))
            val desktop = spinner(body, "Interface Linux", listOf("Sem desktop", "XFCE", "LXQt", "Openbox"))
            val architecture = spinner(body, "Compatibilidade", listOf("ARM64 nativo", "Box64 opcional", "FEX opcional", "Box86 opcional"))
            addButton(body, "Salvar configurações", true) {
                val selectedDesktop = desktop.selectedItem.toString()
                val selectedCompatibility = architecture.selectedItem.toString()
                preferences().edit()
                    .putString("backend", backend.selectedItem.toString())
                    .putString("desktop", selectedDesktop)
                    .putString("architecture", selectedCompatibility)
                    .apply()
                val scheduled = mutableListOf<String>()
                when (selectedDesktop) {
                    "XFCE" -> { RuntimeMaintenanceWorker.enqueueDesktop(this, diagnostics.abi, com.linuxbr.mobile.runtime.DesktopEnvironment.XFCE); scheduled += "XFCE" }
                    "LXQt" -> { RuntimeMaintenanceWorker.enqueueDesktop(this, diagnostics.abi, com.linuxbr.mobile.runtime.DesktopEnvironment.LXQT); scheduled += "LXQt" }
                    "Openbox" -> { RuntimeMaintenanceWorker.enqueueDesktop(this, diagnostics.abi, com.linuxbr.mobile.runtime.DesktopEnvironment.OPENBOX); scheduled += "Openbox" }
                }
                when (selectedCompatibility) {
                    "Box64 opcional" -> { RuntimeMaintenanceWorker.enqueueCompatibility(this, diagnostics.abi, com.linuxbr.mobile.runtime.CompatibilityRuntime.BOX64); scheduled += "Box64" }
                    "Box86 opcional" -> { RuntimeMaintenanceWorker.enqueueCompatibility(this, diagnostics.abi, com.linuxbr.mobile.runtime.CompatibilityRuntime.BOX86); scheduled += "Box86" }
                    "FEX opcional" -> { RuntimeMaintenanceWorker.enqueueCompatibility(this, diagnostics.abi, com.linuxbr.mobile.runtime.CompatibilityRuntime.FEX); scheduled += "FEX" }
                }
                AppDiagnosticLog.info("Settings", "Perfil salvo: desktop=$selectedDesktop, compatibilidade=$selectedCompatibility")
                toast(if (scheduled.isEmpty()) "Configurações salvas. O hub foi filtrado para este perfil." else "Configurações salvas. Instalação agendada: ${scheduled.joinToString()}.")
            }
            section(body, "Drivers e runtimes por versão")
            bundledTurnipCatalog(body)
            val compatibility = currentCompatibility()
            val sources = HubCatalog.versionedComponents.filter { compatibility.supports(it) }
            if (sources.isEmpty()) introCard(body, "Nenhum componente compatível", "Não há driver ou runtime listado para a ABI e GPU detectadas.", warning)
            sources.forEach { source -> versionedSourceCard(body, source) }
            section(body, "Catálogo híbrido")
            addButton(body, "Ver componentes e integridade") { showHybridComponentCatalog() }
            section(body, "Operações do ambiente")
            FutureSurfaceCatalog.environmentOperations.forEach { futureSurfaceCard(body, it) }
            section(body, "Diagnóstico")
            addButton(body, "Executar testes no aparelho", true) { showDeviceTests() }
            addButton(body, "Salvar relatório de diagnóstico") { requestDiagnosticExport() }
            addButton(body, "Arquivos do sistema") { showSystemInstaller() }
        }
    }

    private fun bundledTurnipCatalog(parent: LinearLayout) {
        if (!BundledDriverManager.supportsTurnip(diagnostics)) {
            introCard(parent, "Driver padrão do aparelho", "Este perfil usa o OpenGL do sistema. As versões Turnip incluídas são restritas a ARM64 com Adreno 6xx detectada; nenhum driver adicional será aplicado neste aparelho.", muted)
            return
        }
        val rootfs = activeRootfs()
        val manager = BundledDriverManager(this)
        BundledDriverManager.turnipDrivers.forEach { driver ->
            val installed = rootfs?.let { manager.installedVersion(it.id) } == driver.version
            val box = card(parent)
            box.addView(label(driver.title, 17f, accent))
            box.addView(label(driver.description, 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
            box.addView(statusChip(if (installed) "Instalado neste ambiente" else "Incluído no aplicativo", if (installed) success else accent).apply { setPadding(0, dp(10), 0, 0) })
            addButton(box, if (installed) "Reinstalar ${driver.title}" else "Instalar ${driver.title}", !installed) {
                val environment = activeRootfs()
                if (environment == null) {
                    toast("Instale e ative um rootfs Linux antes de aplicar um driver Turnip.")
                } else {
                    RuntimeMaintenanceWorker.enqueueBundledTurnip(this, diagnostics.abi, driver.version)
                    AppDiagnosticLog.info("BundledDriver", "Instalação solicitada: ${driver.title} em ${environment.id}")
                    toast("${driver.title} será instalado no ambiente ativo.")
                    showSettings()
                }
            }
        }
    }

    private fun showHybridComponentCatalog() {
        renderShell("Componentes híbridos", Destination.SETTINGS) { body ->
            introCard(body, "Origem e estado", "Cada entrada registra origem, licença, ABI, hash quando o artefato é empacotado e a política de atualização. O estado instalado é guardado por ambiente Linux.", accent)
            val environmentId = activeRootfs()?.id
            val store = HybridComponentStateStore(this)
            val compatible = HybridComponentCatalog.definitions.filter { definition ->
                definition.supportedAbis.contains(diagnostics.abi) && (definition.gpuFamilies.isEmpty() || definition.gpuFamilies.contains(diagnostics.gpuFamily))
            }
            if (compatible.isEmpty()) emptyState(body, "Nenhum componente compatível", "Não há componente híbrido declarado para a ABI e GPU detectadas.")
            compatible.forEach { definition ->
                val state = store.status(definition, environmentId)
                val color = when (state) {
                    ComponentInstallState.INSTALLED -> success
                    ComponentInstallState.INVALID -> error
                    ComponentInstallState.EXTERNAL_DEPENDENCY -> muted
                    ComponentInstallState.AVAILABLE -> warning
                }
                val stateLabel = when (state) {
                    ComponentInstallState.INSTALLED -> "Instalado"
                    ComponentInstallState.INVALID -> "Integridade pendente"
                    ComponentInstallState.EXTERNAL_DEPENDENCY -> "Dependência externa"
                    ComponentInstallState.AVAILABLE -> "Disponível"
                }
                val card = card(body)
                card.addView(label(definition.title, 17f, text))
                card.addView(label("${definition.version} • ${definition.delivery} • atualização ${definition.updatePolicy}", 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
                card.addView(label("Origem: ${definition.sourceUrl}\nLicença: ${definition.license}\nHash: ${definition.sha256 ?: "verificado na origem/release"}", 12f, muted).apply { setPadding(0, dp(6), 0, 0) })
                card.addView(statusChip(stateLabel, color).apply { setPadding(0, dp(10), 0, 0) })
            }
        }
    }

    private fun showDeviceTests() {
        lateinit var resultsArea: LinearLayout
        renderShell("Testes do aparelho", Destination.SETTINGS) { body ->
            introCard(body, "Validação local", "Os testes não baixam nem modificam drivers. Eles verificam o Crash Guard, bundle, PRoot, rootfs, armazenamento, sessão, X11, áudio, input e runtimes configurados neste aparelho.", accent)
            addButton(body, "Executar testes agora", true) { runDeviceTests(resultsArea) }
            addButton(body, "Salvar relatório de diagnóstico") { requestDiagnosticExport() }
            section(body, "Resultados")
            resultsArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            body.addView(resultsArea)
            renderDeviceTestResults(resultsArea, RuntimeSelfTestStore(this).load())
        }
    }

    private fun runDeviceTests(target: LinearLayout) {
        target.removeAllViews()
        repeat(3) { skeletonCard(target) }
        lifecycleScope.launch {
            val results = RuntimeSelfTestEngine(this@MainActivity).run()
            runOnUiThread {
                renderDeviceTestResults(target, results)
                toast("${results.count { it.status == RuntimeSelfTestStatus.PASSED }} de ${results.size} verificações aprovadas.")
            }
        }
    }

    private fun renderDeviceTestResults(target: LinearLayout, results: List<RuntimeSelfTestResult>) {
        target.removeAllViews()
        if (results.isEmpty()) {
            emptyState(target, "Nenhum teste executado", "Execute os testes neste aparelho para registrar o estado real de cada subsistema.")
            return
        }
        results.forEach { result ->
            val color = when (result.status) {
                RuntimeSelfTestStatus.PASSED -> success
                RuntimeSelfTestStatus.FAILED -> error
                RuntimeSelfTestStatus.NOT_CONFIGURED -> warning
                RuntimeSelfTestStatus.EXTERNAL_DEPENDENCY -> muted
            }
            val label = when (result.status) {
                RuntimeSelfTestStatus.PASSED -> "Aprovado"
                RuntimeSelfTestStatus.FAILED -> "Falhou"
                RuntimeSelfTestStatus.NOT_CONFIGURED -> "Não configurado"
                RuntimeSelfTestStatus.EXTERNAL_DEPENDENCY -> "Dependência externa"
            }
            val card = card(target)
            card.addView(label(result.title, 16f, text))
            card.addView(label(result.detail, 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
            card.addView(statusChip(label, color).apply { setPadding(0, dp(10), 0, 0) })
        }
    }

    private fun showVersionCatalog(source: VersionedComponentSource) {
        lateinit var body: LinearLayout
        renderShell(source.title, Destination.SETTINGS) { target ->
            body = target
            introCard(body, "Consultando versões", "Buscando releases oficiais em ${source.repositoryUrl}.", accent)
            repeat(2) { skeletonCard(body) }
        }
        lifecycleScope.launch {
            val versions = releases.releaseVersions(source.repositoryUrl)
            runOnUiThread {
                body.removeAllViews()
                if (versions.isEmpty()) {
                    emptyState(body, "Nenhuma release compatível", "O repositório não publicou ativos estáveis compatíveis para este componente. Nenhuma compilação local será iniciada.")
                    return@runOnUiThread
                }
                introCard(body, "Versões disponíveis", "Escolha um ativo. O download permanece no aplicativo e é salvo em armazenamento privado.", accent)
                versions.forEach { release ->
                    val asset = releases.chooseForCatalog(release.assets, diagnostics.abi, source.assetMarkers)
                    if (asset != null) versionCard(body, source, release.title.ifBlank { release.tag }, release.publishedAt, asset)
                }
                if (body.childCount == 1) emptyState(body, "Sem ativo compatível", "Foram encontradas releases, mas nenhum arquivo corresponde à ABI ou aos tipos aceitos para este componente.")
            }
        }
    }

    private fun applicationCard(parent: LinearLayout, application: HubApplication) {
        val box = card(parent)
        box.addView(label(application.title, 18f, text))
        box.addView(label(application.subtitle, 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
        box.addView(statusChip(if (application.id == "terminal") "Acesso direto" else "Instalação sob demanda", accent).apply { setPadding(0, dp(10), 0, 0) })
        addButton(box, if (application.id == "terminal") "Abrir" else "Instalar no Linux", application.id == "terminal") {
            if (application.id == "terminal") showTerminal() else application.packageName?.let { installLinuxPackage(application, it) }
        }
    }

    private fun versionedSourceCard(parent: LinearLayout, source: VersionedComponentSource) {
        val box = card(parent)
        box.addView(label(source.title, 17f, accent))
        box.addView(label(source.description, 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
        box.addView(statusChip("Disponível sob demanda", muted).apply { setPadding(0, dp(10), 0, 0) })
        addButton(box, "Ver versões disponíveis") { showVersionCatalog(source) }
    }

    private fun versionCard(parent: LinearLayout, source: VersionedComponentSource, release: String, publishedAt: String, asset: ReleaseAsset) {
        val box = card(parent)
        box.addView(label(release, 17f, text))
        box.addView(label(getString(R.string.download_asset_details, asset.name, formatSize(asset.sizeBytes), publishedAt.take(10)), 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
        box.addView(statusChip("Download externo", accent).apply { setPadding(0, dp(10), 0, 0) })
        addButton(box, "Baixar esta versão", true) { downloadAsset(source, release, asset) }
    }

    private fun downloadAsset(source: VersionedComponentSource, release: String, asset: ReleaseAsset) {
        val progressLabel = TextView(this).apply {
            setTextColor(this@MainActivity.text)
            text = getString(R.string.download_preparing, asset.name, formatSize(asset.sizeBytes))
        }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = asset.sizeBytes <= 0L
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(10), dp(22), dp(8))
            addView(progressLabel)
            addView(progressBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12)).apply { setMargins(0, dp(16), 0, 0) })
        }
        val dialog = AlertDialog.Builder(this).setTitle(getString(R.string.download_dialog_title, source.title)).setView(panel).setCancelable(false).create()
        dialog.show()
        lifecycleScope.launch {
            val component = RemoteComponent("${source.id}-${release}", source.title, source.description, source.repositoryUrl, asset.downloadUrl, setOf(diagnostics.abi))
            when (val result = downloads.download(component) { progress -> runOnUiThread {
                progressBar.isIndeterminate = progress.totalBytes <= 0L
                progressBar.progress = (progress.fraction * 100).toInt()
                progressLabel.text = getString(R.string.download_progress, progressBar.progress, formatSize(progress.downloadedBytes), formatSize(progress.totalBytes))
            } }) {
                is DownloadResult.Success -> {
                    preferences().edit().putString("downloaded_${source.id}", release).apply()
                    dialog.dismiss()
                    toast(getString(R.string.download_saved, source.title, release, result.file.name))
                }
                is DownloadResult.NeedsRepository -> {
                    dialog.dismiss()
                    toast("Nenhum ativo direto foi disponibilizado para esta versão.")
                }
                is DownloadResult.Failure -> {
                    dialog.dismiss()
                    toast(result.message)
                }
            }
        }
    }

    private fun installLinuxPackage(application: HubApplication, packageName: String) {
        lifecycleScope.launch {
            val session = ensureLinuxSession()
            if (session == null) {
                toast("Instale PRoot e um rootfs Linux antes de baixar ${application.title}.")
                return@launch
            }
            toast("Instalando ${application.title} pelo repositório Linux…")
            val command = "if command -v apt-get >/dev/null 2>&1; then apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y $packageName; elif command -v apk >/dev/null 2>&1; then apk add $packageName; elif command -v pacman >/dev/null 2>&1; then pacman -Sy --noconfirm $packageName; else echo 'Gerenciador de pacotes não suportado'; fi"
            val output = terminalManager.execute(session, command)
            toast("${application.title}: ${output.takeLast(180)}")
        }
    }

    private fun showTerminal() {
        renderShell("Terminal Linux", Destination.LINUX) { body ->
            val output = TextView(this).apply {
                text = getString(R.string.terminal_prompt)
                setTextColor(success)
                textSize = 13f
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = rounded(Color.BLACK, 16)
            }
            body.addView(output, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260)))
            val command = EditText(this).apply {
                hint = "Digite um comando Linux"
                setTextColor(this@MainActivity.text)
                setHintTextColor(muted)
                setSingleLine(true)
                background = rounded(surfaceHigh, 12)
            }
            body.addView(command, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { setMargins(0, dp(12), 0, 0) })
            lifecycleScope.launch {
                terminalSession = ensureLinuxSession()
                output.append(if (terminalSession == null) "\nAmbiente ainda não está pronto." else "\nSessão ativa: ${terminalSession?.label}\n$ ")
            }
            addButton(body, "Executar", true) {
                lifecycleScope.launch {
                    val session = ensureLinuxSession() ?: return@launch toast("Não há ambiente Linux pronto.")
                    val result = terminalManager.execute(session, command.text.toString())
                    output.append("${command.text}\n$result\n$ ")
                    command.text.clear()
                }
            }
        }
    }

    private fun handleImportedRootfs(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val file = copyImport(uri)
            val inspection = RootfsValidator(this).inspectFile(file)
            if (!inspection.valid) toast("Rootfs recusado: ${inspection.warnings.joinToString()}")
            else {
                importedRootfs = file
                val id = RootfsManager.customEnvironmentId(System.currentTimeMillis())
                RuntimeInstallationWorker.enqueueImportedArchive(this, diagnostics.abi, id, file)
                toast("Instalação do rootfs importado agendada.")
            }
        }.onFailure { toast(it.message ?: "Não foi possível importar o arquivo.") }
    }

    private fun renderFullscreen(title: String, block: (LinearLayout) -> Unit) {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(28), dp(22), dp(28), dp(22)); setBackgroundColor(this@MainActivity.background) }
        root.addView(header(title, null), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76)))
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        block(body)
        setContentView(root)
    }

    private fun renderShell(title: String, destination: Destination, block: (LinearLayout) -> Unit) {
        val drawer = DrawerLayout(this).apply { setBackgroundColor(this@MainActivity.background); setScrimColor(Color.argb(190, 0, 0, 0)) }
        val main = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(LinuxbrUiTokens.spaceLg), dp(LinuxbrUiTokens.spaceMd), dp(LinuxbrUiTokens.spaceLg), dp(LinuxbrUiTokens.spaceMd)); setBackgroundColor(this@MainActivity.background) }
        main.addView(header(title) { drawer.openDrawer(GravityCompat.START) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(68)))
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(24)) }
        scroll.addView(body)
        main.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        drawer.addView(main, DrawerLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        drawer.addView(drawerMenu(drawer, destination), DrawerLayout.LayoutParams(dp(292), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START))
        block(body)
        setContentView(drawer)
    }

    private fun drawerMenu(drawer: DrawerLayout, active: Destination): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(22), dp(18), dp(18))
        setBackgroundColor(surface)
        addView(logoView(dp(88)), LinearLayout.LayoutParams(dp(88), dp(88)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        addView(label("LinuxBR Mobile", 20f, text).apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(10), 0, dp(20)) })
        navigationButton(this, R.drawable.ic_hub_24, "Hub de aplicativos", active == Destination.HUB) { drawer.closeDrawer(GravityCompat.START); showHub() }
        navigationButton(this, R.drawable.ic_terminal_24, "Linux", active == Destination.LINUX) { drawer.closeDrawer(GravityCompat.START); showLinux() }
        navigationButton(this, R.drawable.ic_settings_24, "Configurações", active == Destination.SETTINGS) { drawer.closeDrawer(GravityCompat.START); showSettings() }
        navigationButton(this, R.drawable.ic_install_24, "Instalar sistema", active == Destination.INSTALL) { drawer.closeDrawer(GravityCompat.START); showSystemInstaller() }
        addView(View(this@MainActivity), LinearLayout.LayoutParams(1, 0, 1f))
        addView(label("v${BuildConfig.VERSION_NAME} • ${diagnostics.abi}", 12f, muted))
    }

    private fun header(title: String, onMenu: (() -> Unit)?): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        if (onMenu != null) addView(ImageButton(this@MainActivity).apply {
            setImageResource(R.drawable.ic_menu_24)
            contentDescription = "Abrir navegação"
            background = rounded(surfaceHigh, LinuxbrUiTokens.radiusSm)
            setOnClickListener { onMenu() }
        }, LinearLayout.LayoutParams(dp(LinuxbrUiTokens.touchTarget), dp(LinuxbrUiTokens.touchTarget)).apply { setMargins(0, 0, dp(LinuxbrUiTokens.spaceSm), 0) })
        addView(logoView(dp(54)), LinearLayout.LayoutParams(dp(54), dp(54)))
        addView(label(title, 24f, text).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun logoView(size: Int) = ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        adjustViewBounds = true
        contentDescription = "Logo LinuxBR Mobile completa"
        background = null
        load(R.drawable.linuxbr_mobile_logo_transparent) {
            crossfade(160)
            size(size)
            precision(Precision.EXACT)
            scale(Scale.FIT)
            placeholder(R.drawable.linuxbr_mobile_logo_transparent)
            error(R.drawable.linuxbr_mobile_logo_transparent)
        }
        setPadding(0, 0, 0, 0)
    }

    private fun navigationButton(parent: LinearLayout, icon: Int, title: String, selected: Boolean, onClick: () -> Unit) {
        parent.addView(Button(this).apply {
            text = title
            textSize = 15f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            isAllCaps = false
            setTextColor(if (selected) this@MainActivity.background else this@MainActivity.text)
            setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0)
            compoundDrawablePadding = dp(LinuxbrUiTokens.spaceSm)
            contentDescription = "Ir para $title"
            background = rounded(if (selected) accent else surfaceHigh, LinuxbrUiTokens.radiusSm)
            setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(LinuxbrUiTokens.touchTarget)).apply { setMargins(0, 0, 0, dp(9)) })
    }

    private fun introCard(parent: LinearLayout, title: String, message: String, titleColor: Int) {
        val box = card(parent)
        box.addView(label(title, 18f, titleColor).apply { typeface = Typeface.DEFAULT_BOLD })
        box.addView(label(message, 14f, muted).apply { setPadding(0, dp(7), 0, 0) })
    }

    private fun card(parent: LinearLayout): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(LinuxbrUiTokens.spaceLg), dp(14), dp(LinuxbrUiTokens.spaceLg), dp(14))
        background = rounded(surface, LinuxbrUiTokens.radiusLg)
        parent.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(12)) })
    }

    private fun statusStrip(parent: LinearLayout, title: String, value: String, color: Int) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(LinuxbrUiTokens.spaceMd), dp(LinuxbrUiTokens.spaceSm), dp(LinuxbrUiTokens.spaceMd), dp(LinuxbrUiTokens.spaceSm))
            background = rounded(LinuxbrUiTokens.surfaceMuted, LinuxbrUiTokens.radiusMd)
            addView(statusChip(title, color))
            addView(label(value, 13f, muted).apply { setPadding(dp(LinuxbrUiTokens.spaceSm), 0, 0, 0) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        parent.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(LinuxbrUiTokens.spaceMd)) })
    }

    private fun statusChip(value: String, color: Int): TextView = label(value, 12f, color).apply {
        typeface = Typeface.DEFAULT_BOLD
        contentDescription = value
    }

    private fun emptyState(parent: LinearLayout, title: String, message: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        val box = card(parent)
        box.addView(label(title, 18f, warning).apply { typeface = Typeface.DEFAULT_BOLD })
        box.addView(label(message, 14f, muted).apply { setPadding(0, dp(LinuxbrUiTokens.spaceSm), 0, 0) })
        if (actionLabel != null && action != null) addButton(box, actionLabel, false, action)
    }

    private fun futureSurfaceCard(parent: LinearLayout, item: FutureSurface) {
        val box = card(parent)
        box.addView(label(item.title, 16f, text))
        box.addView(label(item.description, 13f, muted).apply { setPadding(0, dp(5), 0, 0) })
        box.addView(statusChip("Disponibilidade futura", muted).apply { setPadding(0, dp(LinuxbrUiTokens.spaceSm), 0, 0) })
    }

    private fun skeletonCard(parent: LinearLayout) {
        val box = card(parent)
        skeletonBlock(box, 0.56f, dp(16))
        skeletonBlock(box, 0.9f, dp(11), dp(LinuxbrUiTokens.spaceSm))
        skeletonBlock(box, 0.42f, dp(11), dp(6))
    }

    private fun skeletonRow(parent: LinearLayout) {
        skeletonBlock(parent, 0.68f, dp(10), dp(LinuxbrUiTokens.spaceMd))
    }

    private fun skeletonBlock(parent: LinearLayout, widthFraction: Float, height: Int, topMargin: Int = 0) {
        val block = View(this).apply {
            background = rounded(surfaceHigh, LinuxbrUiTokens.radiusSm)
            alpha = 0.68f
            scaleX = widthFraction
            pivotX = 0f
        }
        parent.addView(block, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height).apply { setMargins(0, topMargin, 0, 0) })
    }

    private fun setupColor(state: SetupSurfaceState): Int = when (state) {
        SetupSurfaceState.READY -> success
        SetupSurfaceState.IN_PROGRESS -> accent
        SetupSurfaceState.RECOVERABLE_ERROR -> error
        SetupSurfaceState.BLOCKED -> warning
    }

    private fun addButton(parent: LinearLayout, label: String, primary: Boolean = false, onClick: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(if (primary) Color.WHITE else accent)
            contentDescription = label
            background = rounded(if (primary) accent else surfaceHigh, LinuxbrUiTokens.radiusSm)
            setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { setMargins(0, dp(10), 0, 0) })
    }

    private fun horizontalActions(parent: LinearLayout, first: String, firstAction: () -> Unit, second: String, secondAction: () -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val firstButton = Button(this).apply { text = first; isAllCaps = false; setTextColor(accent); background = rounded(surfaceHigh, 12); setOnClickListener { firstAction() } }
        val secondButton = Button(this).apply { text = second; isAllCaps = false; setTextColor(accent); background = rounded(surfaceHigh, 12); setOnClickListener { secondAction() } }
        row.addView(firstButton, LinearLayout.LayoutParams(0, dp(46), 1f))
        row.addView(secondButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(10), 0, 0, 0) })
        parent.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
    }

    private fun section(parent: LinearLayout, value: String) {
        parent.addView(label(value, 18f, accent).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(10), 0, dp(8)) })
    }

    private fun spinner(parent: LinearLayout, title: String, values: List<String>): Spinner {
        parent.addView(label(title, 14f, muted).apply { setPadding(0, dp(8), 0, dp(5)) })
        return Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, values)
            parent.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        }
    }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply { text = value; textSize = size; setTextColor(color); setLineSpacing(0f, 1.14f) }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun preferences() = getPreferences(MODE_PRIVATE)
    private fun toast(value: String) = Toast.makeText(this, value, Toast.LENGTH_LONG).show()
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun formatSize(bytes: Long) = if (bytes <= 0) "tamanho não informado" else if (bytes < 1_048_576) "${bytes / 1024} KB" else "%.1f MB".format(bytes / 1_048_576.0)

    private fun enterImmersiveLandscape() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val decor = window.decorView ?: return
        if (!decor.isAttachedToWindow) return
        @Suppress("DEPRECATION")
        decor.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            decor.windowInsetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    private fun currentCompatibility(): HubCompatibility = HubCompatibility(
        linuxReady = prootManager.installed() != null && activeRootfs() != null,
        desktopConfigured = preferences().getString("desktop", "Sem desktop") != "Sem desktop",
        abi = diagnostics.abi,
        gpuFamily = diagnostics.gpuFamily,
    )

    private fun activeRootfs() = LinuxEnvironmentResolver.resolve(activeEnvironmentId, rootfsManager.list())

    private fun isBootstrapComplete(): Boolean {
        val health = RuntimeHealthEngine.assess(prootManager.installed(), activeRootfs(), activeEnvironmentId, storageBridge.sourceDirectory())
        val complete = RuntimeBootstrapGate.canOpenHub(health, preferences().getBoolean("default_driver_ready", false))
        if (!complete && preferences().getBoolean("system_bootstrap_complete", false)) {
            preferences().edit().remove("system_bootstrap_complete").apply()
        }
        return complete
    }

    private fun activateEnvironment(id: String) {
        val rootfs = rootfsManager.get(id) ?: return
        activeEnvironmentId = rootfs.id
        terminalSession = null
        environments.save(rootfs)
        preferences().edit().putString("active_environment_id", rootfs.id).apply()
    }

    private suspend fun ensureLinuxSession(): TerminalSessionManager.Session? {
        terminalSession?.takeIf { it.environmentConfigured && it.process.isAlive }?.let { return it }
        terminalSession = sessionFactory.createForActiveEnvironment(activeEnvironmentId, rootfsManager.list(), prootManager.installed()?.binary, storageBridge::prootBindings)
        return terminalSession?.takeIf { it.environmentConfigured }
    }

    private fun copyImport(uri: Uri): File {
        val name = (uri.lastPathSegment?.substringAfterLast('/') ?: "rootfs-import.tar.gz").replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val target = File(filesDir, "linuxbr/imports/${System.currentTimeMillis()}-$name").apply { parentFile?.mkdirs() }
        requireNotNull(contentResolver.openInputStream(uri)).use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        return target
    }
}
