# ADR 0002: Conexão dupla via BLE, sem tirar o relógio do Android

- **Status:** aceita, com ressalvas (validação preliminar de 2026-11-27)
- **Data:** 2026-11-26; status atualizado em 2026-11-27

## Contexto

As alternativas existentes fazem o relógio funcionar com o iPhone, mas o usuário perde (ou nunca teve) o ecossistema Samsung: Galaxy Wearable, Samsung Health, LTE e firmware. O Watch 8 precisa de um Android pelo menos na ativação.

## Decisão

O relógio fica pareado normalmente com o Android. O app Crossbeat Wear abre uma **conexão BLE adicional** com o iPhone e atua como GATT client do ANCS e do AMS, e como cliente do serviço GATT do Crossbeat.

## Consequências

- O usuário mantém todo o ecossistema Samsung.
- Depende de o rádio e a pilha Bluetooth do relógio sustentarem as duas conexões com estabilidade e consumo de bateria aceitáveis. **Isso precisa ser provado antes de qualquer outra coisa.**
- Se não for viável, a alternativa é o relógio usar só o iPhone depois da ativação, o que elimina o diferencial do projeto.

## Resultado da validação

A [spec 001](../../specs/001-dual-link-validation/) mostrou, no Galaxy Watch 8 com Wear OS 7 pareado com um Galaxy S21 FE, que o relógio cria um link BLE pareado com o iPhone e recebe as notificações pelo ANCS, com o app oficial do Android conectado o tempo todo. Veredito: **viável com ressalvas** ([verdict.md](../../specs/001-dual-link-validation/evidence/verdict.md)).

As ressalvas são riscos assumidos e medidos no produto: estabilidade por 8 horas, reconexão sozinha, comportamento com o app iOS em segundo plano e bateria. Se o produto mostrar que a conexão simultânea não se sustenta, o plano B da constituição (princípio I) é a alternância entre Android e iOS, e não o uso só do iPhone. Quem inicia a conexão está na [ADR 0005](0005-iniciador-da-conexao-com-o-iphone.md).
