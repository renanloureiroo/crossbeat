# Contrato: registro de eventos do relógio

**Feature**: [../spec.md](../spec.md) | **Decisões**: [../research.md](../research.md) (R9) | **Entidades**: [../data-model.md](../data-model.md)

É o contrato entre o app do relógio (`wear-probe`), que grava, e o script de análise, que lê. Atende FR-005, FR-010, FR-011 e FR-012.

## Arquivo

| Item | Valor |
|---|---|
| Local no relógio | `files/sessions/<sessionId>.jsonl`, no armazenamento interno do app |
| Formato | JSON Lines: um objeto JSON por linha, UTF-8 |
| Escrita | Só acréscimo, com `flush` e `fsync` a cada linha |
| Eventos fora de sessão | `files/sessions/idle.jsonl` |
| Espelho em tempo real | Cada linha também sai no `logcat` com a tag `CrossbeatProbe` |

Uma linha incompleta no fim do arquivo (processo morto no meio da escrita) é ignorada pelo leitor.

## Campos comuns

Toda linha tem:

| Campo | Tipo | Descrição |
|---|---|---|
| `v` | número | Versão do formato. Atual: `1` |
| `seq` | número | Contador crescente dentro do arquivo |
| `ts` | número | Hora do relógio de parede, em milissegundos desde 1970 (UTC) |
| `up` | número | Milissegundos desde o boot do relógio |
| `boot` | número | Contador de boots do sistema |
| `type` | texto | Tipo do evento |

Os eventos são ordenados por `boot` e depois por `up`. O campo `ts` serve para exibir e para casar com as fichas manuais.

## Tipos de evento

### Sessão

| `type` | Campos | Quando |
|---|---|---|
| `session_start` | `sessionId`, `kind`, `topology`, `strategy`, `iosAppRole`, `iosAppState` | O desenvolvedor inicia a sessão |
| `session_end` | `sessionId` | O desenvolvedor encerra a sessão |
| `boot` | nenhum | O serviço sobe depois de um reinício do relógio |
| `service_start` | `cause` (`ui`, `boot`, `restart`) | O serviço entra em primeiro plano |
| `heartbeat` | `linkState`, `battery` (percentual), `charging`, `powerSave` | A cada 60 segundos |
| `marker` | `label`, `kind` opcional, `trial` opcional, `phase` opcional (`start`, `restored`) | Marcação manual: início e fim de uma interrupção provocada, ou observação |

### Link

| `type` | Campos | Quando |
|---|---|---|
| `link_seeking` | `strategy`, `role` | Começa a anunciar, escanear ou aguardar a reconexão |
| `link_connected` | `role`, `strategy` | Conexão estabelecida |
| `bond_state` | `state` (`none`, `bonding`, `bonded`), `previous` | O estado do bond com o iPhone muda |
| `pairing_failed` | `reason` | Pareamento recusado ou expirado |
| `link_ready` | `role`, `strategy`, `mtu` | Notification Source assinado |
| `link_down` | `from` (estado anterior), `reason` | O link cai ou é encerrado |
| `bond_lost` | nenhum | O bond não existe mais; o relógio para de tentar |
| `adapter_state` | `state` (`on`, `off`) | O Bluetooth do relógio liga ou desliga |
| `advertise_result` | `ok`, `error` opcional | Resultado de iniciar o anúncio (forma A) |

O campo `reason` traz o código de status devolvido pelo sistema, como texto, por exemplo `gatt-status-8` ou `ancs-not-found`. Fica vazio quando o sistema não informa.

### Notificações do iPhone

| `type` | Campos |
|---|---|
| `ancs_event` | `event` (`added`, `modified`, `removed`), `category`, `uid`, `flags`, `count` |
| `ancs_attrs` | `uid`, `appId`, `testSeq` opcional |
| `ancs_attrs_failed` | `uid`, `reason` |

`ancs_attrs` é gravado quando a resposta do Control Point chega. `testSeq` só aparece para notificações cujo título é `CB-IOS #NNNN`.

### Lado Android

| `type` | Campos |
|---|---|
| `companion_link` | `state` (`connected`, `disconnected`) |
| `android_notification` | `testSeq`, `pkg` |

