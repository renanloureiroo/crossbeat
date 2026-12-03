# Ambiente de desenvolvimento

## Hardware necessário

- Galaxy Watch 8 (ou outro Galaxy Watch com Wear OS), já ativado com um celular Android
- Um celular Android (pareamento oficial e `android-bridge`)
- Um iPhone físico. O simulador do iOS não tem Bluetooth
- Um Mac com Xcode (para o app iOS)

## Relógio (`wear/`)

**Ferramentas:** Android Studio (versão estável mais recente) e JDK 17.

**Habilitar a depuração no relógio:**

1. Em *Configurações → Sobre o relógio → Software*, toque várias vezes em *Versão do software* até liberar as opções do desenvolvedor.
2. Em *Opções do desenvolvedor*, ative *Depuração ADB* e *Depurar por Wi-Fi*.
3. Deixe o relógio e o computador na mesma rede Wi-Fi.

**Parear e conectar por Wi-Fi:**

```bash
# Em "Depurar por Wi-Fi" → "Parear novo dispositivo", o relógio mostra IP:porta e um código
adb pair <ip>:<porta-de-pareamento>
adb connect <ip>:<porta>
adb devices
```

**Logs úteis:**

```bash
adb logcat -s Crossbeat:* BluetoothGatt:* BtGatt.GattService:*
```

## iPhone (`ios/`)

- Xcode (versão estável mais recente), alvo iOS 17 ou superior.
- **Assinatura:** com Apple ID gratuito (*Personal Team*), o app instalado expira em 7 dias. TestFlight e distribuição exigem o Apple Developer Program.
- *Capabilities:* Background Modes (`bluetooth-peripheral`, `bluetooth-central`) e HealthKit.
- Para inspecionar o lado BLE durante testes, use nRF Connect ou LightBlue no iPhone. São só ferramentas de desenvolvimento.

## Android (`android-bridge/`)

- Android Studio e JDK 17.
- O relógio e a bridge precisam ser assinados com a mesma chave (a de debug da mesma máquina serve), senão a Data Layer não entrega as mensagens ([ADR 0007](adr/0007-mesmo-application-id-no-relogio-e-na-bridge.md)).
- Samsung Health Data SDK: para ler dados durante o desenvolvimento, ative o **Developer Mode for Data Read** no Samsung Health. Para distribuir o app, é necessária aprovação da Samsung.

## Protocolo (`protocol/`)

- Não é preciso instalar o `protoc`: o plugin do Wire gera o Kotlin no build do `wear/` e do `android-bridge/`, e o Swift é escrito à mão no `ios/CrossbeatKit` ([ADR 0006](adr/0006-codec-do-protocolo.md)).
- Depois de mudar o `.proto`, atualize os vetores (`python3 -I protocol/tools/gen_vectors.py > protocol/testvectors/vectors.json`) e rode os testes dos dois lados:

```bash
(cd wear && ./gradlew :app:testDebugUnitTest)
(cd ios/CrossbeatKit && swift test)
```

## Fluxo de trabalho

O desenvolvimento é **spec-first**, com o [Spec Kit](https://github.com/github/spec-kit). Os princípios do projeto estão na [constituição](../.specify/memory/constitution.md).

```bash
# Instalar a CLI (uma vez)
uv tool install specify-cli
```

No Claude Code, dentro do repositório:

| Skill | Pra quê |
|---|---|
| `/speckit-specify` | Cria `specs/NNN-nome/spec.md` a partir da descrição da funcionalidade |
| `/speckit-clarify` | (opcional) Perguntas para tirar ambiguidades antes do plano |
| `/speckit-plan` | Plano técnico (`plan.md`, modelo de dados, contratos) |
| `/speckit-tasks` | Quebra o plano em `tasks.md` |
| `/speckit-analyze` | (opcional) Consistência entre spec, plano e tarefas |
| `/speckit-implement` | Executa as tarefas |

Decisões de arquitetura viram uma [ADR](adr/).
