# Implementation Plan: Saúde do relógio no Apple Health

**Branch**: `003-health-to-apple-health` | **Date**: 2026-11-27 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/003-health-to-apple-health/spec.md`

## Summary

No relógio, o pacote `health/` registra o monitoramento passivo, converte os pontos em `HealthSample`, guarda numa fila SQLite e envia lotes pelo `CrossbeatChannel` da spec 002. No iOS, um `HealthWriter` grava no HealthKit com os metadados de sincronização, aplica a escolha de fonte e responde `HealthAck`.

## Technical Context

**Language/Version**: Kotlin 2.4, Swift 6

**Primary Dependencies**: `androidx.health:health-services-client` 1.1 (`PassiveMonitoringClient`, `PassiveListenerService`), `SQLiteOpenHelper` do Android, Wire; HealthKit e SwiftUI no iOS

**Storage**: SQLite no relógio (`health_queue.db`); UserDefaults no iOS (preferências e histórico)

**Testing**: testes JVM para o mapeamento de pontos em amostras, a geração de `sync_id` e a montagem de lotes; `swift test` para o mapeamento tipo → HealthKit (a parte sem HealthKit fica no `CrossbeatKit`)

**Target Platform**: Wear OS 7 (API 37); iOS 17+

**Project Type**: app Wear OS + app iOS

**Performance Goals**: dados no Apple Health em até 15 min

**Constraints**: um lote em voo por vez; 50 itens por lote; fila limitada a 30 dias

**Scale/Scope**: algumas centenas a alguns milhares de amostras por dia

## Constitution Check

| Princípio | Situação | Como o plano atende |
|---|---|---|
| III. Sem servidor | Atende | Dados só no relógio, no link BLE e no HealthKit |
| V. Riscos primeiro | Atende com ressalva | Permissões de saúde no Wear OS 7 são validadas na tarefa de hardware T014 |
| VI. Protocolo | Atende | Usa `HealthBatch`/`HealthAck` v1 sem mudança |
| Restrição HealthKit | Atende | Toda gravação leva `HKMetadataKeySyncIdentifier` e `HKMetadataKeySyncVersion` |

## Project Structure

```text
wear/app/src/main/kotlin/dev/crossbeat/wear/health/
├── HealthModule.kt           # start(): registra o passivo (se permitido) e o motor de sincronização
├── HealthPassiveService.kt   # PassiveListenerService
├── HealthBootReceiver.kt     # reregistra o passivo depois do boot
├── PassiveMapper.kt          # DataPointContainer -> HealthSample
├── HealthQueue.kt            # SQLite
├── HealthSyncEngine.kt       # lotes, ack, gatilhos
├── HealthPermissions.kt
└── ui/HealthScreen.kt

ios/Crossbeat/Health/
├── HealthWriter.swift        # HKHealthStore, autorização, gravação, ack
├── SourcePreferences.swift
└── SyncHistory.swift
ios/CrossbeatKit/Sources/CrossbeatProtocol/HealthMapping.swift  # tipo -> identificador e unidade (strings), testável
```

## Decisões de desenho

- **SQLite direto em vez de Room**: a fila tem uma tabela e três consultas; evita o processador de anotações com o Kotlin embutido do AGP 9. [docs/arquitetura.md](../../docs/arquitetura.md) passa a dizer "SQLite".
- **Passos**: o `PassiveMonitoringClient` entrega `STEPS` como `IntervalDataPoint` (delta por intervalo); cada intervalo vira uma amostra `HKQuantityType(.stepCount)`.
- **FC**: `SampleDataPoint` instantâneo; vira amostra com `start = end`.
- **Tempo**: os pontos trazem tempo desde o boot; a conversão usa `getStartInstant(bootInstant)`/`getTimeInstant(bootInstant)` com `bootInstant = now - elapsedRealtime`.
- **Ack no iOS**: o `HealthWriter` grava as amostras do lote numa chamada `save([HKObject])`; se falhar, não confirma nada e o relógio reenvia depois.
