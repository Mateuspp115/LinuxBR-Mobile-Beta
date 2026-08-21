package com.linuxbr.mobile.hardware

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.StatFs
import android.system.Os
import java.util.Locale
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface

 data class DeviceDiagnostics(
    val abi: String,
    val architecture: String,
    val cpu: String,
    val cores: Int,
    val ramTotalMb: Long,
    val ramAvailableMb: Long,
    val gpu: String,
    val vulkanSupported: Boolean,
    val androidVersion: String,
    val kernel: String,
    val storageFreeGb: Double,
    val storageTotalGb: Double,
    val rootDetected: Boolean,
) {
    val gpuFamily: String
        get() = when {
            gpu.contains("Adreno", ignoreCase = true) -> "Adreno"
            gpu.contains("Mali", ignoreCase = true) -> "Mali"
            gpu.contains("PowerVR", ignoreCase = true) -> "PowerVR"
            else -> "Outros"
        }

    val recommendedGraphicsBackend: String
        get() = when {
            vulkanSupported && gpuFamily == "Adreno" -> "Turnip/Vulkan"
            vulkanSupported -> "Vulkan/Zink"
            else -> "OpenGL"
        }
}

object DeviceDiagnosticsReader {
    fun read(context: Context): DeviceDiagnostics {
        val memory = Debug.MemoryInfo()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val memoryInfo = android.app.ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
        val statFs = StatFs(Environment.getDataDirectory().path)
        val total = statFs.totalBytes.toDouble() / 1_073_741_824.0
        val free = statFs.availableBytes.toDouble() / 1_073_741_824.0
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: Build.CPU_ABI
        val eglInfo = readEglInfo()

        return DeviceDiagnostics(
            abi = abi.ifBlank { "desconhecida" },
            architecture = when {
                abi.contains("arm64", true) -> "ARM64 nativo"
                abi.contains("86_64", true) -> "x86_64"
                abi.contains("86", true) -> "x86"
                abi.contains("armeabi", true) -> "ARM32"
                else -> "desconhecida"
            },
            cpu = listOf(Build.MANUFACTURER, Build.MODEL).filter(String::isNotBlank).joinToString(" "),
            cores = Runtime.getRuntime().availableProcessors(),
            ramTotalMb = memoryInfo.totalMem / 1_048_576L,
            ramAvailableMb = memoryInfo.availMem / 1_048_576L,
            gpu = eglInfo.renderer,
            vulkanSupported = android.os.Build.VERSION.SDK_INT >= 24 && context.packageManager.hasSystemFeature("android.hardware.vulkan.level"),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            kernel = runCatching { Os.uname().release }.getOrDefault("não disponível"),
            storageFreeGb = free,
            storageTotalGb = total,
            rootDetected = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su").any { java.io.File(it).exists() },
        )
    }

    private data class EglInfo(val renderer: String)

    private fun readEglInfo(): EglInfo {
        return runCatching {
            val egl = EGLContext.getEGL() as EGL10
            val display: EGLDisplay = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            if (!egl.eglInitialize(display, version)) return@runCatching EglInfo("GPU não identificada")
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            egl.eglChooseConfig(display, intArrayOf(EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE), configs, 1, count)
            val surface: EGLSurface = egl.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE))
            val context = egl.eglCreateContext(display, configs[0], EGL10.EGL_NO_CONTEXT, intArrayOf(0x3098, 2, EGL10.EGL_NONE))
            egl.eglMakeCurrent(display, surface, surface, context)
            val renderer = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER) ?: "GPU não identificada"
            egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
            egl.eglDestroySurface(display, surface)
            egl.eglDestroyContext(display, context)
            egl.eglTerminate(display)
            EglInfo(renderer)
        }.getOrDefault(EglInfo("GPU não identificada"))
    }
}
