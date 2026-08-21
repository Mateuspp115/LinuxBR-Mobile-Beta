package com.linuxbr.mobile.runtime

import android.content.Context
import com.linuxbr.mobile.terminal.TerminalSessionManager

enum class CompatibilityRuntime { BOX64, BOX86, FEX }
data class CompatibilityValidation(val active: Boolean, val diagnosis: String, val output: String)
data class CompatibilityRequirement(
    val supported: Boolean,
    val detail: String,
    val requiresArmhfMultiarch: Boolean = false,
    val requiresExternalX86Rootfs: Boolean = false,
)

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
        val binaryResponded = result.succeeded && versionMarker(runtime).lowercase() in result.output.lowercase()
        val active = binaryResponded && runtime != CompatibilityRuntime.FEX
        val diagnosis = when {
            result.timedOut -> "$runtime excedeu o tempo limite durante o smoke test."
            result.exitCode != 0 -> "$runtime não iniciou (código ${result.exitCode})."
            runtime == CompatibilityRuntime.FEX && binaryResponded -> "FEX foi compilado, mas esta beta não configura nem valida o rootfs x86 obrigatório em host ARM64; ele permanece parcial."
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
        fun requirement(runtime: CompatibilityRuntime, abi: String): CompatibilityRequirement = when (runtime) {
            CompatibilityRuntime.BOX64 -> CompatibilityRequirement(
                supported = abi.contains("arm64"),
                detail = "Box64 executa binários Linux x86_64 somente em host ARM64 de 64 bits.",
            )
            CompatibilityRuntime.BOX86 -> when {
                abi.contains("armeabi-v7a") -> CompatibilityRequirement(true, "Box86 pode ser compilado para ARMv7 com dynarec ARM.")
                abi.contains("arm64") -> CompatibilityRequirement(true, "Em rootfs ARM64, Box86 exige ambiente armhf multiarch, bibliotecas armhf e toolchain cruzada.", true)
                else -> CompatibilityRequirement(false, "Box86 requer host ARMv7 ou ARM64 com suporte armhf multiarch.")
            }
            CompatibilityRuntime.FEX -> CompatibilityRequirement(
                supported = abi.contains("arm64"),
                detail = "FEX requer ARM64, Clang/LLVM/LLD e um rootfs x86 configurado para execução.",
                requiresExternalX86Rootfs = true,
            )
        }

        fun isSupported(runtime: CompatibilityRuntime, abi: String): Boolean = requirement(runtime, abi).supported

        fun command(runtime: CompatibilityRuntime): String = when (runtime) {
            CompatibilityRuntime.BOX64 -> "box64"
            CompatibilityRuntime.BOX86 -> "box86"
            CompatibilityRuntime.FEX -> "FEX"
        }

        fun smokeCommand(runtime: CompatibilityRuntime): String = when (runtime) {
            CompatibilityRuntime.FEX -> "(command -v FEX || command -v FEXInterpreter) && (FEX --version 2>/dev/null || FEXInterpreter --version)"
            else -> "command -v ${command(runtime)} && ${command(runtime)} --version"
        }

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
                CompatibilityRuntime.BOX86 -> "-DARM64=1"
                CompatibilityRuntime.FEX -> "-DCMAKE_INSTALL_PREFIX=/usr -DCMAKE_BUILD_TYPE=Release -DUSE_LINKER=lld -DENABLE_LTO=True -DBUILD_TESTING=False -DENABLE_ASSERTIONS=False"
            }
            val name = runtime.name.lowercase()
            val packageSetup = when (runtime) {
                CompatibilityRuntime.FEX -> """
                    if command -v apt-get >/dev/null 2>&1; then
                      export DEBIAN_FRONTEND=noninteractive
                      apt-get update && apt-get install -y git cmake ninja-build pkgconf clang llvm lld libssl-dev python3 python3-setuptools g++-x86-64-linux-gnu
                    elif command -v apk >/dev/null 2>&1; then
                      apk add --no-cache git cmake ninja clang llvm lld pkgconf openssl-dev python3 py3-setuptools g++
                    elif command -v pacman >/dev/null 2>&1; then
                      pacman -Sy --noconfirm git cmake ninja clang llvm lld pkgconf openssl python-setuptools
                    else
                      echo '__LINUXBR_NO_SUPPORTED_PACKAGE_MANAGER__'; exit 1
                    fi
                """.trimIndent()
                CompatibilityRuntime.BOX86 -> """
                    if command -v apt-get >/dev/null 2>&1; then
                      export DEBIAN_FRONTEND=noninteractive
                      if [ "\$(getconf LONG_BIT)" = "64" ]; then dpkg --add-architecture armhf; fi
                      apt-get update && apt-get install -y git cmake build-essential python3 ninja-build libc6:armhf gcc-arm-linux-gnueabihf libc6-dev-armhf-cross
                    elif command -v apk >/dev/null 2>&1; then
                      echo '__LINUXBR_BOX86_ARMHF_MULTIARCH_REQUIRED__'; exit 1
                    elif command -v pacman >/dev/null 2>&1; then
                      echo '__LINUXBR_BOX86_ARMHF_MULTIARCH_REQUIRED__'; exit 1
                    else
                      echo '__LINUXBR_NO_SUPPORTED_PACKAGE_MANAGER__'; exit 1
                    fi
                """.trimIndent()
                CompatibilityRuntime.BOX64 -> """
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
                """.trimIndent()
            }
            val compiler = if (runtime == CompatibilityRuntime.FEX) "CC=clang CXX=clang++ " else ""
            val cloneOptions = if (runtime == CompatibilityRuntime.FEX) "--depth=1 --recurse-submodules" else "--depth=1"
            return """
                set -u
                $packageSetup
                rm -rf /opt/linuxbr-build/$name
                git clone $cloneOptions $repository /opt/linuxbr-build/$name
                $compiler cmake -S /opt/linuxbr-build/$name -B /opt/linuxbr-build/$name/build -G Ninja $buildFlags
                cmake --build /opt/linuxbr-build/$name/build -j 2
                cmake --install /opt/linuxbr-build/$name/build
            """.trimIndent()
        }
    }
}
