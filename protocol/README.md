# protocol/

Fonte da verdade do serviço GATT do Crossbeat, compartilhada entre `wear/` e `ios/`.

- `proto/crossbeat/v1/`: mensagens protobuf (v1)
- `testvectors/vectors.json`: bytes esperados de cada mensagem e do framing, usados pelos testes do relógio e do iOS
- `tools/gen_vectors.py`: gera os vetores com um codificador independente (`python3 -I protocol/tools/gen_vectors.py > protocol/testvectors/vectors.json`)
- Framing, UUIDs e regras de versionamento: [docs/protocolo.md](../docs/protocolo.md)

No Kotlin, o plugin do Wire gera o código a cada build a partir de `proto/`. No Swift, as mensagens ficam escritas à mão em `ios/CrossbeatKit` ([ADR 0006](../docs/adr/0006-codec-do-protocolo.md)).
