# LinuxBR Mobile v0.0.7

## Estabilidade de abertura

Esta release adiciona um mecanismo de recuperação adaptado dos princípios seguros observados no LinkA VPN. O LinuxBR agora registra exceções não tratadas em armazenamento privado antes de delegar o encerramento ao Android. Na próxima abertura, uma tela própria em paisagem oferece salvamento do relatório ou continuidade controlada.

| Entrega | Implementação verificada |
|---|---|
| Journal de crash | `SharedPreferences` sincronizado e arquivo privado atômico, com stack trace limitado, thread, horário, versão e contador |
| Logs | Journal local com rotação e ação de exportar relatório no destino escolhido pelo usuário |
| Recuperação | Fallback para exceções da inicialização de `MainActivity` sem reutilizar XML, Activity, overlay ou permissões do LinkA VPN |
| Logo | Coil usa `FIT_CENTER`, padding interno, fallback para o próprio PNG e renderização sem bitmap de hardware |

## Bootstrap híbrido

O APK contém `linuxbr_bootstrap.zip`, com PRoot oficial para ARM64, ARMv7, x86_64 e x86. Antes de habilitar o binário, o app extrai somente entradas permitidas, verifica limite de tamanho, caminho, manifesto, SHA-256, cabeçalho ELF e smoke test. A licença GPLv2 do PRoot acompanha o bundle.

> Rootfs, drivers, desktops, Box64, Box86 e FEX não foram copiados de origem desconhecida. Rootfs e componentes opcionais continuam sob demanda, com workers persistentes, fontes específicas e verificação existente.

## Capacidades reais nesta versão

| Capacidade | Situação |
|---|---|
| PRoot | Incluído no bootstrap e validado por ABI |
| Rootfs | Instalação automática sob demanda após preparar o PRoot |
| Desktop | XFCE, LXQt e Openbox agora são agendados pelos workers ao salvar o perfil |
| Box64 e Box86 | Workers reais de compilação e smoke test sob demanda |
| FEX | Worker e diagnóstico; permanece parcial sem rootfs x86 externo |
| X11, GPU, áudio e input | Mantêm os limites documentados no relatório de capacidades |
| Steam e edição de vídeo acelerada | Não implementados nesta release |

## Validações

| Verificação | Resultado |
|---|---|
| Testes unitários | 52 testes aprovados |
| Lint debug | Sem erros ou avisos |
| Build | APK debug e release gerados com sucesso |
| Assinatura | APK release verificado nos esquemas v2 e v3 |
| Bundle | Confirmado dentro do APK com quatro binários PRoot, manifesto e licença |

Não havia emulador Android disponível neste ambiente. A abertura, a proporção final da logo, a exportação de logs e o bootstrap em dispositivo físico devem ser verificados após a instalação. Consulte `CRASH_AND_BOOTSTRAP_AUDIT_v0.0.7.md` e `CAPABILITY_EVIDENCE_v0.0.7.md` para a trilha de evidências completa.
