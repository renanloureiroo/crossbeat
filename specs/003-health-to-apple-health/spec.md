# Feature Specification: Saúde do relógio no Apple Health

**Feature Branch**: `003-health-to-apple-health`

**Created**: 2026-11-27

**Status**: Draft

**Input**: User description: "Frequência cardíaca, passos, calorias ativas, distância e andares medidos pelo relógio chegam ao Apple Health pelo app Crossbeat iOS, sem duplicatas, mesmo quando o iPhone fica um tempo fora de alcance."

## Contexto

O relógio mede esses dados pelo Health Services do Wear OS. O app iOS grava no HealthKit. O caminho e as regras de deduplicação estão em [docs/saude.md](../../docs/saude.md); as mensagens (`HealthBatch`, `HealthAck`), em [docs/protocolo.md](../../docs/protocolo.md). Esta spec usa o canal do serviço do Crossbeat da [spec 002](../002-iphone-link-mvp/).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Ver os dados do relógio no Apple Health (Priority: P1)

O usuário permite, no relógio, a leitura dos sensores e, no iPhone, a gravação no app Saúde. A partir daí, a frequência cardíaca, os passos, as calorias ativas, a distância e os andares do relógio aparecem no Apple Health ao longo do dia.

**Why this priority**: é a razão desta feature.

**Independent Test**: andar 10 minutos com o relógio e conferir no app Saúde os passos e a frequência cardíaca do período, com o Crossbeat como fonte.

**Acceptance Scenarios**:

1. **Given** as permissões concedidas e o link ativo, **When** o relógio registra dados, **Then** eles aparecem no Apple Health em até 15 minutos.
2. **Given** uma amostra já gravada, **When** o relógio a reenvia (por exemplo, depois de uma queda antes do ack), **Then** o Apple Health não fica com duplicata.
3. **Given** a primeira abertura, **When** o usuário vê as telas de permissão, **Then** cada uma explica o que será lido ou gravado.

---

### User Story 2 - Não perder dados fora de alcance (Priority: P1)

Se o iPhone fica fora de alcance ou desligado, o relógio guarda os dados e os envia quando o link volta.

**Why this priority**: sem isso, o histórico no Apple Health fica com buracos.

**Independent Test**: deixar o iPhone em casa por 2 horas, voltar e conferir que o período aparece completo no Apple Health.

**Acceptance Scenarios**:

1. **Given** o link caído, **When** o relógio registra dados, **Then** eles ficam numa fila persistente que sobrevive a reboot.
2. **Given** itens na fila, **When** o link volta, **Then** o relógio envia lotes até esvaziar a fila, removendo só os itens confirmados.
3. **Given** a fila com mais de 30 dias de dados, **When** chega um item novo, **Then** os itens mais antigos que 30 dias são descartados.

---

### User Story 3 - Escolher a fonte de passos e calorias (Priority: P2)

Passos e calorias também podem vir do Samsung Health pela [spec 004](../004-samsung-health-bridge/). No app iOS, o usuário escolhe, por tipo, de qual fonte o Crossbeat grava, para não contar em dobro.

**Why this priority**: só importa quando a bridge estiver em uso.

**Independent Test**: trocar a fonte de passos para "Samsung Health" e conferir que as amostras do relógio deixam de ser gravadas.

**Acceptance Scenarios**:

1. **Given** a fonte de passos definida como "Relógio", **When** chegam passos das duas fontes, **Then** só os do relógio são gravados, e os dois são confirmados.
2. **Given** qualquer escolha, **When** o usuário abre o app iOS, **Then** ele vê a fonte ativa de cada tipo e o histórico das últimas sincronizações.

### Edge Cases

- Permissão de sensores negada no relógio: a tela de saúde mostra o que falta e um botão para pedir de novo; nada é coletado.
- Tipo desligado no HealthKit pelo usuário: o iOS confirma as amostras desse tipo sem gravar.
- Relógio sem o Health Services atualizado: a tela de saúde mostra "Indisponível neste relógio".
- O Health Services entrega passos como deltas por intervalo; o relógio não soma nem reprocessa, só converte cada intervalo em amostra.
- Amostras com `end < start` ou valores negativos são descartadas.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: O relógio DEVE registrar o monitoramento passivo do Health Services para FC, passos, distância e andares, com um `PassiveListenerService` que sobrevive a reboot. As calorias do monitoramento passivo (`DataType.CALORIES`) não são enviadas: elas incluem a energia basal, e gravá-las como energia ativa no HealthKit inflaria o valor (decisão de 2026-11-27, durante a implementação).
- **FR-002**: Cada ponto DEVE virar um `HealthSample` com `sync_id = hs:<type>:<start>:<end>`, `sync_version = 1` e a unidade canônica de [docs/protocolo.md](../../docs/protocolo.md).
- **FR-003**: Os itens DEVEM ir para uma fila SQLite no relógio, sem duplicar `sync_id`; um item com `sync_id` existente e `sync_version` maior substitui o anterior.
- **FR-004**: Com o canal pronto e a capacidade `CAPABILITY_HEALTH` negociada, o relógio DEVE enviar lotes de até 50 itens, um lote por vez, esperando o `HealthAck` por até 30 s, e remover só os `sync_id` confirmados.
- **FR-005**: O relógio DEVE tentar enviar quando o canal fica pronto, quando entram itens novos (com espera de 60 s para juntar itens) e a cada 15 minutos enquanto houver fila.
- **FR-006**: O app iOS DEVE pedir autorização de escrita no HealthKit para os tipos de [docs/saude.md](../../docs/saude.md), gravar cada amostra com `HKMetadataKeySyncIdentifier` e `HKMetadataKeySyncVersion` e responder `HealthAck` só depois de gravar (ou de ignorar por preferência ou recusa de versão).
- **FR-007**: O app iOS DEVE aplicar a escolha de fonte por tipo para passos, calorias ativas e distância (padrão: relógio).
- **FR-008**: O app iOS DEVE manter um histórico das últimas 50 sincronizações (data, quantidade por tipo, erros).
- **FR-009**: A tela de saúde do relógio DEVE mostrar as permissões, o tamanho da fila e a data do último ack.
- **FR-010**: Itens com mais de 30 dias DEVEM sair da fila.

### Key Entities

- **Item da fila**: `sync_id`, `sync_version`, tipo, início, fim, valor, fonte, data de entrada e envelope serializado (SQLite no relógio).
- **Preferência de fonte**: tipo → fonte (UserDefaults no iOS).
- **Registro de sincronização**: data, contagem por tipo, erros (iOS).

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Num dia de uso, os passos do Crossbeat no Apple Health diferem em no máximo 5% dos passos do Health Services no relógio.
- **SC-002**: Zero amostras duplicadas no Apple Health depois de 10 quedas de link forçadas durante o envio.
- **SC-003**: Depois de 2 horas fora de alcance, o período chega completo ao Apple Health em até 15 minutos da volta.

## Assumptions

- O monitoramento passivo entrega dados em lotes, em intervalos que o sistema decide; o atraso de até 15 minutos aceita isso.
- No Wear OS 7, a FC usa `android.permission.health.READ_HEART_RATE` e a leitura em segundo plano usa `READ_HEALTH_DATA_IN_BACKGROUND`; passos e calorias usam `ACTIVITY_RECOGNITION`. A combinação exata é validada no hardware (risco 5 da validação).
- Treinos iniciados no relógio pelo app do Crossbeat (`ExerciseClient`) ficam fora desta spec: os treinos chegam pelo Samsung Health na spec 004.
