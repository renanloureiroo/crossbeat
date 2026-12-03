# Data Model: Validação da conexão dupla

**Feature**: [spec.md](spec.md) | **Plano**: [plan.md](plan.md)

O protótipo não tem banco de dados. Os dados são eventos gravados num arquivo por sessão no relógio (formato em [contracts/event-log.md](contracts/event-log.md)), fichas preenchidas à mão e relatórios calculados no Mac. Este documento descreve as entidades da spec e como cada uma é representada.

## Visão geral

```mermaid
erDiagram
    SESSAO ||--o{ EVENTO_DE_LINK : registra
    SESSAO ||--o{ EVENTO_DE_NOTIFICACAO : registra
    SESSAO ||--o{ EVENTO_DO_ANDROID : registra
    SESSAO ||--o{ VERIFICACAO_ANDROID : inclui
    SESSAO ||--o{ DESCONEXAO_ANDROID : inclui
    SESSAO ||--o{ TENTATIVA_DE_INTERRUPCAO : inclui
    SESSAO ||--|| RELATORIO : gera
    RELATORIO }o--|| VEREDITO : sustenta
```

## Sessão de teste

Um período contínuo de validação. Começa e termina por ação do desenvolvedor na tela do relógio.

| Campo | Tipo | Regra |
|---|---|---|
| `sessionId` | texto | `AAAAMMDD-HHMM-<forma>`, gerado no início |
| `kind` | `control`, `exploratory`, `interruptions`, `endurance`, `switch` | `control` é a sessão sem link com o iPhone; `switch` mede a alternância do plano B |
| `topology` | `A`, `B`, `none` | `none` só em `control` |
| `strategy` | `a-advertise`, `a-outbound`, `b-autoconnect`, `b-scan`, `none` | Ver research R7 |
| `iosAppRole` | `link-central`, `link-peripheral`, `notifier-only` | Informado pelo desenvolvedor no início; `none` em `control` |
| `iosAppState` | `foreground`, `background`, `force-quit` | Estado predominante na sessão |
| `iosVersion`, `watchBuild`, `androidModel` | texto | Anotados na ficha |
| `startedAt`, `endedAt` | data e hora | `endedAt` vazio enquanto a sessão está aberta |
| `notes` | texto | Observações, incluindo bateria |

**Regras**:
- Só existe uma sessão aberta por vez.
- Uma sessão aberta sobrevive ao reinício do relógio: o serviço a retoma no boot e continua gravando no mesmo arquivo.
- Uma sessão `endurance` só conta para a SC-001 se durar 8 horas ou mais e não tiver lacunas de registro maiores que 5 minutos.

**Estados**: `aberta` → `encerrada`. Não há reabertura.

## Link com o iPhone

Não é gravado como registro próprio: o estado atual é derivado dos eventos de link.

| Campo | Tipo | Regra |
|---|---|---|
| `state` | ver estados abaixo | |
| `since` | data e hora | Hora da última mudança de estado |
| `topology`, `strategy` | como na sessão | |
| `role` | `peripheral`, `central` | Papel de enlace do relógio nesta conexão |
| `peer` | texto | Endereço do iPhone pareado, guardado só no relógio |

**Estados e transições**:

```mermaid
stateDiagram-v2
    [*] --> idle
    idle --> seeking: iniciar forma A ou B
    seeking --> connected: conexão estabelecida
    connected --> bonding: ANCS ausente e sem bond
    bonding --> connected: bond concluído
    bonding --> seeking: pareamento recusado ou falhou
    connected --> ready: Notification Source assinado
    ready --> seeking: link caiu
    connected --> seeking: link caiu
    seeking --> bond_lost: bond removido
    ready --> bond_lost: bond removido
    bond_lost --> idle: desenvolvedor reinicia o pareamento
    seeking --> idle: desenvolvedor para
    ready --> idle: desenvolvedor para
```

- O link está **ativo** (FR-003) só no estado `ready`.
- `seeking` é anunciar (forma A) ou tentar conectar (forma B), conforme a estratégia.
- Em `bond_lost`, o protótipo não tenta reconectar.

## Evento de link

| Campo | Tipo | Regra |
|---|---|---|
| `type` | `link_seeking`, `link_connected`, `bond_state`, `link_ready`, `link_down`, `bond_lost`, `pairing_failed` | |
| `role`, `strategy` | como acima | |
| `reason` | texto, opcional | Código de status do GATT ou do bond, quando disponível (FR-010) |

**Derivações**:
- **Queda**: um `link_down` vindo de `ready`.
- **Tempo de reconexão**: intervalo entre um `link_down` e o `link_ready` seguinte. É o dado bruto de cada queda. A SC-004 não usa esse número, porque ele inclui o tempo em que o iPhone esteve longe ou com o Bluetooth desligado; ela usa `Tentativa de interrupção.recoveredInSeconds`.
- **Duração do link**: soma dos intervalos entre `link_ready` e o `link_down` seguinte (ou o fim da sessão).

## Evento de notificação

Um aviso do Notification Source do ANCS.

