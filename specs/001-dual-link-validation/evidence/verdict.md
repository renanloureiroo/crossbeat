# Veredito da validação da conexão dupla

> **Veredito preliminar, de 2026-11-27.** O desenvolvedor decidiu encerrar a validação antes do roteiro completo e seguir para o produto. Os itens não medidos viram riscos assumidos, medidos durante o desenvolvimento. Uma sessão passiva de 8 horas (Experimento 4, T046) roda em seguida; o resultado dela confirma ou ajusta este veredito e entra na seção "Sessão de 8 horas".

## 1. Veredito

**Viável com ressalvas.**

No Galaxy Watch 8 com Wear OS 7, pareado com um Galaxy S21 FE, o relógio criou um link BLE pareado com um iPhone (iOS 27.2.1) e recebeu as notificações dele pelo ANCS. O app oficial no Android continuou conectado durante todo o link. Isso responde à hipótese central da [ADR 0002](../../../docs/adr/0002-conexao-dupla-ble.md).

As ressalvas são o que não foi medido: estabilidade por 8 horas, reconexão sozinha depois de uma queda, comportamento com o app do iPhone fechado e consumo de bateria.

## 2. Critérios de sucesso

| Critério | Resultado | Sessão que sustenta |
|---|---|---|
| SC-001: 8 horas seguidas recebendo notificações do iPhone | Não medido; sessão passiva pendente | — |
| SC-002: nenhuma desconexão do Android atribuível ao link | Nenhuma desconexão observada durante o link do Experimento 2, que foi curto. A linha de base sem o iPhone (T032) não foi feita | [experimento-2-forma-b.md](sessions/experimento-2-forma-b.md) |
| SC-003: 100% das notificações de teste do Android | Não medido. O método de contagem foi validado: o Galaxy Watch não deixa apps lerem as notificações espelhadas, e a contagem é feita pelo painel da Samsung (`tools/count-mirrored.sh`), testada com 3 de 3 | [20261127-0858-none.md](sessions/20261127-0858-none.md) |
| SC-004: link de volta em até 2 minutos em 5 tentativas por tipo | Não medido | — |
| SC-005: 95% das notificações do iPhone geradas com o link ativo | Parcial: 3 de 3 entregues ao vivo depois de autorizado o compartilhamento | [experimento-2-forma-b.md](sessions/experimento-2-forma-b.md) |

## 3. Comparação das formas

| Forma | Funcionou | O que foi visto | Limitações |
|---|---|---|---|
| **A. O relógio se anuncia** | Anúncio: sim. Conexão e ANCS: **não testados** | O relógio anuncia com *service solicitation* do ANCS mesmo conectado ao Android, no Wear OS 6 e no 7 ([experimento-1-anuncio.md](sessions/experimento-1-anuncio.md)). O relato de que o Wear OS suprime o anúncio não se confirmou | O anúncio usa o nome do relógio; não dá para definir um nome próprio sem renomear o adaptador |
| **B. O relógio conecta no iPhone** | **Sim** | Bond, ANCS assinado, eventos `added` e `removed` recebidos, Android conectado | Exige o app do iPhone anunciando um serviço próprio, ao menos no primeiro pareamento (com o app em segundo plano, o iOS esconde o UUID) |

**Forma recomendada: B**, com a estratégia `b-autoconnect` (reconexão por `connectGatt(autoConnect=true)` ao iPhone pareado). É a única testada de ponta a ponta. A forma A segue como alternativa conhecida.

## 4. App no iPhone

**Necessário.** Na forma B, o iPhone só é encontrado se um app anunciar o serviço do Crossbeat; sem ele, o relógio não tem como achar o iPhone no primeiro pareamento. Se o link se mantém e se restabelece com o app em segundo plano, encerrado ou sem anunciar não foi medido. Até lá, o produto assume que o app iOS mantém o link (modo `bluetooth-peripheral` com *state restoration*).

## 5. Ressalvas

1. **Autorização de notificações exige reconexão.** O iOS pede a permissão de compartilhar notificações num segundo aviso, depois do pareamento. Se o relógio já assinou o ANCS, os eventos só chegam depois de reconectar. O produto deve detectar isso e reconectar ou refazer as assinaturas.
2. **Reconexão não medida**: queda por distância, Bluetooth desligado, reinício do relógio e do iPhone.
3. **Segundo plano no iOS não medido**: app em segundo plano, encerrado à força e as regras de relançamento do iOS 26 em diante (TN3115, AccessorySetupKit).
4. **Bateria e 8 horas não medidas.**
5. **Reagendar uma notificação com o mesmo identificador não gerou evento visível no relógio.** A confirmar no registro.
6. **Notificações do Android no Galaxy Watch**: chegam pelo painel próprio da Samsung, fora do sistema de notificações do Android. Apps no relógio não conseguem lê-las, nem pelo `logcat` (o Wear OS 7 nega o acesso sem pedir aprovação). Isso afeta qualquer recurso futuro que dependa de ler as notificações do Android no relógio.
7. **O Wi-Fi do relógio desliga sozinho** quando ele está conectado ao celular, e a depuração cai junto. Isso afeta o fluxo de desenvolvimento, não o produto.

## 6. O que falhou

Nada que invalide a hipótese. O plano B (alternância entre Android e iOS, research.md R14) não precisou ser medido.

## 7. Decisões registradas

- [ADR 0005: o relógio inicia a conexão com o iPhone](../../../docs/adr/0005-iniciador-da-conexao-com-o-iphone.md)
- [ADR 0002: conexão dupla via BLE](../../../docs/adr/0002-conexao-dupla-ble.md), agora aceita
- [Arquitetura: quem inicia a conexão](../../../docs/arquitetura.md#conexão-com-o-iphone-o-relógio-inicia)

## Sessão de 8 horas

_Pendente: sessão passiva, preenchida quando o registro for copiado do relógio._
