package com.linuxbr.mobile.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import com.linuxbr.mobile.R
import com.linuxbr.mobile.data.LinuxCatalog
import com.linuxbr.mobile.data.LinuxDistribution
import com.linuxbr.mobile.data.RootfsInspection
import com.linuxbr.mobile.data.RootfsValidator
import com.linuxbr.mobile.download.DownloadManager
import com.linuxbr.mobile.download.DownloadProgress
import com.linuxbr.mobile.download.DownloadResult
import com.linuxbr.mobile.hardware.DeviceDiagnostics
import com.linuxbr.mobile.hardware.DeviceDiagnosticsReader
import com.linuxbr.mobile.runtime.ProotInstallResult
import com.linuxbr.mobile.runtime.ProotRuntimeManager
import com.linuxbr.mobile.runtime.RootfsInstallResult
import com.linuxbr.mobile.runtime.RootfsManager
import com.linuxbr.mobile.runtime.SharedStorageBridge
import com.linuxbr.mobile.runtime.DesktopEnvironment
import com.linuxbr.mobile.runtime.LinuxPackageManager
import com.linuxbr.mobile.runtime.CompatibilityRuntime
import com.linuxbr.mobile.runtime.CompatibilityRuntimeManager
import com.linuxbr.mobile.runtime.TermuxX11Manager
import com.linuxbr.mobile.runtime.GraphicsRuntimeManager
import com.linuxbr.mobile.runtime.AndroidLinuxBridge
import com.linuxbr.mobile.runtime.RootfsBackupManager
import com.linuxbr.mobile.runtime.RootfsBackupResult
import com.linuxbr.mobile.runtime.PerformanceMonitor
import com.linuxbr.mobile.runtime.FpsMonitor
import com.linuxbr.mobile.terminal.TerminalSessionManager
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout
    private lateinit var diagnostics: DeviceDiagnostics
    private lateinit var downloadManager: DownloadManager
    private lateinit var releaseResolver: com.linuxbr.mobile.download.GitHubReleaseResolver
    private lateinit var terminalManager: TerminalSessionManager
    private lateinit var rootfsManager: RootfsManager
    private lateinit var prootRuntimeManager: ProotRuntimeManager
    private lateinit var sharedStorageBridge: SharedStorageBridge
    private lateinit var linuxPackageManager: LinuxPackageManager
    private lateinit var compatibilityRuntimeManager: CompatibilityRuntimeManager
    private lateinit var termuxX11Manager: TermuxX11Manager
    private lateinit var graphicsRuntimeManager: GraphicsRuntimeManager
    private lateinit var androidLinuxBridge: AndroidLinuxBridge
    private lateinit var rootfsBackupManager: RootfsBackupManager
    private lateinit var performanceMonitor: PerformanceMonitor
    private val fpsMonitor = FpsMonitor()
    private var terminalSession: TerminalSessionManager.Session? = null
    private var selectedDistribution: LinuxDistribution? = null
    private var importInspection: RootfsInspection? = null
    private var importedRootfsFile: File? = null

    private val background = Color.rgb(10, 15, 20)
    private val surface = Color.rgb(18, 26, 34)
    private val surfaceHigh = Color.rgb(27, 39, 50)
    private val text = Color.rgb(244, 247, 250)
    private val muted = Color.rgb(158, 173, 185)
    private val accent = Color.rgb(139, 233, 167)
    private val warning = Color.rgb(246, 200, 110)
    private val error = Color.rgb(255, 142, 142)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = background
        window.navigationBarColor = background
        downloadManager = DownloadManager(this)
        releaseResolver = com.linuxbr.mobile.download.GitHubReleaseResolver()
        terminalManager = TerminalSessionManager()
        rootfsManager = RootfsManager(this)
        prootRuntimeManager = ProotRuntimeManager(this)
        sharedStorageBridge = SharedStorageBridge(this)
        linuxPackageManager = LinuxPackageManager(terminalManager)
        compatibilityRuntimeManager = CompatibilityRuntimeManager(terminalManager, this)
        termuxX11Manager = TermuxX11Manager(this)
        graphicsRuntimeManager = GraphicsRuntimeManager()
        androidLinuxBridge = AndroidLinuxBridge(this, sharedStorageBridge.sourceDirectory())
        rootfsBackupManager = RootfsBackupManager(this, rootfsManager)
        performanceMonitor = PerformanceMonitor(this)
        diagnostics = DeviceDiagnosticsReader.read(this)
        selectedDistribution = getPreferences(MODE_PRIVATE).getString("selected_distribution", null)?.let { id -> LinuxCatalog.distributions.firstOrNull { it.id == id } }
        if (getPreferences(MODE_PRIVATE).getBoolean("scope_acknowledged", false)) showDashboard() else showWelcome()
    }

    override fun onResume() {
        super.onResume()
        fpsMonitor.start()
    }

    override fun onPause() {
        fpsMonitor.stop()
        super.onPause()
    }

    override fun onDestroy() {
        terminalManager.closeAll()
        super.onDestroy()
    }

    private fun showDashboard() {
        showDiagnosis()
    }

    private fun reset(title: String): ScrollView {
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(this@MainActivity.background)
        }
        val header = TextView(this).apply {
            text = title
            textSize = 25f
            setTextColor(this@MainActivity.text)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(16))
        }
        content.addView(header, LinearLayout.LayoutParams(-1, -2))
        return ScrollView(this).apply {
            setBackgroundColor(this@MainActivity.background)
            addView(content)
            setFillViewport(true)
        }
    }

    private fun text(value: String, size: Float = 15f, color: Int = text): TextView = TextView(this).apply {
        this.text = value
        textSize = size
        setTextColor(color)
        setLineSpacing(0f, 1.18f)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        setBackgroundColor(surface)
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, dp(12)) })
    }

    private fun action(label: String, onClick: () -> Unit, primary: Boolean = false): Button = Button(this).apply {
        text = label
        textSize = 14f
        isAllCaps = false
        setTextColor(if (primary) this@MainActivity.background else accent)
        setBackgroundColor(if (primary) accent else surfaceHigh)
        setOnClickListener { onClick() }
        content.addView(this, LinearLayout.LayoutParams(-1, dp(50)).apply { setMargins(0, dp(8), 0, 0) })
    }

    private fun addBack(onClick: () -> Unit) { action("← Voltar", onClick) }

    private fun showWelcome() {
        val view = reset("LinuxBR Mobile")
        val intro = card()
        intro.addView(text("Linux completo no Android, com instalação orientada e componentes obtidos sob demanda.", 17f))
        intro.addView(text("O APK não inclui Termux, PRoot, rootfs, drivers ou desktops pesados. Esses componentes serão selecionados e obtidos de fontes externas conforme o dispositivo e a escolha do usuário.", 14f, muted).apply { setPadding(0, dp(10), 0, 0) })
        val notice = card()
        notice.addView(text(getString(R.string.scope_warning_title), 18f, warning))
        notice.addView(text(getString(R.string.scope_warning_body), 14f).apply { setPadding(0, dp(8), 0, 0) })
        action(getString(R.string.continue_label), {
            getPreferences(MODE_PRIVATE).edit().putBoolean("scope_acknowledged", true).apply()
            showDiagnosis()
        }, true)
        setContentView(view)
    }

    private fun showDiagnosis() {
        diagnostics = DeviceDiagnosticsReader.read(this)
        val view = reset(getString(R.string.diagnosis_title))
        val info = card()
        info.addView(text("Perfil recomendado", 18f, accent))
        info.addView(text("${diagnostics.architecture} • ${diagnostics.abi}", 16f).apply { setPadding(0, dp(8), 0, 0) })
        info.addView(text("${diagnostics.cpu}\n${diagnostics.cores} núcleos • ${diagnostics.ramAvailableMb} MB livres de ${diagnostics.ramTotalMb} MB\n${diagnostics.androidVersion}\nKernel: ${diagnostics.kernel}", 14f, muted).apply { setPadding(0, dp(8), 0, 0) })
        val gpu = card()
        gpu.addView(text("Gráficos", 18f, accent))
        gpu.addView(text("GPU detectada: ${diagnostics.gpu}\nFamília: ${diagnostics.gpuFamily}\nVulkan: ${if (diagnostics.vulkanSupported) "disponível" else "não confirmado"}\nBackend recomendado: ${diagnostics.recommendedGraphicsBackend}", 14f, muted).apply { setPadding(0, dp(8), 0, 0) })
        val storage = card()
        storage.addView(text("Armazenamento", 18f, accent))
        storage.addView(text(String.format(Locale.US, "%.1f GB livres de %.1f GB\nRoot detectado: %s", diagnostics.storageFreeGb, diagnostics.storageTotalGb, if (diagnostics.rootDetected) "sim" else "não confirmado"), 14f, muted).apply { setPadding(0, dp(8), 0, 0) })
        action(getString(R.string.next), { showDownloads() }, true)
        addBack { showWelcome() }
        setContentView(view)
    }

    private fun showDownloads() {
        val view = reset(getString(R.string.downloads_title))
        content.addView(text("Baixe somente os componentes escolhidos. Quando uma fonte não fornece um arquivo direto, o LinuxBR abre o repositório oficial para seleção manual.", 14f, muted).apply { setPadding(0, 0, 0, dp(14)) })
        LinuxCatalog.components.filter { it.required }.forEach { component -> componentCard(component) }
        content.addView(text("Camadas opcionais", 19f, accent).apply { setPadding(0, dp(10), 0, dp(8)) })
        LinuxCatalog.components.filterNot { it.required }.forEach { component -> componentCard(component) }
        action("Gerenciar drivers gráficos", { showDrivers() })
        action("Ver checklist de instalação", { showInstallChecklist() })
        action("Escolher distribuição", { showCatalog() }, true)
        addBack { showDiagnosis() }
        setContentView(view)
    }

    private fun componentCard(component: com.linuxbr.mobile.data.RemoteComponent) {
        val box = card()
        box.addView(text(component.title, 17f))
        box.addView(text(component.description, 13f, muted).apply { setPadding(0, dp(6), 0, 0) })
        box.addView(text("Arquiteturas: ${component.architectures.joinToString()}", 12f, muted).apply { setPadding(0, dp(6), 0, 0) })
        val label = if (component.downloadUrl == null) "Buscar release oficial" else "Baixar componente"
        val button = Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(accent)
            setBackgroundColor(surfaceHigh)
            setOnClickListener {
                downloadComponentOrResolve(component)
            }
        }
        box.addView(button, LinearLayout.LayoutParams(-1, dp(46)).apply { setMargins(0, dp(10), 0, 0) })
    }

    private fun downloadComponentOrResolve(component: com.linuxbr.mobile.data.RemoteComponent) {
        if (component.id == "proot-runtime") {
            installProotRuntime()
            return
        }
        if (component.downloadUrl != null) {
            downloadComponent(component)
            return
        }
        lifecycleScope.launch {
            val assets = releaseResolver.latestAssets(component.repositoryUrl)
            val asset = releaseResolver.chooseForAbi(assets, diagnostics.abi)
            if (asset == null) {
                openExternal(component.repositoryUrl)
                android.widget.Toast.makeText(this@MainActivity, "Nenhum release compatível encontrado; abrindo o repositório oficial.", android.widget.Toast.LENGTH_LONG).show()
                return@launch
            }
            val resolved = component.copy(downloadUrl = asset.downloadUrl, title = "${component.title} — ${asset.name}")
            downloadComponent(resolved)
        }
    }

    private fun installProotRuntime() {
        lifecycleScope.launch {
            when (val result = prootRuntimeManager.install(diagnostics.abi) { progress -> runOnUiThread { updateDownloadToast(progress) } }) {
                is ProotInstallResult.Success -> {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("proot_runtime_ready", true).apply()
                    android.widget.Toast.makeText(this@MainActivity, "PRoot validado para ${result.runtime.abi}", android.widget.Toast.LENGTH_LONG).show()
                    showDownloads()
                }
                is ProotInstallResult.Failure -> android.widget.Toast.makeText(this@MainActivity, result.message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun downloadComponent(component: com.linuxbr.mobile.data.RemoteComponent) {
        lifecycleScope.launch {
            val result = downloadManager.download(component) { progress -> runOnUiThread { updateDownloadToast(progress) } }
            val message = when (result) {
                is DownloadResult.Success -> {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("downloaded_${component.id}", true).apply()
                    "${component.title} salvo em ${result.file.name}"
                }
                is DownloadResult.NeedsRepository -> "Selecione o arquivo no repositório oficial."
                is DownloadResult.Failure -> result.message
            }
            android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun updateDownloadToast(progress: DownloadProgress) {
        val percent = if (progress.totalBytes > 0) " ${(progress.fraction * 100).toInt()}%" else ""
        title = "Baixando…$percent"
    }

    private fun showCatalog() {
        val view = reset(getString(R.string.catalog_title))
        content.addView(text("As fontes abaixo são externas. O LinuxBR não hospeda e não empacota os rootfs.", 14f, muted).apply { setPadding(0, 0, 0, dp(14)) })
        LinuxCatalog.distributions.forEach { distro -> distributionCard(distro) }
        action("Importar meu próprio Linux", { showImport() }, true)
        action("Checklist de instalação", { showInstallChecklist() })
        action("Configurar ambiente", { showSettings() })
        addBack { showDownloads() }
        setContentView(view)
    }

    private fun distributionCard(distro: LinuxDistribution) {
        val box = card()
        box.addView(text(distro.name, 18f, if (selectedDistribution?.id == distro.id) accent else this@MainActivity.text))
        box.addView(text("${distro.version} • ${distro.architecture} • ${distro.sizeLabel}", 13f, muted).apply { setPadding(0, dp(6), 0, 0) })
        box.addView(text(distro.compatibility, 13f, muted).apply { setPadding(0, dp(6), 0, 0) })
        box.addView(text(distro.warning, 12f, warning).apply { setPadding(0, dp(6), 0, 0) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val select = Button(this).apply {
            text = if (selectedDistribution?.id == distro.id) "Selecionada" else getString(R.string.select)
            isAllCaps = false
            setTextColor(if (selectedDistribution?.id == distro.id) this@MainActivity.background else accent)
            setBackgroundColor(if (selectedDistribution?.id == distro.id) accent else surfaceHigh)
            setOnClickListener {
                selectedDistribution = distro
                getPreferences(MODE_PRIVATE).edit().putString("selected_distribution", distro.id).apply()
                showCatalog()
            }
        }
        row.addView(select, LinearLayout.LayoutParams(0, dp(46), 1f))
        val source = Button(this).apply {
            text = if (distro.downloadUrl == null) "Fonte" else getString(R.string.download)
            isAllCaps = false
            setTextColor(accent)
            setBackgroundColor(surfaceHigh)
            setOnClickListener { if (distro.downloadUrl == null) openExternal(distro.repositoryUrl) else downloadDistribution(distro) }
        }
        row.addView(source, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(8), 0, 0, 0) })
        box.addView(row, LinearLayout.LayoutParams(-1, dp(46)).apply { setMargins(0, dp(10), 0, 0) })
    }

    private fun downloadDistribution(distro: LinuxDistribution) {
        val component = com.linuxbr.mobile.data.RemoteComponent(distro.id, distro.name, distro.warning, distro.repositoryUrl, distro.downloadUrl, setOf(distro.architecture), true)
        lifecycleScope.launch {
            val result = downloadManager.download(component) { progress -> runOnUiThread { updateDownloadToast(progress) } }
            when (result) {
                is DownloadResult.Success -> {
                    selectedDistribution = distro
                    getPreferences(MODE_PRIVATE).edit().putString("selected_distribution", distro.id).apply()
                    importedRootfsFile = result.file
                    importInspection = RootfsValidator(this@MainActivity).inspectFile(result.file)
                    getPreferences(MODE_PRIVATE).edit().putBoolean("downloaded_${distro.id}", true).apply()
                    installDistributionArchive(distro, result.file)
                }
                is DownloadResult.NeedsRepository -> android.widget.Toast.makeText(this@MainActivity, "Abra a fonte oficial para escolher um arquivo.", android.widget.Toast.LENGTH_LONG).show()
                is DownloadResult.Failure -> android.widget.Toast.makeText(this@MainActivity, result.message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private suspend fun installDistributionArchive(distro: LinuxDistribution, archive: File) {
        when (val result = rootfsManager.install(distro.id, archive, distro.architecture) { progress -> runOnUiThread { title = "Extraindo ${progress.entryName}" } }) {
            is RootfsInstallResult.Success -> {
                getPreferences(MODE_PRIVATE).edit().putBoolean("rootfs_verified", true).putBoolean("rootfs_installed", true).apply()
                android.widget.Toast.makeText(this@MainActivity, "${distro.name} instalado: ${result.extraction.files} arquivos", android.widget.Toast.LENGTH_LONG).show()
                showInstallChecklist()
            }
            is RootfsInstallResult.Failure -> android.widget.Toast.makeText(this@MainActivity, "Download concluído, mas a instalação falhou: ${result.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun showDrivers() {
        val view = reset("Gerenciador de drivers")
        content.addView(text("GPU detectada: ${diagnostics.gpu} • família: ${diagnostics.gpuFamily}", 14f, muted).apply { setPadding(0, 0, 0, dp(14)) })
        LinuxCatalog.drivers.filter { it.gpuFamilies.contains(diagnostics.gpuFamily) || it.gpuFamilies.contains("Outros") }.forEach { driver ->
            val box = card()
            box.addView(text(driver.name, 17f, accent))
            box.addView(text(driver.description, 13f, muted).apply { setPadding(0, dp(7), 0, 0) })
            val source = Button(this).apply {
                text = "Abrir repositório"
                isAllCaps = false
                setTextColor(accent)
                setBackgroundColor(surfaceHigh)
                setOnClickListener { openExternal(driver.repositoryUrl) }
            }
            box.addView(source, LinearLayout.LayoutParams(-1, dp(46)).apply { setMargins(0, dp(10), 0, 0) })
        }
        content.addView(text("Os binários de drivers não são empacotados no APK. A compatibilidade real depende do modelo da GPU, Android, firmware e backend disponível.", 13f, warning).apply { setPadding(0, dp(4), 0, dp(10)) })
        action("Instalar Mesa e ferramentas Vulkan no Linux", {
            lifecycleScope.launch {
                val session = ensureLinuxSession()
                if (session == null) android.widget.Toast.makeText(this@MainActivity, "Instale PRoot e uma distribuição antes.", android.widget.Toast.LENGTH_LONG).show()
                else {
                    val profile = graphicsRuntimeManager.recommend(diagnostics)
                    android.widget.Toast.makeText(this@MainActivity, graphicsRuntimeManager.install(session, profile, terminalManager).takeLast(220), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }, true)
        action("Validar OpenGL e Vulkan instalados", {
            lifecycleScope.launch {
                val session = ensureLinuxSession()
                if (session == null) android.widget.Toast.makeText(this@MainActivity, "Não há sessão Linux pronta.", android.widget.Toast.LENGTH_LONG).show()
                else {
                    val profile = graphicsRuntimeManager.recommend(diagnostics)
                    val probe = graphicsRuntimeManager.probe(session, profile, terminalManager)
                    android.widget.Toast.makeText(this@MainActivity, "${probe.diagnosis}\n${probe.output.takeLast(180)}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        })
        addBack { showDownloads() }
        setContentView(view)
    }

    private fun showInstallChecklist() {
        val view = reset("Checklist de instalação")
        val steps = listOf(
            "Detectar aparelho" to true,
            "Aceitar aviso de escopo" to getPreferences(MODE_PRIVATE).getBoolean("scope_acknowledged", false),
            "Selecionar distribuição" to (selectedDistribution != null),
            "Baixar e validar PRoot" to (prootRuntimeManager.installed()?.verified == true),
            "Extrair e instalar rootfs" to (selectedDistribution?.let { rootfsManager.get(it.id) } != null),
            "Verificar integridade do rootfs" to getPreferences(MODE_PRIVATE).getBoolean("rootfs_verified", false),
            "Salvar configuração do ambiente" to (getPreferences(MODE_PRIVATE).contains("backend") && getPreferences(MODE_PRIVATE).contains("desktop") && getPreferences(MODE_PRIVATE).contains("architecture")),
            "HOME e PATH aplicado no runtime" to getPreferences(MODE_PRIVATE).getBoolean("runtime_paths_applied", false),
            "Iniciar sessão Linux" to getPreferences(MODE_PRIVATE).getBoolean("linux_session_started", false),
        )
        steps.forEach { (label, done) ->
            val row = card()
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(text(if (done) "✓" else "○", 24f, if (done) accent else muted), LinearLayout.LayoutParams(dp(34), -2))
            row.addView(text(label, 15f, if (done) text else muted).apply { setPadding(dp(8), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(text(if (done) "concluído" else "pendente", 12f, if (done) accent else warning))
        }
        action("Atualizar status", { showInstallChecklist() }, true)
        addBack { showCatalog() }
        setContentView(view)
    }

    private fun showSettings() {
        val view = reset(getString(R.string.settings_title))
        content.addView(text("As escolhas ficam no dispositivo e podem ser alteradas antes de iniciar uma sessão.", 14f, muted).apply { setPadding(0, 0, 0, dp(14)) })
        val backend = spinner("Backend gráfico", listOf("Automático — ${diagnostics.recommendedGraphicsBackend}", "Vulkan", "OpenGL", "Zink", "VirGL"))
        val desktop = spinner("Ambiente desktop", listOf("Sem desktop", "XFCE", "LXQt", "Openbox"))
        val arch = spinner("Arquitetura", listOf("ARM64 nativo", "Box64 opcional", "FEX opcional", "Box86 opcional"))
        content.addView(text("Distribuição selecionada: ${selectedDistribution?.name ?: "nenhuma"}", 15f, accent).apply { setPadding(0, dp(18), 0, 0) })
        action("Salvar configuração", {
            getPreferences(MODE_PRIVATE).edit().putString("backend", backend.selectedItem?.toString()).putString("desktop", desktop.selectedItem?.toString()).putString("architecture", arch.selectedItem?.toString()).apply()
            android.widget.Toast.makeText(this, "Configuração salva", android.widget.Toast.LENGTH_SHORT).show()
        }, true)
        action("Instalar desktop selecionado no Linux", {
            val selected = desktopEnvironment(desktop.selectedItem?.toString())
            if (selected == null) android.widget.Toast.makeText(this, "Selecione XFCE, LXQt ou Openbox.", android.widget.Toast.LENGTH_SHORT).show()
            else lifecycleScope.launch {
                val session = ensureLinuxSession()
                if (session == null) android.widget.Toast.makeText(this@MainActivity, "Instale PRoot e uma distribuição antes.", android.widget.Toast.LENGTH_LONG).show()
                else android.widget.Toast.makeText(this@MainActivity, linuxPackageManager.installDesktop(session, selected).takeLast(220), android.widget.Toast.LENGTH_LONG).show()
            }
        })
        action("Abrir Termux:X11", {
            if (!termuxX11Manager.launch()) openExternal(TermuxX11Manager.RELEASE_URL)
        })
        action("Inicializar e validar display Termux:X11", {
            if (!termuxX11Manager.isInstalled()) {
                openExternal(TermuxX11Manager.RELEASE_URL)
            } else lifecycleScope.launch {
                val session = ensureLinuxSession()
                if (session == null) android.widget.Toast.makeText(this@MainActivity, "Não há sessão Linux pronta.", android.widget.Toast.LENGTH_LONG).show()
                else {
                    val result = termuxX11Manager.bootstrapAndValidate(session, terminalManager)
                    android.widget.Toast.makeText(this@MainActivity, if (termuxX11Manager.displayReady(result)) "Display X11 disponível." else "Display X11 não validado: ${result.output.takeLast(180)}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        })
        action("Iniciar desktop selecionado no display :0", {
            val selected = desktopEnvironment(desktop.selectedItem?.toString())
            if (selected == null) android.widget.Toast.makeText(this, "Selecione XFCE, LXQt ou Openbox.", android.widget.Toast.LENGTH_SHORT).show()
            else lifecycleScope.launch {
                val session = ensureLinuxSession()
                if (session == null) android.widget.Toast.makeText(this@MainActivity, "Não há sessão Linux pronta.", android.widget.Toast.LENGTH_LONG).show()
                else android.widget.Toast.makeText(this@MainActivity, linuxPackageManager.startDesktop(session, selected).takeLast(220), android.widget.Toast.LENGTH_LONG).show()
            }
        })
        action("Validar desktop selecionado", {
            val selected = desktopEnvironment(desktop.selectedItem?.toString())
            if (selected == null) android.widget.Toast.makeText(this, "Selecione XFCE, LXQt ou Openbox.", android.widget.Toast.LENGTH_SHORT).show()
            else lifecycleScope.launch {
                val session = ensureLinuxSession()
                if (session == null) android.widget.Toast.makeText(this@MainActivity, "Não há sessão Linux pronta.", android.widget.Toast.LENGTH_LONG).show()
                else {
                    val result = linuxPackageManager.validateDesktopSession(session, selected)
                    android.widget.Toast.makeText(this@MainActivity, if (result.succeeded) "Desktop e socket X11 validados." else "Desktop não validado: ${result.output.takeLast(180)}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        })
        action("Instalar runtime de compatibilidade selecionado", {
            val runtime = compatibilityRuntime(arch.selectedItem?.toString())
            when {
                runtime == null -> android.widget.Toast.makeText(this, "Selecione Box64, FEX ou Box86.", android.widget.Toast.LENGTH_SHORT).show()
                !CompatibilityRuntimeManager.isSupported(runtime, diagnostics.abi) -> android.widget.Toast.makeText(this, "$runtime não é suportado pela ABI ${diagnostics.abi}.", android.widget.Toast.LENGTH_LONG).show()
                else -> lifecycleScope.launch {
                    val session = ensureLinuxSession()
                    if (session == null) android.widget.Toast.makeText(this@MainActivity, "Instale PRoot e uma distribuição antes.", android.widget.Toast.LENGTH_LONG).show()
                    else android.widget.Toast.makeText(this@MainActivity, compatibilityRuntimeManager.install(session, runtime, diagnostics.abi).takeLast(220), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        })
        action("Validar runtime de compatibilidade selecionado", {
            val runtime = compatibilityRuntime(arch.selectedItem?.toString())
            when {
                runtime == null -> android.widget.Toast.makeText(this, "Selecione Box64, FEX ou Box86.", android.widget.Toast.LENGTH_SHORT).show()
                !CompatibilityRuntimeManager.isSupported(runtime, diagnostics.abi) -> android.widget.Toast.makeText(this, "$runtime não é suportado pela ABI ${diagnostics.abi}.", android.widget.Toast.LENGTH_LONG).show()
                else -> lifecycleScope.launch {
                    val session = ensureLinuxSession()
                    if (session == null) android.widget.Toast.makeText(this@MainActivity, "Não há sessão Linux pronta.", android.widget.Toast.LENGTH_LONG).show()
                    else {
                        val probe = compatibilityRuntimeManager.probe(session, runtime)
                        android.widget.Toast.makeText(this@MainActivity, "${probe.diagnosis}\n${probe.output.takeLast(180)}", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
        action("Enviar clipboard Android ao Linux", {
            val copied = androidLinuxBridge.exportAndroidClipboard()
            android.widget.Toast.makeText(this, if (copied) "Clipboard salvo em /mnt/shared/.linuxbr/clipboard.txt" else "Nenhum texto no clipboard Android.", android.widget.Toast.LENGTH_LONG).show()
        })
        action("Trazer clipboard Linux ao Android", {
            val copied = androidLinuxBridge.importLinuxClipboard()
            android.widget.Toast.makeText(this, if (copied) "Clipboard Linux copiado para Android." else "Arquivo de clipboard Linux não encontrado.", android.widget.Toast.LENGTH_LONG).show()
        })
        action("Enviar comando Android → Linux", {
            val commandInput = EditText(this).apply { hint = "Ex.: uname -a"; minLines = 3 }
            AlertDialog.Builder(this)
                .setTitle("Ponte Android → Linux")
                .setMessage("O comando será registrado na fila local e executado na sessão PRoot ativa.")
                .setView(commandInput)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Executar") { _, _ ->
                    val command = commandInput.text.toString()
                    lifecycleScope.launch {
                        val session = ensureLinuxSession()
                        if (session == null) android.widget.Toast.makeText(this@MainActivity, "Não há sessão Linux pronta.", android.widget.Toast.LENGTH_LONG).show()
                        else runCatching { androidLinuxBridge.sendCommand(session, terminalManager, command) }
                            .onSuccess { result -> android.widget.Toast.makeText(this@MainActivity, "Comando finalizado (${result.exitCode}).\n${result.output.takeLast(180)}", android.widget.Toast.LENGTH_LONG).show() }
                            .onFailure { error -> android.widget.Toast.makeText(this@MainActivity, error.message ?: "Falha na ponte de input.", android.widget.Toast.LENGTH_LONG).show() }
                    }
                }.show()
        })
        action("Testar ponte Android → Linux", {
            lifecycleScope.launch {
                val session = ensureLinuxSession()
                if (session == null) android.widget.Toast.makeText(this@MainActivity, "Não há sessão PRoot pronta.", android.widget.Toast.LENGTH_LONG).show()
                else {
                    val result = androidLinuxBridge.smokeTest(session, terminalManager)
                    android.widget.Toast.makeText(this@MainActivity, if (AndroidLinuxBridge.smokePassed(result)) "Ponte Android → Linux validada." else "Ponte falhou: ${result.output.takeLast(180)}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        })
        action("Gravar 5 segundos de microfone para Linux", {
            if (!androidLinuxBridge.hasMicrophonePermission()) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 904)
                android.widget.Toast.makeText(this, "Conceda a permissão e toque novamente para gravar.", android.widget.Toast.LENGTH_LONG).show()
            } else lifecycleScope.launch {
                val result = androidLinuxBridge.recordWav()
                android.widget.Toast.makeText(this@MainActivity, result.fold({ "Áudio disponível em /mnt/shared/.linuxbr/microphone.wav" }, { it.message ?: "Falha ao gravar áudio" }), android.widget.Toast.LENGTH_LONG).show()
            }
        })
        action("Criar backup da distribuição selecionada", {
            val distribution = selectedDistribution
            if (distribution == null) android.widget.Toast.makeText(this, "Selecione uma distribuição primeiro.", android.widget.Toast.LENGTH_SHORT).show()
            else lifecycleScope.launch {
                when (val result = rootfsBackupManager.backup(distribution.id)) {
                    is RootfsBackupResult.Success -> android.widget.Toast.makeText(this@MainActivity, "Backup criado: ${result.backup.archive.name}", android.widget.Toast.LENGTH_LONG).show()
                    is RootfsBackupResult.Failure -> android.widget.Toast.makeText(this@MainActivity, result.message, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        })
        action("Restaurar backup mais recente", {
            val distribution = selectedDistribution
            val backup = distribution?.let { rootfsBackupManager.list(it.id).firstOrNull() }
            if (distribution == null || backup == null) android.widget.Toast.makeText(this, "Nenhum backup disponível para a distribuição selecionada.", android.widget.Toast.LENGTH_LONG).show()
            else lifecycleScope.launch {
                when (val result = rootfsBackupManager.restore(backup, distribution.architecture)) {
                    is RootfsInstallResult.Success -> android.widget.Toast.makeText(this@MainActivity, "Backup restaurado com ${result.extraction.files} arquivos.", android.widget.Toast.LENGTH_LONG).show()
                    is RootfsInstallResult.Failure -> android.widget.Toast.makeText(this@MainActivity, result.message, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        })
        action("Recuperar rollback pendente", {
            val distribution = selectedDistribution
            if (distribution == null) android.widget.Toast.makeText(this, "Selecione uma distribuição primeiro.", android.widget.Toast.LENGTH_SHORT).show()
            else {
                val recovered = rootfsBackupManager.recover(distribution.id)
                android.widget.Toast.makeText(this, if (recovered) "Rollback recuperado com êxito." else "Não há rollback pendente para recuperar.", android.widget.Toast.LENGTH_LONG).show()
            }
        })
        action("Diagnóstico de performance", {
            lifecycleScope.launch {
                val snapshot = performanceMonitor.snapshot(terminalSession)
                val cpu = snapshot.cpuLoadPercent?.let { "CPU: ${"%.1f".format(it)}%" } ?: "CPU: indisponível"
                val mem = "RAM: ${snapshot.memoryUsedMb}/${snapshot.memoryTotalMb} MB"
                val session = if (snapshot.sessionAlive) "Sessão: ${snapshot.sessionLabel}" else "Sessão: inativa"
                val uptime = "Uptime: ${snapshot.uptimeSeconds}s"
                val fps = "UI FPS: ${"%.1f".format(fpsMonitor.fps())}"
                android.widget.Toast.makeText(this@MainActivity, "$cpu  $mem\n$session  $uptime\n$fps", android.widget.Toast.LENGTH_LONG).show()
            }
        })
        action("Abrir terminal", { showTerminal() })
        addBack { showCatalog() }
        setContentView(view)
    }

    private fun spinner(label: String, options: List<String>): Spinner {
        val labelView = text(label, 14f, muted).apply { setPadding(0, dp(12), 0, dp(6)) }
        content.addView(labelView)
        return Spinner(this).also { spinner ->
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
            content.addView(spinner, LinearLayout.LayoutParams(-1, dp(52)))
        }
    }

    private fun showImport() {
        val view = reset(getString(R.string.import_title))
        content.addView(text("Selecione um arquivo externo. O LinuxBR verifica extensão, tamanho e indícios de arquitetura antes de instalar.", 14f, muted).apply { setPadding(0, 0, 0, dp(14)) })
        val result = card()
        if (importInspection == null) result.addView(text("Nenhum rootfs selecionado", 16f, muted))
        else {
            val inspection = importInspection!!
            result.addView(text(inspection.displayName, 17f, if (inspection.valid) accent else error))
            result.addView(text("Formato: ${inspection.format}\nArquitetura: ${inspection.architecture}\nTamanho: ${inspection.sizeBytes} bytes\n${inspection.warnings.joinToString("\n")}", 13f, muted).apply { setPadding(0, dp(8), 0, 0) })
        }
        val urlInput = EditText(this).apply {
            hint = "https://fonte-oficial.example/rootfs-aarch64.tar.gz"
            setTextColor(this@MainActivity.text)
            setHintTextColor(muted)
            setSingleLine(true)
            setBackgroundColor(surface)
        }
        content.addView(urlInput, LinearLayout.LayoutParams(-1, dp(56)).apply { setMargins(0, dp(8), 0, 0) })
        action("Baixar rootfs pela URL", {
            val url = urlInput.text.toString().trim()
            if (url.isBlank()) {
                android.widget.Toast.makeText(this, "Informe uma URL HTTPS", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                downloadRootfsFromUrl(url)
            }
        }, true)
        action("Selecionar arquivo", {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "*/*"; addCategory(Intent.CATEGORY_OPENABLE) }, 902)
        })
        if (importInspection?.valid == true && importedRootfsFile != null) {
            action("Instalar rootfs selecionado", { installImportedRootfs() }, true)
        }
        addBack { showCatalog() }
        setContentView(view)
    }

    private fun downloadRootfsFromUrl(url: String) {
        val component = com.linuxbr.mobile.data.RemoteComponent("custom-rootfs", "Rootfs externo", "Arquivo fornecido pelo usuário", url, url, setOf(diagnostics.abi))
        lifecycleScope.launch {
            when (val result = downloadManager.download(component) { progress -> runOnUiThread { updateDownloadToast(progress) } }) {
                is DownloadResult.Success -> {
                    importedRootfsFile = result.file
                    importInspection = RootfsValidator(this@MainActivity).inspectFile(result.file)
                    getPreferences(MODE_PRIVATE).edit().putBoolean("rootfs_verified", importInspection?.valid == true).apply()
                    showImport()
                }
                is DownloadResult.NeedsRepository -> openExternal(result.url)
                is DownloadResult.Failure -> android.widget.Toast.makeText(this@MainActivity, result.message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun installImportedRootfs() {
        val source = importedRootfsFile ?: return
        val target = selectedDistribution?.id ?: "custom-rootfs"
        lifecycleScope.launch {
            when (val result = rootfsManager.install(target, source, diagnostics.abi) { progress -> runOnUiThread { title = "Extraindo ${progress.entryName}" } }) {
                is RootfsInstallResult.Success -> {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("rootfs_verified", true).putBoolean("rootfs_installed", true).apply()
                    android.widget.Toast.makeText(this@MainActivity, "Rootfs instalado: ${result.extraction.files} arquivos", android.widget.Toast.LENGTH_LONG).show()
                    showInstallChecklist()
                }
                is RootfsInstallResult.Failure -> android.widget.Toast.makeText(this@MainActivity, result.message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 902 && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                importedRootfsFile = copyImportToPrivateStorage(uri)
                importInspection = RootfsValidator(this).inspectFile(requireNotNull(importedRootfsFile))
                getPreferences(MODE_PRIVATE).edit().putBoolean("rootfs_verified", importInspection?.valid == true).apply()
                showImport()
            }
        }
    }

    private fun copyImportToPrivateStorage(uri: Uri): File {
        val sourceName = uri.lastPathSegment?.substringAfterLast('/') ?: "rootfs-import.tar.gz"
        val safeName = sourceName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "rootfs-import.tar.gz" }
        val destination = File(filesDir, "linuxbr/imports/${System.currentTimeMillis()}-$safeName").apply { parentFile?.mkdirs() }
        requireNotNull(contentResolver.openInputStream(uri)).use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        }
        return destination
    }

    private fun desktopEnvironment(value: String?): DesktopEnvironment? = when (value) {
        "XFCE" -> DesktopEnvironment.XFCE
        "LXQt" -> DesktopEnvironment.LXQT
        "Openbox" -> DesktopEnvironment.OPENBOX
        else -> null
    }

    private fun compatibilityRuntime(value: String?): CompatibilityRuntime? = when (value) {
        "Box64 opcional" -> CompatibilityRuntime.BOX64
        "FEX opcional" -> CompatibilityRuntime.FEX
        "Box86 opcional" -> CompatibilityRuntime.BOX86
        else -> null
    }

    private suspend fun ensureLinuxSession(): TerminalSessionManager.Session? {
        terminalSession?.takeIf { it.environmentConfigured && it.process.isAlive }?.let { return it }
        val rootfs = selectedDistribution?.let { rootfsManager.get(it.id)?.directory } ?: return null
        val session = terminalManager.createSession(
            rootfs = rootfs,
            proot = prootRuntimeManager.installed()?.binary,
            bindMounts = sharedStorageBridge.prootBindings(rootfs),
        )
        terminalSession = session
        getPreferences(MODE_PRIVATE).edit().putBoolean("runtime_paths_applied", session.environmentConfigured).putBoolean("linux_session_started", session.environmentConfigured).apply()
        return session.takeIf { it.environmentConfigured }
    }

    private fun showTerminal() {
        val view = reset(getString(R.string.terminal_title))
        val output = TextView(this).apply {
            setTextColor(accent)
            textSize = 13f
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            text = "LinuxBR terminal local\nO runtime selecionado será usado quando estiver instalado.\n$ "
        }
        content.addView(output, LinearLayout.LayoutParams(-1, dp(270)))
        val command = EditText(this).apply {
            hint = "Digite um comando"
            setTextColor(this@MainActivity.text)
            setHintTextColor(muted)
            setSingleLine(true)
            setBackgroundColor(surface)
        }
        content.addView(command, LinearLayout.LayoutParams(-1, dp(56)).apply { setMargins(0, dp(12), 0, 0) })
        lifecycleScope.launch {
            val rootfs = selectedDistribution?.let { rootfsManager.get(it.id)?.directory }
            terminalSession = terminalManager.createSession(
                rootfs = rootfs,
                proot = prootRuntimeManager.installed()?.binary,
                bindMounts = rootfs?.let { sharedStorageBridge.prootBindings(it) }.orEmpty(),
            )
            getPreferences(MODE_PRIVATE).edit().putBoolean("runtime_paths_applied", terminalSession?.environmentConfigured == true).putBoolean("linux_session_started", terminalSession?.environmentConfigured == true).apply()
            output.append("\n${terminalSession?.label} criada\n$ ")
        }
        action("Executar", {
            val session = terminalSession ?: return@action
            lifecycleScope.launch {
                val result = terminalManager.execute(session, command.text.toString())
                output.append("${command.text}\n$result\n$ ")
                command.text.clear()
            }
        }, true)
        action("Nova sessão", {
            lifecycleScope.launch {
                val rootfs = selectedDistribution?.let { rootfsManager.get(it.id)?.directory }
                terminalSession = terminalManager.createSession(
                    rootfs = rootfs,
                    proot = prootRuntimeManager.installed()?.binary,
                    bindMounts = rootfs?.let { sharedStorageBridge.prootBindings(it) }.orEmpty(),
                )
                getPreferences(MODE_PRIVATE).edit().putBoolean("runtime_paths_applied", terminalSession?.environmentConfigured == true).putBoolean("linux_session_started", terminalSession?.environmentConfigured == true).apply()
            output.append("\n${terminalSession?.label} criada\n$ ")
            }
        })
        addBack { showSettings() }
        setContentView(view)
    }

    private fun openExternal(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
