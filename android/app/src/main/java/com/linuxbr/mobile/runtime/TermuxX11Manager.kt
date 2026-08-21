package com.linuxbr.mobile.runtime

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.linuxbr.mobile.terminal.TerminalSessionManager

class TermuxX11Manager(private val context: Context) {
    fun isAndroidServerInstalled(): Boolean = hasAndroidPackage(PACKAGE_NAME)

    fun isTermuxCompanionInstalled(): Boolean = hasAndroidPackage(TERMUX_PACKAGE_NAME)

    fun isInstalled(): Boolean = isAndroidServerInstalled()

    private fun hasAndroidPackage(packageName: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    }.getOrDefault(false)

    fun launch(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    /**
     * O servidor `termux-x11` pertence ao companion Termux, não ao rootfs PRoot.
     * A sessão Linux só pode validar um socket já compartilhado e iniciar clientes com DISPLAY.
     */
    suspend fun validateRootfsDisplay(
        session: TerminalSessionManager.Session,
        terminal: TerminalSessionManager,
        display: String = DEFAULT_DISPLAY,
    ): TerminalSessionManager.CommandResult = terminal.executeAndWait(
        session,
        rootfsSocketCheck(display),
        15_000L,
    )

    @Deprecated("Use validateRootfsDisplay; o rootfs não deve iniciar termux-x11.")
    suspend fun bootstrapAndValidate(session: TerminalSessionManager.Session, terminal: TerminalSessionManager): TerminalSessionManager.CommandResult =
        validateRootfsDisplay(session, terminal)

    fun displayReady(result: TerminalSessionManager.CommandResult): Boolean = result.succeeded && result.output.contains(ROOTFS_DISPLAY_READY_MARKER)

    companion object {
        const val PACKAGE_NAME = "com.termux.x11"
        const val TERMUX_PACKAGE_NAME = "com.termux"
        const val RELEASE_URL = "https://github.com/termux/termux-x11/releases/tag/nightly"
        const val DEFAULT_DISPLAY = ":1"
        const val ROOTFS_DISPLAY_READY_MARKER = "__LINUXBR_X11_SOCKET_READY__"
        const val ROOTFS_CAN_START_COMPANION = false

        fun rootfsSocketCheck(display: String = DEFAULT_DISPLAY): String {
            val number = display.removePrefix(":").takeWhile(Char::isDigit).ifBlank { "1" }
            return "test -n \"\$DISPLAY\" && test \"\$DISPLAY\" = \"$display\" && test -S /tmp/.X11-unix/X$number && printf '$ROOTFS_DISPLAY_READY_MARKER:%s\\n' \"\$DISPLAY\""
        }
    }
}
