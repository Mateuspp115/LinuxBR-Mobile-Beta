package com.linuxbr.mobile.runtime

import android.content.Context
import android.content.SharedPreferences
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.linuxbr.mobile.data.LinuxCatalog
import com.linuxbr.mobile.data.LinuxDistribution
import com.linuxbr.mobile.data.RemoteComponent
import com.linuxbr.mobile.diagnostics.AppDiagnosticLog
import com.linuxbr.mobile.download.DownloadManager
import com.linuxbr.mobile.download.DownloadProgress
import com.linuxbr.mobile.download.DownloadResult
import com.linuxbr.mobile.terminal.TerminalSessionManager
import java.io.File
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

enum class RuntimeOperationStage {
    IDLE,
    PREPARING,
    EXTRACTING_BUNDLE,
    INSTALLING_PROOT,
    DOWNLOADING_ROOTFS,
    EXTRACTING_ROOTFS,
    PREPARING_STORAGE,
    VERIFYING_HEALTH,
    READY,
    FAILED,
}

data class RuntimeOperationState(
    val operationId: String,
    val distributionId: String?,
    val abi: String,
    val stage: RuntimeOperationStage,
    val message: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val activeEnvironmentId: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

object RuntimeOperationRetryPolicy {
    fun shouldRetry(message: String, attempt: Int, maxRetries: Int): Boolean = attempt < maxRetries &&
        (message.contains("conex", ignoreCase = true) ||
            message.contains("HTTP 5") ||
            message.contains("timeout", ignoreCase = true) ||
            message.contains("tempor", ignoreCase = true))
}

object RuntimeOperationStateCodec {
    fun encode(state: RuntimeOperationState): String = StringWriter().also { writer ->
        Properties().apply {
            setProperty("operationId", state.operationId)
            state.distributionId?.let { setProperty("distributionId", it) }
            setProperty("abi", state.abi)
            setProperty("stage", state.stage.name)
            setProperty("message", state.message)
            setProperty("downloadedBytes", state.downloadedBytes.toString())
            setProperty("totalBytes", state.totalBytes.toString())
            state.activeEnvironmentId?.let { setProperty("activeEnvironmentId", it) }
            setProperty("updatedAt", state.updatedAt.toString())
            store(writer, "LinuxBR runtime operation")
        }
    }.toString()

    fun decode(raw: String?): RuntimeOperationState? = runCatching {
        require(!raw.isNullOrBlank())
        val properties = Properties().apply { load(StringReader(raw)) }
        RuntimeOperationState(
            operationId = requireNotNull(properties.getProperty("operationId").takeIf(String::isNotBlank)),
            distributionId = properties.getProperty("distributionId")?.takeIf(String::isNotBlank),
            abi = requireNotNull(properties.getProperty("abi").takeIf(String::isNotBlank)),
            stage = RuntimeOperationStage.valueOf(requireNotNull(properties.getProperty("stage"))),
            message = properties.getProperty("message", ""),
            downloadedBytes = properties.getProperty("downloadedBytes", "0").toLong(),
            totalBytes = properties.getProperty("totalBytes", "-1").toLong(),
            activeEnvironmentId = properties.getProperty("activeEnvironmentId")?.takeIf(String::isNotBlank),
            updatedAt = properties.getProperty("updatedAt", "0").toLong(),
        )
    }.getOrNull()
}

class RuntimeOperationStateStore(private val preferences: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("linuxbr_runtime_operation", Context.MODE_PRIVATE))

    fun load(): RuntimeOperationState? = RuntimeOperationStateCodec.decode(preferences.getString("state", null))

    fun save(state: RuntimeOperationState) {
        preferences.edit().putString("state", RuntimeOperationStateCodec.encode(state)).apply()
    }

    fun clear() = preferences.edit().remove("state").apply()
}

data class RuntimeHealth(
    val prootReady: Boolean,
    val rootfsReady: Boolean,
    val activeEnvironmentReady: Boolean,
    val sharedStorageReady: Boolean,
    val diagnosis: String,
) {
    val ready: Boolean get() = prootReady && rootfsReady && activeEnvironmentReady && sharedStorageReady
}

object RuntimeBootstrapGate {
    fun canOpenHub(health: RuntimeHealth, defaultDriverReady: Boolean): Boolean =
        health.ready && defaultDriverReady
}

