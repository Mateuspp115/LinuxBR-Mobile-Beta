package com.linuxbr.mobile.runtime

import com.linuxbr.mobile.terminal.TerminalSessionManager

enum class DesktopEnvironment { XFCE, LXQT, OPENBOX }

data class LinuxPackageSet(val apt: String, val apk: String, val pacman: String)

/** Instala pacotes no rootfs já iniciado, sem embutir binários no APK. */
class LinuxPackageManager(private val terminal: TerminalSessionManager) {
    suspend fun installDesktop(session: TerminalSessionManager.Session, desktop: DesktopEnvironment): String =
        resultSummary(terminal.executeAndWait(session, installScript(desktopPackages(desktop))))

    suspend fun installGraphics(session: TerminalSessionManager.Session): String =
        resultSummary(terminal.executeAndWait(session, installScript(LinuxPackageSet("mesa-utils mesa-vulkan-drivers vulkan-tools", "mesa-dri-gallium mesa-vulkan-ati vulkan-tools", "mesa vulkan-tools"))))

    suspend fun validateDesktop(session: TerminalSessionManager.Session, desktop: DesktopEnvironment): String =
        resultSummary(terminal.executeAndWait(session, "command -v ${desktopCommand(desktop)} && ${desktopCommand(desktop)} --version || true"))

    suspend fun validateGraphics(session: TerminalSessionManager.Session): String =
        resultSummary(terminal.executeAndWait(session, "command -v glxinfo && glxinfo -B || true; command -v vulkaninfo && vulkaninfo --summary || true"))

    suspend fun startDesktop(session: TerminalSessionManager.Session, desktop: DesktopEnvironment): String =
        terminal.execute(session, desktopStartScript(desktop))

    suspend fun validateDesktopSession(session: TerminalSessionManager.Session, desktop: DesktopEnvironment): TerminalSessionManager.CommandResult =
        terminal.executeAndWait(session, """
            export DISPLAY=:0
            command -v ${desktopCommand(desktop)}
            test -S /tmp/.X11-unix/X0
            pgrep -f '${desktopCommand(desktop)}' >/dev/null
        """.trimIndent(), 15_000L)

    private fun resultSummary(result: TerminalSessionManager.CommandResult): String = when {
        result.timedOut -> "Operação excedeu o tempo limite. Consulte o terminal para acompanhar.\n${result.output}"
        result.succeeded -> "Operação concluída com êxito.\n${result.output}"
        else -> "Operação falhou (código ${result.exitCode}).\n${result.output}"
    }

    companion object {
        fun installScript(packages: LinuxPackageSet): String = """
            set -u
            if command -v apt-get >/dev/null 2>&1; then
              export DEBIAN_FRONTEND=noninteractive
              apt-get update && apt-get install -y ${packages.apt}
            elif command -v apk >/dev/null 2>&1; then
              apk add --no-cache ${packages.apk}
            elif command -v pacman >/dev/null 2>&1; then
              pacman -Sy --noconfirm ${packages.pacman}
            else
              echo '__LINUXBR_NO_SUPPORTED_PACKAGE_MANAGER__'
            fi
        """.trimIndent()

        fun desktopPackages(desktop: DesktopEnvironment): LinuxPackageSet = when (desktop) {
            DesktopEnvironment.XFCE -> LinuxPackageSet("xfce4 dbus-x11 xterm", "xfce4 dbus xterm", "xfce4 dbus xterm")
            DesktopEnvironment.LXQT -> LinuxPackageSet("lxqt xterm", "lxqt xterm", "lxqt xterm")
            DesktopEnvironment.OPENBOX -> LinuxPackageSet("openbox xterm", "openbox xterm", "openbox xterm")
        }

        fun desktopCommand(desktop: DesktopEnvironment): String = when (desktop) {
            DesktopEnvironment.XFCE -> "startxfce4"
            DesktopEnvironment.LXQT -> "startlxqt"
            DesktopEnvironment.OPENBOX -> "openbox"
        }

        fun desktopStartScript(desktop: DesktopEnvironment): String = """
            export DISPLAY=:0
            export XDG_RUNTIME_DIR=/tmp
            mkdir -p /tmp/runtime-linuxbr
            ${desktopCommand(desktop)} >/tmp/linuxbr-${desktop.name.lowercase()}.log 2>&1 &
            echo "__LINUXBR_DESKTOP_STARTED__:${desktopCommand(desktop)}:${'$'}DISPLAY"
        """.trimIndent()
    }
}
