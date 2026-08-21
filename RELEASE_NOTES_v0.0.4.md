# LinuxBR Mobile v0.0.4

## Correções de abertura e navegação

Esta atualização corrige a experiência de início e os problemas reportados de logo, orientação e disponibilidade do menu. A abertura agora mostra uma **splash adaptativa** em fundo claro ou escuro, com brilho de estrelas azuis, logo centralizada carregada por Coil e uma transição curta enquanto dados locais não críticos são preparados.

| Área | Correção aplicada |
|---|---|
| Logo | Splash e views do aplicativo usam Coil com `CENTER_INSIDE`/`FIT_CENTER`, sem padding interno no cabeçalho. |
| Tela | A atividade solicita paisagem e usa modo imersivo; barras do sistema só podem reaparecer temporariamente por gesto, conforme regra do Android. |
| Instalação | O hub permanece bloqueado até PRoot, rootfs Linux e perfil gráfico padrão concluírem. |
| Progresso | A instalação exibe etapa, tamanho e percentual quando a fonte informa bytes totais; a tela atualiza o estado persistido a cada 2,5 segundos. |
| Menu | As áreas Linux e Configurações continuam inacessíveis antes do bootstrap; após a conclusão, suas ações usam estado persistido, workers e downloads reais. |

## Download de componentes

O catálogo de versões mostra o tamanho do ativo antes do início. Depois da confirmação, um painel apresenta bytes baixados, tamanho total e percentual. A versão concluída fica registrada no armazenamento de preferências do aplicativo para o componente correspondente.

> A ocultação de navegação é limitada pelo Android: o usuário pode revelar temporariamente as barras por gesto. O aplicativo volta a solicitar o modo imersivo quando recupera foco.
