package com.linuxbr.mobile.runtime

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.linuxbr.mobile.terminal.TerminalSessionManager

class TermuxX11Manager(private val context: Context) {
    fun isInstalled(): Boolean = runCatching {
        context.packageManager.getPackageInfo(PACKAGE_NAME, 0)
        true
    }.getOrDefault(false)

    fun launch(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    suspend fun bootstrapAndValidate(session: TerminalSessionManager.Session, terminal: TerminalSessionManager): TerminalSessionManager.CommandResult =
        terminal.executeAndWait(session, """
            command -v termux-x11
            termux-x11 :0 >/tmp/linuxbr-termux-x11.log 2>&1 &
            sleep 2
            test -S /tmp/.X11-unix/X0
        """.trimIndent(), 15_000L)

    fun displayReady(result: TerminalSessionManager.CommandResult): Boolean = result.succeeded && result.output.contains("termux-x11")

    companion object {
        const val PACKAGE_NAME = "com.termux.x11"
        const val RELEASE_URL = "https://github.com/termux/termux-x11/releases/tag/nightly"
    }
}