object RuntimeHealthEngine {
    fun assess(
        runtime: ProotRuntime?,
        rootfs: InstalledRootfs?,
        activeEnvironmentId: String?,
        sharedDirectory: File,
    ): RuntimeHealth {
        val prootReady = runtime?.verified == true && runtime.binary.isFile && runtime.binary.canExecute()
        val rootfsReady = rootfs?.directory?.isDirectory == true &&
            (File(rootfs.directory, "bin/sh").exists() || File(rootfs.directory, "usr/bin/sh").exists())
        val activeEnvironmentReady = rootfsReady && rootfs?.id == activeEnvironmentId
        val sharedStorageReady = sharedDirectory.isDirectory && sharedDirectory.canRead() && sharedDirectory.canWrite()
        val diagnosis = when {
            !prootReady -> "PRoot ainda não está disponível ou não passou na verificação."
            !rootfsReady -> "O rootfs ativo não possui a estrutura mínima de shell Linux."
            !activeEnvironmentReady -> "Nenhum rootfs válido está marcado como ambiente ativo."
            !sharedStorageReady -> "O diretório compartilhado do aplicativo não está disponível."
            else -> "Runtime base pronto: PRoot validado, rootfs ativo e armazenamento compartilhado preparados."
        }
        return RuntimeHealth(prootReady, rootfsReady, activeEnvironmentReady, sharedStorageReady, diagnosis)
    }
}

sealed interface RuntimeInstallationResult {
    data class Success(val rootfs: InstalledRootfs?, val health: RuntimeHealth) : RuntimeInstallationResult
    data class Failure(val message: String, val retryable: Boolean) : RuntimeInstallationResult
}

