# LinuxBR Mobile v0.0.1-beta

Esta beta entrega um APK Android leve. **PRoot, rootfs Linux, drivers, desktops e runtimes de compatibilidade não são incorporados ao APK**. Esses componentes são selecionados, baixados ou compilados sob demanda no armazenamento privado do aplicativo.

## Recursos implementados

| Área | Implementação nesta beta |
|---|---|
| Inicialização e diagnóstico | Onboarding obrigatório; diagnóstico local e determinístico de ABI, CPU, RAM, GPU, OpenGL, Vulkan, armazenamento e root. |
| Downloads e PRoot | Downloads HTTPS com validação de redirecionamentos; obtenção de PRoot por ABI, validação ELF, `--version` e persistência de estado. |
| Distribuições | Catálogo e instalação sob demanda de Ubuntu, Debian, Arch e Alpine ARM64; importação de rootfs por arquivo/URL. |
| Rootfs | Extração segura de `tar`, `tar.gz`, `tar.xz` e `zip`; proteção contra path traversal; preservação validada de symlinks; instalação atômica com SHA-256, metadata, rollback e recuperação. |
| Sessões Linux | Terminal multi-sessão com PRoot real, `HOME`, `PATH`, `LANG`, bind mount para armazenamento app-específico e smoke test de shell. |
| Desktop e gráficos | Instalação de XFCE, LXQt, Openbox e pacotes Mesa sob demanda; bootstrap e validação de Termux:X11 externo; perfis OpenGL/Vulkan/Zink/VirGL com sonda funcional de renderer. |
| Compatibilidade | Instalação por compilação sob demanda de Box64, Box86 e FEX conforme ABI; smoke test automático e estado persistido por runtime. |
| Ponte Android ↔ Linux | Clipboard bidirecional por arquivo compartilhado, captura WAV do microfone após permissão, fila auditável de comandos e teste de input Android → Linux. |
| Continuidade | Backup `tar.gz`, restauração gerenciada, recuperação explícita de rollback e monitor local de CPU, RAM, sessão e FPS da interface. |

## Dependências e limites conhecidos

O Termux:X11 continua sendo uma dependência externa: o aplicativo detecta e abre o pacote Android, executa bootstrap no rootfs e só declara o display válido após verificar socket e sessão. A instalação do companion package e o servidor X11 exigem que o ambiente Termux:X11 esteja disponível no dispositivo.

Box64, Box86 e FEX são compilados no rootfs e o resultado depende do ABI, da distribuição, da capacidade de armazenamento e das ferramentas de compilação disponíveis no dispositivo. O aplicativo não os apresenta como ativos até que o smoke test `--version` retorne êxito.

O monitor de FPS mede os frames da própria interface Android. Ele não estima FPS de uma aplicação gráfica que esteja sendo desenhada em outro aplicativo, como o Termux:X11.

## Validação executada

| Verificação | Resultado |
|---|---|
| Testes unitários Android | Aprovados, incluindo extração, symlinks, backup/restauração, rollback, bridge de comandos e diagnósticos locais. |
| `assembleDebug` | Aprovado. |
| `assembleRelease -x lintVitalRelease` | Aprovado. |
| Integração PRoot | Aprovada com PRoot x86_64 temporário, sessão criada por `TerminalSessionManager` e ponte Android → Linux. |
| Assinatura do APK | Validada nos esquemas v2 e v3. |

> O APK foi assinado com a chave de teste **LinuxBR Mobile Test**. Essa chave não deve ser utilizada como chave de produção.

O SHA-256 do APK e os logs de build e assinatura acompanham os assets da release.
