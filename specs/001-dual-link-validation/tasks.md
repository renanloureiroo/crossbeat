---

description: "Lista de tarefas da validação da conexão dupla"
---

# Tasks: Validação da conexão dupla

**Input**: documentos de design em `/specs/001-dual-link-validation/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md), [data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: sem testes automatizados (FR-023). A verificação de cada história é um experimento em hardware real, descrito em [quickstart.md](quickstart.md).

**Organization**: as tarefas são agrupadas por história de usuário. Cada fase termina com uma tarefa de hardware que produz a evidência da história.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: pode rodar em paralelo (arquivos diferentes, sem dependência de tarefa incompleta)
- **[Story]**: história de usuário da spec (US1 a US5)
- **(hardware)**: tarefa manual, feita pelo desenvolvedor com os aparelhos reais. Um agente de IA não consegue executá-la; ele só prepara o que ela precisa

## Path Conventions

Os caminhos usam estes prefixos:

| Prefixo | Caminho real |
|---|---|
| `PROTO/` | `prototypes/001-dual-link-validation/` |
| `WEAR/` | `prototypes/001-dual-link-validation/wear-probe/app/src/main/kotlin/dev/crossbeat/probe/` |
| `IOS/` | `prototypes/001-dual-link-validation/ios-probe/CrossbeatProbe/` |
| `EVID/` | `specs/001-dual-link-validation/evidence/` |

Ao citar um campo do modelo, a forma é `data-model.md` → `Entidade.campo`. Os valores permitidos estão lá e não são repetidos aqui.

---

## Phase 1: Setup (infraestrutura compartilhada)

**Purpose**: criar a estrutura do protótipo descartável e os dois projetos vazios.

- [X] T001 Criar `PROTO/README.md` avisando que o código é descartável, que não é base de `wear/` nem de `ios/` (FR-023) e apontando para `specs/001-dual-link-validation/`
- [X] T002 Acrescentar `prototypes/001-dual-link-validation/logs/` ao `.gitignore` da raiz e criar `PROTO/logs/.gitkeep` fora da regra
- [X] T003 [P] Criar o projeto Gradle do relógio em `PROTO/wear-probe/` (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`) com `applicationId` `dev.crossbeat.probe`, `compileSdk`/`targetSdk` 36 e Compose for Wear OS, confirmando as versões estáveis de research.md R13 antes de fixá-las
- [X] T004 [P] Criar o projeto Xcode do iPhone em `PROTO/ios-probe/CrossbeatProbe.xcodeproj` com alvo iOS 17, identificador `dev.crossbeat.probe` e `IOS/Info.plist` contendo `NSBluetoothAlwaysUsageDescription`
- [X] T005 [P] Criar `EVID/sessions/_template.md` com a ficha da sessão descrita em contracts/session-report.md (cabeçalho, observações), a tabela de verificações com os campos de `data-model.md` → `Verificação do lado Android.at`, `Verificação do lado Android.officialAppConnected`, `Verificação do lado Android.androidNotificationArrived`, `Verificação do lado Android.healthSynced` e `Verificação do lado Android.notes`, e a tabela de desconexões com `data-model.md` → `Desconexão do lado Android.at`, `Desconexão do lado Android.cause`, `Desconexão do lado Android.attributable` e `Desconexão do lado Android.basis`

---

## Phase 2: Foundational (pré-requisitos de todas as histórias)

**Purpose**: o registro de eventos, a sessão de teste e o serviço em primeiro plano. Sem isso, nenhum experimento gera evidência.

**⚠️ CRITICAL**: nenhuma história começa antes desta fase.

