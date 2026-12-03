# Implementation Plan: Validação da conexão dupla

**Branch**: `001-dual-link-validation` | **Date**: 2026-11-26 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/001-dual-link-validation/spec.md`

## Summary

A validação precisa provar, no hardware real, que o Galaxy Watch 8 mantém um link BLE pareado com um iPhone e recebe as notificações dele pelo ANCS, sem prejudicar o pareamento com o Android. O que ela entrega é um veredito com evidências, uma ADR nova e a ADR 0002 com status definido.

A abordagem é um protótipo descartável em `prototypes/001-dual-link-validation/`, com três partes:

- **`wear-probe`** (relógio): cria o link nas duas formas, lê o Notification Source do ANCS, reconecta sozinho e grava tudo num registro que sobrevive ao reboot.
- **`ios-probe`** (iPhone): app mínimo com três papéis (segurar o link como central, anunciar como peripheral, ou só gerar notificações de teste). É ele que permite responder se um app no iPhone é necessário.
- **`tools`** (Mac): script que calcula as métricas a partir do registro e script que envia as notificações de teste do Android.

Os experimentos seguem a ordem de risco. O primeiro é o mais barato que pode eliminar a forma A: a pesquisa encontrou um relato, não confirmado, de que o Wear OS suprime o anúncio BLE enquanto o relógio está conectado ao celular companheiro. Os detalhes estão em [research.md](research.md), e o roteiro em [quickstart.md](quickstart.md).

## Technical Context

**Language/Version**: Kotlin 2.4.x (relógio), Swift 6 (iPhone), Python 3 só com biblioteca padrão (scripts no Mac) e shell

**Primary Dependencies**: APIs de Bluetooth LE do Android (`BluetoothLeAdvertiser`, `BluetoothGattServer`, `BluetoothGatt`), Compose for Wear OS (`compose-material3` 1.7.x), Core Bluetooth e UserNotifications no iOS. Nenhuma biblioteca de terceiros para BLE

**Storage**: arquivos JSONL só de acréscimo no armazenamento interno do app do relógio; fichas e relatórios em Markdown no repositório. Sem banco de dados

**Testing**: roteiro manual em hardware real ([quickstart.md](quickstart.md)). Sem testes automatizados (FR-023). Simulador e emulador não contam (FR-020)

**Target Platform**: Galaxy Watch 8 com Wear OS 7 (One UI 9 Watch, Android 17, API 37; até 2026-11-27, Wear OS 6 com API 36); iPhone com iOS 17 ou superior; macOS para as ferramentas

**Project Type**: protótipo descartável, com um app Wear OS, um app iOS e scripts de linha de comando

**Performance Goals**: link de volta em até 2 minutos depois de cada interrupção (SC-004); eventos de notificação registrados em poucos segundos; 95% ou mais das notificações de teste do iPhone e 100% das do Android (SC-005, SC-003)

**Constraints**: o relógio nunca é despareado do Android; sem servidor e sem telemetria; registros só nos aparelhos e no Mac; o protótipo roda em segundo plano, com a tela apagada, e sobrevive ao reboot; sem Merge, LibreWear ou WearBridge

**Scale/Scope**: um desenvolvedor, um relógio, um iPhone e um Android. Sessões de até 8 horas, com 48 notificações de teste de cada lado. Uma tela no relógio e uma no iPhone

Não restou nenhum item "NEEDS CLARIFICATION". As perguntas que a documentação não responde são objeto da própria validação e estão listadas em [research.md](research.md), na seção "Riscos que só o hardware resolve".

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio | Situação | Como o plano atende |
|---|---|---|
| I. Conexão dupla primeiro, sem sair do Android | Atende | Nenhum passo do roteiro desfaz o pareamento com o Android. O único bond removido durante os testes é o do iPhone. O plano B só é medido se a conexão simultânea falhar |
| II. Só apps do Crossbeat | Atende, com uma observação | No relógio e nos celulares rodam só o `wear-probe` e o `ios-probe`. Uma ferramenta genérica de inspeção Bluetooth é usada no iPhone num único experimento, como apoio de desenvolvimento, o que a FR-022 permite. Os projetos de referência foram lidos para entender o padrão; nenhum código foi copiado |
| III. Sem servidor e sem telemetria | Atende | Os registros ficam no relógio e no Mac. O conteúdo das notificações do dia a dia não é gravado, e os arquivos brutos não são versionados |
| IV. Spec-first | Atende | Spec, plano e tarefas antes do código. O resultado vira a ADR 0005 e define o status da ADR 0002 |
| V. Riscos primeiro | Atende | Esta feature é a aplicação do princípio. Reconexão, segundo plano e reboot são medidos, não presumidos |
| VI. Protocolo como contrato | Atende | `protocol/` não é alterado. O serviço GATT do protótipo usa UUIDs descartáveis, fora de `protocol/` |
| VII. Nativo onde importa | Atende | Kotlin com Compose no relógio e Swift com SwiftUI no iPhone. Os scripts em Python são ferramentas do Mac, não uma camada entre plataformas |

| Restrição técnica | Situação | Como o plano atende |
|---|---|---|
| Watch 8 com Wear OS 7; iPhone com iOS 17 ou superior | Atende | São os alvos do protótipo. O relógio foi atualizado do Wear OS 6 para o 7 em 2026-11-27, antes da linha de base; o Experimento 1 é repetido no sistema novo |
| BLE em segundo plano no iOS com *state restoration* | Atende | Os dois papéis de link do `ios-probe` usam restauração de estado |
| O link sobrevive ao reboot do relógio | Atende | Foreground service iniciado no boot; o reinício é uma das interrupções medidas |
| Permissões sob demanda, com explicação | Atende | Os dois apps pedem as permissões no primeiro uso, com um texto curto |
| Testes de BLE em hardware real | Atende | Todo o roteiro é em hardware |

**Resultado do gate (antes da Fase 0)**: aprovado, sem violações.

**Reavaliação depois da Fase 1**: aprovado, sem violações. O desenho acrescentou duas coisas além do mínimo da spec, ambas dentro dos princípios:

- A leitura do identificador do app e do título pelo Control Point do ANCS, para contar as notificações de teste (SC-005). O título só é gravado para as notificações do próprio protótipo.
- A leitura das notificações espelhadas do Android no relógio, para contar as notificações de teste (SC-003). Só as de título `CB-AND` são gravadas.

## Project Structure

### Documentation (this feature)

```text
specs/001-dual-link-validation/
├── plan.md              # Este arquivo
├── research.md          # Fase 0: decisões e riscos
├── data-model.md        # Fase 1: entidades e estados
├── quickstart.md        # Fase 1: roteiro de validação em hardware
├── contracts/
│   ├── ble-link.md      # O que cada aparelho põe no ar; subconjunto do ANCS
│   ├── event-log.md     # Formato do registro de eventos do relógio
│   └── session-report.md # Comando de análise, relatório, ficha e veredito
├── checklists/
│   └── requirements.md
├── evidence/            # Criada durante a validação
│   ├── sessions/        # Uma ficha por sessão, com o relatório calculado
│   └── verdict.md       # O veredito
└── tasks.md             # Fase 2 (/speckit-tasks)
```

### Source Code (repository root)

```text
prototypes/001-dual-link-validation/
├── README.md                    # Avisa que o código é descartável e aponta para a spec
├── wear-probe/                  # App Wear OS (Kotlin + Compose)
│   ├── settings.gradle.kts
│   ├── build.gradle.kts
│   └── app/src/main/
│       ├── AndroidManifest.xml
│       └── kotlin/dev/crossbeat/probe/
│           ├── MainActivity.kt              # Tela única: estado, sessão, forma, marcações
│           ├── LinkService.kt               # Foreground service, dono do link e do registro
│           ├── BootReceiver.kt              # Inicia o serviço no boot
│           ├── link/                        # Forma A, forma B, bond e reconexão
│           ├── ancs/                        # Notification Source, Control Point e Data Source
│           ├── companion/                   # Estado do link com o Android e notificações espelhadas
│           └── log/                         # Escrita do JSONL e batimento
├── ios-probe/                   # App iOS (Swift + SwiftUI)
│   ├── CrossbeatProbe.xcodeproj
│   └── CrossbeatProbe/
│       ├── ProbeApp.swift
│       ├── ContentView.swift                # Tela única: papel, estado, agendar notificações
│       ├── CentralLink.swift                # Papel link-central (forma A)
│       ├── PeripheralLink.swift             # Papel link-peripheral (forma B)
│       ├── TestNotifier.swift               # Notificações CB-IOS numeradas
│       └── Info.plist
├── tools/
│   ├── analyze.py                           # Relatório da sessão a partir do JSONL
│   └── android-notify.sh                    # Notificações CB-AND pelo adb
└── logs/                        # Registros brutos copiados do relógio (fora do Git)

