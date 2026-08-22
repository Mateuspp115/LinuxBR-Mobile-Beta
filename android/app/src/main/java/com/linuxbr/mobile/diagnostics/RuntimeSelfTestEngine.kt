package com.linuxbr.mobile.diagnostics

import android.content.Context
import com.linuxbr.mobile.hardware.DeviceDiagnosticsReader
import com.linuxbr.mobile.runtime.AndroidLinuxBridge
import com.linuxbr.mobile.runtime.BundledBootstrapManager
import com.linuxbr.mobile.runtime.BundledDriverManager
import com.linuxbr.mobile.runtime.CompatibilityRuntime
import com.linuxbr.mobile.runtime.CompatibilityRuntimeManager
import com.linuxbr.mobile.runtime.DesktopEnvironment
import com.linuxbr.mobile.runtime.GraphicsBackend
import com.linuxbr.mobile.runtime.GraphicsRuntimeManager
import com.linuxbr.mobile.runtime.HybridComponentStateStore
import com.linuxbr.mobile.runtime.LinuxPackageManager
import com.linuxbr.mobile.runtime.LinuxEnvironmentResolver
import com.linuxbr.mobile.runtime.LinuxEnvironmentStateStore
import com.linuxbr.mobile.runtime.ProotRuntimeManager
import com.linuxbr.mobile.runtime.RootfsManager
import com.linuxbr.mobile.runtime.SharedStorageBridge
import com.linuxbr.mobile.runtime.TermuxX11Manager
import com.linuxbr.mobile.runtime.LinuxSessionFactory
import com.linuxbr.mobile.terminal.TerminalSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

enum class RuntimeSelfTestStatus { PASSED, FAILED, NOT_CONFIGURED, EXTERNAL_DEPENDENCY }

data class RuntimeSelfTestResult(
    val id: String,
    val title: String,
    val status: RuntimeSelfTestStatus,
    val detail: String,
    val checkedAt: Long = System.currentTimeMillis(),
)

class RuntimeSelfTestStore(context: Context) {
    private val preferences = context.getSharedPreferences("linuxbr_runtime_self_tests", Context.MODE_PRIVATE)

    fun save(results: List<RuntimeSelfTestResult>) {
        val raw = results.joinToString("\n---\n") { result ->
            StringWriter().also { writer ->
                Properties().apply {
                    setProperty("id", result.id)
                    setProperty("title", result.title)
                    setProperty("status", result.status.name)
                    setProperty("detail", result.detail)
                    setProperty("checkedAt", result.checkedAt.toString())
                    store(writer, "LinuxBR runtime self test")
                }
            }.toString()
        }
        preferences.edit().putString("results", raw).apply()
    }

    fun load(): List<RuntimeSelfTestResult> = preferences.getString("results", null)
        ?.split("\n---\n")
        ?.mapNotNull { chunk -> runCatching {
            val properties = Properties().apply { load(StringReader(chunk)) }
            RuntimeSelfTestResult(
                id = requireNotNull(properties.getProperty("id")),
                title = requireNotNull(properties.getProperty("title")),
                status = RuntimeSelfTestStatus.valueOf(requireNotNull(properties.getProperty("status"))),
                detail = properties.getProperty("detail", ""),
                checkedAt = properties.getProperty("checkedAt", "0").toLong(),
            )
        }.getOrNull() }
        .orEmpty()
}

