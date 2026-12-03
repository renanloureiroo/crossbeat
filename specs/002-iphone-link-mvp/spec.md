# Feature Specification: Link com o iPhone, notificações, chamadas e música

**Feature Branch**: `002-iphone-link-mvp`

**Created**: 2026-11-27

**Status**: Draft

**Input**: User description: "Produto mínimo: o relógio pareado com o Android se conecta ao iPhone pelo app Crossbeat iOS, mostra as notificações do iPhone, permite atender e recusar chamadas e controla a música, com reconexão sozinha e sobrevivendo a reboot."

## Contexto

A [spec 001](../001-dual-link-validation/) mostrou que a conexão dupla é viável com ressalvas e a [ADR 0005](../../docs/adr/0005-iniciador-da-conexao-com-o-iphone.md) decidiu a forma: o app iOS anuncia o serviço do Crossbeat, e o relógio escaneia, conecta, faz o bond e assina o ANCS e o AMS. Esta spec transforma isso em produto, escrito do zero em `wear/` e `ios/` (o protótipo não é base de código).

O usuário é quem usa iPhone no dia a dia e tem um Galaxy Watch pareado com um Android.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Parear o relógio com o iPhone (Priority: P1)

Com o app Crossbeat aberto no iPhone, o usuário abre o Crossbeat no relógio e toca em "Parear iPhone". O relógio encontra o iPhone, os dois pedem a confirmação do pareamento, e o iOS pede a permissão de compartilhar notificações. A partir daí, o link se mantém e volta sozinho.

**Why this priority**: sem o link não existe nenhum outro recurso.

**Independent Test**: parear com o relógio conectado ao Android e conferir, nos dois apps, o estado "Conectado"; conferir no Galaxy Wearable que o relógio segue conectado ao Android.

**Acceptance Scenarios**:

1. **Given** o relógio pareado com o Android e o app iOS aberto, **When** o usuário toca em "Parear iPhone" no relógio, **Then** o relógio mostra o iPhone encontrado, conecta, o iOS pede a confirmação do pareamento e, depois de aceita, os dois apps mostram "Conectado".
2. **Given** o pareamento feito, **When** o iOS mostra o aviso de compartilhar notificações e o usuário permite, **Then** o relógio passa a receber as notificações sem que o usuário precise refazer nada.
3. **Given** o link ativo, **When** o iPhone sai do alcance e volta, ou o Bluetooth de um dos lados é desligado e religado, **Then** o link volta sozinho.
4. **Given** o link configurado, **When** o relógio é reiniciado, **Then** o link volta sem que o usuário abra o app.
5. **Given** o link configurado, **When** o usuário toca em "Esquecer iPhone" no relógio, **Then** o relógio desfaz o bond, para de reconectar e volta para a tela de pareamento.

---

### User Story 2 - Ver as notificações do iPhone no relógio (Priority: P1)

Cada notificação que chega no iPhone aparece no relógio com o nome do app, o título e o texto. O usuário pode dispensá-la ou usar a ação do próprio iOS (por exemplo, "Marcar como lida") pelo relógio. Quando a notificação some no iPhone, ela some no relógio.

**Why this priority**: é o recurso mais usado e o motivo principal do produto.

**Independent Test**: enviar mensagens de dois apps ao iPhone e conferir o conteúdo no relógio; dispensar no relógio e conferir no iPhone; apagar no iPhone e conferir no relógio.

**Acceptance Scenarios**:

1. **Given** o link ativo, **When** chega uma notificação no iPhone, **Then** o relógio mostra uma notificação com o nome do app, o título e o texto em até 5 segundos.
2. **Given** uma notificação mostrada, **When** o usuário a dispensa no relógio, **Then** o relógio envia a ação negativa ao iOS.
3. **Given** uma notificação com ação positiva no iOS, **When** o usuário toca nela no relógio, **Then** o relógio envia a ação positiva.
4. **Given** uma notificação mostrada, **When** ela é removida no iPhone, **Then** ela some do relógio.
5. **Given** o link é restabelecido, **When** o iOS reenvia as notificações existentes (flag `PreExisting`), **Then** o relógio não vibra de novo por elas.

---

### User Story 3 - Atender e recusar chamadas (Priority: P1)