docs/
├── adr/
│   ├── 0002-conexao-dupla-ble.md            # Status atualizado ao final
│   └── 0005-iniciador-da-conexao-com-o-iphone.md  # Criada ao final
└── arquitetura.md                           # Seção "Questão em aberto" resolvida ao final
```

**Structure Decision**: o protótipo fica em `prototypes/001-dual-link-validation/`, fora de `wear/` e `ios/`, que continuam sem código. A FR-023 diz que o protótipo não é base do app, e a separação torna isso visível na árvore do repositório ([research.md](research.md), R1). Os dois apps têm builds independentes (Gradle e Xcode), como prevê a ADR 0001. As evidências ficam junto da spec, em `evidence/`, e os registros brutos ficam em `logs/`, que entra no `.gitignore`.

## Ordem de execução

A ordem segue o risco, e cada etapa pode encerrar a validação:

| Etapa | O que responde | Se falhar |
|---|---|---|
| 0. Sessão de controle | Como o lado Android se comporta sem o link | Ajustar a forma de medir o lado Android |
| 1. Anúncio com o Android conectado | A forma A é possível? | A forma A é registrada como inviável; segue só a B |
| 2. Primeiro link em cada forma | O relógio cria o link e recebe o ANCS com o Android pareado? | Veredito "inviável" |
| 3. Reconexão e papel do app no iPhone | Qual forma recomendar? O app no iPhone é necessário? | Veredito "viável com ressalvas", com as limitações |
| 4. Sessão de 8 horas | SC-001, SC-002, SC-003 e SC-005 | Veredito "viável com ressalvas" ou "inviável", conforme o lado Android |
| 4b. Dados para o plano B (só se a dupla falhar) | A alternância entre Android e iOS é possível sem desparear? Quanto leva? | Registrar que o plano B também não é viável nesse formato |
| 5. Veredito e documentação | SC-006 e SC-007 | |

O `wear-probe` e o `ios-probe` são construídos em fatias que acompanham essas etapas: o anúncio e o registro primeiro, depois o bond e o ANCS, depois a reconexão e o boot.

## Plano B

Se a conexão dupla não funcionar ou não ficar estável, o projeto segue com um modo de alternância fácil entre Android e iOS: o relógio fala com um celular por vez, e a troca é simples e rápida ([research.md](research.md), R14). A validação não constrói esse modo. Na etapa 4b, e só se a conexão dupla falhar, ela mede com o mesmo protótipo se a alternância é possível sem desparear o relógio e quanto tempo leva.

O princípio I da constituição (versão 2.0.0) já prevê o plano B, e condiciona a adoção dele ao veredito desta validação e a uma ADR. A ADR é escrita na etapa 5, se o veredito for desfavorável. A spec da alternância vem depois e não faz parte desta feature.

## Complexity Tracking

Sem violações da constituição a justificar.
