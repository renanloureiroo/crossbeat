---

description: "Tarefas da saúde do relógio no Apple Health"
---

# Tasks: Saúde do relógio no Apple Health

**Input**: [spec.md](spec.md), [plan.md](plan.md)

| Prefixo | Caminho real |
|---|---|
| `WH/` | `wear/app/src/main/kotlin/dev/crossbeat/wear/health/` |
| `WTEST/` | `wear/app/src/test/kotlin/dev/crossbeat/wear/` |
| `IOS/` | `ios/Crossbeat/` |
| `KIT/` | `ios/CrossbeatKit/` |

## Phase 1: Foundational

- [X] T001 [P] `WH/HealthQueue.kt`: SQLite com upsert por `sync_id`/`sync_version`, leitura de lote, remoção por ids, poda de 30 dias, contagem
- [X] T002 [P] `WH/PassiveMapper.kt` e geração de `sync_id`, com testes em `WTEST/health/`
- [X] T003 [P] `KIT/Sources/CrossbeatProtocol/HealthMapping.swift` (tipo → identificador do HealthKit, unidade, categoria de sono), com testes

## Phase 2: US1 - Dados no Apple Health (P1) 🎯

- [X] T004 [US1] `WH/HealthPermissions.kt` e `WH/ui/HealthScreen.kt` (permissões, fila, último ack)
- [X] T005 [US1] `WH/HealthPassiveService.kt`, `WH/HealthModule.kt` e `WH/HealthBootReceiver.kt`
- [X] T006 [US1] `WH/HealthSyncEngine.kt`: gatilhos, lote de 50, espera do ack, remoção dos confirmados
- [X] T007 [US1] `IOS/Health/HealthWriter.swift`: autorização, gravação com metadados de sincronização, `HealthAck`
- [X] T008 [US1] Ligar o `HealthWriter` à `Session` do iOS (despacho de `HealthBatch`)
- [ ] T009 [US1] (hardware) 10 minutos de caminhada e conferência no app Saúde (SC-001)

## Phase 3: US2 - Fora de alcance (P1)

- [X] T010 [US2] Envio até esvaziar a fila ao reconectar, e a cada 15 min com fila
- [ ] T011 [US2] (hardware) 2 horas fora de alcance e 10 quedas durante o envio (SC-002, SC-003)

## Phase 4: US3 - Fonte por tipo (P2)

- [X] T012 [US3] `IOS/Health/SourcePreferences.swift` e filtro no `HealthWriter`
- [X] T013 [US3] `IOS/Health/SyncHistory.swift` e tela de saúde no iOS (fontes e histórico)

## Phase 5: Polish

- [ ] T014 (hardware) Conferir as permissões de saúde no Wear OS 7 e registrar o resultado em `docs/saude.md`
- [X] T015 Atualizar `docs/saude.md` e `docs/arquitetura.md` (fila em SQLite)
