# ADR 0005: O relógio inicia a conexão com o iPhone

- **Status:** aceita
- **Data:** 2026-11-27

## Contexto

O relógio é sempre GATT client do ANCS e do AMS, mas a conexão com o iPhone pode começar de dois jeitos ([arquitetura](../arquitetura.md)):

- **A.** O relógio anuncia com *service solicitation* do ANCS, e o iPhone conecta.
- **B.** O relógio procura o iPhone e conecta nele.

A validação da spec 001 testou as duas no Galaxy Watch 8 (Wear OS 7), pareado com um Android. O resultado está em [evidence/verdict.md](../../specs/001-dual-link-validation/evidence/verdict.md).

## Decisão

**Forma B: o relógio é central e inicia a conexão.** O app Crossbeat iOS anuncia um serviço próprio. O relógio escaneia por esse serviço, conecta, faz o bond e assina o ANCS. Depois do bond, a reconexão usa `connectGatt(autoConnect=true)` com o endereço do iPhone pareado.

**O app no iPhone é necessário.** Ele anuncia o serviço do Crossbeat (modo `bluetooth-peripheral`, com *state restoration*) para o relógio encontrar o iPhone. No primeiro pareamento, o app precisa estar em primeiro plano, porque em segundo plano o iOS esconde o UUID do anúncio.

## Motivos

- A forma B foi a única testada de ponta a ponta: bond, ANCS assinado e notificações recebidas, com o Android conectado o tempo todo.
- A forma A também é possível: o relógio anuncia com o Android conectado, no Wear OS 6 e no 7. Mas a conexão e o ANCS por ela não foram testados.
- A forma B dá ao relógio o controle da reconexão, que é o que o produto precisa garantir.

## Consequências

- O produto tem dois apps desde o MVP: Crossbeat Wear e Crossbeat iOS. O app iOS não lê o ANCS; ele só torna o iPhone encontrável e, depois, carrega o serviço GATT do Crossbeat.
- O pareamento acontece com o app iOS aberto.
- O iOS pede, num segundo aviso, a permissão de compartilhar notificações com o acessório. O relógio precisa reconectar, ou refazer as assinaturas do ANCS, depois dessa autorização.
- **Riscos assumidos**, a medir no produto: reconexão sozinha depois de quedas e reinícios, comportamento com o app iOS em segundo plano ou encerrado, regras de relançamento do iOS 26 em diante (AccessorySetupKit), estabilidade por 8 horas e bateria.
- Se o app iOS em segundo plano não sustentar a reconexão, a alternativa conhecida é a forma A, com o app iOS como central e `CBConnectPeripheralOptionEnableAutoReconnect`.
