# Documentação do Crossbeat

| Documento | Conteúdo |
|---|---|
| [Visão geral](visao-geral.md) | O problema, o objetivo, o que está fora de escopo e o glossário |
| [Arquitetura](arquitetura.md) | Dispositivos, componentes, fluxos e questões em aberto |
| [Protocolo](protocolo.md) | ANCS, AMS e o serviço GATT do Crossbeat |
| [Dados de saúde](saude.md) | Fontes, caminho até o HealthKit e deduplicação |
| [Ambiente de desenvolvimento](desenvolvimento.md) | Android Studio, ADB por Wi-Fi e Xcode |
| [Referências](referencias.md) | Especificações e projetos estudados |
| [ADRs](adr/) | Decisões de arquitetura |
| [Constituição](../.specify/memory/constitution.md) | Princípios do projeto (Spec Kit) |

## ADRs

- [0001: Monorepo](adr/0001-monorepo.md)
- [0002: Conexão dupla via BLE](adr/0002-conexao-dupla-ble.md)
- [0003: Apps nativos](adr/0003-apps-nativos.md)
- [0004: O relógio como hub, sem servidor](adr/0004-relogio-como-hub.md)
- [0005: O relógio inicia a conexão com o iPhone](adr/0005-iniciador-da-conexao-com-o-iphone.md)
- [0006: Wire no Kotlin, codec próprio no Swift e vetores de teste comuns](adr/0006-codec-do-protocolo.md)
- [0007: O relógio e a bridge usam o mesmo applicationId](adr/0007-mesmo-application-id-no-relogio-e-na-bridge.md)
