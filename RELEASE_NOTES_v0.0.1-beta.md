# LinuxBR Mobile v0.0.1-beta

Esta beta disponibiliza um APK Android leve. Nenhum PRoot, rootfs Linux, driver gráfico, desktop ou camada de compatibilidade é incluído no APK: componentes pesados são obtidos sob demanda de fontes externas.

## Implementado nesta beta

- Onboarding obrigatório com aviso de escopo; o aviso não pode ser ocultado na primeira execução.
- Diagnóstico local e determinístico de ABI, CPU, memória, GPU, OpenGL, Vulkan, armazenamento e estado de root.
- Download HTTPS com progresso, cache privado, validação de URL e redirecionamentos HTTPS.
- Download, validação do cabeçalho ELF, teste `--version` e persistência do PRoot compatível com a ABI do aparelho.
- Importação de rootfs por arquivo ou URL, com identificação por extensão e assinatura do arquivo.
- Extração segura de `tar`, `tar.gz`, `tar.xz` e `zip`, com proteção contra path traversal, limite de extração, progresso e tratamento de links simbólicos dentro do rootfs.
- Instalação atômica de rootfs com SHA-256, metadados, rollback/recovery e criação de `HOME=/home/linuxbr`.
- Instalação direta do rootfs Arch Linux ARM64 fornecido no catálogo; outras fontes podem ser importadas pelo usuário após a seleção da distribuição.
- Sessões de terminal usando o PRoot e o rootfs instalado, com `HOME`, `PATH`, `LANG` e smoke test de shell configurados dentro do ambiente PRoot.

## Ainda não implementado

- Montagem explícita de armazenamento compartilhado Android ↔ Linux.
- Instalação/controle real de Termux:X11, XFCE, LXQt, Openbox, drivers Mesa/Turnip/Zink/VirGL, Box64, Box86, FEX e Wine.
- Ponte de áudio, input e clipboard, backup/restore por interface e monitor de FPS/performance.
- Download automático com fonte fixa para Ubuntu, Debian e Alpine; a interface abre as fontes oficiais e aceita importação de rootfs compatível.

## Validação realizada

| Verificação | Resultado |
|---|---|
| `testDebugUnitTest` | Aprovado |
| `assembleDebug` | Aprovado |
| `assembleRelease -x lintVitalRelease` | Aprovado |
| Assinatura APK | Validada nos esquemas v2 e v3 |

O APK deste asset foi assinado com a chave de teste `LinuxBR Mobile Test`; ela **não deve ser usada como chave de produção**. O SHA-256 do APK acompanha os assets da release.
