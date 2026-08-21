# Fontes Externas Verificadas

O LinuxBR Mobile não incorpora PRoot, rootfs, drivers, desktops ou tradutores de arquitetura no APK. As URLs abaixo foram verificadas durante o desenvolvimento e são usadas como referências ou fontes sob demanda.

| Componente | Fonte | Uso no aplicativo |
|---|---|---|
| Ubuntu Base ARM64 | [Canonical — Ubuntu Base 24.04](https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-arm64.tar.gz) | Rootfs ARM64 sob demanda. |
| Debian ARM64 | [termux/proot-distro v4.26.0](https://github.com/termux/proot-distro/releases/download/v4.26.0/debian-trixie-aarch64-pd-v4.26.0.tar.xz) | Rootfs Debian compatível com PRoot. |
| Arch Linux ARM64 | [Arch Linux ARM](https://archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz) | Rootfs ARM64 sob demanda. |
| Alpine ARM64 | [Alpine Linux 3.20](https://dl-cdn.alpinelinux.org/alpine/v3.20/releases/aarch64/alpine-minirootfs-3.20.7-aarch64.tar.gz) | Minirrootfs ARM64 sob demanda. |
| PRoot | [skirsten/proot-portable-android-binaries](https://github.com/skirsten/proot-portable-android-binaries) | Binário PRoot compatível com ABI, obtido e validado no dispositivo. |
| Termux:X11 | [termux/termux-x11](https://github.com/termux/termux-x11) | O servidor X11 exige o aplicativo Android e o pacote companion; o app detecta, abre e valida a sessão quando o ambiente estiver instalado. |
| Box64 | [ptitSeb/box64](https://github.com/ptitSeb/box64) | Fonte compilada sob demanda no rootfs ARM64. |
| Box86 | [ptitSeb/box86](https://github.com/ptitSeb/box86) | Fonte compilada sob demanda no rootfs ARM32 compatível. |
| FEX | [FEX-Emu/FEX](https://github.com/FEX-Emu/FEX) | Fonte compilada sob demanda no rootfs ARM64. |

As fontes podem alterar versão, disponibilidade ou requisitos. O aplicativo revalida downloads HTTPS, compatibilidade de ABI e smoke tests antes de considerar um runtime instalado.
