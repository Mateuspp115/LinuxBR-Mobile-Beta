# Checklist de Progresso — LinuxBR Mobile (Auditoria de Runtime)

## 1. Nível 1 & 2: Interface, Catálogo e Configuração UI (Concluído)
- [x] Tela de boas-vindas com aviso obrigatório de escopo e limitações.
- [x] Diagnóstico local de hardware (ABI, CPU, RAM, GPU, Vulkan, OpenGL renderer).
- [x] Catálogo de distribuições e fontes externas (Ubuntu, Debian, Arch, Alpine).
- [x] Gerenciador de downloads HTTPS com cache, progresso e GitHub Release Resolver.
- [x] Importação manual de rootfs por arquivo local e URL externa com inspeção básica.
- [x] Painéis de seleção de arquiteturas (ARM64, Box64, FEX, Box86), backends gráficos (Vulkan, OpenGL, Zink, VirGL) e ambientes de desktop (XFCE, LXQt, Openbox) — **PARCIAL (somente UI/configuração)**.
- [x] Terminal multi-sessão com smoke test determinístico — **PARCIAL (funciona se PRoot e rootfs já existirem no cache do app)**.

## 2. Nível 3: Runtime Real, Extração e Instalação (Em Andamento)
- [ ] Extração real de rootfs (tar.gz, tar, zip) em background com progresso.
- [ ] RootFS Manager e instalação automatizada no armazenamento interno.
- [ ] Obtenção e configuração automática do executável PRoot compatível com ARM64.
- [ ] Boot ARM64 real e ponte de filesystem Android ↔ Linux.
- [ ] Integração com Termux:X11 e inicialização real de XFCE / LXQt / Openbox.
- [ ] Camadas de tradução Box64 / FEX / Box86 operacionais.
- [ ] Gerenciamento de áudio, input e clipboard.

## 3. Qualidade, Testes e Publicação (Próximos Passos)
- [x] Testes unitários para download HTTPS, seleção de release por ABI e RootfsValidator.
- [x] Compilação `assembleDebug`, `testDebugUnitTest`, `assembleRelease` e assinatura APK v2/v3 verificada.
- [ ] Criar tag beta oficial no repositório GitHub contendo o código-fonte corrigido, o APK release assinado e os assets/release notes.
