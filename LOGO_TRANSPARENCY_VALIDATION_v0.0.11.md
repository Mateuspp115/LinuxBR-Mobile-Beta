# Validação de transparência da logo — v0.0.11

## Evidência objetiva

O PNG `linuxbr_mobile_logo_transparent.png` possui **1080 × 1080 px**. Após a remoção do padrão quadriculado incorporado, seu canal alfa passou de `(255, 255)` para `(0, 255)`, com **898.611 pixels totalmente transparentes** em 1.166.400 pixels totais. Portanto, o recurso não contém mais uma superfície opaca quadrada de fundo.

## Composição verificada

Foi renderizada uma composição com o mesmo PNG sobre uma superfície escura (`#0A0D14`) e outra clara (`#FAFAFC`). A inspeção visual confirmou que não há quadro branco, padrão quadriculado, halo de borda ou sombra residual. O mascote permanece completo: cabeça, olhos, bico, asas, pés e três barras internas estão preservados em ambas as superfícies.

## Integração no aplicativo

O recurso validado é exibido por Coil com `FIT_CENTER`, `Precision.EXACT`, `Scale.FIT`, tamanho explícito e sem fundo no `ImageView`. A build v0.0.11 foi gerada após a alteração do PNG.