- [X] T006 Implementar a escrita do registro em `WEAR/log/EventLog.kt` conforme contracts/event-log.md: arquivo JSONL por sessão, campos comuns (`v`, `seq`, `ts`, `up`, `boot`, `type`), `flush` e `fsync` por linha, arquivo `idle.jsonl` fora de sessão e espelho no `logcat` com a tag `CrossbeatProbe`
- [X] T007 Implementar a sessão de teste em `WEAR/log/Session.kt`, com os campos de `data-model.md` → `Sessão de teste.sessionId`, `Sessão de teste.kind`, `Sessão de teste.topology`, `Sessão de teste.strategy`, `Sessão de teste.iosAppRole` e `Sessão de teste.iosAppState`, a regra de uma única sessão aberta e a persistência da sessão aberta em disco; gravar `session_start` e `session_end`
- [X] T008 Implementar o foreground service em `WEAR/LinkService.kt` (tipo `connectedDevice`, notificação fixa, evento `service_start`, `heartbeat` a cada 60 s com `linkState`, `battery`, `charging` e `powerSave`) e declarar o serviço e as permissões de research.md R8 em `PROTO/wear-probe/app/src/main/AndroidManifest.xml`
- [X] T009 Implementar a tela única em `WEAR/MainActivity.kt`: pedido das permissões de Bluetooth e de notificações no primeiro uso com um texto curto, iniciar e encerrar sessão escolhendo os campos de T007, escolha única do celular Android numa lista dos aparelhos pareados (guardada só no relógio), botão de marcação (`marker` com `label`) e lista dos últimos eventos
- [X] T010 [P] Implementar a base de `PROTO/tools/analyze.py` conforme contracts/session-report.md: argumentos e códigos de saída, leitura do JSONL ignorando linha final incompleta e campos desconhecidos, ordenação por `boot` e `up`, seção "Sessão" e seção "Cobertura do registro" (lacunas acima de 180 s, reinícios e o resultado da SC-001 pela regra de `data-model.md` → `Sessão de teste`: 8 horas ou mais e nenhuma lacuna acima de 5 minutos)
- [X] T011 (hardware) Instalar o `wear-probe` no relógio, iniciar e encerrar uma sessão curta, copiar o arquivo com o comando de contracts/event-log.md para `PROTO/logs/` e conferir com `PROTO/tools/analyze.py` que há `service_start`, batimentos sem lacuna e `session_end`

**Checkpoint**: o relógio grava e o Mac lê. As histórias podem começar.

---

## Phase 3: User Story 1 - Receber notificações do iPhone com o relógio ainda pareado com o Android (Priority: P1) 🎯 MVP

**Goal**: estabelecer um link pareado e criptografado com o iPhone e registrar em tempo real os eventos do ANCS, com o relógio ainda pareado e conectado ao Android.

**Independent Test**: quickstart.md, Experimentos 1 e 2 (forma B). Gerar uma notificação no iPhone, vê-la no registro do relógio e confirmar no app oficial que o relógio segue conectado ao Android.

### Gate de risco: a forma A é possível?

- [X] T012 [P] [US1] Definir os UUIDs e nomes de contracts/ble-link.md em `WEAR/link/BleIds.kt`
- [X] T013 [US1] Implementar o anúncio da forma A em `WEAR/link/PeripheralAdvertiser.kt` (anúncio legado e conectável, *service solicitation* do ANCS, nome `CB-Probe` no *scan response*, sem ciclos de liga e desliga) gravando `advertise_result`, e ligar um botão "Anunciar (forma A)" em `WEAR/MainActivity.kt`
- [X] T014 [US1] (hardware) Executar o Experimento 1 de quickstart.md com o Android conectado e registrar o resultado e a leitura dele em `EVID/sessions/experimento-1-anuncio.md`

### Implementação do link e do ANCS (forma B)

