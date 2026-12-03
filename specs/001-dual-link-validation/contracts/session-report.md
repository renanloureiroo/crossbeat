# Contrato: relatório da sessão e ficha manual

**Feature**: [../spec.md](../spec.md) | **Decisões**: [../research.md](../research.md) (R11, R12) | **Entrada**: [event-log.md](event-log.md)

Descreve a ferramenta de análise que roda no Mac e os dois documentos que formam a evidência de cada sessão: o relatório, que é calculado, e a ficha, que é preenchida à mão.

## Comando de análise

```bash
python3 tools/analyze.py <arquivo.jsonl> [--ios-sent N --ios-start <hora> --ios-interval <minutos>] [--android-sent N [--android-received N]] [--out <relatório.md>]
```

| Argumento | Descrição |
|---|---|
| `<arquivo.jsonl>` | Registro de uma sessão, copiado do relógio |
| `--ios-sent N` | Quantas notificações `CB-IOS` foram agendadas. Sem ele, usa o maior `testSeq` recebido |
| `--ios-start <hora>` | Hora da primeira notificação `CB-IOS`, mostrada pelo `ios-probe` ao agendar (formato ISO 8601) |
| `--ios-interval <minutos>` | Intervalo entre as notificações `CB-IOS`. Com `--ios-start`, permite saber quais foram geradas com o link ativo |
| `--android-sent N` | Quantas notificações `CB-AND` foram enviadas. Sem ele, usa o maior `testSeq` recebido |
| `--android-received N` | Quantas `CB-AND` estavam no painel do relógio no fim da sessão, contadas por `tools/count-mirrored.sh`. No Galaxy Watch é a única contagem disponível ([research.md](../research.md), R11) |
| `--out` | Grava o relatório em Markdown. Sem ele, imprime na saída padrão |

| Código de saída | Significado |
|---|---|
| 0 | Relatório gerado |
| 1 | Arquivo ilegível ou sem `session_start` |

O comando só lê o arquivo. Ele não acessa a rede nem o relógio (FR-021).

## Conteúdo do relatório

Cada item traz o valor medido e, quando há um critério da spec, se foi atingido.

| Seção | Conteúdo | Critério |
|---|---|---|
| Sessão | Identificador, tipo, forma, estratégia, papel e estado do app do iPhone, início, fim e duração | |
| Cobertura do registro | Número e duração das lacunas; reinícios do relógio; resultado da SC-001 (8 horas ou mais de sessão e nenhuma lacuna acima de 5 minutos) | FR-012, SC-001 |
| Link com o iPhone | Tempo total em `ready`, percentual da sessão, número de quedas | SC-001 |
| Reconexões | Uma linha por queda: hora, motivo, tempo até `ready`, ou "não voltou" | FR-011 |
| Interrupções provocadas | Por tipo: tentativas, tempo de cada uma a partir da marcação de fim da interrupção, quantas voltaram em até 120 s, pior tempo | SC-004 |
| Notificações do iPhone | `CB-IOS` entregues ao vivo sobre geradas com o link ativo (é o percentual da SC-005); recuperadas na reconexão; nunca vistas; geradas durante uma queda; total de eventos por tipo | SC-005 |
| Notificações do Android | `CB-AND` recebidas sobre enviadas, sequências faltantes | SC-003 |
| Link com o Android | Número de eventos `companion_link: disconnected`, com hora | SC-002 |
| Bateria | Percentual no início e no fim, tempo em carga e em economia de bateria | Observação |

Sem `--ios-start` e `--ios-interval`, o relatório não separa as notificações geradas durante uma queda e avisa que o percentual da SC-005 usa todas as enviadas como denominador.

O relatório não contém identificadores de apps que não sejam o do protótipo, nem endereços Bluetooth.

## Envio das notificações de teste do Android

> **Desde 2026-11-27**, a série que conta para a SC-003 é gerada pelo app **CB Notifier** (`prototypes/001-dual-link-validation/android-notifier/`), instalado no celular Android. O Galaxy Wearable não espelha as notificações postadas pelo `adb` ([research.md](../research.md), R11). O app agenda N notificações `CB-AND #NNNN` com intervalo fixo, a primeira 1 minuto depois, e mostra a hora da primeira e o total enviado, que é o valor de `--android-sent`. O `tools/android-notify.sh` abaixo continua no repositório, mas não serve para contar.

```bash
tools/android-notify.sh <intervalo-em-minutos> <quantidade>
```

Posta notificações com o título `CB-AND #NNNN` no celular Android conectado ao `adb`, uma a cada intervalo, e imprime a hora de cada envio. Ao final, imprime o total enviado, que é o valor de `--android-sent`.

Com `--detach`, o script instala o laço no próprio celular e termina; o cabo pode ser desligado durante a sessão. O celular grava a hora de cada envio em `/data/local/tmp/cb-and.log`. Ao final, com o celular de volta ao `adb`, `tools/android-notify.sh --status` mostra o registro e o total enviado. `--stop` interrompe o laço. Com o celular em repouso, os envios podem atrasar em relação ao intervalo; a contagem da SC-003 não muda.

## Ficha da sessão

Um arquivo `evidence/sessions/<sessionId>.md` por sessão, com o relatório calculado e as partes manuais abaixo.

**Cabeçalho**: versão do iOS, versão do software do relógio, modelo do Android, versão do `wear-probe` e do `ios-probe`.

**Verificações do lado Android** (a cada 2 horas, e no início e no fim):

| Hora | App oficial conectado | Notificação do Android chegou | Saúde sincronizou | Observações |
|---|---|---|---|---|

**Desconexões do lado Android** (uma linha por ocorrência, em toda sessão com o link do iPhone ativo):

| Hora | Causa aparente | Atribuível ao link | Como foi classificada |
|---|---|---|---|

**Observações**: consumo de bateria, comportamentos estranhos, o que precisou de intervenção manual.

## Veredito

`evidence/verdict.md`, escrito ao final, com:

1. O veredito: viável, viável com ressalvas ou inviável.
2. Uma tabela de SC-001 a SC-005 com o resultado e a sessão que o sustenta.
3. A comparação das formas A e B: funcionou ou não, estabilidade e limitações (FR-015).
4. A resposta sobre o app no iPhone: necessário, desnecessário ou só para o primeiro pareamento (FR-016).
5. As ressalvas, ou o que falhou. Se a conexão dupla falhou, os resultados do plano B: se a alternância entre Android e iOS é possível sem desparear e quanto tempo leva.
6. Os links para a ADR nova, para a ADR 0002 atualizada e para a seção resolvida da arquitetura.
