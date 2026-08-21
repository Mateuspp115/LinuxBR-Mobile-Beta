package com.linuxbr.mobile.runtime

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.SystemClock
import com.linuxbr.mobile.terminal.TerminalSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PerformanceSnapshot(
    val cpuLoadPercent: Float?,
    val memoryUsedMb: Long,
    val memoryTotalMb: Long,
    val sessionAlive: Boolean,
    val sessionLabel: String?,
    val uptimeSeconds: Long,
)

class PerformanceMonitor(private val context: Context) {
    private val activityManager = context.getSystemService(ActivityManager::class.java)
    private var lastCpuIdle = 0L
    private var lastCpuTotal = 0L

    suspend fun snapshot(session: TerminalSessionManager.Session? = null): PerformanceSnapshot = withContext(Dispatchers.IO) {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / 1_048_576L).coerceAtLeast(0L)
        val availMb = (memInfo.availMem / 1_048_576L).coerceAtLeast(0L)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)
        val cpuLoad = readCpuLoad()
        PerformanceSnapshot(
            cpuLoadPercent = cpuLoad,
            memoryUsedMb = usedMb,
            memoryTotalMb = totalMb,
            sessionAlive = session?.process?.isAlive == true,
            sessionLabel = session?.label,
            uptimeSeconds = SystemClock.elapsedRealtime() / 1_000L,
        )
    }

    suspend fun sessionStats(session: TerminalSessionManager.Session, terminal: TerminalSessionManager): String =
        terminal.executeAndWait(session, "cat /proc/meminfo | head -5; uptime; ps aux | head -20").output

    private fun readCpuLoad(): Float? = runCatching {
        val stat = java.io.File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu ") } ?: return@runCatching null
        val values = stat.trim().split("\\s+".toRegex()).drop(1).mapNotNull { it.toLongOrNull() }
        if (values.size < 4) return@runCatching null
        val idle = values[3]
        val total = values.sum()
        val deltaIdle = idle - lastCpuIdle
        val deltaTotal = total - lastCpuTotal
        lastCpuIdle = idle
        lastCpuTotal = total
        cpuLoadPercent(deltaIdle, deltaTotal)
    }.getOrNull()

    companion object {
        fun cpuLoadPercent(deltaIdle: Long, deltaTotal: Long): Float? =
            if (deltaTotal <= 0L) null else ((1f - deltaIdle.toFloat() / deltaTotal.toFloat()) * 100f).coerceIn(0f, 100f)
    }
}