- [X] T015 [US1] Implementar a máquina de estados do link em `WEAR/link/LinkStateMachine.kt` com os estados e transições de `data-model.md` → `Link com o iPhone.state`, expondo o estado atual e `Link com o iPhone.since`, e gravando os eventos de `data-model.md` → `Evento de link.type` com `Link com o iPhone.role` e `Evento de link.reason`
- [X] T016 [US1] Implementar o bond em `WEAR/link/BondManager.kt`: `createBond()` quando não há bond nem pareamento em curso, escuta de `ACTION_BOND_STATE_CHANGED` filtrada para o iPhone, eventos `bond_state` e `pairing_failed`, e guarda do endereço do aparelho pareado (`data-model.md` → `Link com o iPhone.peer`) só no relógio
- [X] T017 [US1] Implementar a conexão da forma B em `WEAR/link/CentralConnector.kt`: scan com filtro pelo UUID do serviço do protótipo e cliente GATT direto com `TRANSPORT_LE`, conforme contracts/ble-link.md
- [X] T018 [US1] Implementar a sequência comum depois de conectar em `WEAR/link/GattSession.kt`, conforme contracts/ble-link.md: descoberta, espera e novas tentativas depois do bond, assinatura do *Service Changed*, do Data Source e do Notification Source, `link_ready` com `mtu`, e a tabela de falhas (incluindo `ancs-not-found`)
- [X] T019 [P] [US1] Implementar a leitura do Notification Source em `WEAR/ancs/NotificationSourceParser.kt` e gravar `ancs_event` com os campos de `data-model.md` → `Evento de notificação.event`, `Evento de notificação.category`, `Evento de notificação.uid` e `Evento de notificação.flags`
- [X] T020 [US1] Implementar o pedido de atributos em `WEAR/ancs/AttributeFetcher.kt` (Control Point e remontagem do Data Source, só para eventos `added`) gravando `ancs_attrs` com `data-model.md` → `Evento de notificação.appId` e `Evento de notificação.testSeq`, ou `ancs_attrs_failed`, e aplicando a regra de privacidade de contracts/ble-link.md
- [X] T021 [US1] Integrar T015 a T020 em `WEAR/LinkService.kt` e mostrar em `WEAR/MainActivity.kt` o estado do link, desde quando e um botão "Conectar (forma B)" (FR-003)
- [X] T022 [P] [US1] Implementar as notificações de teste em `IOS/TestNotifier.swift`: pedido de permissão e agendamento de N notificações locais `CB-IOS #NNNN` com intervalo configurável, respeitando o limite de 64 pendentes e mostrando a hora da primeira; rajada de 20 notificações em 1 minuto; e reagendamento de uma notificação já entregue com o mesmo identificador (research.md R10)
- [X] T023 [P] [US1] Implementar o papel `link-peripheral` em `IOS/PeripheralLink.swift`: `CBPeripheralManager` anunciando o serviço do protótipo com a característica de informação, conforme contracts/ble-link.md
- [X] T024 [US1] Implementar a tela única em `IOS/ContentView.swift` e `IOS/ProbeApp.swift`: escolha do papel conforme `data-model.md` → `Sessão de teste.iosAppRole`, estado do Bluetooth e botão para agendar as notificações de teste
- [X] T025 [US1] Acrescentar a `PROTO/tools/analyze.py` as seções "Link com o iPhone" (tempo em `ready`, quedas) e "Notificações do iPhone", usando as derivações de `data-model.md` → `Evento de link` e as três classes de `data-model.md` → `Evento de notificação` (entregue ao vivo, recuperada na reconexão, nunca vista); com `--ios-start` e `--ios-interval`, separar as notificações geradas durante uma queda e calcular o percentual da SC-005 só sobre as geradas com o link ativo
- [X] T026 [US1] (hardware) Executar o Experimento 2 de quickstart.md pela forma B, com a recusa do pareamento, o reagendamento e a rajada, e registrar a ficha em `EVID/sessions/`, incluindo o que aconteceu com o aviso de compartilhamento de notificações e com o app oficial no Android

**Checkpoint**: se a forma B chega a `link_ready` com o Android conectado, a hipótese central tem a primeira evidência. Se nenhuma forma chegar (ver também a Fase 6), a validação vai direto para a Fase 7 (plano B) e para a Fase 8.

---

## Phase 4: User Story 2 - Confirmar que o lado Android segue intacto (Priority: P1)

**Goal**: medir, de forma automática e manual, se o pareamento oficial continua funcionando enquanto o link com o iPhone está ativo.

**Independent Test**: quickstart.md, Experimento 0. Numa sessão de controle sem o iPhone, todas as notificações `CB-AND` enviadas aparecem no relatório e o número de desconexões do Android fica conhecido.

