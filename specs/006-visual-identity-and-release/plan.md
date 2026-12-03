# Implementation Plan: Identidade visual, mostrador e preparação para as lojas

**Branch**: `006-visual-identity-and-release` | **Date**: 2026-11-27 | **Spec**: [spec.md](spec.md)

## Summary

Um arquivo de tema por app com os tokens da spec, telas ajustadas ao desenho de referência, Space Grotesk embutida, modo de demonstração em builds de depuração para as capturas, calorias ativas pela bridge, um módulo de mostrador em Watch Face Format e a pasta `store/` com mídias e textos.

## Technical Context

**Language/Version**: Kotlin 2.4, Swift 6, Watch Face Format (XML)

**Primary Dependencies**: as das specs 002 a 005; nenhuma nova biblioteca. Fonte Space Grotesk (OFL)

**Testing**: os testes existentes continuam passando; testes novos para o mapeamento das calorias ativas. Capturas de tela pelo simulador do iOS e pelos emuladores do Android

**Target Platform**: iOS 17+, Wear OS 7, Android 10+

**Constraints**: só tema escuro; modo de demonstração fora de builds de release; nenhum segredo no repositório

## Constitution Check

| Princípio | Situação | Como o plano atende |
|---|---|---|
| III. Sem servidor | Atende | Nada novo sai dos aparelhos; o envio ao TestFlight leva só o binário |
| IV. Spec-first | Atende | Esta spec; a US2 completa a spec 004 |
| VI. Protocolo | Atende | Sem mudança: `HEALTH_TYPE_ACTIVE_CALORIES` já existe |
| VII. Nativo | Atende | SwiftUI, Compose e Watch Face Format |

## Project Structure

```text
ios/Crossbeat/UI/Theme.swift, ios/Crossbeat/Resources/Fonts/, ios/Crossbeat/Demo/
wear/app/src/main/kotlin/dev/crossbeat/wear/ui/theme/, wear/app/src/main/res/font/, wear/app/src/debug/
wear/watchface/                      # módulo Watch Face Format, sem código
android-bridge/app/src/main/kotlin/dev/crossbeat/bridge/ui/theme/, android-bridge/app/src/debug/
store/
├── ios/pt-BR/        # capturas 6,9" e textos da ficha
└── android/          # ícone 512, arte de destaque, capturas do celular e do relógio, textos
```

## Decisões de desenho

- **Modo de demonstração**: no iOS, argumento de execução `-CrossbeatDemo YES` com `#if DEBUG`; no Android, código em `src/debug` ativado por um extra da intent. Nenhum dos dois toca rádio ou dados de saúde.
- **Calorias ativas**: só horas encerradas, para a `sync_version` ficar em `1` e não haver reprocessamento.
- **Mostrador**: módulo `wear/watchface` com `android:hasCode="false"`, `applicationId` próprio (`com.renanloureiroo.crossbeat.watchface`) e os provedores do app principal como padrão dos espaços de complicação.
