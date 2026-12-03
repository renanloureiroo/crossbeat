---

description: "Tarefas do link com o iPhone, notificações, chamadas e música"
---

# Tasks: Link com o iPhone, notificações, chamadas e música

**Input**: [spec.md](spec.md), [plan.md](plan.md), [docs/protocolo.md](../../docs/protocolo.md)

**Tests**: testes unitários para o que é lógica pura (parsers, framing, codec, vetores). O comportamento BLE é verificado nas tarefas marcadas com **(hardware)**, que são do desenvolvedor.

## Format: `[ID] [P?] [Story] Description`

| Prefixo | Caminho real |
|---|---|
| `WEAR/` | `wear/app/src/main/kotlin/dev/crossbeat/wear/` |
| `WTEST/` | `wear/app/src/test/kotlin/dev/crossbeat/wear/` |
| `IOS/` | `ios/Crossbeat/` |
| `KIT/` | `ios/CrossbeatKit/` |

---

## Phase 1: Setup

- [X] T001 Criar o projeto Gradle `wear/` (AGP 9.5, Wire gerando de `protocol/proto`, `applicationId` `com.renanloureiroo.crossbeat`) e o manifest com todos os componentes
- [X] T002 [P] Criar `ios/Crossbeat.xcodeproj` (grupos sincronizados), `ios/Crossbeat/Info.plist` com os modos de segundo plano e `ios/CrossbeatKit` como pacote local
- [X] T003 [P] Fechar o protocolo v1 (`protocol/proto/crossbeat/v1/envelope.proto`, `docs/protocolo.md`) e gerar `protocol/testvectors/vectors.json`
- [X] T004 Definir o contrato `WEAR/channel/CrossbeatChannel.kt` e `WEAR/AppGraph.kt`

## Phase 2: Foundational

- [X] T005 [P] Framing e remontagem em `WEAR/channel/Framing.kt` e `WEAR/channel/Reassembler.kt`, com testes em `WTEST/channel/` contra os vetores de framing
- [X] T006 [P] Teste `WTEST/protocol/VectorsTest.kt`: o código do Wire codifica e decodifica cada vetor de `protocol/testvectors/vectors.json` byte a byte
- [X] T007 [P] Codec protobuf, mensagens v1, framing e remontagem em `KIT/Sources/CrossbeatProtocol/`, com testes em `KIT/Tests/` contra todos os vetores
- [X] T008 Fila GATT serial com timeout em `WEAR/link/GattOperationQueue.kt`
- [X] T009 `WEAR/link/PairingStore.kt` (DataStore: endereço, nome, data) e `WEAR/link/LinkState.kt`

## Phase 3: US1 - Parear o relógio com o iPhone (P1) 🎯 MVP

- [X] T010 [US1] Scanner por UUID do serviço do Crossbeat em `WEAR/link/IphoneScanner.kt`, com lista de iPhones encontrados
- [X] T011 [US1] `WEAR/link/LinkController.kt`: bond, `connectGatt(autoConnect)`, MTU, descoberta, espera crescente, detecção de bond perdido e "Esquecer iPhone"
- [X] T012 [US1] `WEAR/link/LinkService.kt` (primeiro plano, `connectedDevice`, notificação de status) e `WEAR/link/BootReceiver.kt`
- [X] T013 [US1] `IOS/Link/PeripheralService.swift`: `CBPeripheralManager` com restauração de estado, publicação do serviço, anúncio, `info`, `rx`, `tx` e controle de fluxo
- [X] T014 [US1] `IOS/Link/Session.swift`: remontagem, `Hello`, despacho de mensagens por tipo e envio
- [X] T015 [US1] `WEAR/channel/GattCrossbeatChannel.kt` e `ChannelFactory.kt`: leitura de `info`, assinatura de `tx`, `Hello` com timeout de 10 s, envio por frames
- [X] T016 [US1] Telas de pareamento e de status no relógio (`WEAR/ui/`) e no iPhone (`IOS/UI/`), com pedido de permissões explicado
- [ ] T017 [US1] (hardware) Parear com o Android conectado; conferir reconexão por alcance, Bluetooth desligado e reboot do relógio (SC-002)

## Phase 4: US2 - Notificações do iPhone (P1)

- [X] T018 [P] [US2] Parsers do Notification Source e do Data Source (remontagem de atributos) em `WEAR/ancs/`, com testes em `WTEST/ancs/`
- [X] T019 [US2] `WEAR/ancs/AncsClient.kt`: assinaturas, pedidos de atributos e de app, ações, reassinatura por falta de autorização
- [X] T020 [US2] `WEAR/notify/IphoneNotificationPresenter.kt` e `NotificationActionReceiver.kt`: canais, vibração, ações, remoção
- [ ] T021 [US2] (hardware) Mensagens de dois apps, dispensar no relógio, apagar no iPhone, reconexão sem vibrar de novo (SC-001)

## Phase 5: US3 - Chamadas (P1)

- [X] T022 [US3] `WEAR/call/IncomingCallActivity.kt` com tela cheia, Atender/Recusar e fechamento automático
- [ ] T023 [US3] (hardware) 10 chamadas de teste (SC-004)

## Phase 6: US4 - Música (P2)

- [X] T024 [P] [US4] Parser do Entity Update e codificação do Remote Command em `WEAR/ams/`, com testes em `WTEST/ams/`
- [X] T025 [US4] `WEAR/ams/AmsClient.kt` e `MediaState`
- [X] T026 [US4] `WEAR/media/MediaScreen.kt` e `WEAR/media/MediaTileService.kt`
- [ ] T027 [US4] (hardware) Controles com Música e Spotify no iPhone

## Phase 7: US5 - Estado do link (P2)

- [X] T028 [US5] Aviso de ANCS não autorizado e "desconectado desde" na tela inicial do relógio e no app iOS
- [ ] T029 [US5] (hardware) Uma semana de uso diário (SC-003, SC-005), com a sessão de 8 horas da spec 001 (T046) como linha de base

## Phase 8: Polish

- [X] T030 Atualizar `wear/README.md` e `ios/README.md` (como compilar, instalar e parear)
- [X] T031 `./gradlew :app:testDebugUnitTest :app:assembleDebug` e `swift test` sem falhas; `xcodebuild` para o simulador sem erros

## Dependencies & Execution Order

- Fase 2 depende da 1; as histórias dependem da Fase 2.
- US2, US3 e US4 dependem do `LinkController` (T011). US3 depende da US2 (usa o `AncsClient`).
- O lado iOS (T007, T013, T014) anda em paralelo com o relógio.
