# LinuxBR Mobile v0.0.2

Esta atualização preserva o modelo leve do aplicativo: PRoot, rootfs Linux, desktops, drivers e runtimes de compatibilidade continuam sendo obtidos sob demanda, sem serem incorporados ao APK.

## Alterações desta versão

| Área | Atualização |
|---|---|
| Identidade visual | A logo fornecida foi aplicada ao aplicativo como PNG quadrado de **1080 × 1080 px**, otimizado para o recurso Android e carregado pelo Coil na interface. |
| Metadados | `versionCode` atualizado para `2` e `versionName` atualizado para `0.0.2`. |
| Runtime | Mantidas as correções de ambiente persistido, workers de instalação, validações de saúde e limites documentados para Termux:X11, FEX e Box86. |
| Distribuição | A tag `v0.0.2` entrega APK release assinado, APK debug, código-fonte, ativo de logo, logs de build e checksums. |

## Validação de release

| Verificação | Resultado esperado nesta publicação |
|---|---|
| Testes unitários Android | Suíte completa aprovada antes da publicação. |
| `assembleDebug` | APK debug gerado para validação local. |
| `assembleRelease -x lintVitalRelease` | APK release gerado para distribuição beta. |
| Assinatura | APK release validado nos esquemas v2 e v3 com a chave beta de teste LinuxBR Mobile. |

> Esta é uma versão beta. A disponibilidade de Termux:X11, desktops, Box64, Box86 e FEX continua dependente do aparelho, do rootfs instalado e de seus pré-requisitos externos.
