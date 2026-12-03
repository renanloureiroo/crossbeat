# Feature Specification: Identidade visual, mostrador e preparação para as lojas

**Feature Branch**: `006-visual-identity-and-release`

**Created**: 2026-11-27

**Status**: Draft

**Input**: User description: "Implementar o design do Crossbeat nos três apps, terminar o que falta para a paridade (calorias ativas e mostrador), gerar as mídias das lojas e publicar o app iOS no TestFlight."

## Contexto

As specs 002 a 005 entregaram os recursos com a interface padrão de cada plataforma. Esta spec aplica a identidade visual (dois anéis cruzados por um batimento; azul para o iPhone, laranja para o Android, fundo escuro), fecha duas lacunas de paridade e prepara a distribuição.

## Identidade

| Token | Valor | Uso |
|---|---|---|
| Noite | `#0B0F1A` | Fundo (preto puro `#000000` no relógio) |
| Superfície | `#141A2B` | Cartões |
| Superfície 2 | `#1C2438` | Botões neutros, chips |
| Contorno | `#2A3247` | Divisórias |
| Azul | `#4F8CFF` | iPhone, ação principal |
| Azul claro | `#8DB4FF` | Texto de destaque e links sobre fundo escuro |
| Laranja | `#FF7A45` | Android, destaque (play, buscar) |
| Pulso | `#F2F4F8` | Texto principal |
| Texto 2 | `#B4BCCB` | Texto secundário |
| Texto 3 | `#8F98AA` | Rótulos |
| Sucesso | `#3DD68C` | Atender, permitido, ativo |
| Perigo | `#E5484D` | Recusar, erro |

Títulos em Space Grotesk (licença OFL, embutida nos apps); texto na fonte do sistema. Os apps usam só o tema escuro.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Os três apps com a identidade do Crossbeat (Priority: P1)

O usuário abre o Crossbeat no relógio, no iPhone e no Android e reconhece o mesmo produto: mesmas cores, mesmo símbolo, mesma hierarquia.

**Independent Test**: comparar cada tela com o desenho de referência.

**Acceptance Scenarios**:

1. **Given** o app iOS, **When** o usuário abre cada aba, **Then** ela segue o desenho: Status (cartão do link, bateria, permissão), Saúde (autorização, fonte por dado, histórico) e Recursos (buscar relógio, câmera, contatos, apps).
2. **Given** o relógio, **When** o usuário abre o app, recebe uma chamada ou abre a música, **Then** as telas seguem o desenho (estado do link com o símbolo, Recusar em vermelho e Atender em verde, play em laranja).
3. **Given** a bridge, **When** o usuário a abre, **Then** ela usa o tema escuro e as cores do Crossbeat.
4. **Given** qualquer texto ou ícone, **When** medido, **Then** o contraste é de pelo menos 4,5:1 (3:1 para textos grandes) e os alvos de toque têm pelo menos 44 pt (48 dp).

---

### User Story 2 - Calorias ativas no Apple Health (Priority: P2)

As calorias ativas chegam ao Apple Health vindas do Samsung Health, em blocos de uma hora. O relógio não as envia, porque o Health Services só informa o total com a energia basal (spec 003, FR-001).

**Independent Test**: comparar as calorias ativas de um dia no Samsung Health e no Apple Health.

**Acceptance Scenarios**:

1. **Given** a bridge com permissão, **When** ela roda, **Then** lê as calorias ativas por hora das horas já encerradas desde a marca d'água e as envia como `HEALTH_TYPE_ACTIVE_CALORIES`.
2. **Given** o app iOS, **When** chega uma amostra de calorias ativas do Samsung Health, **Then** ela é gravada como `activeEnergyBurned` (a fonte padrão desse tipo passa a ser o Samsung Health).

---

### User Story 3 - Mostrador do Crossbeat (Priority: P3)

O usuário escolhe no relógio o mostrador "Crossbeat": hora digital, o símbolo e duas complicações, que vêm preenchidas com a bateria do iPhone e a conexão com o iPhone.

**Independent Test**: instalar o mostrador, selecioná-lo e desligar o Bluetooth do iPhone.

**Acceptance Scenarios**:

1. **Given** o mostrador instalado, **When** o usuário o seleciona, **Then** ele mostra a hora, a data e as duas complicações do Crossbeat.
2. **Given** o modo ambiente, **When** a tela escurece, **Then** o mostrador mostra só a hora e o contorno do símbolo.

---

### User Story 4 - Pronto para testar e publicar (Priority: P1)

O desenvolvedor instala o app iOS pelo TestFlight e tem as mídias que as lojas pedem.

**Independent Test**: instalar o build pelo TestFlight; conferir os arquivos em `store/`.

**Acceptance Scenarios**:

