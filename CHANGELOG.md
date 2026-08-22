# Changelog — LinuxBR Mobile

Este documento registra as mudanças relevantes publicadas no **LinuxBR Mobile**. O aplicativo não incorpora PRoot, rootfs, drivers, desktops ou runtimes pesados no APK; tais componentes são adquiridos sob demanda a partir de fontes externas verificáveis.

| Versão | Situação | Destaque |
|---|---|---|
| [0.1.3](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.1.3) | Em preparação | Auditoria Cartógrafo, estado de bootstrap confiável e smoke test PRoot diagnosticável |
| [0.0.11](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.11) | Release oficial | Bloqueio de fallback PRoot noexec, logo com alfa real e diagnóstico de bootstrap exportável |
| [0.0.10](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.10) | Release oficial | PRoot executável em biblioteca nativa e logo Coil transparente |
| [0.0.9](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.9) | Release oficial | Correção de abertura Android 15 e Alpine ARM64 padrão incluído |
| [0.0.8](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.8) | Release oficial | Painel de testes no aparelho e drivers Turnip híbridos por ABI/GPU |
| [0.0.7](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.7) | Release oficial | Recuperação de falhas, logs persistentes e bootstrap híbrido com PRoot empacotado |
| 0.0.6 | Em preparação | Sistema visual, estados de produto e layouts expansíveis |
| [0.0.5](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.5) | Release oficial | Auditoria de segurança, estabilidade e conformidade Android |
| [0.0.4](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.4) | Release oficial | Bootstrap obrigatório, splash e modo imersivo |
| [0.0.3](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.3) | Release oficial | Hub em paisagem, catálogo e instalação inicial |
| [0.0.2](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.2) | Release oficial | Logo otimizada e artefatos assinados |
| [0.0.1-beta](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases/tag/v0.0.1-beta) | Pré-release | Fundação funcional do runtime Linux sob demanda |

## [0.1.3] — 22 de agosto de 2026

### Corrigido

- A auditoria Cartógrafo confirmou que o bootstrap podia publicar `READY` mesmo com uma saúde incompleta. A v0.1.3 agora transforma essa condição em falha persistida e mantém o hub bloqueado.
- O worker de instalação passou a capturar exceções não tratadas, salvar `RuntimeOperationState.FAILED` e registrar o stack trace no journal exportável.
- O smoke test de PRoot nativo passou a registrar caminho, ABI, diretório nativo, permissões, tamanho, término, código de saída, saída limitada e exceção, eliminando o diagnóstico genérico em uma nova falha física.

### Verificado localmente

- A cadeia `tela → WorkManager → orquestrador → bundle → PRoot → rootfs → estado → tela` foi auditada em `CARTOGRAFO_BOOTSTRAP_AUDIT_v0.1.3.md`.
- A execução real do ELF continua dependente do reteste físico Android 15; essa versão não declara sucesso sem o relatório do aparelho.

## [0.0.11] — 22 de agosto de 2026

### Corrigido

- Corrigido o PNG da logo que continha um padrão quadriculado branco e cinza incorporado na própria imagem; o recurso agora possui canal alfa real fora do mascote e o Coil preserva essa transparência sobre o splash escuro.
- O bootstrap da ABI principal agora bloqueia explicitamente qualquer fallback para `filesDir`. Caso a biblioteca nativa não seja encontrada, ele falha com diagnóstico exportável em vez de tentar executar `filesDir/linuxbr/runtime/proot` e receber `error=13`.
- O empacotamento JNI passou a usar a modalidade legada para assegurar a extração de `liblinuxbr_proot.so` no diretório nativo executável do aplicativo.

### Adicionado

- A abertura passa a permanecer visível por três segundos enquanto pré-carrega dados não críticos.
- Falhas recuperáveis do bootstrap registram ABI, etapa, operação, origem e caminho do PRoot no journal persistente. A tela de instalação em build debug exibe uma ação explícita para salvar o relatório; a exportação inclui o último estado do bootstrap e o runtime selecionado.

### Verificado localmente

- Novo teste unitário cobre o bloqueio de fallback em `filesDir` para a ABI principal.
- A confirmação da execução do PRoot nativo em Android 15 continua dependente de reteste físico após a instalação desta versão.

## [0.0.10] — 22 de agosto de 2026

### Corrigido

- Corrigido o bootstrap que extraía PRoot para `filesDir`, local que o Android 15 do aparelho reportou como não executável (`error=13, Permission denied`). O PRoot incluído agora é entregue em `nativeLibraryDir` como biblioteca nativa por ABI e é verificado pelo mesmo SHA-256 confiável antes do smoke test.
- Corrigido o carregamento visual da marca: splash, cabeçalho e menu usam PNG transparente com `FIT_CENTER`, tamanho exato e escala `FIT` do Coil. O fundo próprio da logo foi removido para não destoar das superfícies do aplicativo.

### Verificado

- O APK contém `liblinuxbr_proot.so` nas ABIs ARM64, ARMv7, x86 e x86_64. O binário ARM64 empacotado confere com o hash confiável de PRoot.
- A tabela de recursos do APK contém `drawable/linuxbr_mobile_logo_transparent`.

