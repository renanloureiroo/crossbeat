# Contrato: link BLE entre o relógio e o iPhone

**Feature**: [../spec.md](../spec.md) | **Decisões**: [../research.md](../research.md) (R3 a R7)

Este contrato descreve o que cada aparelho põe no ar e o que espera do outro. Ele vale só para o protótipo. Os UUIDs próprios abaixo são descartáveis: **não** são o serviço GATT do Crossbeat e não entram em `protocol/`.

## Identificadores

| Nome | UUID | Dono |
|---|---|---|
| Serviço ANCS | `7905F431-B5CE-4E99-A40F-4B1E122D00D0` | iOS |
| Notification Source (notify) | `9FBF120D-6301-42D9-8C58-25E699A21DBD` | iOS |
| Control Point (write com resposta) | `69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9` | iOS |
| Data Source (notify) | `22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB` | iOS |
| Serviço do protótipo | `770A5C81-DF05-4EFE-96F2-D8C42C46197B` | `ios-probe` |
| Característica de informação (read) | `2B005D3B-EF8C-4FF7-B357-EC0263CCC5D2` | `ios-probe` |

Identificador do app do iPhone, usado para reconhecer as notificações de teste: `dev.crossbeat.probe`.

## Forma A: o relógio se anuncia

**Relógio (`wear-probe`)**

| Item | Valor |
|---|---|
| Tipo de anúncio | Legado, conectável |
| Pacote de anúncio | Flags e *service solicitation* de 128 bits com o UUID do ANCS |
| *Scan response* | Nome Bluetooth do próprio relógio. Se não couber nos 31 bytes, o anúncio é refeito uma vez sem o nome |
| Servidor GATT | Aberto sem serviços próprios, só para receber o aviso de conexão |
| Ao receber a conexão | Para o anúncio e abre um cliente GATT (`TRANSPORT_LE`) para o mesmo aparelho |

> **Nota de implementação (2026-11-26)**: o anúncio legado do Android não permite um nome local arbitrário; ele só inclui o nome do adaptador. Trocar o nome do adaptador para `CB-Probe` mudaria também o que o celular Android vê, e por isso não é feito (FR-002). O relógio é reconhecido pelo UUID do ANCS em serviços solicitados, que é o que o `link-central` usa.

**iPhone (`ios-probe`, papel `link-central`)**

| Item | Valor |
|---|---|
| Descoberta | Scan pelo UUID do ANCS em serviços solicitados; depois do primeiro contato, pelo identificador salvo |
| Conexão | `connect` com exigência de ANCS e reconexão automática; o pedido fica pendente sem prazo |
| Segundo plano | Modo `bluetooth-central` com restauração de estado |

## Forma B: o relógio conecta

**iPhone (`ios-probe`, papel `link-peripheral`)**

| Item | Valor |
|---|---|
| Anúncio | UUID do serviço do protótipo e nome local `CB-Probe-iOS` (o nome e o UUID só são visíveis com o app em primeiro plano) |
| Serviço publicado | Serviço do protótipo com a característica de informação |
| Característica de informação | Texto UTF-8 `ios=<versão>;app=<versão>;role=link-peripheral` |
| Segundo plano | Modo `bluetooth-peripheral` com restauração de estado |

**Relógio (`wear-probe`)**

| Item | Valor |
|---|---|
| Descoberta | Scan com filtro pelo UUID do serviço do protótipo |
| Primeira conexão | Cliente GATT direto (`autoConnect=false`, `TRANSPORT_LE`) |
| Reconexão | Cliente GATT com `autoConnect=true` para o endereço do aparelho pareado |

## Sequência comum depois de conectar

1. O relógio descobre os serviços. O ANCS pode não aparecer.
2. Sem bond, o relógio inicia o pareamento. O iPhone mostra o diálogo, e o desenvolvedor confirma nos dois aparelhos.
3. Com o bond concluído, o relógio espera 1 segundo e redescobre os serviços, com até 3 tentativas a cada 2 segundos.
4. O relógio assina o *Service Changed*, o Data Source e, por último, o Notification Source.
5. Com o Notification Source assinado, o link está **pronto**.

Falhas:

| Situação | Comportamento do relógio |
|---|---|
| Pareamento recusado ou expirado | Grava `pairing_failed`, volta a procurar e permite nova tentativa |
| ANCS ausente depois das 3 tentativas | Grava `link_down` com motivo `ancs-not-found`, desconecta e volta a procurar |
| *Service Changed* | Redescobre os serviços e refaz as assinaturas |
| Bond removido em qualquer lado | Grava `bond_lost` e para de tentar |

## Subconjunto do ANCS usado

### Notification Source

Pacote de 8 bytes, com o identificador em *little-endian*:

| Byte | Campo | Valores |
|---|---|---|
| 0 | EventID | 0 adicionada, 1 modificada, 2 removida |
| 1 | EventFlags | bit 0 silenciosa, bit 1 importante, bit 2 pré-existente, bit 3 ação positiva, bit 4 ação negativa |
| 2 | CategoryID | 0 outra, 1 chamada recebida, 2 chamada perdida, 3 correio de voz, 4 social, 5 agenda, 6 e-mail, 7 notícias, 8 saúde, 9 finanças, 10 localização, 11 entretenimento |
| 3 | CategoryCount | Quantidade de notificações ativas na categoria |
| 4 a 7 | NotificationUID | Vale só até a próxima queda do link |

A posição dos bytes vem de uma fonte secundária; a ordem dos campos e os valores vêm da especificação da Apple. O primeiro pacote recebido no relógio confirma o formato.

### Control Point e Data Source

Só o comando *Get Notification Attributes* (ID 0), e só para eventos de notificação adicionada:

| Pedido | Conteúdo |
|---|---|
| Comando | `0x00` |
| NotificationUID | 4 bytes |
| Atributo 0 (identificador do app) | sem tamanho máximo |
| Atributo 1 (título) | tamanho máximo de 32 bytes |

A resposta chega pelo Data Source e pode vir em mais de um pacote. O relógio junta os pacotes até completar os dois atributos.

O protótipo **não** usa: *Get App Attributes*, *Perform Notification Action*, mensagem, subtítulo, data nem o AMS.

## Privacidade

- O título só é gravado quando o identificador do app é `dev.crossbeat.probe`.
- Para as demais notificações, o registro guarda o identificador do app, a categoria e o evento, e nada do conteúdo.
- O endereço do iPhone fica só no relógio e não aparece nos relatórios.
