package com.linuxbr.mobile.data

data class HubApplication(
    val id: String,
    val title: String,
    val subtitle: String,
    val packageName: String? = null,
    val requiresDesktop: Boolean = false,
    val requiresLinux: Boolean = true,
)

data class VersionedComponentSource(
    val id: String,
    val title: String,
    val description: String,
    val repositoryUrl: String,
    val supportedAbis: Set<String>,
    val gpuFamilies: Set<String> = emptySet(),
    val assetMarkers: Set<String> = emptySet(),
)

data class HubCompatibility(
    val linuxReady: Boolean,
    val desktopConfigured: Boolean,
    val abi: String,
    val gpuFamily: String,
) {
    fun supports(application: HubApplication): Boolean =
        (!application.requiresLinux || linuxReady) && (!application.requiresDesktop || desktopConfigured)

    fun supports(source: VersionedComponentSource): Boolean =
        source.supportedAbis.contains(abi) && (source.gpuFamilies.isEmpty() || source.gpuFamilies.contains(gpuFamily))
}

object HubCatalog {
    val applications = listOf(
        HubApplication("terminal", "Terminal Linux", "Abra uma sessão no ambiente Linux ativo.", requiresLinux = true),
        HubApplication("monitor", "Monitor do sistema", "Instale htop pelo repositório Linux configurado.", "htop"),
        HubApplication("arquivos", "Gerenciador de arquivos", "Instale Thunar no ambiente Linux.", "thunar", requiresDesktop = true),
        HubApplication("editor", "Editor de texto", "Instale Mousepad no ambiente Linux.", "mousepad", requiresDesktop = true),
        HubApplication("navegador", "Navegador Linux", "Instale Firefox ESR quando suportado pela distribuição.", "firefox-esr", requiresDesktop = true),
    )

    val versionedComponents = listOf(
        VersionedComponentSource(
            id = "turnip-k11mch1",
            title = "Turnip / AdrenoTools",
            description = "Drivers Turnip para aparelhos Adreno, disponibilizados como releases Android.",
            repositoryUrl = "https://github.com/K11MCH1/AdrenoToolsDrivers",
            supportedAbis = setOf("arm64-v8a"),
            gpuFamilies = setOf("Adreno"),
            assetMarkers = setOf("turnip", "adreno", ".zip"),
        ),
        VersionedComponentSource(
            id = "turnip-nihui",
            title = "Mesa Turnip Android",
            description = "Builds Android do Mesa Turnip para GPUs Adreno compatíveis.",
            repositoryUrl = "https://github.com/nihui/mesa-turnip-android-driver",
            supportedAbis = setOf("arm64-v8a"),
            gpuFamilies = setOf("Adreno"),
            assetMarkers = setOf("turnip", "mesa", ".zip"),
        ),
        VersionedComponentSource(
            id = "box64",
            title = "Box64",
            description = "Versões publicadas pelo projeto Box64, filtradas para ARM64.",
            repositoryUrl = "https://github.com/ptitSeb/box64",
            supportedAbis = setOf("arm64-v8a"),
            assetMarkers = setOf("box64", "aarch64", "arm64"),
        ),
        VersionedComponentSource(
            id = "box86",
            title = "Box86",
            description = "Versões publicadas pelo projeto Box86; exige rootfs com suporte armhf quando usado em ARM64.",
            repositoryUrl = "https://github.com/ptitSeb/box86",
            supportedAbis = setOf("arm64-v8a", "armeabi-v7a"),
            assetMarkers = setOf("box86", "armhf", "arm"),
        ),
        VersionedComponentSource(
            id = "fex",
            title = "FEX",
            description = "Releases do tradutor FEX. Só é aplicável a ambiente ARM64 preparado para x86 externo.",
            repositoryUrl = "https://github.com/FEX-Emu/FEX",
            supportedAbis = setOf("arm64-v8a"),
            assetMarkers = setOf("fex", "aarch64", "arm64"),
        ),
    )
}