## [0.0.9] — 22 de agosto de 2026

### Corrigido

- Corrigida a chamada de modo imersivo durante `onCreate` que poderia acessar o `WindowInsetsController` antes da janela estar pronta no Android 15.
- Corrigido o encerramento da `MainActivity` quando a falha inicial acontecia antes de `TerminalSessionManager` ser inicializado.

### Adicionado

- Incluído o minirootfs oficial **Alpine Linux 3.24.1 aarch64** como ambiente Linux ARM padrão da primeira execução, validado pelo SHA-256 oficial antes da extração atômica.
- O bootstrap agora prepara PRoot e o Alpine ARM64 incluídos, ativa o ambiente persistido e somente deixa drivers, outros runtimes e distribuições alternativas como escolhas sob demanda.

### Verificado

- APK release contém `linuxbr_bootstrap.zip`, `linuxbr_drivers.zip`, o rootfs Alpine compactado e o arquivo de checksum correspondente.
- APK release assinado e verificado nos esquemas v2 e v3; testes e lint foram concluídos antes da publicação.

## [0.0.7] — 22 de agosto de 2026

### Corrigido

- A abertura ganhou uma camada de recuperação: a aplicação inicializa um journal de crash antes de qualquer manager, a `MainActivity` protege a inicialização e uma tela LinuxBR em paisagem permite salvar o relatório ou tentar novamente.
- A renderização da logo passou a usar `FIT_CENTER`, padding interno, fallback para o próprio PNG e `allowHardware(false)` no Coil; a moldura deixou de substituir o bitmap da logo durante o carregamento.
- O ambiente do PRoot agora recebe `PROOT_TMP_DIR=/tmp`, requisito informado pelo projeto de binários portáteis e ausente da sessão anterior.

### Adicionado

- Journal de crash redundante em `SharedPreferences` e arquivo privado, com preservação de mensagem, stack trace limitado, thread, horário, versão e contador consecutivo.
- Journal de diagnóstico com rotação, limite de tamanho e ação real para salvar um relatório no destino escolhido pelo usuário.
- Pacote `linuxbr_bootstrap.zip` auditável, contendo somente PRoot oficial para ARM64, ARMv7, x86_64 e x86, hashes conhecidos, manifesto e licença GPLv2.
- Preparação híbrida persistente: o worker descompacta e valida o PRoot incluso antes de acionar download de rootfs e componentes complementares.
- As escolhas de XFCE, LXQt, Openbox, Box64, Box86 e FEX passaram a agendar os respectivos workers reais em vez de somente alterar preferências.
- Documento de auditoria de abertura e matriz de evidências por capacidade.

### Segurança e escopo

- O padrão do LinkA VPN foi adaptado apenas para persistência defensiva de crash e logs. Activities, layouts XML, overlay, permissões e encerramento manual de processo do LinkA não foram copiados.
- O ZIP recebido do LinkA VPN não continha PRoot, rootfs, Box64, Box86, FEX, drivers ou assets de runtime reutilizáveis. Rootfs, drivers e runtimes de terceiros permanecem sob demanda até haver origem, ABI, licença e hash verificáveis.
- FEX, X11, GPU, áudio e input conservam suas limitações declaradas; Steam e edição de vídeo acelerada continuam não implementados. Consulte `CAPABILITY_EVIDENCE_v0.0.7.md`.

## 0.0.6 — Em preparação

### Alterado

- A interface passou a usar tokens centralizados para superfícies, texto, ações, estados, espaçamento, raios e alvos de toque, reduzindo valores visuais duplicados.
- O menu lateral substituiu o caractere decorativo de menu e a navegação textual por iconografia vetorial própria e rótulos acessíveis.
- Hub, instalador, catálogo de versões e áreas sem dados receberam componentes reutilizáveis para status, skeleton, estado vazio, diagnóstico e recuperação.
- A tela de Configurações agora reserva superfícies claramente identificadas para backup/restauração, perfil de desempenho e diagnóstico avançado, sem declarar essas funções como prontas antes de existirem fluxos associados.

### Adicionado

- Contrato puro de estado visual para o bootstrap, mapeando saúde real do runtime e operação persistida em estados pronto, em progresso, bloqueado e falha recuperável.
- Documento de arquitetura de interface com IA, componentes, estados, acessibilidade e critérios de evolução.
- Testes unitários para o mapeamento de estados de preparação e o catálogo de superfícies futuras.

### A validar antes da publicação

- Build, lint, testes Android e validação de assinatura do APK v0.0.6.

## [0.0.5] — 21 de agosto de 2026

### Corrigido

- A declaração `screenOrientation` foi movida para o elemento `activity` do manifest, eliminando a estrutura inválida que poderia interromper o processamento de recursos Android.
- A captura de áudio em `AndroidLinuxBridge.recordWav()` passou a verificar explicitamente a permissão `RECORD_AUDIO` e a liberar `AudioRecord` em bloco `finally`.
- O acesso ao hub não confia mais apenas no indicador persistido de bootstrap: PRoot, rootfs e o perfil gráfico são revalidados sempre que o hub é aberto.
- O ícone recebeu fallback bitmap para resolução de recursos e o ícone adaptativo passou a declarar a camada monocromática.