- [X] T027 [P] [US2] Implementar o monitor do link com o Android em `WEAR/companion/CompanionLinkMonitor.kt`: escuta de `ACTION_ACL_CONNECTED` e `ACTION_ACL_DISCONNECTED` só para o celular Android escolhido em T009, gravando `companion_link` com `data-model.md` → `Evento do lado Android.state`
- [X] T028 [P] [US2] Implementar a leitura das notificações espelhadas em `WEAR/companion/AndroidNotificationListener.kt` (`NotificationListenerService` que grava `android_notification` com `data-model.md` → `Evento do lado Android.testSeq`, só para títulos `CB-AND #NNNN`) e declará-la em `PROTO/wear-probe/app/src/main/AndroidManifest.xml`
- [X] T029 [P] [US2] Implementar `PROTO/tools/android-notify.sh` conforme contracts/session-report.md (intervalo, quantidade, hora de cada envio e total ao final)
- [X] T030 [US2] Iniciar o monitor da T027 a partir de `WEAR/LinkService.kt` e mostrar em `WEAR/MainActivity.kt` o estado atual do link com o Android
- [X] T031 [US2] Acrescentar a `PROTO/tools/analyze.py` as seções "Notificações do Android" e "Link com o Android"
- [ ] T032 [US2] (hardware) Executar o Experimento 0 de quickstart.md (sessão `control` de 4 horas) e registrar a ficha em `EVID/sessions/`, com as verificações anotadas na ficha de T005; se alguma das três medições automáticas não funcionar, adotar a alternativa de research.md R11 e anotar a troca

### Ajuste depois do Experimento 0 (research.md R11, resultado no hardware)

- [X] T056 [US2] Criar o app descartável `PROTO/android-notifier/` (Kotlin, um único `Activity` com ícone), que agenda N notificações `CB-AND #NNNN` com intervalo configurável, etiqueta `cbandNNNN` e id igual ao número, e mostra a hora da primeira
- [X] T057 [US2] Contar as `CB-AND` espelhadas: `PROTO/tools/count-mirrored.sh` lista o painel da Samsung no relógio pelo `adb` e o `PROTO/tools/analyze.py` recebe o total em `--android-received`. (A leitura do `logcat` dentro do relógio foi tentada e descartada: o Wear OS 7 nega o acesso sem mostrar a aprovação; research.md R11.)
- [X] T058 [US2] (hardware) Conferir com 3 notificações que o app T056 é espelhado e que a T057 conta as três, antes da sessão de 8 horas (T046)

**Checkpoint**: existe uma linha de base do lado Android. A partir daqui, toda desconexão pode ser classificada conforme `data-model.md` → `Desconexão do lado Android`.

---

## Phase 5: User Story 3 - Medir a estabilidade e a reconexão do link (Priority: P2)

**Goal**: o link volta sozinho depois de perda de alcance, de desligar e religar o Bluetooth e de reiniciar o relógio, e o registro permite medir cada reconexão.

**Independent Test**: quickstart.md, Experimento 3, para a forma B com o app do iPhone sustentando o link. Cada tipo de interrupção tem 5 tentativas com o tempo de reconexão no relatório.

- [X] T033 [US3] Implementar a reconexão em `WEAR/link/Reconnector.kt` com a estratégia `b-autoconnect` de research.md R7: retomada depois de `link_down`, retomada quando o Bluetooth do relógio religa (`adapter_state`), e parada com `bond_lost` quando o bond não existe mais
- [X] T034 [US3] Implementar `WEAR/BootReceiver.kt` e declará-lo em `PROTO/wear-probe/app/src/main/AndroidManifest.xml`: iniciar o serviço no boot, gravar `boot`, retomar a sessão aberta no mesmo arquivo e esperar o Bluetooth ficar pronto antes de reconectar (FR-009, FR-012)
- [X] T035 [US3] Pedir a isenção de otimização de bateria na primeira execução em `WEAR/MainActivity.kt` e acrescentar, por tentativa, as duas marcações de `data-model.md` → `Tentativa de interrupção.startedAt` e `Tentativa de interrupção.restoredAt` (`marker` com `phase` `start` e `restored`), com `Tentativa de interrupção.kind` e `Tentativa de interrupção.trial`
- [X] T036 [P] [US3] Acrescentar a `IOS/PeripheralLink.swift` o modo de segundo plano `bluetooth-peripheral` em `IOS/Info.plist` e a restauração de estado (`CBPeripheralManagerOptionRestoreIdentifierKey`)
- [X] T037 [US3] Acrescentar a `PROTO/tools/analyze.py` as seções "Reconexões", "Interrupções provocadas" (com `data-model.md` → `Tentativa de interrupção.recoveredInSeconds`, contado a partir de `Tentativa de interrupção.restoredAt`, e `Tentativa de interrupção.passed`) e "Bateria"
- [ ] T038 [US3] (hardware) Executar o Experimento 3 de quickstart.md para a forma B com o app do iPhone no papel `link-peripheral` em segundo plano e tela bloqueada, e registrar a ficha em `EVID/sessions/`, classificando cada desconexão do Android com `data-model.md` → `Desconexão do lado Android.cause`, `Desconexão do lado Android.attributable` e `Desconexão do lado Android.basis`