Quando o iPhone recebe uma chamada, o relógio vibra e mostra uma tela cheia com o nome de quem liga e os botões Atender e Recusar. O áudio continua no iPhone.

**Why this priority**: recusar ou atender sem tirar o iPhone do bolso é parte da paridade mínima.

**Independent Test**: ligar para o iPhone e usar cada botão no relógio; conferir a chamada perdida.

**Acceptance Scenarios**:

1. **Given** o link ativo, **When** o iPhone recebe uma chamada, **Then** o relógio mostra a tela de chamada com o nome ou o número em até 3 segundos.
2. **Given** a tela de chamada, **When** o usuário toca em Atender ou Recusar, **Then** o relógio envia a ação positiva ou negativa e fecha a tela.
3. **Given** a tela de chamada, **When** a chamada termina ou é atendida no iPhone, **Then** a tela fecha sozinha.
4. **Given** uma chamada não atendida, **When** o iOS gera a chamada perdida, **Then** ela aparece como notificação comum.

---

### User Story 4 - Controlar a música do iPhone (Priority: P2)

O usuário abre a tela de música (ou o tile) e vê a faixa, o artista e o estado do player do iPhone. Ele pode tocar, pausar, avançar, voltar e mudar o volume.

**Why this priority**: muito usado, mas o produto já tem valor sem ele.

**Independent Test**: tocar uma música no iPhone e usar cada controle pelo relógio.

**Acceptance Scenarios**:

1. **Given** música tocando no iPhone, **When** o usuário abre a tela de música, **Then** ela mostra título, artista e estado em até 2 segundos.
2. **Given** a tela de música, **When** o usuário toca em um controle, **Then** o iPhone executa o comando e a tela reflete o novo estado.
3. **Given** a faixa muda no iPhone, **When** a tela ou o tile está visível, **Then** eles mostram a faixa nova.
4. **Given** o iOS não tem player ativo, **When** o usuário abre a tela, **Then** ela mostra "Nada tocando" com os comandos que o iOS aceitar.

---

### User Story 5 - Saber se o link está funcionando (Priority: P2)

A tela inicial do relógio e o app iOS mostram o estado do link (procurando, conectando, conectado, desconectado desde quando) e se a permissão de notificações está concedida.

**Why this priority**: sem isso, o usuário não sabe se uma notificação ausente é problema do Crossbeat.

**Independent Test**: desligar o Bluetooth do iPhone e conferir que os dois lados mostram o estado certo em até 10 segundos.

**Acceptance Scenarios**:

1. **Given** qualquer estado do link, **When** o usuário abre o app do relógio ou o do iPhone, **Then** o estado mostrado corresponde ao real.
2. **Given** o relógio conectado sem receber eventos do ANCS por falta de autorização, **When** o usuário abre o app do relógio, **Then** ele vê o aviso para permitir as notificações no iPhone.

### Edge Cases