/** Executa verificações locais sob demanda; não baixa, instala ou modifica drivers durante a auditoria. */
class RuntimeSelfTestEngine(private val context: Context) {
    suspend fun run(): List<RuntimeSelfTestResult> = withContext(Dispatchers.IO) {
        val output = mutableListOf<RuntimeSelfTestResult>()
        fun add(id: String, title: String, status: RuntimeSelfTestStatus, detail: String) {
            output += RuntimeSelfTestResult(id, title, status, detail)
            AppDiagnosticLog.info("SelfTest", "$id=${status.name}: $detail")
        }

        add(
            "crash_guard",
            "Crash Guard e journal",
            if (AppCrashJournal.isReady() && AppDiagnosticLog.isReady()) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.FAILED,
            if (AppCrashJournal.isReady() && AppDiagnosticLog.isReady()) "O handler e os journals locais foram inicializados." else "O journal de crash ou log não foi inicializado.",
        )

        val bundlePresent = runCatching { context.assets.open(BundledBootstrapManager.ASSET_NAME).use { it.available() > 0 } }.getOrDefault(false)
        add("bootstrap_bundle", "Pacote híbrido essencial", if (bundlePresent) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.FAILED, if (bundlePresent) "O bundle essencial está disponível no APK para extração verificada." else "O bundle essencial não foi localizado no APK.")

        val diagnostics = runCatching { DeviceDiagnosticsReader.read(context) }.getOrNull()
        if (diagnostics == null) add("device_diagnostics", "Diagnóstico do aparelho", RuntimeSelfTestStatus.FAILED, "Não foi possível ler ABI, armazenamento ou GPU.")
        else add("device_diagnostics", "Diagnóstico do aparelho", RuntimeSelfTestStatus.PASSED, "${diagnostics.architecture}; GPU ${diagnostics.gpu}; ${"%.1f".format(diagnostics.storageFreeGb)} GB livres.")

        val runtime = ProotRuntimeManager(context).installed()
        add("proot", "PRoot", if (runtime?.verified == true) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.NOT_CONFIGURED, if (runtime?.verified == true) "PRoot ${runtime.abi} está validado (${runtime.sha256.take(12)}…)." else "PRoot ainda não foi preparado ou não passou no smoke test.")

        val rootfsManager = RootfsManager(context)
        val environment = LinuxEnvironmentResolver.resolve(LinuxEnvironmentStateStore(context).load()?.id, rootfsManager.list())
        add("rootfs", "Rootfs ativo", if (environment != null) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.NOT_CONFIGURED, environment?.let { "${it.id} em ${it.directory.name}." } ?: "Nenhum rootfs ativo foi localizado.")

        val storage = SharedStorageBridge(context).sourceDirectory()
        add("shared_storage", "Armazenamento compartilhado", if (storage.isDirectory && storage.canRead() && storage.canWrite()) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.FAILED, storage.absolutePath)

        val x11 = TermuxX11Manager(context)
        val x11Status = when {
            !x11.isAndroidServerInstalled() -> RuntimeSelfTestStatus.EXTERNAL_DEPENDENCY
            !x11.isTermuxCompanionInstalled() -> RuntimeSelfTestStatus.EXTERNAL_DEPENDENCY
            environment == null || runtime?.verified != true -> RuntimeSelfTestStatus.NOT_CONFIGURED
            else -> RuntimeSelfTestStatus.NOT_CONFIGURED
        }
        add("x11_companion", "Termux:X11 companion", x11Status, when (x11Status) {
            RuntimeSelfTestStatus.EXTERNAL_DEPENDENCY -> "Instale Termux e Termux:X11 para habilitar a verificação de socket."
            RuntimeSelfTestStatus.NOT_CONFIGURED -> "Companion localizado; o socket será testado quando uma sessão Linux válida estiver disponível."
            else -> ""
        })

        val bridge = AndroidLinuxBridge(context, storage)
        add("audio_permission", "Áudio Android → Linux", if (bridge.hasMicrophonePermission()) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.NOT_CONFIGURED, if (bridge.hasMicrophonePermission()) "Permissão de microfone concedida; o teste WAV pode ser acionado pelo usuário." else "Conceda a permissão de microfone para testar a gravação WAV.")

        val compatibility = CompatibilityRuntimeManager(TerminalSessionManager(), context)
        CompatibilityRuntime.entries.forEach { item ->
            val active = diagnostics?.abi?.let { abi -> compatibility.isVerified(item, abi) } == true
            add("compatibility_${item.name.lowercase()}", item.name, if (active) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.NOT_CONFIGURED, if (active) "$item passou na última verificação registrada para a ABI atual." else "$item ainda não possui uma verificação aprovada para a ABI atual.")
        }

        if (runtime?.verified == true && environment != null) {
            val terminal = TerminalSessionManager()
            val session = LinuxSessionFactory(terminal).createForActiveEnvironment(
                environment.id,
                rootfsManager.list(),
                runtime.binary,
                SharedStorageBridge(context)::prootBindings,
            )
            if (session?.environmentConfigured == true) {
                add("linux_session", "Sessão Linux", RuntimeSelfTestStatus.PASSED, "O smoke test do shell Linux foi concluído.")
                val backend = when (context.getSharedPreferences("linuxbr_preferences", Context.MODE_PRIVATE).getString("backend", "")) {
                    "Vulkan" -> GraphicsBackend.VULKAN
                    "Zink" -> GraphicsBackend.ZINK
                    "VirGL" -> GraphicsBackend.VIRGL
                    else -> GraphicsBackend.OPENGL
                }
                val graphics = GraphicsRuntimeManager().probe(session, GraphicsRuntimeManager().profile(backend), terminal)
                add("graphics_backend", "Backend gráfico $backend", if (graphics.active) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.NOT_CONFIGURED, graphics.diagnosis)

                val turnipLibrary = environment.directory.resolve("usr/lib/libvulkan_freedreno.so")
                val turnipIcd = environment.directory.resolve("usr/share/vulkan/icd.d/freedreno_icd.aarch64.json")
                val turnipState = HybridComponentStateStore(context).state("turnip-balanced", environment.id)
                    ?: HybridComponentStateStore(context).state("turnip-current", environment.id)
                val turnipStatus = when {
                    turnipLibrary.isFile && turnipIcd.isFile && turnipState?.state?.name == "INSTALLED" -> RuntimeSelfTestStatus.PASSED
                    turnipLibrary.isFile && turnipIcd.isFile -> RuntimeSelfTestStatus.NOT_CONFIGURED
                    diagnostics?.let(BundledDriverManager::supportsTurnip) == true -> RuntimeSelfTestStatus.NOT_CONFIGURED
                    else -> RuntimeSelfTestStatus.EXTERNAL_DEPENDENCY
                }
                add("turnip_files", "Arquivos Turnip/ICD", turnipStatus, when (turnipStatus) {
                    RuntimeSelfTestStatus.PASSED -> "Turnip ${turnipState?.version} está registrado e os arquivos ICD existem no rootfs."
                    RuntimeSelfTestStatus.NOT_CONFIGURED -> "Os arquivos Turnip não estão completos ou ainda não foram registrados neste rootfs."
                    RuntimeSelfTestStatus.EXTERNAL_DEPENDENCY -> "Este aparelho não corresponde ao perfil Adreno 6xx usado pelo bundle Turnip."
                    RuntimeSelfTestStatus.FAILED -> ""
                })

                val desktop = when (context.getSharedPreferences("linuxbr_preferences", Context.MODE_PRIVATE).getString("desktop", "Sem desktop")) {
                    "XFCE" -> DesktopEnvironment.XFCE
                    "LXQt" -> DesktopEnvironment.LXQT
                    "Openbox" -> DesktopEnvironment.OPENBOX
                    else -> null
                }
                if (desktop == null) add("desktop_session", "Desktop Linux", RuntimeSelfTestStatus.NOT_CONFIGURED, "Selecione e instale XFCE, LXQt ou Openbox para verificar sessão e socket X11.")
                else {
                    val desktopResult = LinuxPackageManager(terminal).validateDesktopSession(session, desktop)
                    add("desktop_session", "Desktop Linux $desktop", if (desktopResult.succeeded) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.NOT_CONFIGURED, desktopResult.output.takeLast(180).ifBlank { "O comando do desktop, processo ou socket X11 não respondeu." })
                }
                val inputResult = bridge.smokeTest(session, terminal)
                add("android_input", "Input Android → Linux", if (AndroidLinuxBridge.smokePassed(inputResult)) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.FAILED, inputResult.output.takeLast(180).ifBlank { "O comando bridge não retornou marcador." })
                if (x11.isAndroidServerInstalled() && x11.isTermuxCompanionInstalled()) {
                    val displayResult = x11.validateRootfsDisplay(session, terminal)
                    add("x11_socket", "Socket X11 no rootfs", if (x11.displayReady(displayResult)) RuntimeSelfTestStatus.PASSED else RuntimeSelfTestStatus.NOT_CONFIGURED, displayResult.output.takeLast(180).ifBlank { "Socket X11 não está compartilhado no DISPLAY esperado." })
                }
                terminal.close(session)
            } else {
                add("linux_session", "Sessão Linux", RuntimeSelfTestStatus.FAILED, "PRoot e rootfs existem, mas o smoke test da sessão falhou.")
            }
        } else add("linux_session", "Sessão Linux", RuntimeSelfTestStatus.NOT_CONFIGURED, "Prepare PRoot e um rootfs ativo para executar o smoke test de sessão e input.")

        RuntimeSelfTestStore(context).save(output)
        output
    }
}
