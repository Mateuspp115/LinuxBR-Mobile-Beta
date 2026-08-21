# Checklist de Progresso — LinuxBR Mobile (Auditoria de Runtime)

## 1. Nível 1 & 2: Interface, Catálogo e Configuração UI (Concluído)
- [x] Tela de boas-vindas com aviso obrigatório de escopo e limitações.
- [x] Diagnóstico local de hardware (ABI, CPU, RAM, GPU, Vulkan, OpenGL renderer).
- [x] Catálogo de distribuições e fontes externas (Ubuntu, Debian, Arch, Alpine).
- [x] Gerenciador de downloads HTTPS com cache, progresso, redirecionamento HTTPS validado e GitHub Release Resolver.
- [x] Importação manual de rootfs por arquivo local e URL externa com inspeção por extensão e assinatura do arquivo.
- [x] Seleção e instalação sob demanda de arquiteturas (ARM64, Box64, FEX, Box86), backends gráficos (Vulkan, OpenGL, Zink, VirGL) e desktops (XFCE, LXQt, Openbox), com validações de runtime antes de reportar sucesso.
- [x] Terminal multi-sessão com smoke test determinístico — **PRoot e rootfs instalados pelo app são usados quando disponíveis; caminhos internos `HOME`/`PATH` são configurados no ambiente PRoot**.

## 2. Nível 3: Runtime Real, Extração e Instalação (Implementado com dependências externas)
- [x] Extração real de rootfs (tar.gz, tar.xz, tar e zip) em background com progresso, limite de tamanho e proteção contra path traversal.
- [x] RootFS Manager com instalação atômica no armazenamento interno, SHA-256, remoção e recuperação de rollback.
- [x] Obtenção, validação ELF e teste de saúde do executável PRoot para ABIs ARM64, ARM32, x86_64 e x86.
- [x] Boot PRoot para rootfs ARM64 instalado, com `HOME`, `PATH`, DNS básico e teste de saúde do shell.
- [x] Ponte de filesystem Android ↔ Linux por bind mount PRoot para armazenamento app-específico.
- [x] Integração verificável com Termux:X11 externo, instalação de XFCE/LXQt/Openbox no rootfs e validação de socket/desktop no display `:0`.
- [x] Fluxos de instalação e smoke test de Box64/FEX em ARM64 e Box86 em ARM32, compilados sob demanda no rootfs.
- [x] Clipboard bidirecional, entrada Android → Linux por fila de comandos e captura WAV do microfone mediante permissão.
- [x] Backup `tar.gz`, restauração gerenciada, recovery de rollback e monitor local de CPU/RAM/sessão/FPS da interface.

## 3. Qualidade, Testes e Publicação
- [x] Testes unitários para download HTTPS, seleção de release por ABI, RootfsValidator, extração ZIP segura, path traversal, assinatura de arquivo, ambiente PRoot, symlinks, backup/restauração, rollback e ponte de input.
- [x] Compilação `assembleDebug`, `testDebugUnitTest`, `assembleRelease` e assinatura APK v2/v3 verificada.
- [ ] Atualizar a tag beta oficial no repositório GitHub com o código-fonte corrigido, APK release assinado, assets e release notes revisados.
