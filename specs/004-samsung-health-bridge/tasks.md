---

description: "Tarefas do Samsung Health pela android-bridge"
---

# Tasks: Sono, SpO2 e treinos do Samsung Health no Apple Health

**Input**: [spec.md](spec.md), [plan.md](plan.md)

| Prefixo | Caminho real |
|---|---|
| `BR/` | `android-bridge/app/src/main/kotlin/dev/crossbeat/bridge/` |
| `BTEST/` | `android-bridge/app/src/test/kotlin/dev/crossbeat/bridge/` |
| `WH/` | `wear/app/src/main/kotlin/dev/crossbeat/wear/health/` |
| `IOS/` | `ios/Crossbeat/` |

## Phase 1: Setup

- [X] T001 Criar o projeto Gradle `android-bridge/` (AGP 9.5, Wire, `applicationId` `com.renanloureiroo.crossbeat`, AAR opcional em `app/libs/`)

## Phase 2: Foundational

- [X] T002 [P] Modelos independentes do SDK em `BR/model/` e `BR/HealthMapper.kt`, com testes em `BTEST/`
- [X] T003 [P] `BR/WatermarkStore.kt` e a regra de avanço, com testes
- [X] T004 `BR/SamsungHealthSource.kt` e as duas implementações (`src/samsung` e `src/samsungStub`)

## Phase 3: US1 - Sono (P1) 🎯

- [X] T005 [US1] `BR/WatchSender.kt`: nó com `crossbeat_wear`, envio, espera do ack com timeout
- [X] T006 [US1] `BR/SyncWorker.kt` (periódico de 1 h e sob demanda) e `BR/BridgeApplication.kt`
- [X] T007 [US1] `WH/BridgeListenerService.kt`: decodifica, grava na fila, responde o ack
- [X] T008 [US1] Sono no `IOS/Health/HealthWriter.swift`
- [ ] T009 [US1] (hardware) 7 noites (SC-001, SC-002)

## Phase 4: US2 - SpO2 e treinos (P2)

- [X] T010 [US2] Leitura de SpO2 e treinos no `SdkSamsungHealthSource` (compilado contra o AAR 1.1.0 em 28/11/2026)
- [X] T011 [US2] SpO2 e `HKWorkout` no `HealthWriter`
- [ ] T012 [US2] (hardware) Uma corrida e medições de SpO2 (SC-003)

## Phase 5: US3 - Estado da bridge (P2)

- [X] T013 [US3] `BR/MainActivity.kt` e `BR/ui/`: SDK, permissões, relógio ao alcance, última leitura por tipo, "Sincronizar agora"

## Phase 6: Polish

- [X] T014 `android-bridge/README.md`: onde baixar o AAR, Developer Mode for Data Read, assinatura igual à do relógio
- [X] T015 `./gradlew :app:testDebugUnitTest :app:assembleDebug` sem falhas, sem o AAR
