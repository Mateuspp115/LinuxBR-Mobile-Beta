# LinuxBR Mobile v0.0.10

## Correção de preparação no Android 15

O teste no moto g35 5G revelou que o PRoot extraído em `files/linuxbr/runtime/proot` falhava com **`error=13, Permission denied`**. Nesta versão, o binário incluído é empacotado em `jniLibs` como `liblinuxbr_proot.so`; o Android o instala em `nativeLibraryDir`, que é o local destinado a código nativo do APK. O LinuxBR seleciona essa cópia pela ABI, compara seu SHA-256 confiável e executa o smoke test antes de liberar o bootstrap.

| ABI | Binário incluído | Integridade |
|---|---|---|
| arm64-v8a | `lib/arm64-v8a/liblinuxbr_proot.so` | SHA-256 de PRoot confirmado |
| armeabi-v7a | `lib/armeabi-v7a/liblinuxbr_proot.so` | SHA-256 de PRoot confirmado |
| x86 | `lib/x86/liblinuxbr_proot.so` | SHA-256 de PRoot confirmado |
| x86_64 | `lib/x86_64/liblinuxbr_proot.so` | SHA-256 de PRoot confirmado |

## Logo e Coil

A logo usada na tela inicial, no cabeçalho e na navegação agora é um PNG transparente. Cada ponto de uso emprega `ImageView.ScaleType.FIT_CENTER`, `Precision.EXACT` e `Scale.FIT` do Coil com dimensões explícitas. Isso impede que uma imagem de grande resolução seja desenhada fora do espaço disponível e elimina o painel de fundo que destoava do tema escuro.

## Validação

| Item | Resultado |
|---|---|
| Testes unitários | 56 aprovados; 0 falhas e 0 erros |
| Lint debug | Sem erros ou avisos |
| APK release | Assinado e verificado em APK Signature Scheme v2 e v3 |
| Assets verificados | PRoot nativo por ABI e recurso de logo transparente presentes no APK |

Instale esta versão sobre a anterior, toque em **Tentar preparar recursos essenciais novamente** e mantenha a tela aberta até o Alpine ARM64 concluir. Depois exporte o diagnóstico pelo menu de configurações caso qualquer etapa falhe.