1. **Given** o projeto iOS, **When** arquivado e enviado, **Then** o build aparece no TestFlight para teste interno.
2. **Given** a pasta `store/`, **When** conferida, **Then** tem as capturas de tela do iPhone (6,9"), o ícone e a arte de destaque da Play Store, as capturas do celular e do relógio e os textos da ficha em português.
3. **Given** as capturas, **When** geradas, **Then** vêm do app real num modo de demonstração (dados de exemplo), que só existe em builds de depuração.

---

### User Story 5 - Experiência nativa onde a plataforma permite (Priority: P1)

Sempre que o relógio ou o iPhone tem uma superfície própria para um recurso, o Crossbeat a usa em vez de uma tela só dele (pedido de 2026-11-27). As telas do Crossbeat continuam existindo para o que as superfícies nativas não cobrem.

**Independent Test**: tocar música no iPhone e controlar pelo controle de mídia do próprio Wear OS; receber uma chamada e uma mensagem e conferir a aparência nativa; pedir "Buscar relógio" pela Siri.

**Acceptance Scenarios**:

1. **Given** música tocando no iPhone, **When** o usuário abre o controle de mídia do sistema no relógio, **Then** ele mostra a faixa e o artista e os botões funcionam, sem abrir o Crossbeat.
2. **Given** uma chamada no iPhone, **When** o relógio a anuncia, **Then** a notificação usa o estilo de chamada do sistema (Atender/Recusar), e a tela cheia continua disponível.
3. **Given** uma mensagem de um app de conversa, **When** ela chega, **Then** a notificação usa o estilo de conversa do sistema, com o remetente e o texto.
4. **Given** o relógio, **When** o usuário passa para os tiles, **Then** há um tile "Buscar iPhone".
5. **Given** o iPhone, **When** o usuário pede "Buscar relógio" pela Siri, pela busca ou pelo app Atalhos, **Then** o relógio toca, sem abrir o Crossbeat.
6. **Given** a câmera, **When** o usuário quer fotografar pelo relógio, **Then** o modo padrão dispara o app Câmera da Apple (spec 005, FR-009).

### Edge Cases

- Fonte embutida que falha ao carregar: o app usa a fonte do sistema.
- O modo de demonstração nunca liga Bluetooth, HealthKit, Health Services nem o Samsung Health, e não existe em builds de release.
- Sem emulador de Wear OS disponível, as capturas do relógio ficam pendentes para o hardware.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Cada app DEVE definir os tokens da identidade num único arquivo de tema e não usar cores soltas nas telas.
- **FR-002**: Os apps DEVEM embutir a Space Grotesk com o arquivo de licença OFL.
- **FR-003**: O ícone DEVE ser o mesmo símbolo nos três apps (adaptativo com versão monocromática no Android; 1024 px sem transparência no iOS). O relógio DEVE usar o símbolo monocromático nas notificações, no tile e nas complicações.
- **FR-004**: Cada app DEVE ter um modo de demonstração só em builds de depuração, usado para as capturas de tela.
- **FR-005**: A bridge DEVE ler as calorias ativas por hora (horas encerradas) e enviá-las com `sync_id = sh:3:<start>:<end>` e `sync_version = 1`; o iOS DEVE usar o Samsung Health como fonte padrão das calorias ativas.
- **FR-006**: O mostrador DEVE ser um pacote Watch Face Format sem código, com dois espaços de complicação cujo provedor padrão é o do Crossbeat.
- **FR-007**: O app iOS DEVE declarar `ITSAppUsesNonExemptEncryption = false` e ter versão e número de build válidos para envio.
- **FR-008**: `store/` DEVE conter as mídias e os textos das fichas; nenhum segredo de assinatura entra no repositório.
- **FR-009**: O relógio DEVE publicar uma `MediaSession` com os metadados, o estado e os comandos do AMS enquanto houver player no iPhone, com a notificação de mídia correspondente, e encerrá-la quando o link cai ou o player some.
- **FR-010**: A notificação de chamada DEVE usar `Notification.CallStyle`; as notificações de apps de conversa (categoria Social do ANCS) DEVEM usar `MessagingStyle`.
- **FR-011**: O relógio DEVE oferecer um tile "Buscar iPhone".
- **FR-012**: O app iOS DEVE expor "Buscar relógio" e "Parar de tocar" como App Intents com App Shortcuts, executáveis em segundo plano.

## Success Criteria *(mandatory)*

- **SC-001**: O build iOS fica disponível no TestFlight para teste interno.
- **SC-002**: Todas as telas dos três apps usam só os tokens da identidade.
- **SC-003**: `store/` tem todas as mídias obrigatórias da App Store e da Play Store, exceto as que dependem de hardware, listadas como pendentes.

## Assumptions

- A publicação pública nas lojas (revisão da Apple, aprovação da Samsung para o SDK, política de privacidade) fica fora desta spec; aqui o alvo é o teste interno.
- O mostrador não é validado sem relógio ou emulador; a validação é uma tarefa de hardware.
