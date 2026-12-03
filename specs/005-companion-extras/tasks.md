---

description: "Tarefas dos extras"
---

# Tasks: Buscar aparelho, câmera, contatos, filtros e complicações

**Input**: [spec.md](spec.md), [plan.md](plan.md)

| Prefixo | Caminho real |
|---|---|
| `WX/` | `wear/app/src/main/kotlin/dev/crossbeat/wear/extras/` |
| `WTEST/` | `wear/app/src/test/kotlin/dev/crossbeat/wear/` |
| `IOS/` | `ios/Crossbeat/Features/` |
| `KIT/` | `ios/CrossbeatKit/` |

## Phase 1: Foundational

- [X] T001 `WX/ExtrasModule.kt`: despacho das mensagens de extras recebidas pelo canal; `Hello` com as capacidades
- [X] T002 [P] `WX/PeerStatus.kt` e `IOS/DeviceStatus.swift`: `DeviceStatus` nos dois sentidos

## Phase 2: US1 - Buscar aparelho (P1) 🎯

- [X] T003 [US1] `WX/FindPhoneScreen.kt` e `WX/FindWatchActivity.kt`
- [X] T004 [US1] `IOS/FindDevice.swift` (som com sessão de áudio, fallback por notificação local) e botão "Buscar relógio"
- [ ] T005 [US1] (hardware) 10 buscas com o iPhone bloqueado (SC-001)

## Phase 3: US2 - Filtros (P1)

- [X] T006 [US2] `WX/AppFilterStore.kt` (apps vistos, silenciados) com testes em `WTEST/extras/`, e o filtro no apresentador de notificações
- [X] T007 [US2] `WX/AppFilterScreen.kt`
- [X] T008 [US2] `IOS/Filters.swift`: lista a partir do `AppCatalog`, envio do `NotificationFilter`
- [ ] T009 [US2] (hardware) Um dia com um app silenciado (SC-002)

## Phase 4: US3 - Câmera (P2)

- [X] T010 [US3] `IOS/Camera/`: sessão de captura, comandos, Fototeca, miniatura, `CameraState`
- [X] T011 [US3] `WX/CameraRemoteScreen.kt`
- [ ] T012 [US3] (hardware) 10 fotos (SC-003)
- [X] T020 [US3] Modo "Câmera do iPhone" em `WX/CameraRemoteScreen.kt`: disparo por `VolumeUp` do AMS, timer no relógio, modo padrão, com a câmera do Crossbeat como segundo modo
- [X] T022 [US3] Preview ao vivo: `CameraPreview` e `PREVIEW_ON`/`PREVIEW_OFF` no protocolo, no `CrossbeatKit`, no app iOS (quadros do `AVCaptureVideoDataOutput`) e na tela do relógio
- [ ] T023 [US3] (hardware) Medir a taxa de quadros do preview e o efeito nas outras mensagens
- [ ] T021 [US3] (hardware) Conferir que a Câmera da Apple dispara com o `VolumeUp` do AMS, em foto e em vídeo

## Phase 5: US4 - Contatos (P2)

- [X] T013 [P] [US4] `KIT/Sources/CrossbeatProtocol/ContactsPaging.swift` com testes
- [X] T014 [US4] `IOS/Contacts.swift`: grupo, envio paginado, `CallContact` → notificação local com `tel:`
- [X] T015 [US4] `WX/ContactsStore.kt` e `WX/ContactsScreen.kt`

## Phase 6: US5 - Bateria e complicações (P3)

- [X] T016 [US5] `WX/PhoneBatteryComplicationService.kt` e `WX/LinkStatusComplicationService.kt`
- [X] T017 [US5] Bateria do relógio no app iOS
- [ ] T018 [US5] (hardware) Complicações num mostrador Samsung

## Phase 7: Polish

- [X] T019 Atualizar `wear/README.md`, `ios/README.md` e a tabela de recursos do `README.md`
