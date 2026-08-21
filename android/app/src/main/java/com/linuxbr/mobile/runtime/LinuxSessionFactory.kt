package com.linuxbr.mobile.runtime

import com.linuxbr.mobile.terminal.TerminalSessionManager
import java.io.File

class LinuxSessionFactory(private val terminalManager: TerminalSessionManager) {
    suspend fun createForActiveEnvironment(
        activeEnvironmentId: String?,
        environments: List<InstalledRootfs>,
        proot: File?,
        bindingsFor: (File) -> Map<String, String>,
    ): TerminalSessionManager.Session? {
        val environment = LinuxEnvironmentResolver.resolve(activeEnvironmentId, environments) ?: return null
        return terminalManager.createSession(
            rootfs = environment.directory,
            proot = proot,
            bindMounts = bindingsFor(environment.directory),
        )
    }
}
