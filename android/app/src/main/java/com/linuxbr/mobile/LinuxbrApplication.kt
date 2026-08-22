package com.linuxbr.mobile

import android.app.Application
import com.linuxbr.mobile.diagnostics.AppCrashJournal
import com.linuxbr.mobile.diagnostics.AppDiagnosticLog

class LinuxbrApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCrashJournal.initialize(this)
        AppDiagnosticLog.initialize(this)
        installCrashReporter()
        AppDiagnosticLog.info("Application", "LinuxBR Mobile ${BuildConfig.VERSION_NAME} iniciado")
    }

    private fun installCrashReporter() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            AppCrashJournal.record(throwable, thread.name, BuildConfig.VERSION_NAME)
            AppDiagnosticLog.error("UncaughtException", throwable, mapOf("thread" to thread.name))
            if (defaultHandler != null) {
                defaultHandler.uncaughtException(thread, throwable)
            }
        }
    }
}