**Checkpoint**: sabe-se se a forma B se recupera sozinha quando há um app sustentando o link.

---

## Phase 6: User Story 4 - Decidir quem inicia a conexão e se é preciso um app no iPhone (Priority: P2)

**Goal**: completar a forma A, repetir os mesmos roteiros nas duas formas e nas três condições do app do iPhone, e chegar à forma recomendada.

**Independent Test**: quickstart.md, Experimentos 2 (forma A) e 3 (matriz completa). O resultado é uma comparação lado a lado das duas formas.

- [X] T039 [US4] Implementar a conexão recebida da forma A em `WEAR/link/IncomingConnector.kt`: `BluetoothGattServer` sem serviços próprios, parada do anúncio ao receber a conexão e cliente GATT sobre o mesmo aparelho, entregando a conexão a `WEAR/link/GattSession.kt` (pular se T014 mostrou que o relógio não anuncia com o Android conectado, e registrar o motivo em T045)
- [X] T040 [US4] Acrescentar a `WEAR/link/Reconnector.kt` as estratégias `a-advertise`, `a-outbound` e `b-scan` de research.md R7, gravando a estratégia em cada evento de link
- [X] T041 [US4] Permitir em `WEAR/MainActivity.kt` a escolha da forma e da estratégia ao iniciar a sessão, conforme `data-model.md` → `Sessão de teste.topology` e `Sessão de teste.strategy` (FR-004)
- [X] T042 [P] [US4] Implementar o papel `link-central` em `IOS/CentralLink.swift` conforme research.md R6: scan por serviços solicitados, `connect` pendente com exigência de ANCS e reconexão automática, modo `bluetooth-central` em `IOS/Info.plist`, restauração de estado e exibição de `ancsAuthorized`
- [X] T043 [US4] Garantir em `IOS/ProbeApp.swift` e `IOS/ContentView.swift` que o papel `notifier-only` não cria nenhum gerenciador de Bluetooth nem declara identificador de restauração, que trocar de papel encerra os gerenciadores, cancela as conexões pendentes e pede para reabrir o app (research.md R6), e mostrar na tela a versão do iOS e o papel ativo
- [ ] T044 [US4] (hardware) Executar o Experimento 2 de quickstart.md pela forma A, com a recusa do pareamento, o reagendamento e a rajada, se ela passou no Experimento 1, e registrar a ficha em `EVID/sessions/`
- [ ] T045 [US4] (hardware) Executar a matriz completa do Experimento 3 de quickstart.md (cada forma que funcionou × três condições do app do iPhone, mais os casos únicos: reinício do iPhone, um celular fora do alcance com o outro por perto, economia de bateria, carregador e remoção do bond), classificar cada desconexão do Android com `data-model.md` → `Desconexão do lado Android.cause`, `Desconexão do lado Android.attributable` e `Desconexão do lado Android.basis`, e escrever `EVID/comparison.md` com a comparação das formas (FR-015), a forma e a estratégia recomendadas e a resposta sobre o app no iPhone (FR-016)

**Checkpoint**: a forma recomendada e a condição do app do iPhone estão decididas e sustentadas por medições.

---

## Phase 7: Sessão de 8 horas e plano B (Priority: P2)

**Purpose**: a evidência final dos critérios SC-001, SC-002, SC-003 e SC-005 para a forma recomendada. Depende das Fases 3 a 6.

