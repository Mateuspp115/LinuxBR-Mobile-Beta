# LinuxBR Mobile v0.0.8

## Testes executáveis no aparelho

Esta versão cria uma tela LinuxBR própria para validar o estado real do dispositivo. O painel registra resultados persistentes para Crash Guard, journal de logs, bundle híbrido, diagnóstico local, PRoot, rootfs, armazenamento compartilhado, Termux:X11, permissão de áudio, sessão Linux, input Android → Linux e Box64, Box86 e FEX.

| Resultado do teste | Significado |
|---|---|
| Aprovado | O subsistema apresentou a condição verificável esperada no aparelho |
| Falhou | O subsistema existe, mas a verificação encontrou erro técnico |
| Não configurado | O componente ainda não foi instalado, ativado ou autorizado |
| Dependência externa | É necessário um companion, como Termux e Termux:X11 |

O painel não baixa, instala ou remove componentes durante a verificação. Os resultados e o journal de crash podem ser salvos pelo botão de relatório de diagnóstico.

## Componentes híbridos e drivers

Além do bundle PRoot já incluído, o APK agora contém duas versões Turnip preparadas para instalação local no rootfs: **25.0.0**, identificada como equilibrada, e **26.1.0**, identificada como atual. A instalação é uma ação explícita do usuário e valida os hashes da biblioteca e do manifesto ICD antes de copiar arquivos ao ambiente Linux ativo.

> Turnip não é apresentado como driver universal. O catálogo limita a oferta a ARM64 com GPU Adreno 6xx detectada; outros aparelhos mantêm o OpenGL do sistema e não recebem uma instalação forçada. A documentação do Mesa descreve Turnip como driver Vulkan para Adreno 6xx.[1]

As demais versões continuam sob demanda pelas fontes de release já catalogadas. Box64, Box86 e FEX permanecem instalações sob demanda, com requisitos e resultados de smoke test registrados pelo runtime.

## Origem e atribuição

O modelo de catálogo foi inspirado apenas na separação pública do Winlator entre componentes instaláveis e versões; nenhum layout XML, Activity, container Windows ou fluxo de Wine foi copiado. O bundle Turnip inclui aviso de origem, manifesto de hashes e a licença LGPL-2.1 declarada pelo repositório de distribuição; o projeto Mesa informa que seus componentes podem possuir licenças individuais, por isso a trilha de fonte é mantida no pacote.[2]

| Artefato | Verificação |
|---|---|
| Testes unitários | 55 aprovados; 0 falhas e 0 erros |
| Lint debug | Sem erros ou avisos |
| APK release | Assinado e verificado em APK Signature Scheme v2 e v3 |
| Bundle PRoot | Presente no APK com binários por ABI, hashes e GPLv2 |
| Bundle de drivers | Presente no APK com Turnip 25.0.0 e 26.1.0, manifesto, aviso e licença |

Não há emulador Android neste ambiente. Instale esta versão no aparelho, abra **Configurações → Executar testes no aparelho** e exporte o relatório para validar os componentes do seu dispositivo.

## Referências

[1] [Mesa Freedreno/Turnip](https://docs.mesa3d.org/drivers/freedreno.html)

[2] [Mesa — licença e atribuição por componente](https://docs.mesa3d.org/license.html)
