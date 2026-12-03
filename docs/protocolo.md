# Protocolo do Crossbeat

> **Status: v1.** O contrato está em [`protocol/proto/crossbeat/v1/envelope.proto`](../protocol/proto/crossbeat/v1/envelope.proto). Mudanças seguem o princípio VI da [constituição](../.specify/memory/constitution.md): retrocompatíveis, com este documento e as implementações atualizados no mesmo PR.

O protocolo tem dois transportes:

| Transporte | Entre | Usado para |
|---|---|---|
| Serviço GATT do Crossbeat (BLE) | Relógio ↔ app iOS | Handshake, saúde, buscar aparelho, câmera, contatos, filtros, bateria |
| Wearable Data Layer | android-bridge → relógio | Saúde lida do Samsung Health |

Nos dois, cada mensagem é um `Envelope` protobuf.

## Serviços usados

### Nativos do iOS (Apple)

O relógio é **GATT client** desses serviços, que estão sempre presentes no iPhone. Eles só ficam acessíveis num link criptografado (bonded).

**ANCS: Apple Notification Center Service**

| Item | UUID |
|---|---|
| Service | `7905F431-B5CE-4E99-A40F-4B1E122D00D0` |
| Notification Source (notify) | `9FBF120D-6301-42D9-8C58-25E699A21DBD` |
| Control Point (write) | `69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9` |
| Data Source (notify) | `22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB` |

- Notification Source: pacotes de 8 bytes (`EventID`, `EventFlags`, `CategoryID`, `CategoryCount`, `NotificationUID` de 4 bytes).
- Control Point: comandos `GetNotificationAttributes` (0), `GetAppAttributes` (1) e `PerformNotificationAction` (2).
- Ações: `Positive` (0) e `Negative` (1). Não existe resposta com texto.

**AMS: Apple Media Service**

| Item | UUID |
|---|---|
| Service | `89D3502B-0F36-433A-8EF4-C502AD55F8DC` |
| Remote Command (write/notify) | `9B3C81D8-57B1-4A8A-B8DF-0E56F7CA51C2` |
| Entity Update (write/notify) | `2F7CABCE-808D-411F-9A0C-BB92BA96C102` |
| Entity Attribute (read/write) | `C6B2F38C-23AB-46D8-A6AB-A3A870BBD5D7` |

### Serviço do Crossbeat (nosso)

Exposto pelo **app iOS** (`CBPeripheralManager`). O relógio é o cliente. O mesmo UUID de serviço é o que o app iOS anuncia para o relógio encontrar o iPhone ([ADR 0005](adr/0005-iniciador-da-conexao-com-o-iphone.md)).

| Item | UUID | Propriedades |
|---|---|---|
| Service | `C7B30001-0B7E-4F43-8F70-F8D479D5034E` | anunciado |
| `rx` (relógio → iPhone) | `C7B30002-0B7E-4F43-8F70-F8D479D5034E` | write, write without response (exige criptografia) |
| `tx` (iPhone → relógio) | `C7B30003-0B7E-4F43-8F70-F8D479D5034E` | notify (exige criptografia) |
| `info` | `C7B30004-0B7E-4F43-8F70-F8D479D5034E` | read |

`info` devolve 2 bytes: a versão do framing (`1`) e a maior versão de protocolo suportada (`1`). O relógio lê `info` antes de assinar `tx` e não fala com um iPhone cuja versão de framing ele não conhece.

As permissões de `rx` e `tx` exigem link criptografado. Como o relógio já faz o bond para o ANCS, isso não acrescenta passo para o usuário.

## Framing (GATT)

As mensagens podem ser maiores que o MTU negociado. Cada `Envelope` serializado é dividido em frames:

```
 0        1        2        3        4        5
+--------+--------+--------+--------+--------+--------...
| ver    | flags  | msg_id (u16 LE) | idx    | total  | payload (chunk)
+--------+--------+--------+--------+--------+--------...
```

| Campo | Tamanho | Descrição |
|---|---|---|
| `ver` | 1 byte | Versão do framing (`1`) |
| `flags` | 1 byte | Reservado na v1: o emissor manda `0` e o receptor ignora |
| `msg_id` | 2 bytes | Identificador da mensagem, rolante por emissor (0 a 65535) |
| `idx` | 1 byte | Índice do chunk (0-based) |
| `total` | 1 byte | Total de chunks (1 a 255) |
| `payload` | até min(ATT_MTU − 3, 512) − 6 | Fatia do `Envelope` serializado |

