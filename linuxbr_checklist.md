# Checklist de Progresso — LinuxBR Mobile (Auditoria de Runtime)

## 1. Nível 1 & 2: Interface, Catálogo e Configuração UI (Concluído)
- [x] Tela de boas-vindas com aviso obrigatório de escopo e limitações.
- [x] Diagnóstico local de hardware (ABI, CPU, RAM, GPU, Vulkan, OpenGL renderer).
- [x] Catálogo de distribuições e fontes externas (Ubuntu, Debian, Arch, Alpine).
- [x] Gerenciador de downloads HTTPS com cache, progresso, redirecionamento HTTPS validado e GitHub Release Resolver.
- [x] Importação manual de rootfs por arquivo local e URL externa com inspeção por extensão e assinatura do arquivo.
- [x] Painéis de seleção de arquiteturas (ARM64, Box64, FEX, Box86), backends gráficos (Vulkan, OpenGL, Zink, VirGL) e ambientes de desktop (XFCE, LXQt, Openbox) — **PARCIAL (somente UI/configuração)**.
- [x] Terminal multi-sessão com smoke test determinístico — **PRoot e rootfs instalados pelo app são usados quando disponíveis; caminhos internos `HOME`/`PATH` são configurados no ambiente PRoot**.

## 2. Nível 3: Runtime Real, Extração e Instalação (Em Andamento)
- [x] Extração real de rootfs (tar.gz, tar.xz, tar e zip) em background com progresso, limite de tamanho e proteção contra path traversal.
- [x] RootFS Manager com instalação atômica no armazenamento interno, SHA-256, remoção e recuperação de rollback.
- [x] Obtenção, validação ELF e teste de saúde do executável PRoot para ABIs ARM64, ARM32, x86_64 e x86.
- [x] Boot PRoot para rootfs ARM64 instalado, com `HOME`, `PATH`, DNS básico e teste de saúde do shell.
- [ ] Ponte de filesystem Android ↔ Linux com armazenamento compartilhado explicitamente montado.
- [ ] Integração com Termux:X11 e inicialização real de XFCE / LXQt / Openbox.
- [ ] Camadas de tradução Box64 / FEX / Box86 operacionais.
- [ ] Gerenciamento de áudio, input e clipboard.

## 3. Qualidade, Testes e Publicação (Próximos Passos)
- [x] Testes unitários para download HTTPS, seleção de release por ABI, RootfsValidator, extração ZIP segura, path traversal, assinatura de arquivo e ambiente PRoot.
- [x] Compilação `assembleDebug`, `testDebugUnitTest`, `assembleRelease` e assinatura APK v2/v3 verificada.
- [ ] Criar tag beta oficial no repositório GitHub contendo o código-fonte corrigido, o APK release assinado e os assets/release notes.
