# LinuxBR Mobile — módulo Android

O LinuxBR Mobile é um aplicativo Android nativo que orienta a instalação de ambientes Linux no dispositivo. O APK contém apenas a interface, diagnóstico local, catálogo, validação, gerenciamento de links/downloads e terminal de sessões. Termux, Termux:X11, PRoot, rootfs, drivers e desktops não são empacotados.

## Fluxo do aplicativo

Na primeira execução, o aviso de escopo e limitações aparece obrigatoriamente. Depois o app lê ABI, CPU, memória, renderer OpenGL ES, Vulkan, armazenamento e sinais básicos de root. Em seguida, apresenta os componentes obrigatórios/opcionais, o catálogo Ubuntu/Debian/Arch/Alpine, o gerenciador de drivers, a importação de rootfs por arquivo ou URL, a configuração de backend/desktop/arquitetura e o terminal com múltiplas sessões.

As fontes são externas. Repositórios GitHub podem ter seus releases consultados pelo app para localizar um asset compatível com a ABI. Quando não existe asset direto, o app abre a fonte oficial; ele não finge que a instalação ocorreu e não transforma uma página de repositório em binário.

## Compilação

Com Java 17 ou 21 e Android SDK configurado:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

O release entregue para validação é assinado com uma chave de teste local. Para distribuição pública, substitua essa chave por uma chave de assinatura controlada pelo responsável pelo aplicativo.

## Estado técnico conhecido

O terminal usa PRoot/rootfs quando encontra um executável PRoot e um diretório `filesDir/linuxbr-rootfs` válidos. Até lá, ele mostra explicitamente que está usando o shell host do Android, evitando afirmar que uma distro Linux já foi iniciada. A instalação real de um rootfs ainda depende dos componentes escolhidos pelo usuário e das permissões/compatibilidade do aparelho.

A validação de rootfs confirma formato, tamanho e indícios de arquitetura; checksum e segurança da fonte continuam sendo responsabilidade da fonte externa e do usuário. Drivers Turnip/Zink/VirGL são apenas vinculados por repositório e não têm binários incluídos no APK.

Veja `SOURCES.md` para os links utilizados pelo catálogo.
