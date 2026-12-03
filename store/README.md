# store/: fichas e mídias das lojas

Material das fichas na App Store e na Play Store. As capturas de tela vêm dos apps reais, no modo de demonstração dos builds de depuração ([spec 006](../specs/006-visual-identity-and-release/)). Nenhum segredo de assinatura fica aqui.

| Pasta | Conteúdo |
|---|---|
| `ios/icon-1024.png` | Ícone da App Store (1024 px, sem transparência) |
| `ios/pt-BR/` | Capturas do iPhone de 6,9" e textos da ficha |
| `android/icon-512.png` | Ícone da Play Store |
| `android/feature-graphic-1024x500.png` | Arte de destaque da Play Store |
| `android/phone/` | Capturas do celular (Crossbeat Bridge) |
| `android/wear/` | Capturas do relógio |
| `android/pt-BR/` | Textos da ficha |

No Android, o relógio e a bridge têm o mesmo `applicationId` ([ADR 0007](../docs/adr/0007-mesmo-application-id-no-relogio-e-na-bridge.md)) e entram como um único app na Play Console, com um pacote para celular e outro para Wear OS. O mostrador é um app separado.
