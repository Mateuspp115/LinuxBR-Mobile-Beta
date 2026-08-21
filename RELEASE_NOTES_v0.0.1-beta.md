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
| Desktop e gráficos | Operações persistentes para instalar XFCE, LXQt, Openbox e pacotes Mesa sob demanda. Os perfis OpenGL/Vulkan/Zink/VirGL só são considerados ativos após a sonda funcional correspondente. |
| Compatibilidade | Operações persistentes para compilar Box64, Box86 e FEX, com smoke test e estado por runtime. A presença do fluxo não equivale à confirmação de compatibilidade em cada rootfs ou aparelho. |
| Ponte Android ↔ Linux | Clipboard bidirecional por arquivo compartilhado, captura WAV do microfone após permissão, fila auditável de comandos e teste de input Android → Linux. |
| Continuidade | Backup `tar.gz`, restauração gerenciada, recuperação explícita de rollback e monitor local de CPU, RAM, sessão e FPS da interface. |

## Dependências e limites conhecidos

O Termux:X11 continua sendo uma dependência externa formada pelo aplicativo Android e pelo companion package do Termux. O LinuxBR detecta os dois pacotes e pode abrir o aplicativo Android, mas **não tenta executar `termux-x11` dentro do rootfs PRoot**. O usuário precisa iniciar o servidor no Termux e abrir o PRoot com tmp compartilhado; dentro do rootfs, o aplicativo valida apenas o socket já exposto e inicia clientes com `DISPLAY=:1`. Essa separação segue a orientação oficial para PRoot.[1]

Box64, Box86 e FEX são compilados no rootfs e o resultado depende do ABI, da distribuição, da capacidade de armazenamento e das ferramentas de compilação disponíveis no dispositivo. FEX requer Clang/LLVM/LLD, dependências adicionais e rootfs x86 configurado em hosts AArch64.[2] Box86 em rootfs ARM64 requer ambiente `armhf` multiarch, bibliotecas `armhf` e toolchain cruzada; no ARMv7, usa o fluxo ARM dedicado.[3] O aplicativo não os apresenta como ativos até que o smoke test de versão retorne êxito.

O monitor de FPS mede os frames da própria interface Android. Ele não estima FPS de uma aplicação gráfica que esteja sendo desenhada em outro aplicativo, como o Termux:X11.

## Validação executada

| Verificação | Resultado |
|---|---|
| Testes unitários Android | Aprovados nesta revisão, incluindo ambientes persistidos, orquestrador, workers, extração, rollback e diagnósticos locais. |
| `assembleDebug` | Aprovado nesta revisão. |
| `assembleRelease -x lintVitalRelease` | Aprovado nesta revisão. |
| Integração PRoot | Coberta por stubs controlados e smoke test de sessão. Validação com PRoot real em dispositivo continua necessária. |
| Assinatura do APK | APK final validado com esquemas v2 e v3. |

> O APK foi assinado com a chave de teste **LinuxBR Mobile Test**. Essa chave não deve ser utilizada como chave de produção.

O SHA-256 do APK final é `a0f8c44e4e8869134ad36573f43054ce57b13cc4454ad35c8fb31736540d0da2`; os logs de build e assinatura acompanham os assets desta release.

## Referências

[1] [Termux:X11 README — uso com PRoot](https://github.com/termux/termux-x11/blob/master/README.md)

[2] [FEX-Emu Wiki — configuração e dependências](https://wiki.fex-emu.com/index.php/Development:Setting_up_FEX)

[3] [Box86 — instruções de compilação e armhf multiarch](https://github.com/ptitSeb/box86/blob/master/docs/COMPILE.md)
