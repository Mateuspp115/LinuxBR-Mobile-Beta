# Arquitetura de Interface — LinuxBR Mobile v0.0.6

## Objetivo do produto

O LinuxBR Mobile é um controlador de ambiente Linux sob demanda no Android. A interface deve deixar evidente o estado do runtime, orientar a instalação inicial e dar acesso direto a aplicações, ambientes Linux e configurações, sem apresentar capacidades ainda não implementadas como se estivessem prontas.

## Arquitetura de informação

| Área | Função principal | Ação prioritária | Estado que governa a tela |
|---|---|---|---|
| Bootstrap | Preparar PRoot, rootfs, armazenamento e perfil gráfico | Retomar ou repetir instalação necessária | `RuntimeHealth`, estado persistido da operação e perfil gráfico |
| Hub | Mostrar acesso disponível no ambiente ativo | Abrir Terminal ou instalar aplicativo compatível | Saúde do runtime e compatibilidade do perfil |
| Linux | Gerenciar distribuição, rootfs ativo, terminal e importação | Abrir terminal ou preparar ambiente | Rootfs ativo e ABI detectada |
| Configurações | Definir perfil de gráficos, desktop e compatibilidade | Salvar perfil ou consultar componentes sob demanda | Diagnóstico local e catálogo de componentes |

## Sistema visual

A v0.0.6 centraliza uma linguagem visual de produto com tokens para superfícies, texto, estados, espaçamento, raios, elevação e tamanhos de toque. A paleta mantém o fundo grafite, superfícies azul-ardósia e acento índigo existente na identidade. Os componentes recorrentes passam a ser: barra de produto, item de navegação, cartão de superfície, cartão de estado, rótulo de seção, chip de estado, botão primário/secundário e placeholder de carregamento.

## Estados obrigatórios

| Situação | Apresentação | Recuperação |
|---|---|---|
| Bootstrap bloqueado | Cartão de progresso com etapas e diagnóstico | Acionar o worker necessário e atualizar progresso |
| Operação em andamento | Etapa, barra de progresso ou estado indeterminado | Atualização persistida sem liberar o hub antecipadamente |
| Falha recuperável | Mensagem objetiva e ação de nova tentativa | Reenfileirar a operação correspondente |
| Catálogo carregando | Skeleton que preserva a estrutura dos cartões | Substituir pelo catálogo após resposta |
| Catálogo vazio/incompatível | Mensagem de causa e próximo passo | Ajustar perfil ou retornar às configurações |
| Ambiente pronto | Estado positivo com acesso a ações reais | Abrir hub, terminal ou gerenciar ambiente |

## Expansões planejadas sem promessas falsas

As superfícies de Configurações e Hub reservam áreas para monitoramento do runtime, perfis de desempenho, operações de backup/restauração, diagnósticos e componentes opcionais. Enquanto não houver backend e fluxo real associados, elas aparecem somente como áreas informativas ou ações desabilitadas, identificadas como disponibilidade futura.

## Acessibilidade e interação

Todos os controles receberão rótulos acessíveis, tamanho de toque consistente, contraste alto e foco nativo. A navegação lateral terá ícones vetoriais em vez de caracteres decorativos. O modo paisagem imersivo é mantido, com feedback visual de seleção, progresso e bloqueio. Animações continuam restritas a transições de opacidade e deslocamento; nenhuma animação é necessária para comunicar conteúdo estático.

## Critério de aceite

A ação relevante deve estar clara em cada estado do produto. O hub deve continuar bloqueado sem runtime saudável. Os textos, estados e ações devem derivar de dados reais existentes. As novas superfícies devem ser reutilizáveis e testáveis por contratos puros, sem depender de um dispositivo Android para validar a lógica de estado.
