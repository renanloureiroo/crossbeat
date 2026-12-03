# Sessão `<sessionId>`

> Copie este arquivo para `<sessionId>.md`. Cole o relatório gerado por `tools/analyze.py` na seção "Relatório calculado" e preencha as partes manuais. Formato em [contracts/session-report.md](../../contracts/session-report.md).
>
> Não escreva aqui endereços Bluetooth, identificadores de apps que não sejam `dev.crossbeat.probe` nem conteúdo de notificações (FR-021).

## Cabeçalho

| Item | Valor |
|---|---|
| Experimento | |
| Tipo da sessão (`kind`) | |
| Forma (`topology`) e estratégia (`strategy`) | |
| Papel e estado do app do iPhone | |
| Versão do iOS | |
| Versão do software do relógio | |
| Modelo do celular Android | |
| Versão do `wear-probe` | |
| Versão do `ios-probe` | |
| Comando de análise usado | |

## Verificações do lado Android

No início, a cada 2 horas e no fim. Campos de `data-model.md` → `Verificação do lado Android`.

| Hora (`at`) | App oficial conectado (`officialAppConnected`) | Notificação do Android chegou (`androidNotificationArrived`) | Saúde sincronizou (`healthSynced`) | Observações (`notes`) |
|---|---|---|---|---|
| | sim / não | sim / não | sim / não / não conferido | |

## Desconexões do lado Android

Uma linha por ocorrência, em toda sessão com o link do iPhone ativo. Campos de `data-model.md` → `Desconexão do lado Android`.

| Hora (`at`) | Causa aparente (`cause`) | Atribuível ao link (`attributable`) | Como foi classificada (`basis`) |
|---|---|---|---|
| | `out-of-range` / `battery` / `bluetooth-off` / `unknown` | `yes` / `no` / `inconclusive` | |

## Observações

Consumo de bateria, comportamentos estranhos, o que precisou de intervenção manual, avisos do iPhone (compartilhamento de notificações), trocas de método de medição (research.md R11).

## Relatório calculado

<!-- Cole aqui a saída de tools/analyze.py -->
