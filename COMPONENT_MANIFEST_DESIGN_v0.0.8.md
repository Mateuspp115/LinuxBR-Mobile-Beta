# Manifesto de componentes híbridos — v0.0.8

## Princípios

Cada componente tem um identificador estável, tipo, ABI, família de GPU, origem, licença, hash opcional obrigatório quando empacotado e estado persistido. O catálogo não afirma compatibilidade por marca de aparelho: a seleção depende de ABI, família de GPU e regra específica do componente.

| Campo | Finalidade |
|---|---|
| `id` e `version` | Identificar uma instalação sem depender do nome do arquivo |
| `delivery` | Distinguir `BUNDLED`, `ON_DEMAND` e `SYSTEM` |
| `sourceUrl` | Rastrear origem oficial ou repositório público |
| `license` e `licenseUrl` | Exibir atribuição e permitir auditoria antes da distribuição |
| `sha256` | Verificar artefato empacotado ou download quando disponível |
| `supportedAbis` e `gpuFamilies` | Bloquear seleção incompatível antes do download |
| `archiveFormat` e `installPrefix` | Direcionar o extrator seguro ao rootfs ativo |
| `state` | Distinguir disponível, incluído, instalado, inválido e falho |

## Política de drivers padrão

O perfil padrão universal é **OpenGL do sistema**. Turnip só é apresentado como candidato quando o diagnóstico local indicar GPU Adreno e ABI ARM64; a documentação do Mesa define Turnip como driver Vulkan para Adreno 6xx.[1] A versão equilibrada e a atual serão declaradas no catálogo, mas só serão marcadas como `BUNDLED` após o pacote incluir atribuição completa e uma verificação do archive no build. Até então, a interface as apresenta como versões disponíveis sob demanda, sem fingir que estão instaladas.

| ID | Versão | Papel | Fonte | Política v0.0.8 |
|---|---:|---|---|---|
| `turnip-balanced` | 25.0.0 | Compatibilidade | componente versionado do Winlator | Download sob demanda até atribuição completa no bundle |
| `turnip-current` | 26.1.0 | Atual | asset do submódulo público Winlator App | Download sob demanda até atribuição completa no bundle |
| `turnip-releases` | variável | Demais versões | repositórios de drivers já catalogados | Baixar somente por escolha do usuário |

## Licença e segurança

A documentação upstream do Mesa declara que a maior parte do código usa MIT, mas arquivos individuais podem ter licenças distintas e devem ser consultados no diretório de licenças do próprio projeto.[2] Os archives Turnip auditados não trazem licença interna. Por essa razão, o LinuxBR não os empacotará nesta fase: o sistema de catálogo e instalação será implementado agora, enquanto a futura inclusão exigirá atribuição completa, fonte correspondente e checksum fixado no manifesto.

## Referências

[1] [Mesa Freedreno/Turnip — escopo do driver](https://docs.mesa3d.org/drivers/freedreno.html)

[2] [Mesa — licença e atribuição por componente](https://docs.mesa3d.org/license.html)
