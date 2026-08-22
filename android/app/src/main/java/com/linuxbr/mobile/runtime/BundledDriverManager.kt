package com.linuxbr.mobile.runtime

import android.content.Context
import com.linuxbr.mobile.hardware.DeviceDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipInputStream

data class BundledDriverDescriptor(
    val id: String,
    val version: String,
    val title: String,
    val description: String,
    val sourceUrl: String,
    val license: String,
)

data class BundledDriverProgress(val message: String, val extractedBytes: Long, val totalBytes: Long)

sealed interface BundledDriverInstallResult {
    data class Success(val descriptor: BundledDriverDescriptor) : BundledDriverInstallResult
    data class Failure(val message: String) : BundledDriverInstallResult
}

/** Instala versões Turnip auditadas no rootfs ativo somente após validação por arquivo. */
class BundledDriverManager(private val context: Context) {
    companion object {
        const val ASSET_NAME = "linuxbr_drivers.zip"
        const val TURNIP_BALANCED = "25.0.0"
        const val TURNIP_CURRENT = "26.1.0"

        val turnipDrivers = listOf(
            BundledDriverDescriptor("turnip-balanced", TURNIP_BALANCED, "Turnip 25.0.0", "Versão equilibrada para dispositivos Adreno 6xx compatíveis.", "https://github.com/brunodev85/winlator", "LGPL-2.1 do repositório de distribuição; componentes Mesa com licenças por arquivo."),
            BundledDriverDescriptor("turnip-current", TURNIP_CURRENT, "Turnip 26.1.0", "Versão atual incluída para dispositivos Adreno 6xx compatíveis.", "https://github.com/brunodev85/winlator-app", "LGPL-2.1 do repositório de distribuição; componentes Mesa com licenças por arquivo."),
        )

        fun supportsTurnip(diagnostics: DeviceDiagnostics): Boolean = diagnostics.abi == "arm64-v8a" &&
            diagnostics.gpu.contains("Adreno", ignoreCase = true) && Regex("\\b6\\d{2}\\b").containsMatchIn(diagnostics.gpu)
    }

    private val preferences = context.getSharedPreferences("linuxbr_bundled_drivers", Context.MODE_PRIVATE)

    fun installedVersion(environmentId: String): String? = preferences.getString("turnip_$environmentId", null)

    suspend fun installTurnip(
        rootfs: InstalledRootfs,
        version: String,
        onProgress: (BundledDriverProgress) -> Unit = {},
    ): BundledDriverInstallResult = withContext(Dispatchers.IO) {
        val descriptor = turnipDrivers.firstOrNull { it.version == version }
            ?: return@withContext BundledDriverInstallResult.Failure("Versão Turnip desconhecida.")
        runCatching {
            val root = rootfs.directory.canonicalFile
            require(root.isDirectory) { "Rootfs ativo indisponível." }
            val staging = File(root, ".linuxbr/drivers/turnip/${descriptor.version}.staging").apply { deleteRecursively(); mkdirs() }
            val manifest = Properties()
            var extracted = 0L
            val allowed = setOf(
                "turnip/${descriptor.version}/usr/lib/libvulkan_freedreno.so",
                "turnip/${descriptor.version}/usr/share/vulkan/icd.d/freedreno_icd.aarch64.json",
                "manifest.properties",
                "NOTICE.md",
                "licenses/WINLATOR-LGPL-2.1.txt",
            )
            context.assets.open(ASSET_NAME).use { stream ->
                val total = stream.available().toLong()
                ZipInputStream(BufferedInputStream(stream)).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (!entry.isDirectory && entry.name in allowed) {
                            val relative = when {
                                entry.name.startsWith("turnip/${descriptor.version}/") -> entry.name.removePrefix("turnip/${descriptor.version}/")
                                else -> ".linuxbr/driver-notices/${entry.name.substringAfterLast('/')}"
                            }
                            val destination = safeDestination(staging, relative)
                            destination.parentFile?.mkdirs()
                            FileOutputStream(destination).use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                while (true) {
                                    val count = zip.read(buffer)
                                    if (count < 0) break
                                    extracted += count
                                    require(extracted <= maxExtractedBytes) { "Arquivo de driver excede o limite permitido." }
                                    output.write(buffer, 0, count)
                                    onProgress(BundledDriverProgress("Descompactando ${descriptor.title}.", extracted, total))
                                }
                            }
                            if (entry.name == "manifest.properties") staging.resolve(".linuxbr/driver-notices/manifest.properties").inputStream().use(manifest::load)
                        }
                        zip.closeEntry()
                    }
                }
            }
            val library = staging.resolve("usr/lib/libvulkan_freedreno.so")
            val icd = staging.resolve("usr/share/vulkan/icd.d/freedreno_icd.aarch64.json")
            require(library.isFile && icd.isFile) { "Pacote ${descriptor.title} está incompleto." }
            require(sha256(library) == manifest.getProperty("turnip.${descriptor.version}.lib.sha256")) { "Checksum da biblioteca Turnip não confere." }
            require(sha256(icd) == manifest.getProperty("turnip.${descriptor.version}.icd.sha256")) { "Checksum do manifesto ICD não confere." }
            copyIntoRootfs(staging.resolve("usr"), root.resolve("usr"))
            preferences.edit().putString("turnip_${rootfs.id}", descriptor.version).apply()
            HybridComponentStateStore(context).markInstalled(descriptor.id, rootfs.id, descriptor.version)
            BundledDriverInstallResult.Success(descriptor)
        }.getOrElse { error -> BundledDriverInstallResult.Failure(error.message ?: "Não foi possível instalar o driver Turnip.") }
    }

    private fun copyIntoRootfs(source: File, target: File) {
        source.walkTopDown().forEach { entry ->
            val relative = entry.relativeTo(source).path
            val destination = safeDestination(target, relative)
            if (entry.isDirectory) destination.mkdirs() else {
                destination.parentFile?.mkdirs()
                entry.copyTo(destination, overwrite = true)
            }
        }
    }

    private fun safeDestination(root: File, relative: String): File {
        val normalized = relative.replace('\\', '/')
        require(!normalized.startsWith('/') && normalized.split('/').none { it == ".." }) { "Destino de driver inseguro." }
        val canonicalRoot = root.canonicalFile
        val target = File(canonicalRoot, normalized).canonicalFile
        require(target.path == canonicalRoot.path || target.path.startsWith(canonicalRoot.path + File.separator)) { "Destino de driver fora do rootfs." }
        return target
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private val maxExtractedBytes = 48L * 1024L * 1024L
}
