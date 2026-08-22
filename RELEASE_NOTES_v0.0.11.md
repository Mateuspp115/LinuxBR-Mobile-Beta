# LinuxBR Mobile v0.0.11

Esta versão responde diretamente ao reteste no **moto g35 5G com Android 15**. O relatório recebido confirmou que a execução ainda ocorria em `filesDir/linuxbr/runtime/proot`, resultando em `error=13, Permission denied`, e que o PNG da marca continha um quadriculado incorporado.

## Correções incluídas

| Área | Alteração |
|---|---|
| PRoot | Para a ABI principal, o bootstrap exige `liblinuxbr_proot.so` no diretório nativo do aplicativo. O fallback em `filesDir` foi bloqueado para não repetir o `error=13`. |
| Empacotamento | A configuração JNI passou a solicitar extração legada das bibliotecas nativas, garantindo um caminho de biblioteca física para a execução do PRoot. |
| Logo | O fundo quadriculado foi removido do PNG por canal alfa; Coil continua responsável pela exibição com `FIT_CENTER`, `Scale.FIT` e tamanho explícito. |
| Splash | A abertura passa a durar três segundos, preservando a transição visual enquanto dados não críticos são carregados. |
| Diagnóstico | Bootstrap, escolha de PRoot e falhas recuperáveis são persistidos. Na build debug, a tela de falha oferece **Salvar diagnóstico de instalação**. |

## Roteiro de reteste obrigatório

1. Desinstale **LinuxBR Mobile Debug** (`com.linuxbr.mobile.debug`) antes de instalar o APK release, pois são aplicativos distintos.
2. Instale o APK release v0.0.11 e abra o aplicativo.
3. Verifique que a logo não apresenta quadrado branco ou padrão quadriculado no splash e no instalador.
4. Aguarde o bootstrap. Se falhar, toque em **Salvar diagnóstico de instalação** e envie o arquivo exportado.
5. O relatório esperado deve registrar `ProotRuntime` com `source=bundled-native-library` e um caminho dentro de `nativeLibraryDir`; ele não deve mencionar a execução de `filesDir/linuxbr/runtime/proot`.

## Limite de validação

A build debug/release, **58 testes unitários** sem falhas e o lint debug foram aprovados. O APK release contém `liblinuxbr_proot.so` comprimido nas ABIs ARM64, ARMv7, x86 e x86_64, condição que solicita extração do diretório de bibliotecas nativas.

A execução efetiva do ELF no Android 15 necessita deste reteste físico; esta nota não declara esse resultado antes da evidência do aparelho.