- [ ] T046 [US3] (hardware) Executar o Experimento 4 de quickstart.md (sessão `endurance` de 8 horas na forma recomendada, 48 notificações de teste de cada lado, verificações do Android a cada 2 horas) e registrar a ficha em `EVID/sessions/`, sem abrir o protótipo durante a sessão, com a tabela de critérios e a classificação de cada desconexão do Android por `data-model.md` → `Desconexão do lado Android.cause`, `Desconexão do lado Android.attributable` e `Desconexão do lado Android.basis`
- [ ] T047 [US3] (hardware, condicional) Só se a conexão dupla falhou ou ficou instável: executar o Experimento 4b de quickstart.md (sessão `switch`) e registrar em `EVID/sessions/` as quatro respostas do plano B (research.md R14)

---

## Phase 8: User Story 5 - Registrar o veredito e as decisões (Priority: P3)

**Goal**: quem ler só o repositório sabe se a conexão dupla é viável, quem inicia a conexão e se é preciso um app no iPhone.

**Independent Test**: ler apenas `docs/` e `EVID/verdict.md` e responder às três perguntas da SC-006, com as evidências.

- [X] T048 [US5] Escrever `EVID/verdict.md` no formato de contracts/session-report.md, com os campos de `data-model.md` → `Veredito.outcome`, `Veredito.recommendedTopology`, `Veredito.recommendedStrategy`, `Veredito.iosAppRequired`, `Veredito.criteria`, `Veredito.caveats`, `Veredito.whatFailed` e `Veredito.fallback`, aplicando as regras de decisão do modelo
- [X] T049 [US5] Criar `docs/adr/0005-iniciador-da-conexao-com-o-iphone.md` registrando quem inicia a conexão e se o app mínimo no iPhone é necessário, com link para `EVID/verdict.md` (FR-018)
- [X] T050 [US5] Atualizar o status de `docs/adr/0002-conexao-dupla-ble.md` para "aceita" ou "rejeitada" e, se "rejeitada", trocar a alternativa das consequências pela alternância entre Android e iOS (FR-019)
- [X] T051 [US5] Substituir em `docs/arquitetura.md` a seção "Questão em aberto: quem inicia a conexão com o iPhone" pela decisão, e ajustar as responsabilidades de `ios/` se o veredito mudar o papel do app (FR-019)
- [ ] T052 [US5] (condicional) Só se o veredito adotar o plano B: criar `docs/adr/0006-alternancia-entre-android-e-ios.md`, como exige o princípio I da constituição

**Checkpoint**: a validação está concluída (SC-006 e SC-007), qualquer que seja o veredito.

---

## Phase 9: Polish & Cross-Cutting Concerns

**Purpose**: fechar a validação sem deixar resto.

- [ ] T053 [P] Conferir que nenhum arquivo de `EVID/` contém endereço Bluetooth, identificador de app que não seja `dev.crossbeat.probe` ou conteúdo de notificação, e que `PROTO/logs/` não está versionado (FR-021)
- [ ] T054 [P] Atualizar `PROTO/README.md` com o estado final (o que foi testado, onde está o veredito) e `docs/README.md` se ele listar as ADRs
- [ ] T055 (hardware) Remover o protótipo do relógio e do iPhone e apagar o bond entre eles, a menos que a próxima spec vá reutilizá-lo

---

## Encerramento antecipado (2026-11-27)

O desenvolvedor encerrou a validação depois dos Experimentos 1 e 2 (forma B), com veredito preliminar "viável com ressalvas" ([evidence/verdict.md](evidence/verdict.md)). Situação das tarefas abertas:

| Tarefa | Situação |
|---|---|
| T046 | Sessão passiva de 8 horas, sem intervenção, para confirmar ou ajustar o veredito |
| T032, T038, T044, T045 | Adiadas: viram riscos assumidos, medidos no produto (ADR 0005, "Consequências") |
| T047, T052 | Não se aplicam: a conexão dupla não falhou |
| T053, T054, T055 | Fazer depois da T046 |

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Fase 1)**: sem dependências.
- **Foundational (Fase 2)**: depende da Fase 1 e bloqueia todas as histórias.
- **US1 (Fase 3)**: depende da Fase 2.
- **US2 (Fase 4)**: depende da Fase 2. Não depende da US1.
- **US3 (Fase 5)**: depende da US1 (precisa de um link para derrubar).
- **US4 (Fase 6)**: depende da US1 e da US3 (reaproveita a sequência do GATT e o reconector).
- **Sessão de 8 horas (Fase 7)**: depende das Fases 3 a 6.
- **US5 (Fase 8)**: depende da Fase 7, ou de um resultado "inviável" em qualquer fase anterior.
- **Polish (Fase 9)**: depende da Fase 8.

