# LinuxBR Mobile v0.0.3

## Interface reconstruída

| Área | Implementação nesta versão |
|---|---|
| Orientação | A `MainActivity` é executada em **modo paisagem**. |
| Logo | O cabeçalho usa `CENTER_INSIDE`, maior área de exibição e o ícone adaptativo recebeu recuo, preservando o desenho integral da logo. |
| Navegação | A interface anterior foi substituída por um hub com menu lateral deslizável: **Hub de aplicativos**, **Linux**, **Configurações** e **Instalar sistema**. |
| Aplicativos | O hub mostra apenas aplicativos Linux compatíveis com o ambiente ativo e com a configuração de desktop salva. A instalação é realizada pelo gerenciador de pacotes do rootfs. |

## Instalação e downloads

Na primeira execução, a tela **Instalar arquivos do sistema** agenda a obtenção e a validação do PRoot compatível com a ABI do aparelho, exibe o estado persistido da operação e oferece um perfil Linux essencial opcional. Rootfs, desktops, drivers e runtimes adicionais continuam sob demanda; nenhum desses binários é incluído no APK.

O menu Configurações oferece catálogos de versões para fontes selecionadas no GitHub Releases. O aplicativo filtra repositórios, releases e ativos pela ABI, GPU e marcadores de arquivo; ao escolher uma versão compatível, o arquivo é baixado por HTTPS para o armazenamento privado. Se uma fonte não publicar ativo compatível, o aplicativo informa o limite e não compila o componente localmente.

| Categoria | Fonte no hub |
|---|---|
| Aplicativos Linux | Repositórios configurados no rootfs ativo, como APT, APK ou Pacman. |
| Drivers Adreno / Turnip | Releases de AdrenoToolsDrivers e Mesa Turnip Android quando a GPU e ABI forem compatíveis. |
| Box64, Box86 e FEX | Releases oficiais quando houver ativo compatível; os pré-requisitos de rootfs permanecem obrigatórios. |

## Validação para publicação

| Verificação | Resultado esperado da v0.0.3 |
|---|---|
| Testes unitários Android | Incluem regressões para filtro do hub e seleção de ativo versionado. |
| Build debug e release | Gerados antes da publicação oficial. |
| Assinatura | APK release verificado com esquemas v2 e v3. |

> A compatibilidade final de drivers, Termux:X11, desktop, Box64, Box86 e FEX depende de hardware, Android, rootfs, ativos upstream e configurações escolhidas pelo usuário.