- O usuário recusa o pareamento no iPhone: o relógio volta para a tela de pareamento com a mensagem "Pareamento recusado".
- Dois iPhones com o app aberto: o relógio lista os encontrados e o usuário escolhe.
- O bond some de um lado só (o usuário esqueceu o relógio nos Ajustes do iPhone): a conexão falha com erro de autenticação; o relógio para de reconectar e pede um novo pareamento.
- Atributos longos: título e texto são truncados pelo próprio pedido ao ANCS (título 64 bytes, texto 256 bytes).
- Notificação removida antes de os atributos chegarem: o relógio não a mostra.
- Notificações silenciosas (`EventFlags.Silent`) aparecem sem vibrar.
- O Galaxy Wearable continua sendo o dono das notificações do Android; o Crossbeat não toca nelas.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: O relógio DEVE encontrar o iPhone pelo UUID do serviço do Crossbeat anunciado pelo app iOS, conectar, fazer o bond e guardar o endereço do iPhone pareado.
- **FR-002**: O relógio DEVE manter um serviço em primeiro plano do tipo `connectedDevice` enquanto houver iPhone pareado, iniciado no boot e depois de atualização do app.
- **FR-003**: O relógio DEVE reconectar com `connectGatt(autoConnect = true)` ao iPhone pareado, sem limite de tentativas, com espera crescente de 2 s até 60 s entre tentativas quando a conexão falha de imediato.
- **FR-004**: O relógio DEVE assinar o Notification Source e o Data Source do ANCS e o Entity Update do AMS a cada conexão, e refazer as assinaturas quando a assinatura falhar por autorização (tentando de novo a cada 15 s enquanto o link estiver ativo).
- **FR-005**: Para cada evento `Added`/`Modified`, o relógio DEVE pedir os atributos AppIdentifier, Title (64), Subtitle (64), Message (256), PositiveActionLabel e NegativeActionLabel, remontar respostas em vários pacotes e pedir o DisplayName do app uma vez por app (cache persistente).
- **FR-006**: O relógio DEVE mostrar cada notificação do iPhone como notificação do Wear OS, com vibração apenas se não for `PreExisting` nem `Silent`, e removê-la ao receber `Removed`.
- **FR-007**: Dispensar a notificação no relógio DEVE enviar `PerformNotificationAction(Negative)`; a ação positiva DEVE aparecer como botão quando o iOS informar o rótulo.
- **FR-008**: Notificações com `CategoryID = IncomingCall` DEVEM abrir uma tela cheia (também com a tela bloqueada) com Atender (positiva) e Recusar (negativa); a tela fecha quando a notificação é removida.
- **FR-009**: O relógio DEVE assinar no AMS os atributos do Player (nome, estado/velocidade/tempo, volume) e da Track (artista, álbum, título, duração) e enviar os comandos do Remote Command, só mostrando os comandos que o iOS anunciou como disponíveis.
- **FR-010**: O relógio DEVE oferecer uma tela de música e um tile com faixa, artista, play/pause, anterior e próxima.
- **FR-011**: O app iOS DEVE anunciar o serviço do Crossbeat e publicá-lo com as características `rx`, `tx` e `info` de [docs/protocolo.md](../../docs/protocolo.md), com *state restoration* (`CBPeripheralManagerOptionRestoreIdentifierKey`) e o modo `bluetooth-peripheral`.
- **FR-012**: O relógio e o app iOS DEVEM implementar o framing, a remontagem e o `Hello` de [docs/protocolo.md](../../docs/protocolo.md) e expor a sessão como um canal de mensagens para as outras features.
- **FR-013**: Os dois apps DEVEM mostrar o estado do link; o relógio DEVE avisar quando conectado sem eventos do ANCS por 60 s depois do bond e sem nenhuma notificação pré-existente recebida.
- **FR-014**: O relógio DEVE permitir esquecer o iPhone (remove o bond e para o serviço).
- **FR-015**: Nenhum conteúdo de notificação é gravado em disco no relógio, exceto o nome dos apps (cache de DisplayName).

### Key Entities

- **iPhone pareado**: endereço Bluetooth, nome e data do pareamento (DataStore do relógio).
- **Notificação do iPhone**: UID do ANCS, categoria, flags, app, título, subtítulo, texto e rótulos das ações. Só em memória.
- **Estado da mídia**: player, estado, volume, faixa, artista, álbum, duração e comandos disponíveis. Só em memória.
- **Estado do link**: sem iPhone, procurando, conectando, pareando, conectado (com ou sem ANCS autorizado), desconectado desde.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 95% das notificações do iPhone aparecem no relógio em até 5 segundos, num dia de uso.
- **SC-002**: O link volta em até 2 minutos depois de queda por alcance, Bluetooth desligado e reinício do relógio.
- **SC-003**: Nenhuma desconexão do Android atribuível ao Crossbeat numa semana de uso.
- **SC-004**: Atender e recusar funcionam em 10 de 10 chamadas de teste.
- **SC-005**: Uma semana de uso diário real sem precisar parear de novo.

## Assumptions

- O primeiro pareamento é feito com o app iOS em primeiro plano (o iOS esconde o UUID do anúncio em segundo plano).
- O app iOS em segundo plano continua anunciando e aceitando conexões com *state restoration*; se não sustentar, a alternativa da ADR 0005 entra numa spec própria.
- Responder com texto e o áudio da chamada no relógio estão fora de escopo ([visão geral](../../docs/visao-geral.md)).
- Os critérios de sucesso só são medidos no hardware real.
