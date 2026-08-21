package com.linuxbr.mobile.data

data class RemoteComponent(
    val id: String,
    val title: String,
    val description: String,
    val repositoryUrl: String,
    val downloadUrl: String? = null,
    val architectures: Set<String> = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"),
    val required: Boolean = false,
)

data class LinuxDistribution(
    val id: String,
    val name: String,
    val version: String,
    val architecture: String,
    val sizeLabel: String,
    val repositoryUrl: String,
    val downloadUrl: String? = null,
    val compatibility: String,
    val warning: String,
)

data class GraphicsDriver(
    val id: String,
    val name: String,
    val gpuFamilies: Set<String>,
    val description: String,
    val repositoryUrl: String,
)

object LinuxCatalog {
    val components = listOf(
        RemoteComponent(
            id = "termux",
            title = "Termux runtime",
            description = "Terminal e ferramentas base para Android. O APK não empacota o Termux.",
            repositoryUrl = "https://github.com/termux/termux-app",
            required = true,
        ),
        RemoteComponent(
            id = "termux-x11",
            title = "Termux:X11",
            description = "Servidor gráfico opcional para sessões Linux com interface desktop.",
            repositoryUrl = "https://github.com/termux/termux-x11",
        ),
        RemoteComponent(
            id = "proot-runtime",
            title = "PRoot Runtime",
            description = "Executável PRoot Android baixado, validado como ELF da ABI do aparelho e testado antes de iniciar um rootfs.",
            repositoryUrl = "https://github.com/skirsten/proot-portable-android-binaries",
            required = true,
        ),
        RemoteComponent(
            id = "box64",
            title = "Box64",
            description = "Camada opcional para executar binários Linux x86_64 quando não houver alternativa ARM64.",
            repositoryUrl = "https://github.com/ptitSeb/box64",
            architectures = setOf("arm64-v8a"),
        ),
        RemoteComponent(
            id = "box86",
            title = "Box86",
            description = "Camada opcional para binários Linux x86 de 32 bits.",
            repositoryUrl = "https://github.com/ptitSeb/box86",
            architectures = setOf("arm64-v8a", "armeabi-v7a"),
        ),
        RemoteComponent(
            id = "fex",
            title = "FEX",
            description = "Tradutor opcional para aplicações x86 e x86_64 em ARM64.",
            repositoryUrl = "https://github.com/FEX-Emu/FEX",
            architectures = setOf("arm64-v8a"),
        ),
    )

    val distributions = listOf(
        LinuxDistribution(
            id = "ubuntu-arm64",
            name = "Ubuntu ARM64",
            version = "AArch64",
            architecture = "arm64-v8a",
            sizeLabel = "Ubuntu Base 24.04",
            repositoryUrl = "https://ubuntu.com/download/raspberry-pi",
            downloadUrl = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-arm64.tar.gz",
            compatibility = "Boa opção inicial para ARM64; verifique o rootfs escolhido antes de instalar.",
            warning = "O rootfs Ubuntu Base é baixado sob demanda da Canonical; nenhum arquivo Linux é incluído no APK.",
        ),
        LinuxDistribution(
            id = "debian-arm64",
            name = "Debian ARM64",
            version = "Stable / AArch64",
            architecture = "arm64-v8a",
            sizeLabel = "Debian Trixie ARM64",
            repositoryUrl = "https://www.debian.org/ports/arm64/",
            downloadUrl = "https://github.com/termux/proot-distro/releases/download/v4.26.0/debian-trixie-aarch64-pd-v4.26.0.tar.xz",
            compatibility = "Base estável e ampla disponibilidade de pacotes ARM64.",
            warning = "Rootfs Debian compatível com PRoot, obtido sob demanda da release pública do proot-distro.",
        ),
        LinuxDistribution(
            id = "arch-arm64",
            name = "Arch Linux ARM64",
            version = "AArch64",
            architecture = "arm64-v8a",
            sizeLabel = "Fonte externa",
            repositoryUrl = "https://archlinuxarm.org/about/downloads",
            downloadUrl = "https://archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz",
            compatibility = "Rolling release; exige mais atenção às atualizações e compatibilidade.",
            warning = "Use somente o tarball oficial compatível com AArch64 e valide a integridade.",
        ),
        LinuxDistribution(
            id = "alpine-arm64",
            name = "Alpine ARM64",
            version = "aarch64",
            architecture = "arm64-v8a",
            sizeLabel = "Alpine 3.20 ARM64",
            repositoryUrl = "https://alpinelinux.org/downloads/",
            downloadUrl = "https://dl-cdn.alpinelinux.org/alpine/v3.20/releases/aarch64/alpine-minirootfs-3.20.7-aarch64.tar.gz",
            compatibility = "Leve e adequada para ambientes com pouco armazenamento.",
            warning = "Rootfs Alpine minirootfs baixado sob demanda do espelho oficial HTTPS.",
        ),
    )

    val drivers = listOf(
        GraphicsDriver(
            id = "mesa",
            name = "Mesa / OpenGL / Vulkan",
            gpuFamilies = setOf("Adreno", "Mali", "PowerVR", "Outros"),
            description = "Projeto principal de drivers gráficos open source; o backend concreto depende da GPU.",
            repositoryUrl = "https://gitlab.freedesktop.org/mesa/mesa",
        ),
        GraphicsDriver(
            id = "turnip",
            name = "Turnip / Freedreno",
            gpuFamilies = setOf("Adreno"),
            description = "Driver Vulkan open source para famílias Adreno compatíveis.",
            repositoryUrl = "https://gitlab.freedesktop.org/mesa/mesa/-/tree/main/src/freedreno/vulkan",
        ),
        GraphicsDriver(
            id = "zink",
            name = "Zink",
            gpuFamilies = setOf("Adreno", "Mali", "PowerVR", "Outros"),
            description = "Camada OpenGL sobre Vulkan; depende do suporte Vulkan disponível no aparelho.",
            repositoryUrl = "https://gitlab.freedesktop.org/mesa/mesa/-/tree/main/src/gallium/drivers/zink",
        ),
        GraphicsDriver(
            id = "virgl",
            name = "VirGL",
            gpuFamilies = setOf("Outros"),
            description = "Renderização virtualizada para ambientes compatíveis.",
            repositoryUrl = "https://gitlab.freedesktop.org/virgl/virglrenderer",
        ),
    )
}
