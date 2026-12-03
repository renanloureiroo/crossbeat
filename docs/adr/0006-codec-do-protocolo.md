# ADR 0006: Wire no Kotlin, codec próprio no Swift e vetores de teste comuns

- **Status:** aceita
- **Data:** 2026-11-27

## Contexto

O protocolo é protobuf ([docs/protocolo.md](../protocolo.md)) e precisa de código em Kotlin (`wear/`, `android-bridge/`) e em Swift (`ios/`). O caminho padrão é o `protoc` com plugins para cada linguagem, mas isso exige o `protoc` instalado em cada máquina e um passo de geração antes do Xcode, já que o código gerado não é versionado.

## Decisão

- **Kotlin:** [Wire](https://github.com/square/wire), pelo plugin do Gradle. Ele lê `protocol/proto` direto, sem `protoc`, e gera o código a cada build.
- **Swift:** um codec protobuf próprio e pequeno no pacote `ios/CrossbeatKit` (varint, `fixed64`, campos de tamanho variável, repetidos compactados ou não), com as mensagens v1 escritas à mão. Sem dependência externa e sem passo de geração.
- **Vetores comuns:** `protocol/testvectors/vectors.json` traz os bytes esperados de cada mensagem e do framing, gerados por um terceiro codificador, independente dos dois ([`protocol/tools/gen_vectors.py`](../../protocol/tools/gen_vectors.py)). Os testes do relógio e do iOS codificam e decodificam todos os vetores.

## Consequências

- Compilar não exige nada além do Android Studio e do Xcode.
- Mudar o `.proto` exige atualizar as mensagens Swift à mão e acrescentar vetores. O princípio VI já exige as duas implementações no mesmo PR; os vetores pegam a divergência.
- Se o número de mensagens crescer muito, a troca para `swift-protobuf` com geração é uma mudança local ao `CrossbeatKit`.
