# Checklist de Progresso — LinuxBR Mobile (Auditoria de Runtime)

## 1. Nível 1 & 2: Interface, Catálogo e Configuração UI (Concluído)
- [x] Tela de boas-vindas com aviso obrigatório de escopo e limitações.
- [x] Diagnóstico local de hardware (ABI, CPU, RAM, GPU, Vulkan, OpenGL renderer).
- [x] Catálogo de distribuições e fontes externas (Ubuntu, Debian, Arch, Alpine).
- [x] Gerenciador de downloads HTTPS com cache, progresso, redirecionamento HTTPS validado e GitHub Release Resolver.
- [x] Importação manual de rootfs por arquivo local e URL HTTPS, com inspeção de formato e indícios de arquitetura antes da extração.
- [~] Seleção e enfileiramento sob demanda de Box64, FEX, Box86, backends gráficos e desktops. A compatibilidade depende do rootfs, das ferramentas de build e do smoke test; não há garantia de funcionamento em todo aparelho.
- [x] Terminal multi-sessão com smoke test determinístico — **PRoot e rootfs instalados pelo app são usados quando disponíveis; caminhos internos `HOME`/`PATH` são configurados no ambiente PRoot**.

## 2. Nível 3: Runtime Real, Extração e Instalação (Implementado com dependências externas)
- [x] Extração real de rootfs (tar.gz, tar.xz, tar e zip) em background com progresso, limite de tamanho e proteção contra path traversal.
- [x] RootFS Manager com instalação atômica no armazenamento interno, SHA-256, remoção e recuperação de rollback.
- [x] Obtenção, validação ELF e teste de saúde do executável PRoot para ABIs ARM64, ARM32, x86_64 e x86.
- [x] Boot PRoot para rootfs ARM64 instalado, com `HOME`, `PATH`, DNS básico e teste de saúde do shell.
- [x] Ponte de filesystem Android ↔ Linux por bind mount PRoot para armazenamento app-específico.
- [~] Integração com Termux:X11 externo: detecção do app Android e do companion Termux; o rootfs valida apenas um socket X11 já compartilhado no display `:1`. O servidor não é iniciado dentro do PRoot e requer preparação manual no Termux.
- [~] Fluxos de compilação e smoke test sob demanda de Box64/FEX em ARM64 e Box86 em ARMv7 ou ARM64 com `armhf` multiarch. A execução real depende do ambiente Linux e das dependências disponíveis.
- [x] Clipboard bidirecional, entrada Android → Linux por fila de comandos e captura WAV do microfone mediante permissão.
- [x] Backup `tar.gz`, restauração gerenciada, recovery de rollback e monitor local de CPU/RAM/sessão/FPS da interface.

## 3. Qualidade, Testes e Publicação
- [x] Testes unitários para download HTTPS, seleção de release por ABI, RootfsValidator, extração ZIP segura, path traversal, assinatura de arquivo, ambiente PRoot, symlinks, backup/restauração, rollback e ponte de input.
- [ ] Reexecutar `assembleDebug`, `testDebugUnitTest`, `assembleRelease` e validação de assinatura v2/v3 após esta revisão de confiabilidade.
- [ ] Atualizar a tag beta oficial no repositório GitHub com o código-fonte corrigido, APK release assinado, assets e release notes revisados.
