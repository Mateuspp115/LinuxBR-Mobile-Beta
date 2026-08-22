# Auditoria Cartógrafo do Código — bootstrap PRoot v0.1.3

## Expedição crítica

| Origem | Destino esperado | Estado |
|---|---|---|
| `MainActivity.showSystemInstaller` | ambiente Alpine pronto e hub liberado | **PARCIAL** — a rota está conectada no código, mas o usuário reportou falha física após v0.0.11 sem novo diagnóstico anexado. |
| botão de recuperação | nova execução persistida pelo WorkManager | **COMPROVADA** — a UI chama `RuntimeInstallationWorker.enqueueBundledBootstrap`. |
| `RuntimeInstallationWorker` | `InstallationOrchestrator.prepareBundledBootstrap` | **COMPROVADA** — seleção por `KEY_BUNDLED_BOOTSTRAP`. |
| `BundledBootstrapManager` | `ProotRuntimeManager.installFromBundled` | **COMPROVADA** — o bundle é validado por ABI e hash antes da chamada. |
| `ProotRuntimeManager` | ELF em `nativeLibraryDir` e smoke test | **PARCIAL** — o APK contém o ELF nas quatro ABIs e o código exige o caminho nativo para a ABI primária; a execução ainda requer evidência no Android 15. |
| falha recuperável | estado persistido, log e exportação | **PARCIAL** — falhas retornadas são persistidas, porém uma exceção não capturada do worker pode escapar sem atualizar o estado de instalação. |

## Mapa de chamada e dados

```text
MainActivity.showSystemInstaller
  → RuntimeInstallationWorker.enqueueBundledBootstrap
  → WorkManager / RuntimeInstallationWorker.doWork
  → InstallationOrchestrator.prepareBundledBootstrap
  → BundledBootstrapManager.prepare
  → ProotRuntimeManager.installFromBundled
  → bundledNativeRuntime / ProcessBuilder(--version)
  → BundledDefaultRootfsManager.install
  → RuntimeHealthEngine.assess
  → RuntimeOperationStateStore + MainActivity
```

## Evidências de build e recursos

O ELF ARM64 de `jniLibs` é identificado como **ELF 64-bit executável, ARM aarch64, estaticamente ligado**. O APK v0.0.11 contém `liblinuxbr_proot.so` para ARM64, ARMv7, x86 e x86_64. A configuração `packaging.jniLibs.useLegacyPackaging true` compacta essas entradas no APK para que o Android as extraia para o diretório de bibliotecas nativas ao instalar.

## Achados confirmados

| Severidade | Achado | Evidência | Correção mínima |
|---|---|---|---|
| Alta | Uma exceção no worker pode não produzir `RuntimeOperationState.FAILED` nem entrada diagnóstica. | `RuntimeInstallationWorker.doWork` processa o resultado, mas não protege toda a chamada de orquestração com captura persistida. | Capturar exceções do worker, registrar stack/ABI/etapa e salvar estado `FAILED`. |
| Alta | O bootstrap incluído publica `READY` e retorna `Success` sem exigir `RuntimeHealth.ready`. | `InstallationOrchestrator.prepareBundledBootstrap` avalia saúde, mas publica `READY` incondicionalmente após instalar o rootfs. | Converter saúde incompleta em falha persistida e impedir sinal de pronto prematuro. |
| Média | A evidência de execução efetiva do PRoot nativo no Android 15 ainda não está disponível. | O último erro comprovado era `error=13` em `filesDir`; o relato atual informa nova falha sem relatório exportado. | Registrar em cada tentativa `nativeLibraryDir`, caminho, executabilidade, hash e saída/causa do smoke test, e solicitar o relatório após a v0.1.3. |

## Decisão de correção

A v0.1.3 não altera o binário PRoot nem volta a usar `filesDir`. Ela fecha as duas rupturas confirmadas de controle/erro e aumenta a prova diagnóstica da rota física. O resultado da execução do ELF no aparelho permanecerá declarado como pendente até o próximo relatório exportado.
