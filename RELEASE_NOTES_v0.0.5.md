# LinuxBR Mobile v0.0.5

Esta release oficial corrige problemas confirmados pela auditoria Cartógrafo do Código. O manifesto Android foi reparado, a captura de áudio agora valida permissão e libera recursos em todos os caminhos, e o hub não pode mais abrir apenas por uma flag persistida sem revalidar PRoot, rootfs, armazenamento compartilhado e perfil gráfico.

Também foram removidos avisos de lint relacionados a recursos, APIs depreciadas, backup, ícone adaptativo e textos dinâmicos. A suite unitária, lint e integração PRoot foram executados após as correções. Consulte `AUDIT_REPORT_v0.0.5.md` para rotas auditadas, evidências e limitações de compatibilidade das dependências.
