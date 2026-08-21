package com.linuxbr.mobile.runtime

import com.linuxbr.mobile.hardware.DeviceDiagnostics
import com.linuxbr.mobile.terminal.TerminalSessionManager

enum class GraphicsBackend { VULKAN, OPENGL, ZINK, VIRGL }

data class GraphicsProfile(val backend: GraphicsBackend, val packages: LinuxPackageSet, val requiredCommands: List<String>)
data class GraphicsValidation(val active: Boolean, val diagnosis: String, val output: String)

class GraphicsRuntimeManager {
    suspend fun install(session: TerminalSessionManager.Session, profile: GraphicsProfile, terminal: TerminalSessionManager): String =
        summary(terminal.executeAndWait(session, LinuxPackageManager.installScript(profile.packages)))

    suspend fun probe(session: TerminalSessionManager.Session, profile: GraphicsProfile, terminal: TerminalSessionManager): GraphicsValidation {
        val result = terminal.executeAndWait(session, functionalValidationCommand(profile))
        val active = result.succeeded && isValidated(profile, result.output)
        val diagnosis = when {
            result.timedOut -> "A verificação ${profile.backend} excedeu o tempo limite."
            result.exitCode != 0 -> "O comando de ${profile.backend} falhou com código ${result.exitCode}."
            active -> "Backend ${profile.backend} respondeu com um renderer/driver ativo."
            profile.requiredCommands.contains("vulkaninfo") && !result.output.contains("Vulkan Instance Version") -> "Vulkan está instalado, mas não expôs uma instância ou GPU utilizável."
            profile.requiredCommands.contains("glxinfo") && !result.output.contains("OpenGL renderer string") -> "OpenGL não retornou renderer; verifique DISPLAY=:0, Mesa e o servidor X11."
            else -> "O perfil ${profile.backend} não retornou os indicadores esperados de driver ativo."
        }
        return GraphicsValidation(active, diagnosis, result.output)
    }

    fun recommend(diagnostics: DeviceDiagnostics): GraphicsProfile = when {
        diagnostics.vulkanSupported -> profile(GraphicsBackend.VULKAN)
        diagnostics.gpuFamily == "Adreno" -> profile(GraphicsBackend.ZINK)
        else -> profile(GraphicsBackend.OPENGL)
    }

    fun profile(backend: GraphicsBackend): GraphicsProfile = when (backend) {
        GraphicsBackend.VULKAN -> GraphicsProfile(backend, LinuxPackageSet("mesa-vulkan-drivers vulkan-tools", "mesa-vulkan-ati vulkan-tools", "vulkan-radeon vulkan-tools"), listOf("vulkaninfo"))
        GraphicsBackend.OPENGL -> GraphicsProfile(backend, LinuxPackageSet("mesa-utils", "mesa-dri-gallium", "mesa-utils"), listOf("glxinfo"))
        GraphicsBackend.ZINK -> GraphicsProfile(backend, LinuxPackageSet("mesa-utils mesa-vulkan-drivers", "mesa-dri-gallium mesa-vulkan-ati", "mesa vulkan-radeon"), listOf("glxinfo", "vulkaninfo"))
        GraphicsBackend.VIRGL -> GraphicsProfile(backend, LinuxPackageSet("virglrenderer mesa-utils", "virglrenderer mesa-dri-gallium", "virglrenderer mesa-utils"), listOf("glxinfo"))
    }

    fun validationCommand(profile: GraphicsProfile): String = profile.requiredCommands.joinToString("; ") { "command -v $it || true" }

    fun functionalValidationCommand(profile: GraphicsProfile): String = profile.requiredCommands.joinToString("; ") {
        when (it) {
            "vulkaninfo" -> "vulkaninfo --summary"
            "glxinfo" -> "glxinfo -B"
            else -> "$it --version"
        }
    }

    fun isValidated(profile: GraphicsProfile, output: String): Boolean = profile.requiredCommands.all {
        when (it) {
            "vulkaninfo" -> output.contains("Vulkan Instance Version") || output.contains("GPU id")
            "glxinfo" -> output.contains("OpenGL renderer string") || output.contains("OpenGL version string")
            else -> output.contains(it)
        }
    }

    private fun summary(result: TerminalSessionManager.CommandResult): String = when {
        result.timedOut -> "Instalação excedeu o tempo limite.\n${result.output}"
        result.succeeded -> "Instalação concluída.\n${result.output}"
        else -> "Instalação falhou (código ${result.exitCode}).\n${result.output}"
    }

}
