# LinuxBR Mobile v0.0.9

## Correção do erro encontrado no Motorola moto g35 5G

Os relatórios exportados pelo aplicativo mostraram duas falhas distintas no Android 15: acesso ao controlador de barras antes de a janela possuir uma `DecorView` pronta e destruição da atividade após falha anterior à inicialização do gerenciador de terminal. O modo imersivo agora é aplicado somente quando a view está anexada à janela; o encerramento verifica a inicialização do terminal antes de liberar sessões.

| Falha reportada | Correção aplicada |
|---|---|
| `WindowInsetsController` nulo durante `onCreate` | A configuração de barras usa a `DecorView` anexada e a reentrada em foco da janela |
| `lateinit property terminalManager has not been initialized` durante `onDestroy` | A liberação de sessões ocorre somente quando o gerenciador foi inicializado |

## Ambiente Linux padrão incluído

O APK passou a conter o **Alpine Linux 3.24.1 aarch64 minirootfs**, escolhido como ambiente ARM padrão compacto. A página oficial do Alpine classifica o minirootfs como adequado a containers e chroots e publica o artefato aarch64 com SHA-256 e assinatura.[1] O LinuxBR compara o SHA-256 oficial antes de chamar a instalação atômica já usada para rootfs importados.

| Recurso da primeira execução | Estado |
|---|---|
| PRoot por ABI | Incluído e validado por hash/smoke test |
| Alpine 3.24.1 ARM64 | Incluído, SHA-256 verificado e ativado como ambiente padrão |
| Turnip 25.0.0 e 26.1.0 | Incluídos, porém aplicados somente por ação explícita em Adreno 6xx ARM64 |
| Box64, Box86, FEX, Termux:X11 e outras distros | Sob demanda ou dependência externa; não são simulados como instalados |

O APK release contém os três bundles essenciais e o rootfs compactado; a verificação de empacotamento confirmou o mesmo SHA-256 publicado pelo Alpine.

## Validação

| Item | Resultado |
|---|---|
| Testes unitários | 56 aprovados; 0 falhas e 0 erros, incluindo contrato do rootfs incluído |
| Lint debug | Sem erros ou avisos |
| APK release | Assinado e verificado em APK Signature Scheme v2 e v3 |
| Teste físico | Necessário no aparelho para confirmar a correção de ciclo de vida e a extração inicial |

Após instalar, mantenha o aplicativo aberto até a tela de preparação concluir. Em seguida, execute **Configurações → Executar testes no aparelho** e exporte o diagnóstico caso algum item não seja aprovado.

## Referências

[1] [Alpine Linux — downloads oficiais e minirootfs](https://alpinelinux.org/downloads/)