class InstallationOrchestrator(
    private val prootRuntimeManager: ProotRuntimeManager,
    private val downloadManager: DownloadManager,
    private val rootfsManager: RootfsManager,
    private val environmentStateStore: LinuxEnvironmentStateStore,
    private val sharedStorageBridge: SharedStorageBridge,
    private val operationStateStore: RuntimeOperationStateStore,
) {
    private fun prootRuntimeManagerContext(): Context = prootRuntimeManager.contextForBootstrap()

    suspend fun prepareBundledBootstrap(
        abi: String,
        onProgress: (RuntimeOperationState) -> Unit = {},
    ): RuntimeInstallationResult {
        val operationId = "bundled-bootstrap"
        publish(operationId, null, abi, RuntimeOperationStage.PREPARING, "Preparando recursos essenciais incluídos no aplicativo.", onProgress)
        return when (val result = BundledBootstrapManager(prootRuntimeManagerContext()).prepare(abi) { progress ->
            publish(operationId, null, abi, RuntimeOperationStage.EXTRACTING_BUNDLE, progress.message, onProgress, null, progress.completedBytes, progress.totalBytes)
        }) {
            is BundledBootstrapResult.Success -> {
                publish(operationId, BundledDefaultRootfsManager.ENVIRONMENT_ID, abi, RuntimeOperationStage.EXTRACTING_ROOTFS, "Preparando o ambiente Linux ARM padrão incluído.", onProgress)
                val rootfs = when (val rootfsResult = BundledDefaultRootfsManager(prootRuntimeManagerContext(), rootfsManager).install(abi) { progress ->
                    publish(operationId, BundledDefaultRootfsManager.ENVIRONMENT_ID, abi, RuntimeOperationStage.EXTRACTING_ROOTFS, progress.message, onProgress, null, progress.copiedBytes, progress.totalBytes)
                }) {
                    is BundledRootfsResult.Success -> rootfsResult.rootfs
                    is BundledRootfsResult.Failure -> return fail(operationId, BundledDefaultRootfsManager.ENVIRONMENT_ID, abi, rootfsResult.message, false, onProgress)
                }
                environmentStateStore.save(rootfs)
                val health = RuntimeHealthEngine.assess(
                    prootRuntimeManager.installed(),
                    rootfs,
                    rootfs.id,
                    sharedStorageBridge.sourceDirectory(),
                )
                if (!health.ready) {
                    return fail(operationId, rootfs.id, abi, health.diagnosis, false, onProgress)
                }
                publish(operationId, rootfs.id, abi, RuntimeOperationStage.READY, "PRoot e Alpine ARM64 incluídos foram preparados.", onProgress)
                RuntimeInstallationResult.Success(rootfs, health)
            }
            is BundledBootstrapResult.Failure -> fail(operationId, null, abi, result.message, false, onProgress)
        }
    }

    suspend fun installProot(
        abi: String,
        operationId: String = "proot-runtime",
        onProgress: (RuntimeOperationState) -> Unit = {},
    ): RuntimeInstallationResult {
        val current = prootRuntimeManager.installed()
        if (current?.verified == true && current.abi == abi) {
            return finalizeRuntime(operationId, null, abi, null, "PRoot já está validado.", onProgress)
        }
        publish(operationId, null, abi, RuntimeOperationStage.INSTALLING_PROOT, "Baixando e validando PRoot.", onProgress)
        return when (val result = prootRuntimeManager.install(abi) { progress ->
            publishDownload(operationId, null, abi, RuntimeOperationStage.INSTALLING_PROOT, progress, onProgress)
        }) {
            is ProotInstallResult.Success -> finalizeRuntime(operationId, null, abi, null, "PRoot validado para $abi.", onProgress)
            is ProotInstallResult.Failure -> fail(operationId, null, abi, result.message, retryable = result.message.isTransientFailure(), onProgress)
        }
    }

    suspend fun installDistribution(
        abi: String,
        distribution: LinuxDistribution,
        onProgress: (RuntimeOperationState) -> Unit = {},
    ): RuntimeInstallationResult {
        val operationId = "rootfs-${distribution.id}"
        if (distribution.architecture != abi) {
            return fail(operationId, distribution.id, abi, "A distribuição ${distribution.id} exige ${distribution.architecture}; o dispositivo informa $abi.", false, onProgress)
        }
        publish(operationId, distribution.id, abi, RuntimeOperationStage.PREPARING, "Preparando instalação de ${distribution.name}.", onProgress)
        val prootResult = installProot(abi, operationId, onProgress)
        if (prootResult is RuntimeInstallationResult.Failure) return prootResult

        val component = RemoteComponent(
            id = distribution.id,
            title = distribution.name,
            description = distribution.warning,
            repositoryUrl = distribution.repositoryUrl,
            downloadUrl = distribution.downloadUrl,
            architectures = setOf(distribution.architecture),
            required = true,
        )
        publish(operationId, distribution.id, abi, RuntimeOperationStage.DOWNLOADING_ROOTFS, "Baixando rootfs sob demanda.", onProgress)
        val archive = when (val download = downloadManager.download(component) { progress ->
            publishDownload(operationId, distribution.id, abi, RuntimeOperationStage.DOWNLOADING_ROOTFS, progress, onProgress)
        }) {
            is DownloadResult.Success -> download.file
            is DownloadResult.NeedsRepository -> return fail(operationId, distribution.id, abi, "A fonte não forneceu um arquivo direto; escolha o rootfs no repositório oficial.", false, onProgress)
            is DownloadResult.Failure -> return fail(operationId, distribution.id, abi, download.message, download.message.isTransientFailure(), onProgress)
        }
        publish(operationId, distribution.id, abi, RuntimeOperationStage.EXTRACTING_ROOTFS, "Extraindo e validando rootfs.", onProgress)
        return when (val installation = rootfsManager.install(distribution.id, archive, distribution.architecture) { extraction ->
            publish(
                operationId,
                distribution.id,
                abi,
                RuntimeOperationStage.EXTRACTING_ROOTFS,
                "Extraindo ${extraction.entryName}.",
                onProgress,
            )
        }) {
            is RootfsInstallResult.Success -> {
                environmentStateStore.save(installation.rootfs)
                finalizeRuntime(operationId, distribution.id, abi, installation.rootfs, "${distribution.name} instalado e ativado.", onProgress)
            }
            is RootfsInstallResult.Failure -> fail(operationId, distribution.id, abi, installation.message, false, onProgress)
        }
    }

    suspend fun installImportedArchive(
        abi: String,
        targetId: String,
        source: File,
        onProgress: (RuntimeOperationState) -> Unit = {},
    ): RuntimeInstallationResult {
        val operationId = "rootfs-$targetId"
        if (!source.isFile || source.length() <= 0L) {
            return fail(operationId, targetId, abi, "O arquivo de rootfs importado não está disponível.", false, onProgress)
        }
        publish(operationId, targetId, abi, RuntimeOperationStage.PREPARING, "Preparando rootfs importado.", onProgress)
        val prootResult = installProot(abi, operationId, onProgress)
        if (prootResult is RuntimeInstallationResult.Failure) return prootResult
        publish(operationId, targetId, abi, RuntimeOperationStage.EXTRACTING_ROOTFS, "Extraindo rootfs importado.", onProgress)
        return when (val installation = rootfsManager.install(targetId, source, abi) { extraction ->
            publish(operationId, targetId, abi, RuntimeOperationStage.EXTRACTING_ROOTFS, "Extraindo ${extraction.entryName}.", onProgress)
        }) {
            is RootfsInstallResult.Success -> {
                environmentStateStore.save(installation.rootfs)
                finalizeRuntime(operationId, targetId, abi, installation.rootfs, "Rootfs importado instalado e ativado.", onProgress)
            }
            is RootfsInstallResult.Failure -> fail(operationId, targetId, abi, installation.message, false, onProgress)
        }
    }

    suspend fun downloadAndInstallImportedUrl(
        abi: String,
        targetId: String,
        url: String,
        onProgress: (RuntimeOperationState) -> Unit = {},
    ): RuntimeInstallationResult {
        val operationId = "rootfs-$targetId"
        if (!DownloadManager.isAllowedHttpsUrl(url)) {
            return fail(operationId, targetId, abi, "A fonte do rootfs importado precisa usar HTTPS.", false, onProgress)
        }
        publish(operationId, targetId, abi, RuntimeOperationStage.PREPARING, "Preparando download de rootfs importado.", onProgress)
        val prootResult = installProot(abi, operationId, onProgress)
        if (prootResult is RuntimeInstallationResult.Failure) return prootResult
        publish(operationId, targetId, abi, RuntimeOperationStage.DOWNLOADING_ROOTFS, "Baixando rootfs importado.", onProgress)
        val archive = when (val download = downloadManager.download(
            RemoteComponent(targetId, "Rootfs importado", "Arquivo fornecido pelo usuário", url, url, setOf(abi), true),
            onProgress = { progress -> publishDownload(operationId, targetId, abi, RuntimeOperationStage.DOWNLOADING_ROOTFS, progress, onProgress) },
        )) {
            is DownloadResult.Success -> download.file
            is DownloadResult.NeedsRepository -> return fail(operationId, targetId, abi, "A fonte não disponibilizou um arquivo direto.", false, onProgress)
            is DownloadResult.Failure -> return fail(operationId, targetId, abi, download.message, download.message.isTransientFailure(), onProgress)
        }
        return installImportedArchive(abi, targetId, archive, onProgress)
    }

    private fun finalizeRuntime(
        operationId: String,
        distributionId: String?,
        abi: String,
        rootfs: InstalledRootfs?,
        message: String,
        onProgress: (RuntimeOperationState) -> Unit,
    ): RuntimeInstallationResult {
        val installedRootfs = rootfs
        if (installedRootfs != null) {
            publish(operationId, distributionId, abi, RuntimeOperationStage.PREPARING_STORAGE, "Preparando armazenamento compartilhado.", onProgress)
            sharedStorageBridge.prootBindings(installedRootfs.directory)
        }
        publish(operationId, distributionId, abi, RuntimeOperationStage.VERIFYING_HEALTH, "Verificando runtime base.", onProgress)
        val activeRootfs = installedRootfs?.takeIf { it.id == environmentStateStore.load()?.id }
        val health = RuntimeHealthEngine.assess(
            prootRuntimeManager.installed(),
            activeRootfs,
            environmentStateStore.load()?.id,
            sharedStorageBridge.sourceDirectory(),
        )
        return if (rootfs == null || health.ready) {
            publish(operationId, distributionId, abi, RuntimeOperationStage.READY, "$message ${health.diagnosis}", onProgress, rootfs?.id)
            RuntimeInstallationResult.Success(rootfs, health)
        } else {
            fail(operationId, distributionId, abi, health.diagnosis, false, onProgress)
        }
    }

    private fun publishDownload(
        operationId: String,
        distributionId: String?,
        abi: String,
        stage: RuntimeOperationStage,
        progress: DownloadProgress,
        onProgress: (RuntimeOperationState) -> Unit,
    ) = publish(operationId, distributionId, abi, stage, "Baixando ${progress.componentId}.", onProgress, null, progress.downloadedBytes, progress.totalBytes)

    private fun fail(
        operationId: String,
        distributionId: String?,
        abi: String,
        message: String,
        retryable: Boolean,
        onProgress: (RuntimeOperationState) -> Unit,
    ): RuntimeInstallationResult.Failure {
        AppDiagnosticLog.warning("RuntimeBootstrap", message, mapOf("operationId" to operationId, "abi" to abi, "distributionId" to (distributionId ?: "none"), "stage" to RuntimeOperationStage.FAILED.name))
        publish(operationId, distributionId, abi, RuntimeOperationStage.FAILED, message, onProgress)
        return RuntimeInstallationResult.Failure(message, retryable)
    }

    private fun publish(
        operationId: String,
        distributionId: String?,
        abi: String,
        stage: RuntimeOperationStage,
        message: String,
        onProgress: (RuntimeOperationState) -> Unit,
        activeEnvironmentId: String? = null,
        downloadedBytes: Long = 0L,
        totalBytes: Long = -1L,
    ) {
        val state = RuntimeOperationState(
            operationId = operationId,
            distributionId = distributionId,
            abi = abi,
            stage = stage,
            message = message,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            activeEnvironmentId = activeEnvironmentId ?: environmentStateStore.load()?.id,
        )
        operationStateStore.save(state)
        if (stage == RuntimeOperationStage.FAILED) {
            AppDiagnosticLog.warning("RuntimeBootstrap", message, mapOf("operationId" to operationId, "abi" to abi, "stage" to stage.name))
        } else {
            AppDiagnosticLog.info("RuntimeBootstrap", message, mapOf("operationId" to operationId, "abi" to abi, "stage" to stage.name))
        }
        onProgress(state)
    }

    private fun String.isTransientFailure(): Boolean =
        contains("conex", ignoreCase = true) || contains("HTTP 5") || contains("timeout", ignoreCase = true) || contains("tempor", ignoreCase = true)
}

class RuntimeInstallationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val stateStore = RuntimeOperationStateStore(applicationContext)
        fun fail(abi: String, message: String): Result {
            stateStore.save(RuntimeOperationState("runtime-install", null, abi, RuntimeOperationStage.FAILED, message))
            return Result.failure(workDataOf("message" to message))
        }
        val abi = inputData.getString(KEY_ABI) ?: return fail("unknown", "ABI ausente.")
        return try {
            val distributionId = inputData.getString(KEY_DISTRIBUTION_ID)
            val archivePath = inputData.getString(KEY_ARCHIVE_PATH)
            val importedUrl = inputData.getString(KEY_IMPORTED_URL)
            val targetId = inputData.getString(KEY_TARGET_ID)
            val bundledBootstrap = inputData.getBoolean(KEY_BUNDLED_BOOTSTRAP, false)
            AppDiagnosticLog.info("RuntimeWorker", "Iniciando worker de instalação.", mapOf("abi" to abi, "bundledBootstrap" to bundledBootstrap.toString(), "attempt" to runAttemptCount.toString()))
            val orchestrator = InstallationOrchestrator(
                ProotRuntimeManager(applicationContext),
                DownloadManager(applicationContext),
                RootfsManager(applicationContext),
                LinuxEnvironmentStateStore(applicationContext),
                SharedStorageBridge(applicationContext),
                stateStore,
            )
            val result = when {
                bundledBootstrap -> orchestrator.prepareBundledBootstrap(abi, ::reportProgress)
                archivePath != null && targetId != null -> orchestrator.installImportedArchive(abi, targetId, File(archivePath), ::reportProgress)
                importedUrl != null && targetId != null -> orchestrator.downloadAndInstallImportedUrl(abi, targetId, importedUrl, ::reportProgress)
                distributionId == null -> orchestrator.installProot(abi, onProgress = ::reportProgress)
                else -> {
                    val distribution = LinuxCatalog.distributions.firstOrNull { it.id == distributionId }
                        ?: return fail(abi, "Distribuição desconhecida.")
                    orchestrator.installDistribution(abi, distribution, ::reportProgress)
                }
            }
            when (result) {
                is RuntimeInstallationResult.Success -> Result.success(workDataOf("message" to result.health.diagnosis, "environmentId" to result.rootfs?.id))
                is RuntimeInstallationResult.Failure -> if (result.retryable && RuntimeOperationRetryPolicy.shouldRetry(result.message, runAttemptCount, 2)) Result.retry() else Result.failure(workDataOf("message" to result.message))
            }
        } catch (error: Throwable) {
            val message = error.message ?: "Falha não tratada no worker de instalação."
            AppDiagnosticLog.error("RuntimeWorker", error, mapOf("abi" to abi, "attempt" to runAttemptCount.toString(), "bundledBootstrap" to inputData.getBoolean(KEY_BUNDLED_BOOTSTRAP, false).toString()))
            stateStore.save(RuntimeOperationState("runtime-install", null, abi, RuntimeOperationStage.FAILED, message))
            Result.failure(workDataOf("message" to message))
        }
    }

    private fun reportProgress(state: RuntimeOperationState) {
        setProgressAsync(
            workDataOf(
                "stage" to state.stage.name,
                "message" to state.message,
                "downloadedBytes" to state.downloadedBytes,
                "totalBytes" to state.totalBytes,
            ),
        )
    }

    companion object {
        private const val KEY_ABI = "abi"
        private const val KEY_DISTRIBUTION_ID = "distributionId"
        private const val KEY_ARCHIVE_PATH = "archivePath"
        private const val KEY_IMPORTED_URL = "importedUrl"
        private const val KEY_TARGET_ID = "targetId"
        private const val KEY_BUNDLED_BOOTSTRAP = "bundledBootstrap"

        fun enqueueBundledBootstrap(context: Context, abi: String) = enqueue(context, abi, null, bundledBootstrap = true)

        fun enqueueProot(context: Context, abi: String) = enqueue(context, abi, null)

        fun enqueueDistribution(context: Context, abi: String, distributionId: String) = enqueue(context, abi, distributionId)

        fun enqueueImportedArchive(context: Context, abi: String, targetId: String, archive: File) =
            enqueue(context, abi, null, archive.absolutePath, null, targetId)

        fun enqueueImportedUrl(context: Context, abi: String, targetId: String, url: String) =
            enqueue(context, abi, null, null, url, targetId)

        private fun enqueue(
            context: Context,
            abi: String,
            distributionId: String?,
            archivePath: String? = null,
            importedUrl: String? = null,
            targetId: String? = null,
            bundledBootstrap: Boolean = false,
        ) {
            val input = workDataOf(
                KEY_ABI to abi,
                KEY_DISTRIBUTION_ID to distributionId,
                KEY_ARCHIVE_PATH to archivePath,
                KEY_IMPORTED_URL to importedUrl,
                KEY_TARGET_ID to targetId,
                KEY_BUNDLED_BOOTSTRAP to bundledBootstrap,
            )
            val builder = OneTimeWorkRequestBuilder<RuntimeInstallationWorker>()
                .setInputData(input)
                .addTag("linuxbr-runtime-install")
            if (!bundledBootstrap) builder.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            val uniqueName = "linuxbr-runtime-${if (bundledBootstrap) "bundled-bootstrap" else distributionId ?: targetId ?: "proot"}"
            WorkManager.getInstance(context).enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, builder.build())
        }
    }
}

