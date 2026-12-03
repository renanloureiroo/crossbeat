# Implementation Plan: Link com o iPhone, notificações, chamadas e música

**Branch**: `002-iphone-link-mvp` | **Date**: 2026-11-27 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/002-iphone-link-mvp/spec.md`

## Summary

O relógio (`wear/`) ganha uma camada de link (scanner, bond, GATT, reconexão, serviço em primeiro plano e boot), clientes do ANCS e do AMS, a apresentação (notificações, tela de chamada, tela e tile de música) e o canal do serviço do Crossbeat (framing, remontagem e `Hello`). O app iOS (`ios/`) anuncia e publica o serviço do Crossbeat com *state restoration* e mostra o estado do link. O framing e o codec do iOS ficam no pacote `CrossbeatKit`, testado contra os vetores de `protocol/testvectors/`.

## Technical Context

**Language/Version**: Kotlin 2.4 (AGP 9.5, Kotlin embutido), Swift 6

**Primary Dependencies**: Android BLE (`BluetoothLeScanner`, `BluetoothGatt`), Compose for Wear OS Material 3 1.7, Wear Tiles 1.6 / ProtoLayout 1.4, DataStore 1.3, Wire 7.2 (código gerado a partir de `protocol/proto`); Core Bluetooth e SwiftUI no iOS. Sem biblioteca de terceiros para BLE

**Storage**: DataStore no relógio (iPhone pareado, cache de nomes de apps); UserDefaults no iOS

**Testing**: testes unitários JVM no relógio (parsers do ANCS/AMS, framing, remontagem, vetores); `swift test` no `CrossbeatKit`. O comportamento BLE só é validado no hardware

**Target Platform**: Galaxy Watch 8, Wear OS 7 (API 37, minSdk 33); iPhone com iOS 17 ou superior

**Project Type**: app Wear OS + app iOS

**Performance Goals**: notificação na tela em até 5 s; chamada em até 3 s; reconexão em até 2 min

**Constraints**: serviço em primeiro plano `connectedDevice`; nenhum conteúdo de notificação em disco; uma operação GATT por vez (fila serial)

**Scale/Scope**: um relógio, um iPhone pareado por vez

## Constitution Check

| Princípio | Situação | Como o plano atende |
|---|---|---|
| I. Conexão dupla | Atende | Nada toca no pareamento com o Android; o link com o iPhone é um `BluetoothGatt` próprio |
| II. Só apps do Crossbeat | Atende | Código novo; o protótipo e os projetos de referência não são copiados |
| III. Sem servidor | Atende | Só BLE local; conteúdo de notificação só em memória |
| IV. Spec-first | Atende | Esta spec, plano e tarefas |
| V. Riscos primeiro | Atende com ressalvas | Os riscos assumidos da ADR 0005 (reconexão, segundo plano no iOS, bateria, 8 horas) são medidos nas tarefas de hardware desta spec |
| VI. Protocolo como contrato | Atende | Implementa `docs/protocolo.md` v1 nos dois lados, com os vetores comuns ([ADR 0006](../../docs/adr/0006-codec-do-protocolo.md)) |
| VII. Nativo | Atende | Kotlin + Compose; Swift + SwiftUI |

## Project Structure

### Documentation (this feature)

```text
specs/002-iphone-link-mvp/
├── spec.md
├── plan.md
└── tasks.md
```

### Source Code (repository root)

```text
wear/app/src/main/kotlin/dev/crossbeat/wear/
├── CrossbeatApplication.kt, AppGraph.kt
├── link/        # LinkService, BootReceiver, LinkController, GattOperationQueue, PairingStore, scanner
├── ancs/        # NotificationSource/DataSource parsers, AttributeRequests, AncsClient
├── ams/         # EntityUpdate parser, RemoteCommand, AmsClient, MediaState
├── channel/     # CrossbeatChannel (contrato), Framing, Reassembler, GattCrossbeatChannel, ChannelFactory
├── notify/      # IphoneNotificationPresenter, NotificationActionReceiver
├── call/        # IncomingCallActivity
├── media/       # MediaScreen, MediaTileService
└── ui/          # MainActivity, navegação, telas de pareamento e status
wear/app/src/test/kotlin/...   # parsers, framing, vetores

ios/Crossbeat/                 # app (SwiftUI)
├── CrossbeatApp.swift
├── Link/        # PeripheralService (CBPeripheralManager), Session, LinkState
└── UI/          # ContentView, StatusView, PairingView
ios/CrossbeatKit/Sources/CrossbeatProtocol/   # codec, mensagens, framing, remontagem
ios/CrossbeatKit/Tests/CrossbeatProtocolTests/
```

**Structure Decision**: os pacotes do relógio seguem a divisão por responsabilidade de [docs/arquitetura.md](../../docs/arquitetura.md). O `CrossbeatChannel` é a fronteira com as features de saúde e extras.

## Decisões de desenho

- **Fila GATT serial.** O Android só aceita uma operação GATT por vez. Toda escrita de descritor, leitura e escrita passa por uma fila com timeout de 10 s por operação.
- **Ordem a cada conexão:** pedir MTU 247 → descobrir serviços → ANCS (Data Source, depois Notification Source) → AMS (Entity Update, depois os três `EntityUpdate` de registro) → serviço do Crossbeat (`info`, `tx`, `Hello`).
- **Autorização do ANCS:** se a escrita do CCCD falhar com status de autenticação/autorização (`GATT_INSUFFICIENT_AUTHENTICATION`, `GATT_INSUFFICIENT_AUTHORIZATION`, `GATT_INSUFFICIENT_ENCRYPTION`) ou não houver evento em 60 s, o relógio marca "ANCS não autorizado" e tenta de novo a cada 15 s.
- **Bond:** `createBond()` antes de `connectGatt` no primeiro pareamento; nas reconexões, o link já sobe criptografado pelo bond.
- **Perda de bond:** status 5/137 (autenticação) em 3 conexões seguidas → estado "Pareamento perdido", sem reconectar.
- **Notificações:** canal `iphone` (importância alta) e canal `iphone_silent` (baixa) para silenciosas e pré-existentes; id da notificação Android = UID do ANCS.
- **Chamada:** notificação com `fullScreenIntent` para `IncomingCallActivity`, que observa o estado da notificação do ANCS para fechar.
- **Mídia:** `MediaState` num `StateFlow`; o tile pede atualização (`TileService.getUpdater`) quando o estado muda.