Regras:

- O tamanho do chunk é `ATT_MTU − 9`, e um frame nunca passa de **512 bytes**, o maior valor de um atributo GATT (chunk de no máximo 506). No relógio, `ATT_MTU` é o valor devolvido por `onMtuChanged`: o relógio pede 247, mas o Android 14 ou superior negocia 517 seja qual for o pedido, e sem o limite o frame teria 514 bytes e a escrita seria recusada. No iOS, o tamanho máximo de uma notificação é `CBCentral.maximumUpdateValueLength`, e o chunk é esse valor menos 6.
- Uma mensagem tem no máximo 255 chunks. O emissor divide lotes grandes (saúde, contatos) em várias mensagens.
- O receptor remonta por `msg_id`, aceita chunks fora de ordem e descarta uma remontagem incompleta depois de **10 segundos** sem chunk novo. Um frame com o mesmo `msg_id` reinicia a remontagem (o emissor reaproveitou o id) quando o `total` é diferente do da remontagem em curso, ou quando o `idx` dele já foi recebido.
- Frames com `ver` desconhecido são descartados.
- Não há ack de transporte. A confirmação que importa é de aplicação (`HealthAck`). As demais mensagens são idempotentes ou de melhor esforço.
- Controle de fluxo: o relógio escreve um frame por vez, esperando `onCharacteristicWrite`; o iOS respeita o retorno de `updateValue` e espera `peripheralManagerIsReady(toUpdateSubscribers:)`.

## Sessão

1. O relógio conecta, faz o bond (se preciso), descobre os serviços e assina ANCS e AMS.
2. Se o serviço do Crossbeat estiver presente, o relógio lê `info`, assina `tx` e manda `Hello`.
3. O iOS responde com o próprio `Hello`. As capacidades efetivas são a interseção das duas listas.
4. Sem `Hello` do iPhone em 10 segundos, o relógio segue só com ANCS e AMS e tenta de novo na próxima conexão.

O `Envelope.protocol_version` vale `1`. O receptor ignora campos e tipos de `body` que não conhece.

## Mensagens

| Mensagem | Direção | Quando |
|---|---|---|
| `Hello` | ambas | Início da sessão |
| `DeviceStatus` | ambas | No início da sessão e quando a bateria muda 5 pontos ou o carregador é ligado/desligado |
| `HealthBatch` | relógio → iOS (GATT) · bridge → relógio (Data Layer) | Há itens na fila |
| `HealthAck` | iOS → relógio · relógio → bridge | Depois de gravar o lote de forma durável |
| `FindDevice` | ambas | O receptor toca (`ring = true`) ou para (`ring = false`) |
| `CameraCommand` | relógio → iOS | Controle remoto da câmera |
| `CameraState` | iOS → relógio | Depois de cada comando e quando o estado muda |
| `CameraPreview` | iOS → relógio | Quadros do visor da câmera do Crossbeat, entre `PREVIEW_ON` e `PREVIEW_OFF` |
| `ContactsRequest` | relógio → iOS | O relógio quer a lista de favoritos |
| `ContactsList` | iOS → relógio | Resposta, em uma ou mais mensagens |
| `CallContact` | relógio → iOS | O iPhone mostra uma notificação que inicia a chamada ao ser tocada |
| `AppCatalog` | relógio → iOS | Apps vistos pelo ANCS e se cada um está silenciado, para a tela de filtros do iPhone |
| `NotificationFilter` | iOS → relógio | Lista completa de apps silenciados |

### Saúde

- `sync_id` é estável e derivado da fonte, do tipo e do intervalo: `hs:<type>:<start>:<end>` para o Health Services, `sh:<type>:<start>:<end>` para amostras do Samsung Health e `sh:w:<start>` para treinos. É o `HKMetadataKeySyncIdentifier`.
- `sync_version` começa em `1` e sobe quando a fonte reprocessa o dado. É o `HKMetadataKeySyncVersion`.
- Unidades canônicas: FC em batimentos/min, passos e andares em contagem, calorias em kcal, distância em metros, SpO2 como fração de 0 a 1 e sono pelo número do `SleepStage`.
- O iOS só manda `HealthAck` depois de o `HKHealthStore.save` terminar com sucesso (ou de ele ignorar a amostra por estar desligada nas preferências, ou por o HealthKit recusar a versão). O relógio só remove da fila os ids confirmados e reenvia o resto na próxima oportunidade.
- Um lote tem no máximo 50 itens.
- **Sono reprocessado:** quando o Samsung Health reprocessa uma noite, os limites dos estágios podem mudar, e os `sync_id` novos não batem com os antigos. Por isso, antes de gravar estágios de sono, o iOS apaga as amostras de sono gravadas pelo próprio Crossbeat que se sobrepõem a algum estágio novo, têm `sync_id` fora do lote e `sync_version` menor que a do estágio novo.

