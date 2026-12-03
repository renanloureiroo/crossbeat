# Protótipo da validação da conexão dupla

> **Código descartável.** Este protótipo existe só para responder às perguntas da spec [001-dual-link-validation](../../specs/001-dual-link-validation/). Ele não é base de `wear/` nem de `ios/`, não tem arquitetura final nem testes automatizados, e nada daqui deve ser copiado para o código de produto (FR-023).

O roteiro completo está em [quickstart.md](../../specs/001-dual-link-validation/quickstart.md). Os formatos estão em [contracts/](../../specs/001-dual-link-validation/contracts/).

## Partes

| Pasta | O que é | Como construir |
|---|---|---|
| `wear-probe/` | App Wear OS (Kotlin + Compose) que cria o link com o iPhone, lê o ANCS e grava o registro de eventos | `(cd wear-probe && ./gradlew installDebug)` |
| `ios-probe/` | App iOS (Swift + SwiftUI) com três papéis: `link-central`, `link-peripheral` e `notifier-only` | Abrir `ios-probe/CrossbeatProbe.xcodeproj` no Xcode, escolher o time de assinatura e instalar no aparelho |
| `android-notifier/` | App descartável para o celular Android que agenda as notificações `CB-AND #NNNN` (o Galaxy Wearable não espelha as postadas pelo `adb`) | `(cd android-notifier && ./gradlew installDebug)` |
| `tools/count-mirrored.sh` | Conta as `CB-AND` que estão no painel de notificações do relógio (valor de `--android-received`) | `ANDROID_SERIAL=<relógio> tools/count-mirrored.sh` |
| `tools/analyze.py` | Gera o relatório da sessão a partir do JSONL | `python3 tools/analyze.py logs/<sessionId>.jsonl` |
| `tools/android-notify.sh` | Posta notificações `CB-AND #NNNN` pelo `adb`. Não é espelhado no Galaxy Watch; ficou só para diagnóstico | `tools/android-notify.sh <intervalo-min> <quantidade>` |
| `logs/` | Registros brutos copiados do relógio. **Fora do Git** | |

## Regras

- O relógio nunca é despareado do Android (FR-002).
- Os registros ficam só nos aparelhos e no Mac (FR-021). Só os relatórios agregados vão para `specs/001-dual-link-validation/evidence/`.
- Toda evidência vem de hardware real (FR-020). Emulador e simulador não contam.

## Estado

Código pronto para os experimentos. Nenhum experimento em hardware foi executado ainda; o veredito ficará em [evidence/verdict.md](../../specs/001-dual-link-validation/evidence/).
