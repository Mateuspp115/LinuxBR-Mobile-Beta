# Fontes externas do LinuxBR Mobile

O aplicativo não empacota os binários abaixo. Os links são fontes externas abertas pelo usuário ou consultadas para localizar releases selecionados.

| Componente | Fonte oficial | Uso no app |
| --- | --- | --- |
| Termux | https://github.com/termux/termux-app | Repositório e releases do runtime Android |
| Termux:X11 | https://github.com/termux/termux-x11 | Servidor gráfico opcional |
| PRoot-Distro | https://github.com/termux/proot-distro | Gerenciamento rootless de containers |
| Box64 | https://github.com/ptitSeb/box64 | Camada opcional x86_64 em ARM64 |
| Box86 | https://github.com/ptitSeb/box86 | Camada opcional x86 de 32 bits |
| FEX | https://github.com/FEX-Emu/FEX | Camada opcional de tradução x86/x86_64 |
| Ubuntu ARM64 | https://ubuntu.com/download/raspberry-pi | Fonte externa para imagens e orientação ARM64 |
| Debian ARM64 | https://www.debian.org/ports/arm64/ | Fonte externa para port ARM64 |
| Arch Linux ARM | https://archlinuxarm.org/about/downloads | Fonte externa e tarball AArch64 selecionável |
| Alpine Linux | https://alpinelinux.org/downloads/ | Fonte externa para imagens aarch64 |
| Mesa | https://gitlab.freedesktop.org/mesa/mesa | OpenGL/Vulkan, Freedreno, Turnip e Zink |
| Turnip/Freedreno | https://gitlab.freedesktop.org/mesa/mesa/-/tree/main/src/freedreno/vulkan | Driver Vulkan para famílias Adreno compatíveis |
| Zink | https://gitlab.freedesktop.org/mesa/mesa/-/tree/main/src/gallium/drivers/zink | OpenGL sobre Vulkan |
| VirGL | https://gitlab.freedesktop.org/virgl/virglrenderer | Renderização virtualizada |

A resolução de releases usa o endpoint público `https://api.github.com/repos/{owner}/{repo}/releases/latest` somente para repositórios GitHub. Quando não há release compatível ou asset direto, o app abre a página oficial e não finge que a instalação foi concluída.
