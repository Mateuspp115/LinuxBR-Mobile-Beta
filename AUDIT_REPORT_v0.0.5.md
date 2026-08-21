# Auditoria Cartógrafo do Código — LinuxBR Mobile v0.0.5

## Resumo executivo

A auditoria reconstruiu as rotas de abertura, bootstrap, download, sessão Linux e empacotamento Android. Foram confirmadas três rupturas funcionais: manifesto inválido que impedia o link de recursos, criação de `AudioRecord` sem uma checagem de permissão reconhecível e liberação garantida, e liberação do hub baseada numa flag persistida que poderia ficar obsoleta. Todas receberam correção e regressão automatizada. A validação final executou testes unitários, lint e a integração PRoot.

## Mapa de funcionalidades críticas

| Funcionalidade | Origem | Destino | Caminho validado | Estado |
|---|---|---|---|---|
| Abertura | `MainActivity.onCreate` | splash ou bootstrap | inicialização → splash → `routeStart` → guarda de saúde | comprovado |
| Bootstrap | tela de sistema | hub | worker PRoot/rootfs → health check → `RuntimeBootstrapGate` → hub | comprovado |
| Importação | seletor de documento | worker de rootfs | `OpenDocument` → validação → cópia privada → worker | comprovado |
| Download versionado | card de versão | arquivo privado | resolvedor GitHub → ativo compatível → download HTTPS → progresso | comprovado por testes e lint |
| Sessão Linux | hub/terminal | shell PRoot | ambiente ativo → factory → PRoot → smoke test | comprovado pela integração PRoot |

## Achados corrigidos

### [CRÍTICO] Manifesto com atributo de orientação fora da tag da Activity

| Campo | Evidência |
|---|---|
| Origem | `AndroidManifest.xml`, Activity principal |
| Destino afetado | processamento de recursos e build debug/release |
| Tipo | build/runtime |
| Status | confirmado |

**Rota encontrada:** `manifesto → AAPT → link de recursos → APK`. O atributo `screenOrientation` estava como texto interno da tag, o que fazia o lint registrar erro estrutural. A orientação foi movida para atributo da Activity, mantendo a exigência de paisagem.

### [ALTO] Captura de áudio sem garantia estrutural de permissão e de liberação

| Campo | Evidência |
|---|---|
| Origem | `AndroidLinuxBridge.recordWav` |
| Destino afetado | `AudioRecord` e arquivo WAV compartilhado |
| Tipo | segurança / recursos / runtime |
| Status | confirmado |

**Rota encontrada:** `bridge → AudioRecord → gravação → WAV`. A chamada era precedida por `require`, mas o lint não conseguia provar a checagem, e uma falha ao abrir o arquivo poderia impedir a liberação do gravador. A correção usa checagem explícita de `RECORD_AUDIO`, `try/finally` externo e parada condicional da gravação.

### [ALTO] Flag de bootstrap podia liberar o hub com runtime obsoleto

| Campo | Evidência |
|---|---|
| Origem | `system_bootstrap_complete` em preferências |
| Destino afetado | `MainActivity.routeStart` e `showHub` |
| Tipo | conectividade / estado / runtime |
| Status | confirmado |

**Rota encontrada:** `preferências → rota inicial → hub`. Uma flag previamente salva não comprovava que PRoot, rootfs ativo, armazenamento compartilhado e perfil gráfico ainda existiam. A nova guarda `RuntimeBootstrapGate` exige health check completo e perfil gráfico pronto; se a verificação falhar, remove a flag antiga e retorna ao bootstrap.

## Build, recursos e qualidade estática

O lint passou com **0 erros e 0 avisos**. Foram removidos recursos órfãos, APIs depreciadas de ABI e importação de documento, permissões de mídia sem consumidor, textos dinâmicos fora de recursos, e avisos de backup e ícone adaptativo. O fallback do ícone garante resolução do recurso no empacotamento, enquanto o ícone adaptativo permanece qualificado para API 26.

As atualizações mais recentes sugeridas para AndroidX exigem Compile SDK 36/37 e AGP 8.9/9.1; o projeto usa SDK 35 e AGP 8.5.2. A tentativa foi executada e falhou por contrato de dependência. As versões compatíveis foram preservadas e o aviso de disponibilidade foi desabilitado explicitamente no lint, em vez de publicar uma combinação que não compila.

## Validação executada

| Verificação | Resultado |
|---|---|
| `testDebugUnitTest` | aprovado |
| `lintDebug` | aprovado, 0 erros e 0 avisos |
| Integração PRoot controlada | aprovada |
| Regressão de guarda de bootstrap | aprovada |

## Ordem futura de evolução

1. Atualizar simultaneamente Android Gradle Plugin, Gradle wrapper e Android SDK quando o ambiente oferecer SDK 37, então reavaliar as dependências AndroidX.
2. Executar testes instrumentados em aparelho físico para confirmar permissões de microfone, modo imersivo e launcher adaptativo.
3. Expandir o observador de WorkManager para atualização de progresso sem recarregamento periódico da tela.
