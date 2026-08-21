package com.linuxbr.mobile.runtime

import android.content.Context
import android.content.SharedPreferences
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

data class LinuxEnvironmentState(
    val id: String,
    val architecture: String,
    val rootfsPath: String,
    val rootfsChecksum: String,
    val createdAt: Long,
    val updatedAt: Long,
)

object LinuxEnvironmentResolver {
    fun resolve(activeEnvironmentId: String?, environments: List<InstalledRootfs>): InstalledRootfs? =
        activeEnvironmentId?.let { id -> environments.firstOrNull { it.id == id } }

    fun restoreAtStartup(state: LinuxEnvironmentState?, environments: List<InstalledRootfs>): String? =
        resolve(state?.id, environments)?.id
}

object LinuxEnvironmentLaunchResolver {
    fun activeId(
        restoredEnvironmentId: String?,
        selectedCatalogId: String?,
        environments: List<InstalledRootfs>,
    ): String? = LinuxEnvironmentResolver.resolve(restoredEnvironmentId, environments)?.id
        ?: LinuxEnvironmentResolver.resolve(selectedCatalogId, environments)?.id
}

object LinuxEnvironmentStateCodec {
    fun encode(state: LinuxEnvironmentState): String = StringWriter().also { writer ->
        Properties().apply {
            setProperty("id", state.id)
            setProperty("architecture", state.architecture)
            setProperty("rootfsPath", state.rootfsPath)
            setProperty("rootfsChecksum", state.rootfsChecksum)
            setProperty("createdAt", state.createdAt.toString())
            setProperty("updatedAt", state.updatedAt.toString())
            store(writer, "LinuxBR active environment")
        }
    }.toString()

    fun decode(raw: String?): LinuxEnvironmentState? = runCatching {
        require(!raw.isNullOrBlank())
        val properties = Properties().apply { load(StringReader(raw)) }
        LinuxEnvironmentState(
            id = requireNotNull(properties.getProperty("id").takeIf(String::isNotBlank)),
            architecture = requireNotNull(properties.getProperty("architecture").takeIf(String::isNotBlank)),
            rootfsPath = requireNotNull(properties.getProperty("rootfsPath").takeIf(String::isNotBlank)),
            rootfsChecksum = properties.getProperty("rootfsChecksum", ""),
            createdAt = properties.getProperty("createdAt", "0").toLong(),
            updatedAt = properties.getProperty("updatedAt", "0").toLong(),
        )
    }.getOrNull()
}

class LinuxEnvironmentStateStore(private val preferences: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("linuxbr_environment", Context.MODE_PRIVATE))

    fun load(): LinuxEnvironmentState? = LinuxEnvironmentStateCodec.decode(preferences.getString("active_state", null))

    fun save(rootfs: InstalledRootfs) {
        val now = System.currentTimeMillis()
        val previous = load()
        val state = LinuxEnvironmentState(
            id = rootfs.id,
            architecture = rootfs.architecture,
            rootfsPath = rootfs.directory.absolutePath,
            rootfsChecksum = rootfs.checksum,
            createdAt = previous?.takeIf { it.id == rootfs.id }?.createdAt ?: rootfs.installedAt,
            updatedAt = now,
        )
        preferences.edit().putString("active_state", LinuxEnvironmentStateCodec.encode(state)).apply()
    }

    fun clear() = preferences.edit().remove("active_state").apply()
}

class LinuxEnvironmentStartup(private val stateStore: LinuxEnvironmentStateStore) {
    fun restoreActiveId(environments: List<InstalledRootfs>): String? =
        LinuxEnvironmentResolver.restoreAtStartup(stateStore.load(), environments)
}
