package com.linuxbr.mobile

import com.linuxbr.mobile.data.LinuxCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    @Test
    fun `catalogo possui distribuicoes ARM64 principais`() {
        val ids = LinuxCatalog.distributions.map { it.id }.toSet()
        assertTrue(ids.containsAll(setOf("ubuntu-arm64", "debian-arm64", "arch-arm64", "alpine-arm64")))
        assertTrue(LinuxCatalog.distributions.all { it.architecture == "arm64-v8a" })
    }

    @Test
    fun `componentes usam fontes HTTPS externas`() {
        val components = LinuxCatalog.components
        assertTrue(components.isNotEmpty())
        assertTrue(components.all { it.repositoryUrl.startsWith("https://") })
        assertTrue(LinuxCatalog.drivers.all { it.repositoryUrl.startsWith("https://") })
    }

    @Test
    fun `somente fontes diretas explicitamente conhecidas possuem download`() {
        val arch = LinuxCatalog.distributions.first { it.id == "arch-arm64" }
        assertEquals("https://archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz", arch.downloadUrl)
        assertTrue(LinuxCatalog.components.filter { it.id != "arch-arm64" }.all { it.downloadUrl == null })
    }
}
