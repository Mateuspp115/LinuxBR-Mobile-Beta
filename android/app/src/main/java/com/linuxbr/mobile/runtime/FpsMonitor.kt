package com.linuxbr.mobile.runtime

import android.view.Choreographer

class FpsMonitor : Choreographer.FrameCallback {
    private var running = false
    private var frameCount = 0
    private var windowStartNanos = 0L
    @Volatile private var currentFps = 0f

    fun start() {
        if (running) return
        running = true
        frameCount = 0
        windowStartNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    fun fps(): Float = currentFps

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (windowStartNanos == 0L) windowStartNanos = frameTimeNanos
        frameCount++
        val elapsed = frameTimeNanos - windowStartNanos
        if (elapsed >= 1_000_000_000L) {
            currentFps = calculateFps(frameCount, elapsed)
            frameCount = 0
            windowStartNanos = frameTimeNanos
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    companion object {
        fun calculateFps(frames: Int, elapsedNanos: Long): Float =
            if (frames <= 0 || elapsedNanos <= 0L) 0f else frames * 1_000_000_000f / elapsedNanos
    }
}
