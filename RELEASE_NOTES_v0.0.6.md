# LinuxBR Mobile v0.0.6

## Destaques

A v0.0.6 reorganiza a interface do aplicativo como um sistema de produto. A navegação, o bootstrap e os catálogos agora compartilham tokens visuais, componentes de estado e regras de apresentação que permitem evoluir funções futuras sem multiplicar layouts isolados.

| Área | Entrega |
|---|---|
| Sistema visual | Tokens centralizados para superfícies, tipografia de estado, ações, espaçamento, raios e alvos de toque |
| Navegação | Menu lateral com ícones vetoriais próprios, rótulos acessíveis e versão lida do `BuildConfig` |
| Bootstrap | Modelo puro que apresenta estados pronto, em progresso, bloqueado e falha recuperável a partir da saúde real do runtime e operação persistida |
| Catálogos | Skeletons ao consultar releases, estados vazios com causa e cartões de download com contexto de origem |
| Expansão | Superfícies preparadas para backup/restauração, perfil de desempenho e diagnóstico avançado, sem prometer que já são recursos ativos |

## Qualidade validada

> A versão foi compilada após a alteração de interface, com testes unitários, lint e geração de APKs debug/release concluídos.

| Verificação | Resultado |
|---|---|
| Testes unitários | 51 testes aprovados |
| Lint debug | Concluído sem erros ou avisos |
| APK release | Assinado e verificado nos esquemas APK v2 e v3 |
| Integridade | Checksums SHA-256 incluídos nos ativos |

## Limitações conhecidas

Não há emulador Android disponível neste ambiente; a inspeção em aparelho físico continua necessária para validar gestos, foco de navegação, barras imersivas e enquadramento final do ícone. As áreas de backup/restauração, desempenho e diagnóstico avançado são layouts de preparação claramente identificados, não funcionalidades simuladas.

Consulte o [CHANGELOG.md](CHANGELOG.md) para o histórico completo de versões e o [documento de arquitetura v0.0.6](UI_ARCHITECTURE_v0.0.6.md) para as decisões de interface.