| Campo | Tipo | Regra |
|---|---|---|
| `event` | `added`, `modified`, `removed` | |
| `category` | número (0 a 11) | Categoria do ANCS |
| `uid` | número | Vale só dentro da mesma sessão do ANCS (entre um `link_ready` e o `link_down` seguinte) |
| `flags` | número | Inclui a marca de notificação pré-existente |
| `appId` | texto, opcional | Identificador do app, lido pelo Control Point |
| `testSeq` | número, opcional | Número de sequência, só para notificações `CB-IOS` |

**Regras**:
- O título só é lido para extrair `testSeq`, e só é gravado quando o app é o `ios-probe`.
- Um `testSeq` repetido na mesma sessão conta uma vez.
- Cada notificação de teste cai em uma de três classes:
  - **entregue ao vivo**: recebida sem a marca de pré-existente;
  - **recuperada na reconexão**: recebida só com a marca de pré-existente, depois de uma queda;
  - **nunca vista**: sem nenhum evento.
- A SC-005 conta as entregues ao vivo sobre as geradas enquanto o link estava em `ready`. As geradas durante uma queda são reportadas à parte e não entram no percentual.

## Evento do lado Android

| Tipo | Campos | Origem |
|---|---|---|
| `companion_link` | `state` (`connected`, `disconnected`) | Avisos de conexão do sistema para o celular Android, que o desenvolvedor escolhe uma vez na lista de aparelhos pareados |
| `android_notification` | `testSeq` | Notificação `CB-AND` espelhada no relógio |

## Verificação do lado Android

Conferência manual, anotada na ficha da sessão com a hora. Não gera evento no registro, para o relógio não precisar ser tocado durante a sessão.

| Campo | Tipo |
|---|---|
| `at` | data e hora |
| `officialAppConnected` | sim ou não |
| `androidNotificationArrived` | sim ou não |
| `healthSynced` | sim, não ou não conferido |
| `notes` | texto |

## Desconexão do lado Android

Cada `companion_link: disconnected` ou desconexão vista no app oficial, em qualquer sessão com o link do iPhone ativo, vira uma linha na ficha (FR-014).

| Campo | Valores |
|---|---|
| `at` | data e hora |
| `cause` | `out-of-range`, `battery`, `bluetooth-off`, `unknown` |
| `attributable` | `yes`, `no`, `inconclusive` |
| `basis` | Como se chegou à classificação, por exemplo "não se repetiu na sessão de controle" |

Uma desconexão é atribuível quando a causa é `unknown` e ela não se repete na mesma situação sem o link ativo.

## Tentativa de interrupção

Usada na SC-004. O desenvolvedor marca na tela do relógio duas vezes: antes de provocar a interrupção e quando a desfaz.

| Campo | Tipo | Regra |
|---|---|---|
| `kind` | `out-of-range`, `bt-toggle-iphone`, `bt-toggle-watch`, `watch-reboot` | |
| `trial` | número | De 1 a 5 ou mais, por tipo |
| `startedAt` | data e hora | Marcação antes de provocar a interrupção |
| `restoredAt` | data e hora | Marcação quando a causa é desfeita: iPhone de volta ao alcance ou Bluetooth religado |
| `recoveredInSeconds` | número, opcional | Intervalo entre `restoredAt` e o `link_ready` seguinte; vazio se não voltou |
| `passed` | sim ou não | Sim quando voltou sozinho em até 120 segundos |

Para `watch-reboot`, `restoredAt` é o evento `boot` gravado pelo próprio serviço, e não há segunda marcação.

Se o link não chegou a cair durante a interrupção, a tentativa não conta e é repetida.

## Relatório da sessão

Calculado pelo script de análise ([contracts/session-report.md](contracts/session-report.md)). Não é editado à mão.

| Campo | Critério |
|---|---|
| Duração da sessão e duração do link | SC-001 |
| Número de quedas e tempo de cada reconexão | FR-011 |
| Lacunas de registro (intervalos sem batimento) | FR-012 |
| Notificações `CB-IOS` entregues ao vivo sobre geradas com o link ativo; recuperadas na reconexão; nunca vistas | SC-005 |
| Notificações `CB-AND` recebidas sobre enviadas | SC-003 |
| Desconexões do Android no período | SC-002 |
| Resultado por tentativa de interrupção | SC-004 |

## Veredito

Registrado em `evidence/verdict.md` e refletido nas ADRs.

| Campo | Valores |
|---|---|
| `outcome` | `viável`, `viável com ressalvas`, `inviável` |
| `recommendedTopology` | `A`, `B` ou nenhuma |
| `recommendedStrategy` | Uma das estratégias de R7 |
| `iosAppRequired` | `sim`, `não`, `só para o primeiro pareamento` |
| `criteria` | Resultado de SC-001 a SC-005, cada um com a sessão que o sustenta |
| `caveats` | Ressalvas, entrada para as próximas specs |
| `whatFailed` | Obrigatório quando `inviável` |
| `fallback` | Quando a conexão dupla falha: resultado do plano B (link com o iPhone com o Android desconectado, retorno ao Android, bond preservado, tempo de troca) |

**Regras de decisão**:
- `viável`: SC-001 a SC-005 atingidos numa sessão `endurance` da forma recomendada.
- `viável com ressalvas`: o link funciona com o Android intacto (SC-002), mas algum outro critério não é atingido por completo.
- `inviável`: nenhuma forma estabelece o link com o Android pareado, ou o link causa desconexões atribuíveis do Android.
