# Dados de saúde

## De onde vem cada dado

| Fonte | Onde roda | O que dá | Limitações |
|---|---|---|---|
| Health Services: `PassiveMonitoringClient` | Relógio | Frequência cardíaca, passos, distância, andares | Os dados chegam em lote, em intervalos imprevisíveis. As calorias passivas incluem a energia basal e, por isso, não são enviadas como energia ativa |
| Health Services: `ExerciseClient` | Relógio | Treinos com métricas em tempo real | Só para treinos iniciados pelo **nosso** app |
| Samsung Health Data SDK | **Android** | Sono (estágios, score), SpO2, temperatura da pele, treinos do Samsung Health, passos etc. | Para testar, é preciso ativar o "Developer Mode for Data Read". Para distribuir, é preciso aprovação da Samsung |

> **Os estágios de sono não estão disponíveis no relógio para apps de terceiros.** Eles só podem ser lidos pelo Android, com o Samsung Health Data SDK. Por isso existe o `android-bridge`.

## Caminho até o Apple Health

```mermaid
flowchart LR
    SH[Samsung Health Data SDK<br/>Android] -->|Data Layer| W
    HS[Health Services<br/>relógio] --> W
    W[Crossbeat Wear<br/>fila persistente] -->|BLE · HealthBatch| I[Crossbeat iOS]
    I -->|HKHealthStore.save| HK[(HealthKit)]
```

**Alternativa considerada:** usar um relay pelo homelab (Android → servidor → iOS). Foi descartada por enquanto para manter o princípio de não ter servidor. Ver [ADR 0004](adr/0004-relogio-como-hub.md).

## Mapeamento para HealthKit

| Crossbeat | HealthKit |
|---|---|
| `HEART_RATE` | `HKQuantityType(.heartRate)` |
| `STEPS` | `HKQuantityType(.stepCount)` |
| `ACTIVE_CALORIES` | `HKQuantityType(.activeEnergyBurned)` |
| `DISTANCE` | `HKQuantityType(.distanceWalkingRunning)` |
| `FLOORS` | `HKQuantityType(.flightsClimbed)` |
| `SPO2` | `HKQuantityType(.oxygenSaturation)` |
| `SLEEP_STAGE` | `HKCategoryType(.sleepAnalysis)` (core, deep, REM, awake) |
| Treinos | `HKWorkout` + amostras associadas |

## Deduplicação

O mesmo dado pode chegar mais de uma vez (reenvio após queda de conexão, por exemplo). Cada amostra carrega:

- `HKMetadataKeySyncIdentifier`: `sync_id` estável, derivado de fonte + tipo + início + fim.
- `HKMetadataKeySyncVersion`: incrementado quando o dado de origem muda (o Samsung Health às vezes reprocessa o sono, por exemplo).

Com esses dois metadados, o HealthKit substitui a amostra anterior em vez de duplicar.

**Passos, calorias e distância** podem vir tanto do Health Services quanto do Samsung Health. A regra é usar **uma única fonte por tipo**, escolhida no app iOS. O padrão é o relógio para passos e distância e o Samsung Health para as calorias ativas, que a bridge lê em blocos de uma hora ([spec 006](../specs/006-visual-identity-and-release/)). O iOS confirma as amostras da outra fonte sem gravá-las, para não contar em dobro.

## Fila no relógio

O relógio guarda cada amostra numa fila SQLite até o iPhone confirmar (`HealthAck`). Um `sync_id` repetido só substitui o item se a `sync_version` for maior. Itens com mais de 30 dias saem da fila. As amostras vindas da bridge entram na mesma fila; o relógio confirma à bridge assim que as grava.

## Permissões

- **Relógio (Wear OS 7 / Android 17):** permissões granulares de saúde, como `android.permission.health.READ_HEART_RATE`, mais a permissão de leitura em background (`READ_HEALTH_DATA_IN_BACKGROUND`); passos, calorias e distância usam `ACTIVITY_RECOGNITION`. Até o Android 15, os equivalentes são `BODY_SENSORS` e `BODY_SENSORS_BACKGROUND`. A combinação ainda precisa ser conferida no relógio.
- **iOS:** autorização de escrita no HealthKit, tipo por tipo.
- **Android:** permissões do Samsung Health Data SDK, concedidas no próprio Samsung Health.
