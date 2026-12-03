# Feature Specification: Buscar aparelho, câmera, contatos, filtros e complicações

**Feature Branch**: `005-companion-extras`

**Created**: 2026-11-27

**Status**: Draft

**Input**: User description: "Recursos que completam a paridade com o Merge: buscar o iPhone pelo relógio e o relógio pelo iPhone, controle remoto da câmera do iPhone, contatos do iPhone no relógio, filtro de notificações por app, bateria de um aparelho no outro e complicações para o mostrador."

## Contexto

Tudo passa pelo serviço do Crossbeat ([docs/protocolo.md](../../docs/protocolo.md)) usando o canal da [spec 002](../002-iphone-link-mvp/). Mostrador próprio não faz parte: o Crossbeat oferece complicações que qualquer mostrador compatível pode usar.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Buscar o iPhone e buscar o relógio (Priority: P1)

No relógio, "Buscar iPhone" faz o iPhone tocar alto até o usuário parar (no relógio ou no iPhone). No iPhone, "Buscar relógio" faz o relógio vibrar e tocar em tela cheia.

**Why this priority**: é o extra mais usado.

**Independent Test**: com o iPhone bloqueado e o app em segundo plano, buscar o iPhone pelo relógio; depois buscar o relógio pelo iPhone.

**Acceptance Scenarios**:

1. **Given** o link ativo, **When** o usuário toca em "Buscar iPhone", **Then** o iPhone toca em até 3 segundos, mesmo com o app em segundo plano, e o relógio mostra "Parar".
2. **Given** o iPhone tocando, **When** o usuário toca em "Parar" no relógio ou no iPhone, **Then** o som para nos dois estados.
3. **Given** o link ativo, **When** o usuário toca em "Buscar relógio" no iPhone, **Then** o relógio abre uma tela cheia que vibra e toca até ser dispensada.

---

### User Story 2 - Filtrar notificações por app (Priority: P1)

O usuário escolhe quais apps do iPhone podem aparecer no relógio, no relógio ou no app iOS.

**Why this priority**: sem filtro, o relógio fica barulhento demais para uso diário.

**Independent Test**: silenciar um app e conferir que as notificações dele param de aparecer no relógio e continuam no iPhone.

**Acceptance Scenarios**:

1. **Given** apps já vistos pelo relógio, **When** o usuário abre "Apps" no relógio, **Then** vê a lista com um interruptor por app.
2. **Given** a mesma lista no app iOS, **When** o usuário silencia um app, **Then** o relógio passa a ignorar as notificações dele.
3. **Given** um app silenciado, **When** chega uma chamada pelo telefone, **Then** a chamada aparece mesmo assim (chamadas não são filtradas).

---

### User Story 3 - Controle remoto da câmera (Priority: P2)

O relógio dispara a **Câmera nativa do iPhone**: com o app Câmera aberto no iPhone, o botão do relógio manda o comando "volume +" pelo AMS, que a Câmera trata como o botão de disparo (foto, ou iniciar e parar o vídeo). O timer de 3 ou 10 segundos conta no relógio. Esse é o modo padrão (decisão de 2026-11-27).

A câmera do próprio Crossbeat continua como segundo modo: com o app Crossbeat aberto na câmera, o relógio mostra o **preview ao vivo** do visor, dispara, troca de câmera e mostra a miniatura da última foto. O preview só existe nesse modo, porque o iOS não deixa outro app ver o visor da Câmera da Apple.

**Why this priority**: útil, mas de uso ocasional.

**Independent Test**: apoiar o iPhone, abrir a Câmera da Apple e tirar 3 fotos pelo relógio; repetir com a câmera do Crossbeat; conferir na Fototeca.

**Acceptance Scenarios**:

0. **Given** o link ativo e a Câmera da Apple aberta no iPhone, **When** o usuário toca em disparar no relógio (modo "Câmera do iPhone"), **Then** o iPhone tira a foto, sem depender do app Crossbeat no iPhone.
1. **Given** o app iOS em primeiro plano, **When** o usuário escolhe o modo "Câmera do Crossbeat" no relógio, **Then** o iPhone mostra a câmera e o relógio mostra o botão de disparo.
2. **Given** a câmera pronta, **When** o usuário dispara, **Then** o iPhone salva a foto na Fototeca e o relógio mostra a miniatura.
3. **Given** o app iOS em segundo plano, **When** o usuário abre "Câmera" no relógio, **Then** o relógio pede para abrir o Crossbeat no iPhone (o iOS só permite a câmera em primeiro plano).

---

### User Story 4 - Contatos no relógio (Priority: P2)

O usuário escolhe no app iOS um grupo de contatos (ou "Todos", até 200). O relógio mostra a lista; tocar num número pede ao iPhone para ligar, e o iPhone mostra uma notificação que inicia a chamada com um toque.

**Why this priority**: paridade com o Merge, com a limitação de que o iOS não deixa um app em segundo plano discar.

**Independent Test**: sincronizar um grupo, tocar num contato no relógio e iniciar a chamada pela notificação no iPhone.

**Acceptance Scenarios**:

