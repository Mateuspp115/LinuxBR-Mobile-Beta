package com.linuxbr.mobile

import com.linuxbr.mobile.hardware.DeviceDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceDiagnosticsTest {
    private fun device(gpu: String, vulkan: Boolean) = DeviceDiagnostics(
        abi = "arm64-v8a",
        architecture = "ARM64 nativo",
        cpu = "Teste",
        cores = 8,
        ramTotalMb = 4096,
        ramAvailableMb = 2048,
        gpu = gpu,
        vulkanSupported = vulkan,
        androidVersion = "Android teste",
        kernel = "teste",
        storageFreeGb = 10.0,
        storageTotalGb = 64.0,
        rootDetected = false,
    )

    @Test
    fun `Adreno com Vulkan recomenda Turnip`() {
        assertEquals("Adreno", device("Adreno (TM) 740", true).gpuFamily)
        assertEquals("Turnip/Vulkan", device("Adreno (TM) 740", true).recommendedGraphicsBackend)
    }

    @Test
    fun `GPU sem Vulkan cai para OpenGL`() {
        assertEquals("OpenGL", device("Mali-G710", false).recommendedGraphicsBackend)
    }
}
