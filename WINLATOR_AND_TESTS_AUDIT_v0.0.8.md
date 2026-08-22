# Auditoria de testes e catálogo híbrido — v0.0.8

## Escopo de reutilização

O LinkA VPN será usado exclusivamente como referência de **Crash Guard**, journal persistente e exportação de relatórios. A inspeção estática não localizou uma suíte de autochecks de runtime reutilizável; suas classes encontradas concentram-se em tela de crash e listagem/exportação de logs. Por isso, o LinuxBR receberá um painel próprio de testes executáveis, com resultados persistidos e exportáveis, sem copiar Activity, XML, overlay, tema, permissões ou fluxo de encerramento do LinkA.

| Fonte analisada | Padrão aproveitável | Exclusão deliberada |
|---|---|---|
| LinkA VPN | Registro defensivo antes do handler padrão, contagem de falhas, rotação e exportação de logs | `ErrorCrashActivity`, XMLs, overlays, service de VPN e `killProcess` |
| Winlator | Catálogo por componente/versão, separação entre drivers instaláveis e componentes sob demanda, escolha de driver por família de GPU | Layouts XML, controles Windows, Wine, containers Windows e qualquer binário sem licença/origem segregada |

## Padrão de catálogo identificado no Winlator

O repositório público do Winlator declara `installable_components` para Box64, DXVK, Turnip, VKD3D e WineD3D. O índice Turnip lista arquivos por versão, e a lógica de drivers separa identificadores Vulkan e OpenGL conforme família de GPU. O pacote de aplicativo inclui uma variante Turnip em assets. O LinuxBR adaptará apenas a ideia de **manifesto explícito**, com versão, tipo, ABI, fonte, licença, hash, estado instalado e política de atualização.

| Componente | Origem auditada | Versão candidata | Estado de distribuição LinuxBR |
|---|---|---:|---|
| PRoot | Binários portáteis vinculados ao projeto PRoot/Termux | por ABI | Já incluído no bootstrap com manifesto, hash e GPLv2 |
| Turnip equilibrado | Índice de componentes do Winlator | 25.0.0 | Candidato somente para Adreno 6xx; pacote contém `libvulkan_freedreno.so` e JSON ICD, mas não contém licença própria |
| Turnip atual | Asset do submódulo público `winlator-app` | 26.1.0 | Candidato somente para Adreno 6xx; precisa de atribuição Mesa e manifesto LinuxBR antes de inclusão |
| Turnip adicional | Releases oficiais de driver Android já catalogadas | variável | Sob demanda após resolução de release e confirmação de ativo ABI |
| Box64/Box86/FEX | Projetos oficiais já catalogados | variável | Sob demanda; instalação ou compilação e smoke test no rootfs |

> Os dois archives Turnip auditados contêm `usr/lib/libvulkan_freedreno.so` e um JSON ICD em `usr/share/vulkan/icd.d`. Eles não carregam um arquivo de licença no próprio archive. Antes de incluí-los em um APK LinuxBR, a próxima etapa adicionará a atribuição Mesa aplicável e verificará a compatibilidade de caminho no rootfs, em vez de afirmar compatibilidade universal.

## Resultado da fase de inventário

O painel LinuxBR de testes poderá verificar no aparelho: integridade de Crash Guard e log, abertura de asset, PRoot e seu smoke test, rootfs ativo, armazenamento compartilhado, perfil gráfico, Termux:X11 companion/socket, bridge de áudio, permissões de microfone, sessão/input e runtimes Box64/Box86/FEX. Cada item exibirá `aprovado`, `falhou`, `não configurado` ou `dependência externa`, com mensagem técnica e botão para salvar o relatório. A documentação upstream do Mesa descreve o Turnip como driver Vulkan 1.3 para Adreno 6xx; o catálogo LinuxBR, portanto, não o marcará como padrão universal para Mali, PowerVR ou modelos Adreno fora desse escopo.[3]

## Referências

[1] [Winlator — repositório público e componentes instaláveis](https://github.com/brunodev85/winlator)

[2] [Winlator App — submódulo público com asset Turnip](https://github.com/brunodev85/winlator-app)

[3] [Mesa — projeto upstream do driver Turnip](https://mesa3d.org/)

[4] [PRoot — projeto upstream e licença GPLv2](https://github.com/proot-me/proot)
