# LinuxBR Mobile v0.1.3

## Escopo da correção

Esta versão resulta da auditoria **Cartógrafo do Código** solicitada após a persistência da falha de bootstrap. A auditoria percorreu a rota `MainActivity → WorkManager → InstallationOrchestrator → BundledBootstrapManager → ProotRuntimeManager → rootfs → RuntimeOperationStateStore → MainActivity` e separou caminhos comprovados de caminhos físicos ainda pendentes.

| Problema auditado | Correção em v0.1.3 |
|---|---|
| Bootstrap podia sinalizar pronto sem saúde completa | O orquestrador agora falha de forma persistida se PRoot, rootfs, ambiente ativo ou armazenamento compartilhado não estiverem prontos. |
| Exceção fora de um retorno normal do orquestrador | O worker envolve o fluxo com captura de `Throwable`, grava `FAILED` e inclui stack trace no journal de diagnóstico. |
| Falha genérica do smoke test | O diagnóstico persistido agora contém ABI, `nativeLibraryDir`, caminho selecionado, executabilidade, tamanho, hash, código de saída, saída limitada e exceção. |

## Como retestar

1. Instale o **APK release** v0.1.3 sobre a versão release anterior. Não instale o APK debug se a intenção for testar o aplicativo principal.
2. Abra o app e aguarde a preparação.
3. Se falhar, escolha **Salvar diagnóstico de instalação**.
4. Envie o arquivo `.txt` exportado. Ele deverá conter entradas `RuntimeWorker`, `RuntimeBootstrap` e `ProotRuntime`, permitindo identificar se o arquivo nativo foi encontrado, se o Android o executou e qual foi a saída real.

## Limite honesto

Testes unitários, lint e inspeção do pacote comprovam a cadeia estática e a presença do binário. Eles não substituem a execução do ELF no moto g35 Android 15; o resultado físico continua pendente até o diagnóstico exportado.