### Ordem recomendada dos experimentos

A US1 e a US2 têm a mesma prioridade. A ordem que respeita o risco é:

1. T014 (o relógio anuncia com o Android conectado?), assim que a T013 estiver pronta.
2. T032 (sessão de controle), antes de qualquer link com o iPhone, para a linha de base ficar limpa.
3. T026, T038, T044, T045, T046, nessa ordem.

### Pontos de parada

| Tarefa | Resultado | Para onde ir |
|---|---|---|
| T014 | O relógio não anuncia com o Android conectado | A forma A é registrada como inviável; pular T039 e T044 |
| T026 e T044 | Nenhuma forma chega a `link_ready` | T047, depois Fase 8 com veredito "inviável" |
| T045 ou T046 | O link causa desconexões atribuíveis do Android | T047, depois Fase 8 |

### Within Each User Story

- A máquina de estados (T015) vem antes do bond, do conector e da sessão GATT.
- O código vem antes da tarefa de hardware da mesma fase.
- As seções de `PROTO/tools/analyze.py` (T010, T025, T031, T037) são sequenciais entre si, porque mexem no mesmo arquivo.
- As tarefas que mexem em `WEAR/MainActivity.kt` (T009, T013, T021, T030, T035, T041) e em `WEAR/LinkService.kt` (T008, T021, T030) também são sequenciais.

### Parallel Opportunities

- Fase 1: T003, T004 e T005.
- Fase 2: T010 em paralelo com T006 a T009.
- US1: T012, T019, T022 e T023 em paralelo com o restante; o lado iOS (T022 a T024) inteiro em paralelo com o lado do relógio.
- US2: T027, T028 e T029.
- US3: T036 em paralelo com T033 a T035.
- US4: T042 em paralelo com T039 a T041.
- A US2 inteira pode andar em paralelo com a US1.

---

## Parallel Example: User Story 1

```bash
# Lado do iPhone, em paralelo com o lado do relógio:
Task: "Implementar as notificações de teste em IOS/TestNotifier.swift"
Task: "Implementar o papel link-peripheral em IOS/PeripheralLink.swift"

# No relógio, em paralelo com a máquina de estados:
Task: "Definir os UUIDs em WEAR/link/BleIds.kt"
Task: "Implementar a leitura do Notification Source em WEAR/ancs/NotificationSourceParser.kt"
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Fase 1 e Fase 2.
2. T012 a T014: o gate da forma A, que custa pouco e pode mudar o resto do plano.
3. T015 a T026: o link pela forma B e o ANCS.
4. **Parar e validar**: com `link_ready` e o app oficial conectado, a hipótese tem a primeira evidência. Sem isso, não vale construir a reconexão.

### Incremental Delivery

1. Fundação → o relógio grava e o Mac lê.
2. US1 → o link existe e recebe o ANCS.
3. US2 → o lado Android é medido, com linha de base.
4. US3 → o link se recupera sozinho.
5. US4 → as duas formas comparadas e a decisão sobre o app do iPhone.
6. Sessão de 8 horas → os critérios de sucesso.
7. US5 → veredito, ADRs e arquitetura.

Cada passo pode encerrar a validação com um veredito, e nenhum passo depende de código de produto.

---

## Notes

- O relógio nunca é despareado do Android em nenhuma tarefa (FR-002).
- As tarefas marcadas com (hardware) são do desenvolvedor. Um agente pode preparar a ficha e os comandos, mas a evidência só vale se vier dos aparelhos reais (FR-020).
- O código do protótipo não é copiado para `wear/` nem para `ios/` (FR-023).
- Mensagens de commit e identificadores em inglês; documentação e fichas em português.
