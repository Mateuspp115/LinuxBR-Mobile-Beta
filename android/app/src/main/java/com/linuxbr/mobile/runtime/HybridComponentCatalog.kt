package com.linuxbr.mobile.runtime

import android.content.Context

enum class ComponentDelivery { BUNDLED, ON_DEMAND, EXTERNAL }
enum class ComponentUpdatePolicy { MANUAL, CHECK_RELEASES, REINSTALL_BUNDLE }
enum class ComponentInstallState { AVAILABLE, INSTALLED, INVALID, EXTERNAL_DEPENDENCY }

data class HybridComponentDefinition(
    val id: String,
    val title: String,
    val version: String,
    val delivery: ComponentDelivery,
    val sourceUrl: String,
    val license: String,
    val licenseUrl: String,
    val sha256: String? = null,
    val supportedAbis: Set<String>,
    val gpuFamilies: Set<String> = emptySet(),
    val updatePolicy: ComponentUpdatePolicy,
)

data class PersistedComponentState(
    val componentId: String,
    val environmentId: String,
    val version: String,
    val state: ComponentInstallState,
    val updatedAt: Long,
)

object HybridComponentCatalog {
    val definitions = listOf(
        HybridComponentDefinition("proot", "PRoot essencial", "por ABI", ComponentDelivery.BUNDLED, "https://github.com/skirsten/proot-portable-android-binaries", "GPL-2.0-only", "https://github.com/proot-me/proot/blob/master/COPYING", null, setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64"), updatePolicy = ComponentUpdatePolicy.REINSTALL_BUNDLE),
        HybridComponentDefinition("alpine-arm64", "Alpine Linux padrão", BundledDefaultRootfsManager.VERSION, ComponentDelivery.BUNDLED, "https://dl-cdn.alpinelinux.org/alpine/v3.24/releases/aarch64/alpine-minirootfs-3.24.1-aarch64.tar.gz", "Pacotes sob licenças próprias; veja linuxbr_default_alpine_arm64.NOTICE.md incluído", "https://alpinelinux.org/downloads/", BundledDefaultRootfsManager.EXPECTED_SHA256, setOf("arm64-v8a"), updatePolicy = ComponentUpdatePolicy.REINSTALL_BUNDLE),
        HybridComponentDefinition("turnip-balanced", "Turnip equilibrado", "25.0.0", ComponentDelivery.BUNDLED, "https://github.com/brunodev85/winlator", "LGPL-2.1 de distribuição; Mesa por arquivo", "https://docs.mesa3d.org/license.html", "4a57d0fe980b3685a0e36326de8bf9d30de86075fa4e934213b8b8cfde8f492e", setOf("arm64-v8a"), setOf("Adreno"), ComponentUpdatePolicy.REINSTALL_BUNDLE),
        HybridComponentDefinition("turnip-current", "Turnip atual", "26.1.0", ComponentDelivery.BUNDLED, "https://github.com/brunodev85/winlator-app", "LGPL-2.1 de distribuição; Mesa por arquivo", "https://docs.mesa3d.org/license.html", "9b4a10975456197e403c2b6a8a9781a8fd42ccf5048262a8cdea6538bb68d288", setOf("arm64-v8a"), setOf("Adreno"), ComponentUpdatePolicy.REINSTALL_BUNDLE),
        HybridComponentDefinition("box64", "Box64", "por release", ComponentDelivery.ON_DEMAND, "https://github.com/ptitSeb/box64", "MIT", "https://github.com/ptitSeb/box64/blob/main/LICENSE", null, setOf("arm64-v8a"), updatePolicy = ComponentUpdatePolicy.CHECK_RELEASES),
        HybridComponentDefinition("box86", "Box86", "por release", ComponentDelivery.ON_DEMAND, "https://github.com/ptitSeb/box86", "MIT", "https://github.com/ptitSeb/box86/blob/main/LICENSE", null, setOf("arm64-v8a", "armeabi-v7a"), updatePolicy = ComponentUpdatePolicy.CHECK_RELEASES),
        HybridComponentDefinition("fex", "FEX", "por release", ComponentDelivery.ON_DEMAND, "https://github.com/FEX-Emu/FEX", "MIT", "https://github.com/FEX-Emu/FEX/blob/main/LICENSE", null, setOf("arm64-v8a"), updatePolicy = ComponentUpdatePolicy.CHECK_RELEASES),
        HybridComponentDefinition("termux-x11", "Termux:X11", "nightly", ComponentDelivery.EXTERNAL, "https://github.com/termux/termux-x11/releases/tag/nightly", "GPL-3.0-or-later", "https://github.com/termux/termux-x11/blob/master/LICENSE", null, setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64"), updatePolicy = ComponentUpdatePolicy.CHECK_RELEASES),
    )

    fun find(id: String): HybridComponentDefinition? = definitions.firstOrNull { it.id == id }
}

class HybridComponentStateStore(context: Context) {
    private val preferences = context.getSharedPreferences("linuxbr_hybrid_components", Context.MODE_PRIVATE)

    fun markInstalled(componentId: String, environmentId: String, version: String) {
        preferences.edit()
            .putString("$componentId.$environmentId.state", ComponentInstallState.INSTALLED.name)
            .putString("$componentId.$environmentId.version", version)
            .putLong("$componentId.$environmentId.updatedAt", System.currentTimeMillis())
            .apply()
    }

    fun markInvalid(componentId: String, environmentId: String, version: String) {
        preferences.edit()
            .putString("$componentId.$environmentId.state", ComponentInstallState.INVALID.name)
            .putString("$componentId.$environmentId.version", version)
            .putLong("$componentId.$environmentId.updatedAt", System.currentTimeMillis())
            .apply()
    }

    fun state(componentId: String, environmentId: String): PersistedComponentState? {
        val rawState = preferences.getString("$componentId.$environmentId.state", null) ?: return null
        return runCatching {
            PersistedComponentState(componentId, environmentId, preferences.getString("$componentId.$environmentId.version", "") ?: "", ComponentInstallState.valueOf(rawState), preferences.getLong("$componentId.$environmentId.updatedAt", 0L))
        }.getOrNull()
    }

    fun status(definition: HybridComponentDefinition, environmentId: String?): ComponentInstallState = when {
        definition.delivery == ComponentDelivery.EXTERNAL -> ComponentInstallState.EXTERNAL_DEPENDENCY
        environmentId == null -> ComponentInstallState.AVAILABLE
        else -> state(definition.id, environmentId)?.state ?: ComponentInstallState.AVAILABLE
    }
}
