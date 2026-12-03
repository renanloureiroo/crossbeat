# ADR 0007: O relógio e a bridge usam o mesmo applicationId

- **Status:** aceita
- **Data:** 2026-11-27

## Contexto

O `android-bridge` manda ao relógio os dados do Samsung Health pela Wearable Data Layer API. A Data Layer só entrega mensagens entre apps com o **mesmo nome de pacote** e a **mesma assinatura** no celular e no relógio.

## Decisão

- `wear/` e `android-bridge/` usam `applicationId = "com.renanloureiroo.crossbeat"`. O `namespace` do código continua separado (`dev.crossbeat.wear` e `dev.crossbeat.bridge`).
- Os dois são assinados com a mesma chave: a chave de debug da máquina no desenvolvimento e uma chave de release comum na distribuição.
- O app iOS usa o bundle id `com.renanloureiroo.crossbeat`, sem relação com a Data Layer.
- O prefixo `com.renanloureiroo` é o da conta de desenvolvedor que publica o app. Quem compilar um fork troca os identificadores pelos seus (os dois apps Android precisam continuar iguais entre si).

## Consequências

- Instalar o relógio e a bridge vindos de máquinas diferentes, em debug, quebra a Data Layer: as assinaturas não batem. O README dos dois apps avisa.
- Os dois apps não podem ser publicados como pacotes diferentes na Play Store sem rever esta decisão.
