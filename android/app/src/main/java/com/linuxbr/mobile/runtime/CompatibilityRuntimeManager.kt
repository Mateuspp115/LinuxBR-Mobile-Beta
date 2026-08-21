package com.linuxbr.mobile.runtime

import android.content.Context
import com.linuxbr.mobile.terminal.TerminalSessionManager

enum class CompatibilityRuntime { BOX64, BOX86, FEX }
data class CompatibilityValidation(val active: Boolean, val diagnosis: String, val output: String)

class CompatibilityRuntimeManager(private val terminal: TerminalSessionManager, context: Context) {
    private val state = context.applicationContext.getSharedPreferences("linuxbr-compatibility", Context.MODE_PRIVATE)

    suspend fun install(session: TerminalSessionManager.Session, runtime: CompatibilityRuntime, deviceAbi: String): String {
        require(isSupported(runtime, deviceAbi)) { "$runtime não é compatível com $deviceAbi" }
        val install = terminal.executeAndWait(session, installScript(runtime), 900_000L)
        if (!install.succeeded) {
            persist(runtime, deviceAbi, CompatibilityValidation(false, "Instalação falhou (código ${install.exitCode}).", install.output))
            return resultSummary(install)
        }
        val probe = probe(session, runtime)
        persist(runtime, deviceAbi, probe)
        return "${if (probe.active) "Instalação e smoke test concluídos." else "Instalação concluída, mas smoke test falhou."}\n${probe.diagnosis}\n${probe.output}"
    }

    suspend fun probe(session: TerminalSessionManager.Session, runtime: CompatibilityRuntime): CompatibilityValidation {
        val result = terminal.executeAndWait(session, smokeCommand(runtime))
        val active = result.succeeded && versionMarker(runtime).lowercase() in result.output.lowercase()
        val diagnosis = when {
            result.timedOut -> "$runtime excedeu o tempo limite durante o smoke test."
            result.exitCode != 0 -> "$runtime não iniciou (código ${result.exitCode})."
            active -> "$runtime executou e retornou identificação de versão."
            else -> "$runtime respondeu sem identificação reconhecida; não será considerado ativo."
        }
        return CompatibilityValidation(active, diagnosis, result.output)
    }

    fun isVerified(runtime: CompatibilityRuntime, abi: String): Boolean = state.getBoolean("${runtime.name}_$abi", false)

    private fun persist(runtime: CompatibilityRuntime, abi: String, validation: CompatibilityValidation) {
        state.edit()
            .putBoolean("${runtime.name}_$abi", validation.active)
            .putString("${runtime.name}_${abi}_diagnosis", validation.diagnosis)
            .putLong("${runtime.name}_${abi}_checkedAt", System.currentTimeMillis())
            .apply()
    }

    private fun resultSummary(result: TerminalSessionManager.CommandResult): String = when {
        result.timedOut -> "Operação excedeu o tempo limite. Consulte o terminal.\n${result.output}"
        result.succeeded -> "Operação concluída com êxito.\n${result.output}"
        else -> "Operação falhou (código ${result.exitCode}).\n${result.output}"
    }

    companion object {
        fun isSupported(runtime: CompatibilityRuntime, abi: String): Boolean = when (runtime) {
            CompatibilityRuntime.BOX64, CompatibilityRuntime.FEX -> abi.contains("arm64")
            CompatibilityRuntime.BOX86 -> abi.contains("armeabi-v7a")
        }

        fun command(runtime: CompatibilityRuntime): String = when (runtime) {
            CompatibilityRuntime.BOX64 -> "box64"
            CompatibilityRuntime.BOX86 -> "box86"
            CompatibilityRuntime.FEX -> "FEXInterpreter"
        }

        fun smokeCommand(runtime: CompatibilityRuntime): String = "command -v ${command(runtime)} && ${command(runtime)} --version"

        fun versionMarker(runtime: CompatibilityRuntime): String = when (runtime) {
            CompatibilityRuntime.BOX64 -> "box64"
            CompatibilityRuntime.BOX86 -> "box86"
            CompatibilityRuntime.FEX -> "fex"
        }

        fun installScript(runtime: CompatibilityRuntime): String {
            val repository = when (runtime) {
                CompatibilityRuntime.BOX64 -> "https://github.com/ptitSeb/box64.git"
                CompatibilityRuntime.BOX86 -> "https://github.com/ptitSeb/box86.git"
                CompatibilityRuntime.FEX -> "https://github.com/FEX-Emu/FEX.git"
            }
            val buildFlags = when (runtime) {
                CompatibilityRuntime.BOX64 -> "-DARM64=1"
                CompatibilityRuntime.BOX86 -> "-DARM_DYNAREC=1"
                CompatibilityRuntime.FEX -> "-DCMAKE_BUILD_TYPE=Release"
            }
            val name = runtime.name.lowercase()
            return """
                set -u
                if command -v apt-get >/dev/null 2>&1; then
                  export DEBIAN_FRONTEND=noninteractive
                  apt-get update && apt-get install -y git cmake build-essential python3 ninja-build
                elif command -v apk >/dev/null 2>&1; then
                  apk add --no-cache git cmake make g++ python3 ninja
                elif command -v pacman >/dev/null 2>&1; then
                  pacman -Sy --noconfirm git cmake base-devel python ninja
                else
                  echo '__LINUXBR_NO_SUPPORTED_PACKAGE_MANAGER__'; exit 1
                fi
                rm -rf /opt/linuxbr-build/$name
                git clone --depth=1 $repository /opt/linuxbr-build/$name
                cmake -S /opt/linuxbr-build/$name -B /opt/linuxbr-build/$name/build -G Ninja $buildFlags
                cmake --build /opt/linuxbr-build/$name/build -j 2
                cmake --install /opt/linuxbr-build/$name/build
            """.trimIndent()
        }
    }
}
