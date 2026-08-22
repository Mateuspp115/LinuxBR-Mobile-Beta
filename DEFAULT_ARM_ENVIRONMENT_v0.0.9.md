# Ambiente Linux ARM padrão — v0.0.9

## Decisão

O ambiente padrão da primeira execução será **Alpine Linux 3.24.1 aarch64 minirootfs**, distribuído como rootfs compacto e extraído localmente junto ao PRoot. A fonte oficial descreve o minirootfs como um sistema de arquivos mínimo para containers e chroots; o índice oficial publica o artefato aarch64, SHA-256 e assinatura GPG.[1] [2]

| Componente | Inclusão na primeira execução | Justificativa |
|---|---|---|
| PRoot por ABI | Sim | Já possui manifesto, hash e validação de smoke test no LinuxBR |
| Alpine 3.24.1 aarch64 minirootfs | Sim, somente ARM64 | Rootfs oficial compacto de cerca de 4 MB, apropriado para PRoot/chroot |
| Turnip 25.0.0 e 26.1.0 | Sim, mas aplicado somente por escolha em Adreno 6xx | Drivers opcionais por perfil de GPU e hash por arquivo |
| Box64, Box86 e FEX | Não | Continuam opcionais e sob demanda; exigem runtime e pré-requisitos próprios |
| Termux:X11 | Não | Companion externo, não iniciado dentro do rootfs |
| Distros Debian, Ubuntu, Arch e outras | Não | Disponíveis no catálogo sob demanda, preservando escolha do usuário |

## Integridade e licença

O build baixa o arquivo apenas do CDN oficial Alpine, compara o SHA-256 publicado pelo próprio projeto e copia o arquivo de checksum para o bundle. O pacote final preservará os avisos de licença encontrados no rootfs e uma nota de origem. A implementação não afirmará suporte universal: o rootfs padrão é ARM64; ABI diferente segue o fluxo de aquisição compatível já existente.

> Alpine é escolhido como ambiente padrão **compacto**, não como substituto universal das demais distribuições. O usuário continua podendo instalar uma distribuição diferente pelo catálogo.

## Referências

[1] [Alpine Linux — downloads oficiais e minirootfs](https://alpinelinux.org/downloads/)

[2] [Alpine 3.24 aarch64 — índice oficial de releases](https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/)
