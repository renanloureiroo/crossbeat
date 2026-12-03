# Implementation Plan: Sono, SpO2 e treinos do Samsung Health no Apple Health

**Branch**: `004-samsung-health-bridge` | **Date**: 2026-11-27 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/004-samsung-health-bridge/spec.md`

## Summary

O `android-bridge/` ganha um leitor do Samsung Health atrás de uma interface (`SamsungHealthSource`), um mapeador para as mensagens v1, um remetente pelo Data Layer e um worker periódico. O relógio ganha o `BridgeListenerService`, que grava na fila da spec 003 e confirma. O iOS passa a gravar sono, SpO2 e treinos.

## Technical Context

**Language/Version**: Kotlin 2.4, Swift 6

**Primary Dependencies**: Samsung Health Data SDK 1.1 (AAR local, opcional na compilação), `play-services-wearable` 20 (`MessageClient`, `CapabilityClient`), WorkManager 2.12, DataStore 1.3, Compose Material 3, Wire

**Storage**: DataStore na bridge (marcas d'água, última execução)

**Testing**: testes JVM do mapeador (registros do SDK representados por modelos próprios) e da regra da marca d'água; `swift test` do mapeamento de sono e treino

**Target Platform**: Android 10+ com Samsung Health 6.30.2+ (Galaxy S21 FE de teste); Wear OS 7; iOS 17+

**Project Type**: app Android + app Wear OS + app iOS

**Constraints**: o SDK não roda em emulador; leitura só com o Developer Mode for Data Read até haver aprovação

## Constitution Check

| Princípio | Situação | Como o plano atende |
|---|---|---|
| II. Só apps do Crossbeat | Atende | Só o Samsung Health oficial e o SDK da Samsung |
| III. Sem servidor | Atende | Data Layer local entre Android e relógio |
| V. Riscos primeiro | Atende com ressalva | Risco 7 (aprovação da Samsung) assumido: uso pessoal com o modo de desenvolvedor, documentado |
| VI. Protocolo | Atende | `HealthBatch`/`HealthAck` v1 também no Data Layer, descrito em [docs/protocolo.md](../../docs/protocolo.md) |

## Project Structure

```text
android-bridge/app/src/main/kotlin/dev/crossbeat/bridge/
├── BridgeApplication.kt
├── MainActivity.kt + ui/        # estado, permissões, "Sincronizar agora"
├── model/                       # SleepStageRecord, Spo2Record, WorkoutRecord (independentes do SDK)
├── HealthMapper.kt              # model -> HealthSample/Workout
├── SamsungHealthSource.kt       # interface: disponibilidade, permissões, leitura por intervalo
├── WatermarkStore.kt
├── WatchSender.kt               # CapabilityClient + MessageClient + espera do ack
└── SyncWorker.kt
android-bridge/app/src/samsung/kotlin/.../samsung/SdkSamsungHealthSource.kt      # usa o AAR
android-bridge/app/src/samsungStub/kotlin/.../samsung/SdkSamsungHealthSource.kt  # sem AAR: indisponível

wear/app/src/main/kotlin/dev/crossbeat/wear/health/BridgeListenerService.kt
ios/Crossbeat/Health/HealthWriter.swift   # sono, SpO2, treinos
```

## Decisões de desenho

- **AAR opcional**: o `build.gradle.kts` escolhe `src/samsung` ou `src/samsungStub` conforme o AAR exista em `app/libs/`. As duas fontes expõem a mesma classe `SdkSamsungHealthSource`.
- **`sync_version`**: derivada do `updateTime` do registro (segundos desde a época, truncados para `uint32`); se o SDK não informar, `1`.
- **Releitura de 36 h**: a cada execução, a janela começa em `watermark - 36h`, e os itens já confirmados com a mesma versão são reenviados sem custo (o HealthKit substitui pela mesma versão sem duplicar).
- **Ack do relógio**: o relógio confirma depois do `upsert` na fila; o ack do iPhone continua sendo assunto do relógio.
