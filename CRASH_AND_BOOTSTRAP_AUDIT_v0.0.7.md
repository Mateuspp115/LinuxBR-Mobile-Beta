# Auditoria de abertura, Crash Guard e bootstrap híbrido — v0.0.7

## Resumo executivo

O LinuxBR não tinha um nó de `Application` nem um capturador persistente de falhas. A rota de abertura era `Android launcher → MainActivity.onCreate() → diagnóstico/local managers → splash → bootstrap`, de modo que uma exceção durante a inicialização encerraria o processo sem relatório local. O código do LinkA VPN contém um mecanismo de persistência redundante de crash e log; sua estratégia de abrir uma Activity diretamente dentro do `UncaughtExceptionHandler` e matar o processo manualmente não será copiada, pois pode competir com o tratamento padrão do Android.

| Rota auditada | Estado | Evidência |
|---|---|---|
| Launcher → `MainActivity` em paisagem | COMPROVADA | `AndroidManifest.xml` declara `MainActivity`, `MAIN/LAUNCHER` e `screenOrientation="landscape"` |
| `MainActivity` → splash → bootstrap | COMPROVADA | `MainActivity.onCreate()` configura managers e chama `showSplash()`; `routeStart()` encaminha para o instalador ou hub |
| Crash não tratado → registro persistente | QUEBRADA | Não existia `Application`, handler, arquivo de crash ou journal de logs no LinuxBR |
| Inicialização parcial → tela de recuperação | QUEBRADA | A inicialização de `MainActivity` não tinha fallback que preservasse a abertura do app |
| Pacote híbrido → extração segura | PARCIAL | `RootfsArchiveExtractor` já aplica limite, valida destinos e bloqueia path traversal, mas só recebe `File` e não existia manifesto de assets |
| PRoot/rootfs/Box/FEX empacotados no LinkA | NÃO LOCALIZADA | A inspeção estática do ZIP do LinkA não encontrou `assets`, `jniLibs`, `res/raw`, rootfs, PRoot, Box64, Box86 ou FEX reutilizáveis |

## Padrão adaptado do LinkA VPN

O padrão aproveitado é a persistência local antes de qualquer ação de recuperação: metadados básicos de uma falha são gravados em `SharedPreferences` e em arquivo privado, e o journal de logs tem limite e rotação. A adaptação LinuxBR manterá o handler padrão do Android como destino final, evitando suprimir relatório do sistema ou executar fluxos de UI dentro da thread que falhou.

> O LinkA VPN instala um handler global, salva o crash antes de qualquer tentativa de UI e guarda logs em arquivo. A adaptação LinuxBR preservará apenas a gravação defensiva e a exportação, sem reutilizar suas Activities, layouts XML, overlay ou encerramento manual de processo.

## Caminho híbrido aprovado

O APK conterá somente um pacote próprio e auditável de configuração essencial: manifesto, perfil LinuxBR, inicialização de diretórios e scripts sem binários externos. A extração usará as mesmas regras seguras já utilizadas para rootfs. PRoot, rootfs e runtimes de terceiros continuarão sendo obtidos de fontes oficiais verificadas até que cada binário tenha origem, licença, ABI e hash distribuível confirmados. Isso evita embutir executáveis desconhecidos ou de origem não comprovada no APK.

## Correções planejadas

1. Adicionar `LinuxbrApplication`, journal persistente de crash e logger com exportação para Downloads.
2. Tornar a inicialização de `MainActivity` recuperável, com tela em paisagem que permite salvar logs e retomar preparação.
3. Criar `BundledBootstrapManager`, manifesto de pacote e worker de preparação persistente; ele extrairá recursos próprios do APK de forma atômica e acionará downloads somente para componentes ausentes.
4. Ajustar a renderização Coil da logo para apresentar conteúdo integral, sem usar moldura como substituto do bitmap real.

## Limitação de validação

Não há emulador Android disponível no ambiente. A abertura em aparelho físico, a forma final da logo, o comportamento do handler global e a extração do pacote asset precisarão de validação após a build instalada.