1. **Given** um grupo escolhido, **When** o usuário abre "Contatos" no relógio, **Then** ele vê os contatos do grupo, com os números.
2. **Given** a lista no relógio, **When** o usuário toca num número, **Then** o iPhone mostra uma notificação "Ligar para <nome>", e tocar nela inicia a chamada.

---

### User Story 5 - Bateria e complicações (Priority: P3)

O app iOS mostra a bateria do relógio. O relógio oferece duas complicações: bateria do iPhone e estado da conexão com o iPhone.

**Why this priority**: conveniência.

**Independent Test**: adicionar as duas complicações a um mostrador e desligar o Bluetooth do iPhone.

**Acceptance Scenarios**:

1. **Given** o link ativo, **When** a bateria de um lado muda 5 pontos ou o carregador é conectado, **Then** o outro lado mostra o valor novo.
2. **Given** a complicação de conexão, **When** o link cai, **Then** ela mostra "desconectado" em até 1 minuto.

### Edge Cases

- Buscar iPhone com o link caído: o relógio mostra "iPhone fora de alcance".
- O iOS não deixa tocar som em segundo plano sem sessão de áudio: o app iOS usa sessão de áudio `playback` (modo `audio`) e, se falhar, uma notificação local com som.
- Contato sem número: não é enviado.
- Miniatura maior que 8 KiB: é reduzida antes de enviar.
- Filtro com um app que o relógio nunca viu: é guardado mesmo assim.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Os dois lados DEVEM tratar `FindDevice` (tocar/parar), com tela cheia e vibração no relógio e som em volume máximo da sessão de áudio no iPhone, por até 60 s.
- **FR-002**: O relógio DEVE guardar os apps vistos pelo ANCS (id e nome) e a lista de silenciados (DataStore), aplicar o filtro a toda notificação que não seja `IncomingCall`, mandar `AppCatalog` ao iOS quando a lista mudar e aplicar o `NotificationFilter` recebido.
- **FR-003**: O app iOS DEVE mostrar a câmera (AVFoundation) com o app em primeiro plano, aceitar `CameraCommand` (abrir, disparar com timer, trocar, fechar), salvar na Fototeca e responder `CameraState` com miniatura de até 8 KiB.
- **FR-004**: O app iOS DEVE ler os contatos do grupo escolhido (Contacts), mandar `ContactsList` em páginas de até 20 e, ao receber `CallContact`, mostrar uma notificação local que abre `tel:` ao ser tocada.
- **FR-005**: O relógio DEVE pedir os contatos ao abrir a tela e mostrar a última lista recebida (só em memória e DataStore, sem mandar para outro lugar).
- **FR-006**: Os dois lados DEVEM mandar `DeviceStatus` no início da sessão e quando a bateria mudar 5 pontos ou o carregador for ligado ou desligado.
- **FR-007**: O relógio DEVE oferecer as complicações "Bateria do iPhone" (`RANGED_VALUE`, `SHORT_TEXT`) e "Conexão com o iPhone" (`SHORT_TEXT`, `MONOCHROMATIC_IMAGE`), atualizadas quando o estado muda.
- **FR-008**: Cada recurso só aparece ativo quando a capacidade correspondente foi negociada no `Hello`.
- **FR-010**: No modo "Câmera do Crossbeat", o relógio DEVE pedir o preview (`PREVIEW_ON`/`PREVIEW_OFF`) enquanto a tela está visível e mostrar os quadros `CameraPreview` recebidos; o app iOS DEVE mandá-los conforme [docs/protocolo.md](../../docs/protocolo.md) (JPEG quadrado de até 240 px e 5 KiB, melhor esforço, até 5 quadros por segundo).
- **FR-009**: A tela de câmera do relógio DEVE abrir no modo "Câmera do iPhone", que envia `VolumeUp` pelo Remote Command do AMS (com timer opcional contado no relógio), só depende do link com o iPhone e mostra a instrução "Abra a Câmera no iPhone". Se o iPhone recusar o comando, a tela avisa e oferece o modo "Câmera do Crossbeat". Fora da Câmera, o comando só aumenta o volume.

### Key Entities

- **App visto**: id do ANCS, nome, silenciado (DataStore do relógio).
- **Contato**: id, nome, números (memória e DataStore do relógio; grupo escolhido em UserDefaults no iOS).
- **Bateria do par**: porcentagem, carregando, data (memória e DataStore).

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: O iPhone toca em até 3 s em 10 de 10 buscas, com o app em segundo plano e a tela bloqueada.
- **SC-002**: Nenhuma notificação de app silenciado aparece no relógio num dia de uso.
- **SC-003**: 10 de 10 fotos disparadas pelo relógio salvas na Fototeca.

## Assumptions

- O modo de segundo plano `audio` é aceito para o uso de buscar aparelho em distribuição pessoal; uma revisão da App Store pode exigir outra solução.
- O iOS não permite iniciar uma chamada a partir de um app em segundo plano; a notificação local é o caminho possível.
- A Câmera da Apple trata o "volume +" recebido pelo AMS como o botão de disparo. Isso ainda não foi medido no hardware (T021); se não funcionar, o modo padrão volta a ser a câmera do Crossbeat.