### Câmera

Há dois modos no relógio. No modo **Câmera do iPhone**, o relógio não usa este protocolo: ele manda `VolumeUp` pelo Remote Command do AMS, que o app Câmera da Apple trata como o botão de disparo. O visor da Câmera da Apple não é acessível a outros apps, então esse modo não tem preview.

No modo **Câmera do Crossbeat**, a captura é do app iOS, em primeiro plano, e o relógio manda `CameraCommand`. Com a tela de câmera visível, o relógio manda `PREVIEW_ON`, e o iOS passa a mandar `CameraPreview`: JPEG quadrado de até 240 px de lado e 5 KiB. O preview é de melhor esforço:

- O iOS só monta o quadro seguinte quando o anterior já foi entregue ao link (a fila de envio do `tx` não guarda quadros de preview atrasados), com teto de 5 quadros por segundo. A taxa real depende do link; espere de 1 a 4 quadros por segundo.
- Qualquer outra mensagem tem prioridade sobre um quadro de preview.
- O relógio mostra o quadro de maior `sequence` e manda `PREVIEW_OFF` ao sair da tela, ao entrar no modo ambiente ou ao trocar de modo. O iOS também para sozinho quando a câmera fecha ou a sessão cai.

### Contatos

O iOS manda os contatos do grupo escolhido pelo usuário no app em `ContactsList`, no máximo 20 por mensagem. O relógio junta as mensagens e substitui a lista dele quando chega a que tem `last = true`. Uma resposta incompleta (link caiu no meio) é descartada.

### Filtros

O relógio é a fonte da verdade da lista de silenciados e aplica o filtro antes de mostrar a notificação (chamadas nunca são filtradas). O `AppCatalog` traz, por app, o estado atual (`muted`), e o iOS mostra exatamente esse estado. Quando o usuário muda um app no iPhone, o iOS manda o `NotificationFilter` com a lista completa proposta; o relógio aplica, grava e responde com o `AppCatalog` atualizado. Quando a mudança é feita no relógio, ele manda o `AppCatalog` atualizado.

## Data Layer (android-bridge → relógio)

| Item | Valor |
|---|---|
| API | `MessageClient` |
| Caminho do lote | `/crossbeat/v1/health/batch` (bridge → relógio, `Envelope` com `HealthBatch`) |
| Caminho do ack | `/crossbeat/v1/health/ack` (relógio → bridge, `Envelope` com `HealthAck`) |
| Capacidade anunciada pelo relógio | `crossbeat_wear` |
| Capacidade anunciada pela bridge | `crossbeat_bridge` |

O relógio confirma depois de gravar o lote na fila persistente. A bridge só avança a marca d'água de um tipo quando todos os itens enviados até ela foram confirmados.

O Data Layer exige o mesmo `applicationId` e a mesma assinatura nos dois apps; por isso o relógio e a bridge usam o mesmo `applicationId`, `com.renanloureiroo.crossbeat` ([ADR 0007](adr/0007-mesmo-application-id-no-relogio-e-na-bridge.md)).

## Vetores de teste

[`protocol/testvectors/vectors.json`](../protocol/testvectors/vectors.json) tem os bytes esperados de cada mensagem e de dois casos de framing. É gerado por um codificador independente ([`protocol/tools/gen_vectors.py`](../protocol/tools/gen_vectors.py)). Os testes do relógio e do iOS codificam e decodificam esses vetores; se um vetor mudar, as duas implementações precisam passar de novo.

## Versionamento

- O pacote protobuf é versionado no caminho (`crossbeat.v1`).
- Campos novos sempre opcionais; campos removidos têm o número **reservado**.
- O `Hello` negocia a maior versão comum. Se não houver versão compatível, o app avisa para atualizar.
