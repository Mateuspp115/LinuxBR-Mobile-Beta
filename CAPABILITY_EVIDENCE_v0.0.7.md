# Evidências de capacidades — LinuxBR Mobile v0.0.7

> Este documento separa fluxos implementados e verificáveis de dependências externas, companions e funções que continuam fora do escopo desta release. Nenhuma capacidade parcial é apresentada como concluída.

| Capacidade solicitada | Estado v0.0.7 | Evidência de código | Limite conhecido |
|---|---|---|---|
| Abertura recuperável e logs | Implementado | `LinuxbrApplication`, `AppCrashJournal`, `AppDiagnosticLog`, tela de recuperação e exportação via seletor do Android | A validação de crash real exige aparelho físico |
| PRoot | Implementado no modo híbrido | `linuxbr_bootstrap.zip` contém PRoot para ARM64, ARMv7, x86_64 e x86; `BundledBootstrapManager` valida caminho, manifesto, SHA-256, ELF e smoke test | A distribuição inclui PRoot GPLv2 com licença no pacote; atualização do binário requer novo hash e nova build |
| Rootfs | Sob demanda, automático após PRoot | `RuntimeInstallationWorker` e `InstallationOrchestrator.installDistribution` baixam, validam, extraem e ativam rootfs | Rootfs não é distribuído dentro do APK; depende de fonte HTTPS válida |
| Instalação automática base | Implementado | Tela de bootstrap em paisagem, worker persistente, progresso de cópia/descompactação do bundle, depois rootfs e perfil gráfico | Progresso do WorkManager ainda é lido por atualização periódica da tela |
| Runtime core/orquestrador e persistência | Implementado | `InstallationOrchestrator`, `RuntimeOperationStateStore`, workers e health gate | Não mantém processo Linux permanente em segundo plano após a Activity fechar |
| X11 ponta a ponta | Parcial e documentado | `TermuxX11Manager` valida companion, socket e ambiente do rootfs | O companion Termux:X11 continua uma instalação externa exigida |
| Desktop automático | Implementado sob demanda | Seleções XFCE/LXQt/Openbox agendam `RuntimeMaintenanceWorker.enqueueDesktop` e executam smoke via sessão | Requer rootfs ativo e repositório da distribuição acessível |
| GPU real | Parcial | Perfil gráfico instala ferramentas e valida comandos; catálogo oferece drivers por ABI/GPU | Não há benchmark ou validação em dispositivo nesta release |
| Box64 e Box86 | Implementados sob demanda | Seleções agendam worker de compatibilidade, compilam no rootfs e executam smoke test | Box86 em ARM64 exige armhf multiarch; duração depende de rede e device |
| FEX | Parcial e bloqueado por requisito | Worker e build script existem; diagnóstico marca FEX parcial sem rootfs x86 externo | Esta release não provisiona nem valida o rootfs x86 necessário |
| Áudio Linux | Parcial | `AndroidLinuxBridge.recordWav()` grava WAV com permissão e libera `AudioRecord` | Não há servidor de áudio Linux integrado |
| Input Linux | Parcial | Bridge de comandos usa fila vinculada ao rootfs | Não há camada completa de mouse/teclado virtual/X11 |
| Steam | Não implementado | Nenhum runtime/integração adicionada | Exige arquitetura, GPU e dependências que não podem ser declaradas compatíveis sem validação física |
| Edição de vídeo acelerada | Não implementado | Nenhum pipeline FFmpeg/GPU adicionado | Exige stack gráfico, codecs e benchmark em dispositivos alvo |

## Conformidade do pacote híbrido

O pacote `linuxbr_bootstrap.zip` possui apenas PRoot oficial por ABI, manifesto de hashes e a licença GPLv2 do PRoot. Nenhum rootfs, driver de GPU, Box64, Box86 ou FEX de procedência não comprovada foi copiado do ZIP do LinkA VPN; a inspeção estática não encontrou esses artefatos nele. O uso do LinkA ficou restrito ao padrão de persistência defensiva de crash e logs, reimplementado com identidade LinuxBR e sem layouts XML reutilizados.