### Campos e tipos de diagnóstico

Acrescentados na implementação. O leitor pode ignorá-los, como qualquer campo desconhecido.

| `type` | Campos extras | Quando |
|---|---|---|
| `link_down` | `role`, `strategy` | Sempre, para saber de que papel e estratégia o link caiu |
| `advertise_result` | `withName` | Se o *scan response* levava o nome do relógio |
| `ancs_event` | `event: malformed`, `size` | Pacote do Notification Source com menos de 8 bytes |
| `scan_failed` | `error` | O scan da forma B falhou; o relógio tenta de novo em 30 segundos |

No Galaxy Watch, as notificações espelhadas do celular não passam pelo sistema de notificações do Android, e o `android_notification` não é gravado ([research.md](../research.md), R11). A contagem das `CB-AND` é feita no fim da sessão com `tools/count-mirrored.sh` e entra no relatório por `--android-received`.

O `boot` só é gravado quando o contador de boots do sistema mudou desde o último início do serviço. A partir do Android 15, um app que sai do estado "forçar parada" também recebe o aviso de boot; esse caso vira `service_start` com causa `restart`. O batimento é disparado por um alarme que chega a um *receiver*, sem republicar a notificação fixa do serviço.

Motivos de `link_down` gerados pelo próprio relógio, além de `gatt-status-N`: `ancs-not-found`, `ancs-incomplete`, `pairing-failed`, `adapter-off`, `user-stop`, `create-bond-failed`, `discover-failed`, `subscribe-ds-status-N` e `subscribe-ns-status-N`. O motivo de `pairing_failed` é `unbond-reason-N`, com o código do Android (2 recusado, 3 cancelado, 6 expirado, 8 cancelado no iPhone).

O `heartbeat` é disparado por alarme exato que vale com o relógio em repouso (60 por hora, abaixo da cota de 72 do sistema). Se o processo morrer, o alarme seguinte reinicia o serviço com `service_start` de causa `restart`.

## Exemplo

```json
{"v":1,"seq":1,"ts":1795770000000,"up":5400000,"boot":41,"type":"session_start","sessionId":"20261127-0900-A","kind":"endurance","topology":"A","strategy":"a-advertise","iosAppRole":"link-central","iosAppState":"background"}
{"v":1,"seq":2,"ts":1795770000400,"up":5400400,"boot":41,"type":"link_seeking","strategy":"a-advertise","role":"peripheral"}
{"v":1,"seq":3,"ts":1795770003100,"up":5403100,"boot":41,"type":"link_connected","role":"peripheral","strategy":"a-advertise"}
{"v":1,"seq":4,"ts":1795770005900,"up":5405900,"boot":41,"type":"link_ready","role":"peripheral","strategy":"a-advertise","mtu":185}
{"v":1,"seq":5,"ts":1795770600200,"up":6000200,"boot":41,"type":"ancs_event","event":"added","category":0,"uid":17,"flags":0,"count":1}
{"v":1,"seq":6,"ts":1795770600500,"up":6000500,"boot":41,"type":"ancs_attrs","uid":17,"appId":"dev.crossbeat.probe","testSeq":1}
```

## Regras para o leitor

- Tipos e campos desconhecidos são ignorados, não tratados como erro.
- Um intervalo maior que 180 segundos entre dois `heartbeat` seguidos é uma **lacuna de registro** e aparece no relatório. Uma lacuna maior que 5 minutos desqualifica a sessão para a SC-001. Lacunas que contêm um evento `boot` são reportadas à parte, como reinício, e não desqualificam.
- Uma tentativa de interrupção é o par de `marker` com o mesmo `kind` e `trial`: um com `phase: start` e outro com `phase: restored`.
- Uma sessão sem `session_end` é tratada como aberta, e o fim é o último evento do arquivo.

## Como obter o arquivo

```bash
adb exec-out run-as dev.crossbeat.probe cat files/sessions/<sessionId>.jsonl > logs/<sessionId>.jsonl
```

Os arquivos brutos ficam em `prototypes/001-dual-link-validation/logs/`, fora do controle de versão, porque trazem os identificadores dos apps que notificaram o desenvolvedor. Só os relatórios agregados vão para `evidence/`.