### Alterado

- As referências Android depreciadas foram migradas para APIs suportadas: ABI por `Build.SUPPORTED_ABIS`, seletor de documentos por `registerForActivityResult(OpenDocument)` e controle moderno de barras do sistema.
- Foram adicionadas regras de backup e extração de dados para Android 12 ou superior, preservando a separação de arquivos de runtime do backup comum.
- Recursos e permissões sem consumidores foram removidos; os recursos de cor foram reduzidos aos tokens efetivamente utilizados.
- A configuração Gradle passou a suprimir apenas os avisos de compatibilidade necessários para manter SDK 35 e Android Gradle Plugin 8.5.2, sem atualização incompatível de dependências AndroidX.

### Validado

- A suíte unitária contém **49 testes aprovados** e ganhou regressão para o bloqueio de bootstrap persistido.
- A análise lint terminou com **0 erros e 0 avisos**.
- O APK release foi recompilado, assinado e verificado com esquemas de assinatura APK **v2 e v3**.
- A release inclui APK release, APK debug, código-fonte, relatório de auditoria, logs e checksums SHA-256.

## [0.0.4] — 21 de agosto de 2026

### Adicionado

- Splash adaptativa com logo centralizada via Coil, estrelas azuis e carregamento antecipado de dados não críticos.
- Fluxo obrigatório de bootstrap para baixar e preparar PRoot, rootfs e perfil gráfico padrão antes de liberar o hub.
- Indicação de nome, tamanho, percentual e estado dos downloads quando a origem fornece o tamanho do arquivo.

### Alterado

- A atividade principal passou a operar em paisagem imersiva, ocultando barras do sistema durante o uso.
- O ícone adaptativo recebeu margem segura para evitar o corte visual do símbolo na máscara de launcher.

### Validado

- Foram concluídos 48 testes unitários e as builds debug/release assinadas foram publicadas com fontes, ativos e checksums.

## [0.0.3] — 21 de agosto de 2026

### Adicionado

- Interface anterior substituída por hub em paisagem com menu lateral deslizável e áreas de Aplicativos, Linux, Configurações e instalação do sistema.
- Catálogo de drivers e runtimes com versões separadas, resolução por GitHub Releases e aquisição sob demanda.
- Tela de preparação inicial do sistema com progresso persistente para PRoot e perfil Linux essencial.
- Filtro de aplicativos por compatibilidade das configurações do ambiente ativo.

### Corrigido

- O enquadramento da logo foi ajustado para exibir o desenho por inteiro no cabeçalho e no ícone adaptativo.

### Validado

- Foram aprovados 48 testes unitários, e os APKs debug e release assinados foram entregues como release oficial com fonte, ativos e checksums.

## [0.0.2] — 21 de agosto de 2026

### Alterado

- A logo fornecida foi otimizada para PNG de 1080 × 1080, mantendo transparência e aplicação visual com Coil.
- A versão do aplicativo foi atualizada para `versionCode 2` e `versionName 0.0.2`.

### Validado

- Foram aprovados 46 testes unitários e gerados APKs debug e release com assinatura validada nos esquemas v2 e v3.
- A publicação foi convertida de pré-release para release oficial e recebeu código-fonte, ativos, logs e checksums.

## [0.0.1-beta] — 21 de agosto de 2026

### Adicionado

- Base do aplicativo Android nativo para preparar ambientes Linux ARM64 em Android sem embutir componentes pesados no APK.
- Diagnóstico local de ABI, CPU, RAM, GPU, OpenGL ES e Vulkan, sem recursos de IA ou LLM.
- Catálogo externo de distribuições, resolução de GitHub Releases, download HTTPS seguro e importação de rootfs por arquivo ou URL.
- Instalação e validação de PRoot por ABI, extração de rootfs `tar`, `tar.gz`, `tar.xz` e `zip` com proteção contra path traversal, além de rejeição explícita de formatos não suportados.
- Sessões PRoot com `HOME`, `PATH`, armazenamento compartilhado e testes de saúde de shell.
- Estado persistido de ambiente, orquestrador de instalação, workers de manutenção, backup/restauração/rollback e diagnósticos locais de compatibilidade.
- Integração verificável com Termux:X11 e documentação dos pré-requisitos e limites de Box64, Box86 e FEX.

### Segurança

- O download de PRoot passou a exigir checksum SHA-256 e a validar redirecionamentos HTTPS.
- A seleção de binário bloqueia fallback de ABI inseguro e a extração de rootfs trata caminhos maliciosos.

### Validado

- O pipeline inicial foi testado com builds debug/release, testes unitários, assinatura de APK e publicação de artefatos com checksums.

---

Para baixar uma versão, consulte a página de [releases do LinuxBR Mobile](https://github.com/Mateuspp115/LinuxBR-Mobile-Beta/releases).
