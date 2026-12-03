# Experimento 2: primeiro link pela forma B

Roteiro em [quickstart.md](../../quickstart.md), Experimento 2. Tarefa T026. O relógio procura o iPhone e conecta (forma B).

> O registro bruto da sessão ainda não foi copiado do relógio: o Wi-Fi do relógio caiu antes da cópia. Os resultados abaixo vêm da tela do relógio, do iPhone e do Galaxy Wearable. A contagem exata da rajada e o tempo de cada evento são acrescentados quando o registro for copiado.

## Cabeçalho

| Item | Valor |
|---|---|
| Data | 2026-11-27, à tarde (UTC−3) |
| Tipo da sessão (`kind`) | `exploratory` |
| Forma e estratégia | `B` / `b-autoconnect` |
| Papel e estado do app do iPhone | `link-peripheral`, em primeiro plano |
| Relógio | Galaxy Watch8 (SM-L330), One UI 9 Watch, Wear OS 7, Android 17 (API 37) |
| Celular Android | Galaxy S21 FE, Android 16, One UI 8.0 |
| iPhone | iPhone 17 Pro Max, iOS 27.2.1 |
| `wear-probe` | 0.3.0 |
| `ios-probe` | 0.1.0 |

## Resultados

| Passo do roteiro | Resultado |
|---|---|
| Recusa do pareamento na primeira tentativa | **Não feito**: o pareamento foi aceito de primeira. Fica para uma próxima sessão |
| Pareamento | Aceito no iPhone. O relógio chegou a `ready` (Notification Source do ANCS assinado), no papel `central` |
| App oficial no Android durante o link | **Conectado** o tempo todo (conferido pelo desenvolvedor no Galaxy Wearable) |
| Aviso de compartilhamento de notificações no iPhone | **Apareceu um segundo pedido**, depois do pareamento, no meio da primeira série. Foi aceito. O estado anterior da opção não foi visto |
| Primeira série (5 notificações, 1 min) | Nenhum evento no relógio: as notificações chegaram só ao iPhone. O compartilhamento ainda não estava autorizado quando o relógio assinou o ANCS |
| Depois de autorizar | Ainda sem eventos até **reconectar** (Parar link → Conectar). Depois da reconexão, as notificações chegaram |
| Segunda série (3 notificações, 1 min) | `ancs_event` e `ancs_attrs` com `testSeq` 1, 2 e 3 no relógio |
| Remoção da `#0002` no iPhone | `ancs_event` com `event=removed` no relógio |
| Reagendamento com o mesmo identificador | O app reagendou ("Reagendada … em 5 s"), mas **nenhum evento** apareceu na lista do relógio. A confirmar no registro |
| Rajada de 20 (`#0004` a `#0023`) | Disparada pelo Mac às 15:02:59 com o comando remoto do `ios-probe`. Contagem a fazer no registro |

## Leitura

- **A forma B funciona com o Android conectado**: link criado, bond feito, ANCS assinado e eventos recebidos, sem desconexão visível do Android.
- **A autorização de notificações exige reconexão.** O iOS pede a permissão de compartilhar notificações depois do pareamento. Se o acessório assinou o ANCS antes, os eventos só começam depois de uma reconexão. O app de produto deve reconectar, ou refazer as assinaturas, quando o iPhone muda essa autorização.
- **As notificações do iPhone não aparecem na tela do relógio**: o protótipo só registra (FR-007). Exibir é trabalho do produto.
