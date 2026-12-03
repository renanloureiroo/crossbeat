# Feature Specification: Sono, SpO2 e treinos do Samsung Health no Apple Health

**Feature Branch**: `004-samsung-health-bridge`

**Created**: 2026-11-27

**Status**: Draft

**Input**: User description: "Estágios do sono, SpO2 e treinos registrados pelo Samsung Health chegam ao Apple Health. O app android-bridge lê pelo Samsung Health Data SDK no Android, manda ao relógio pelo Data Layer, e o relógio repassa ao iPhone pela fila da saúde."

## Contexto

Esses dados não ficam disponíveis para apps de terceiros no relógio; só o Android os lê, pelo Samsung Health Data SDK ([docs/saude.md](../../docs/saude.md)). O relógio é o hub ([ADR 0004](../../docs/adr/0004-relogio-como-hub.md)): a bridge entrega ao relógio, e o relógio usa a fila e o envio da [spec 003](../003-health-to-apple-health/).

O SDK é distribuído só como AAR, sem repositório Maven, e a licença não permite redistribuir. Quem compila coloca o AAR em `android-bridge/app/libs/`. Para ler dados durante o desenvolvimento, o Samsung Health precisa do "Developer Mode for Data Read"; distribuir exige aprovação da Samsung.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - O sono da noite no Apple Health de manhã (Priority: P1)

O usuário dorme com o relógio. De manhã, o Samsung Health processa o sono; em seguida a bridge lê os estágios e os manda ao relógio, que os repassa ao iPhone. O Apple Health mostra o sono com os estágios (acordado, leve, profundo, REM).

**Why this priority**: é o dado que motivou a bridge.

**Independent Test**: dormir uma noite e conferir, até as 10h, o sono no Apple Health com os mesmos horários do Samsung Health.

**Acceptance Scenarios**:

1. **Given** as permissões concedidas no Samsung Health, **When** a bridge roda, **Then** ela lê os estágios desde a última leitura e os envia ao relógio.
2. **Given** o relógio recebe o lote, **When** grava na fila, **Then** ele confirma à bridge, e a bridge avança a marca d'água.
3. **Given** o Samsung Health reprocessa uma noite, **When** a bridge lê de novo, **Then** as amostras vão com `sync_version` maior e substituem as anteriores no Apple Health.

---

### User Story 2 - SpO2 e treinos (Priority: P2)

As medições de SpO2 e os treinos registrados no Samsung Health (corrida, caminhada, ciclismo e outros) chegam ao Apple Health, os treinos como `HKWorkout` com calorias e distância.

**Why this priority**: completam a saúde, mas o sono é o principal.

**Independent Test**: fazer uma corrida registrada pelo Samsung Health e conferir o treino no app Fitness/Saúde.

**Acceptance Scenarios**:

1. **Given** uma medição de SpO2 no Samsung Health, **When** a bridge roda, **Then** ela chega como `oxygenSaturation`.
2. **Given** um treino concluído, **When** a bridge roda, **Then** ele chega como `HKWorkout` do tipo correspondente, com calorias e distância.

---

### User Story 3 - Ver o estado da bridge (Priority: P2)

No Android, o app Crossbeat Bridge mostra se o SDK está presente, se as permissões estão concedidas, se o relógio está ao alcance, a última leitura por tipo e um botão "Sincronizar agora".

**Why this priority**: sem isso, não há como saber por que o sono não chegou.

**Independent Test**: abrir a bridge sem o AAR e com o AAR, sem e com permissões, e conferir as mensagens.

**Acceptance Scenarios**:

1. **Given** a bridge compilada sem o AAR, **When** o usuário a abre, **Then** ela mostra "Samsung Health Data SDK ausente" e como resolver.
2. **Given** tudo configurado, **When** o usuário toca em "Sincronizar agora", **Then** a bridge lê, envia e atualiza a última leitura.

### Edge Cases

- Relógio fora de alcance: a bridge não avança a marca d'água e tenta de novo na próxima execução.
- O relógio não confirma em 30 s: a bridge considera o envio falho.
- Primeira execução: lê os últimos 7 dias.
- Samsung Health desatualizado ou ausente: a bridge mostra a mensagem do SDK.
- Passos do Samsung Health não são lidos nesta spec: o relógio já os envia (spec 003). As calorias ativas passaram a ser lidas do Samsung Health pela [spec 006](../006-visual-identity-and-release/) (US2), porque o relógio só informa o total com a energia basal.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: A bridge DEVE ler, pelo Samsung Health Data SDK, os estágios do sono, o SpO2 e os treinos, de forma incremental por tipo a partir da marca d'água.
- **FR-002**: A bridge DEVE converter cada estágio em `HealthSample` do tipo `HEALTH_TYPE_SLEEP_STAGE` com o `SleepStage` correspondente, cada SpO2 em `HEALTH_TYPE_SPO2` (fração 0 a 1) e cada treino em `Workout`, com `source = SOURCE_SAMSUNG_HEALTH` e `sync_id` de [docs/protocolo.md](../../docs/protocolo.md).
- **FR-003**: A `sync_version` de um item DEVE mudar quando o conteúdo de origem mudar (derivada da data de atualização do registro no Samsung Health).
- **FR-004**: A bridge DEVE enviar lotes de até 50 itens pelo `MessageClient`, no caminho `/crossbeat/v1/health/batch`, ao nó com a capacidade `crossbeat_wear`, e esperar o `HealthAck` em `/crossbeat/v1/health/ack` por até 30 s.
- **FR-005**: A marca d'água de um tipo só DEVE avançar quando todos os itens lidos até ela forem confirmados. A releitura inclui 36 horas antes da marca d'água para pegar reprocessamentos do sono.
- **FR-006**: A bridge DEVE rodar com o WorkManager a cada hora (com rede não exigida) e sob demanda.
- **FR-007**: O relógio DEVE receber o lote no `WearableListenerService`, gravar na fila da spec 003 e responder `HealthAck` com os ids gravados.
- **FR-008**: O app iOS DEVE gravar o sono como `HKCategoryType(.sleepAnalysis)` (acordado → `awake`, leve → `asleepCore`, profundo → `asleepDeep`, REM → `asleepREM`), o SpO2 como `oxygenSaturation` e os treinos como `HKWorkout` com as amostras de energia e distância associadas.
- **FR-009**: A bridge DEVE compilar sem o AAR, com uma implementação que informa o SDK ausente.

### Key Entities

- **Marca d'água**: tipo → instante da última leitura confirmada (DataStore na bridge).
- **Lote pendente**: ids enviados e ainda não confirmados (memória, por execução).

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Em 7 noites seguidas, o sono chega ao Apple Health até as 10h, com início e fim iguais aos do Samsung Health (diferença de até 1 minuto).
- **SC-002**: Zero noites duplicadas no Apple Health depois de reprocessamentos.
- **SC-003**: Todo treino registrado no Samsung Health aparece no Apple Health no mesmo dia.

## Assumptions

- A Samsung expõe, no SDK 1.1, os tipos de sono (sessões com estágios), SpO2 e exercício para leitura; a API exata é conferida contra a documentação do SDK baixado.
- O relógio e a bridge usam o mesmo `applicationId` e a mesma chave de assinatura ([ADR 0007](../../docs/adr/0007-mesmo-application-id-no-relogio-e-na-bridge.md)).
