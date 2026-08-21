# Referências técnicas externas — revisão de runtime

## Termux:X11

O README oficial afirma que o Termux:X11 é composto por dois elementos separados: o aplicativo Android do servidor X e um pacote companion instalado no ambiente Termux. Para uso com PRoot, a documentação mostra o comando `termux-x11` iniciado no shell Termux, seguido de login no container com tmp compartilhado; dentro do container, somente `DISPLAY` e o desktop são configurados. Portanto, o rootfs do LinuxBR não deve tratar `termux-x11` como binário interno obrigatório nem iniciar o servidor Android dentro da sessão PRoot.

Fonte: https://github.com/termux/termux-x11/blob/master/README.md

## FEX

A documentação do projeto FEX lista `clang`, `llvm`, `lld`, `pkgconf`, dependências de OpenSSL e toolchains cruzados entre as dependências de build. O exemplo de configuração usa explicitamente `CC=clang CXX=clang++` e Ninja. Ela também informa que hosts AArch64 necessitam de um rootfs FEX para executar aplicações x86.

Fonte: https://wiki.fex-emu.com/index.php/Development:Setting_up_FEX

## Box86 e Box64

O guia oficial de compilação do Box86 diz que, em sistema ARM64 de 64 bits, a execução do Box86 requer ambiente `armhf` multiarch, bibliotecas `armhf` e toolchain compatível. O README do Box64 descreve-o como runtime para binários Linux x86_64 em host de 64 bits; para binários de 32 bits, indica Box86 ou Box32.

Fontes:

- https://github.com/ptitSeb/box86/blob/master/docs/COMPILE.md
- https://github.com/ptitSeb/box64