enum class RuntimeMaintenanceAction { GRAPHICS, DESKTOP, COMPATIBILITY, BUNDLED_TURNIP, BACKUP, RESTORE }

class RuntimeMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val stateStore = RuntimeOperationStateStore(applicationContext)
        fun fail(abi: String, message: String): Result {
            stateStore.save(RuntimeOperationState("maintenance", null, abi, RuntimeOperationStage.FAILED, message))
            return Result.failure(workDataOf("message" to message))
        }
        val abi = inputData.getString(KEY_ABI) ?: return fail("unknown", "ABI ausente.")
        val action = inputData.getString(KEY_ACTION)?.let { runCatching { RuntimeMaintenanceAction.valueOf(it) }.getOrNull() }
            ?: return fail(abi, "Operação desconhecida.")
        fun publish(stage: RuntimeOperationStage, message: String) {
            stateStore.save(RuntimeOperationState("maintenance-${action.name.lowercase()}", null, abi, stage, message))
        }
        val terminal = TerminalSessionManager()
        try {
            publish(RuntimeOperationStage.PREPARING, "Preparando operação ${action.name.lowercase()}.")
            val rootfsManager = RootfsManager(applicationContext)
            val environmentStore = LinuxEnvironmentStateStore(applicationContext)
            val activeId = LinuxEnvironmentStartup(environmentStore).restoreActiveId(rootfsManager.list())
            val activeRootfs = LinuxEnvironmentResolver.resolve(activeId, rootfsManager.list())
            if (action == RuntimeMaintenanceAction.BACKUP || action == RuntimeMaintenanceAction.RESTORE) {
                val rootfs = activeRootfs ?: return Result.failure(workDataOf("message" to "Nenhum ambiente Linux ativo para backup ou restauração."))
                val backupManager = RootfsBackupManager(applicationContext, rootfsManager)
                val resultMessage = when (action) {
                    RuntimeMaintenanceAction.BACKUP -> when (val result = backupManager.backup(rootfs.id)) {
                        is RootfsBackupResult.Success -> "Backup criado: ${result.backup.archive.name}"
                        is RootfsBackupResult.Failure -> return Result.failure(workDataOf("message" to result.message))
                    }
                    RuntimeMaintenanceAction.RESTORE -> {
                        val backup = backupManager.list(rootfs.id).firstOrNull()
                            ?: return Result.failure(workDataOf("message" to "Nenhum backup disponível para o ambiente ativo."))
                        when (val result = backupManager.restore(backup, rootfs.architecture)) {
                            is RootfsInstallResult.Success -> {
                                environmentStore.save(result.rootfs)
                                "Backup restaurado: ${result.rootfs.id}"
                            }
                            is RootfsInstallResult.Failure -> return Result.failure(workDataOf("message" to result.message))
                        }
                    }
                    else -> error("Ação de backup inválida")
                }
                publish(RuntimeOperationStage.READY, resultMessage)
                return Result.success(workDataOf("message" to resultMessage))
            }
            if (action == RuntimeMaintenanceAction.BUNDLED_TURNIP) {
                val rootfs = activeRootfs ?: return Result.failure(workDataOf("message" to "Nenhum rootfs ativo para instalar o driver Turnip."))
                val version = inputData.getString(KEY_SELECTION)
                    ?: return Result.failure(workDataOf("message" to "Versão Turnip ausente."))
                publish(RuntimeOperationStage.EXTRACTING_BUNDLE, "Instalando Turnip $version no rootfs ativo.")
                return when (val installed = BundledDriverManager(applicationContext).installTurnip(rootfs, version) { progress ->
                    stateStore.save(RuntimeOperationState("maintenance-turnip", rootfs.id, abi, RuntimeOperationStage.EXTRACTING_BUNDLE, progress.message, progress.extractedBytes, progress.totalBytes))
                }) {
                    is BundledDriverInstallResult.Success -> {
                        val message = "${installed.descriptor.title} instalado e marcado para ${rootfs.id}."
                        publish(RuntimeOperationStage.READY, message)
                        Result.success(workDataOf("message" to message))
                    }
                    is BundledDriverInstallResult.Failure -> Result.failure(workDataOf("message" to installed.message))
                }
            }
            val session = LinuxSessionFactory(terminal).createForActiveEnvironment(
                activeId,
                rootfsManager.list(),
                ProotRuntimeManager(applicationContext).installed()?.binary,
                SharedStorageBridge(applicationContext)::prootBindings,
            )?.takeIf { it.environmentConfigured }
                ?: return Result.failure(workDataOf("message" to "PRoot e um ambiente Linux ativo são necessários."))
            val resultMessage = when (action) {
                RuntimeMaintenanceAction.GRAPHICS -> {
                    val backend = inputData.getString(KEY_SELECTION)?.let { runCatching { GraphicsBackend.valueOf(it) }.getOrNull() }
                        ?: GraphicsBackend.OPENGL
                    publish(RuntimeOperationStage.PREPARING, "Instalando perfil gráfico $backend.")
                    GraphicsRuntimeManager().install(session, GraphicsRuntimeManager().profile(backend), terminal)
                }
                RuntimeMaintenanceAction.DESKTOP -> {
                    val desktop = inputData.getString(KEY_SELECTION)?.let { runCatching { DesktopEnvironment.valueOf(it) }.getOrNull() }
                        ?: return Result.failure(workDataOf("message" to "Desktop inválido."))
                    publish(RuntimeOperationStage.PREPARING, "Instalando desktop $desktop.")
                    LinuxPackageManager(terminal).installDesktop(session, desktop)
                }
                RuntimeMaintenanceAction.COMPATIBILITY -> {
                    val runtime = inputData.getString(KEY_SELECTION)?.let { runCatching { CompatibilityRuntime.valueOf(it) }.getOrNull() }
                        ?: return Result.failure(workDataOf("message" to "Runtime de compatibilidade inválido."))
                    if (!CompatibilityRuntimeManager.isSupported(runtime, abi)) {
                        return Result.failure(workDataOf("message" to "$runtime não é compatível com $abi."))
                    }
                    publish(RuntimeOperationStage.PREPARING, "Compilando runtime $runtime; esta etapa pode demorar.")
                    CompatibilityRuntimeManager(terminal, applicationContext).install(session, runtime, abi)
                }
                RuntimeMaintenanceAction.BUNDLED_TURNIP -> error("Ação tratada antes da sessão")
                RuntimeMaintenanceAction.BACKUP, RuntimeMaintenanceAction.RESTORE -> error("Ação tratada antes da sessão")
            }
            publish(RuntimeOperationStage.READY, resultMessage.takeLast(500))
            return Result.success(workDataOf("message" to resultMessage.takeLast(500)))
        } catch (error: Exception) {
            val message = error.message ?: "Falha na operação de manutenção."
            stateStore.save(RuntimeOperationState("maintenance-${action.name.lowercase()}", null, abi, RuntimeOperationStage.FAILED, message))
            return if (RuntimeOperationRetryPolicy.shouldRetry(message, runAttemptCount, 1)) Result.retry() else Result.failure(workDataOf("message" to message))
        } finally {
            terminal.closeAll()
        }
    }

    companion object {
        private const val KEY_ABI = "abi"
        private const val KEY_ACTION = "action"
        private const val KEY_SELECTION = "selection"

        fun enqueueGraphics(context: Context, abi: String, backend: GraphicsBackend) =
            enqueue(context, abi, RuntimeMaintenanceAction.GRAPHICS, backend.name)

        fun enqueueDesktop(context: Context, abi: String, desktop: DesktopEnvironment) =
            enqueue(context, abi, RuntimeMaintenanceAction.DESKTOP, desktop.name)

        fun enqueueCompatibility(context: Context, abi: String, runtime: CompatibilityRuntime) =
            enqueue(context, abi, RuntimeMaintenanceAction.COMPATIBILITY, runtime.name)

        fun enqueueBundledTurnip(context: Context, abi: String, version: String) =
            enqueue(context, abi, RuntimeMaintenanceAction.BUNDLED_TURNIP, version)

        fun enqueueBackup(context: Context, abi: String) =
            enqueue(context, abi, RuntimeMaintenanceAction.BACKUP, "active")

        fun enqueueRestore(context: Context, abi: String) =
            enqueue(context, abi, RuntimeMaintenanceAction.RESTORE, "active")

        private fun enqueue(context: Context, abi: String, action: RuntimeMaintenanceAction, selection: String) {
            val builder = OneTimeWorkRequestBuilder<RuntimeMaintenanceWorker>()
                .setInputData(workDataOf(KEY_ABI to abi, KEY_ACTION to action.name, KEY_SELECTION to selection))
                .addTag("linuxbr-runtime-maintenance")
            if (action !in setOf(RuntimeMaintenanceAction.BACKUP, RuntimeMaintenanceAction.RESTORE, RuntimeMaintenanceAction.BUNDLED_TURNIP)) {
                builder.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            }
            WorkManager.getInstance(context).enqueueUniqueWork(
                "linuxbr-maintenance-${action.name.lowercase()}-$selection",
                ExistingWorkPolicy.KEEP,
                builder.build(),
            )
        }
    }
}
