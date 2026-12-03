# Quickstart: roteiro da validação da conexão dupla

**Feature**: [spec.md](spec.md) | **Plano**: [plan.md](plan.md)

Este é o roteiro para executar a validação no hardware e chegar ao veredito. Os formatos citados estão em [contracts/](contracts/), e as entidades em [data-model.md](data-model.md). Os caminhos são relativos a `prototypes/001-dual-link-validation/`.

Toda evidência vem dos aparelhos reais (FR-020). Em nenhum passo o relógio é despareado do Android (FR-002).

## Pré-requisitos

- Galaxy Watch 8 pareado com o celular Android, com o app oficial e a conta Samsung configurados.
- iPhone físico com iOS 17 ou superior. Anote a versão exata.
- Mac com Android Studio, Xcode, `adb` 30 ou superior e Python 3.
- Relógio e Mac na mesma rede Wi-Fi.
- No iPhone, só para o Experimento 1: nRF Connect ou LightBlue, como ferramenta de inspeção.

## Preparação

**Relógio**

```bash
adb pair <ip>:<porta-de-pareamento>     # ver docs/desenvolvimento.md
adb connect <ip>:<porta>
(cd wear-probe && ./gradlew installDebug)
adb logcat -s CrossbeatProbe:*           # acompanhar em tempo real
```

Abra o app no relógio, conceda as permissões de Bluetooth e de notificações e escolha o celular Android na lista de aparelhos pareados.

**iPhone**: abra `ios-probe/` no Xcode, selecione o seu time de assinatura e instale no aparelho. Conceda as permissões de Bluetooth e de notificações.

**Celular Android**: ative a depuração, conecte ao `adb` e instale o app de notificações de teste com `(cd android-notifier && ./gradlew installDebug)`. No Galaxy Wearable, em **Notificações → Notificações do telefone no relógio**, escolha **Sempre exibir em ambos**, e confira que o **CB Notifier** está permitido em **Notificações do aplicativo**. Com o relógio e o celular no `adb` ao mesmo tempo, aponte o script para o celular com `ANDROID_SERIAL=<serial-do-celular> tools/android-notify.sh …` (a lista sai de `adb devices`), e os comandos do relógio com `adb -s <serial-do-relógio> …`.

**Resultado esperado**: o app do relógio mostra o link como inativo, e uma linha `service_start` aparece no `logcat`.

## Experimento 0: sessão de controle (sem o iPhone)

Mede o comportamento normal do lado Android, para servir de comparação.

1. No relógio, inicie uma sessão do tipo `control`.
2. Apague as notificações `CB-AND` antigas no celular, para o painel do relógio começar vazio. No celular, abra o **CB Notifier** e agende 24 notificações com intervalo de 10 minutos (4 horas). O total enviado aparece no próprio app. Durante a sessão, não apague nenhuma `CB-AND`, nem no celular nem no relógio.
3. Use o relógio normalmente. A cada 2 horas, faça a verificação do lado Android e anote na ficha, com a hora.
4. Encerre a sessão, copie o registro e gere o relatório:

```bash
adb exec-out run-as dev.crossbeat.probe cat files/sessions/<sessionId>.jsonl > logs/<sessionId>.jsonl
tools/count-mirrored.sh            # imprime quantas CB-AND estão no painel do relógio
python3 tools/analyze.py logs/<sessionId>.jsonl --android-sent 24 --android-received <N> --out ../../specs/001-dual-link-validation/evidence/sessions/<sessionId>.md
```

**Resultado esperado**: o relatório mostra as 24 notificações `CB-AND` e o número de desconexões do Android sem o link. Esse número é a linha de base.

**Se falhar**: se as notificações do `adb` não forem espelhadas, ou se o relógio não registrar o estado do link com o Android, adote as alternativas de [research.md](research.md) (R11) e registre a troca na ficha.

## Experimento 1: o relógio anuncia com o Android conectado?

É o teste que pode eliminar a forma A logo de início ([research.md](research.md), R2).

1. Confirme no app oficial que o relógio está conectado ao Android.
2. No relógio, inicie a forma A.
3. No iPhone, abra a ferramenta de inspeção e procure o relógio pelo nome Bluetooth dele (o mesmo que aparece no app oficial) ou pelo UUID do ANCS (`7905F431-…`) em serviços solicitados.

**Resultado esperado**: o relógio grava `advertise_result` com `ok: true`, e o relógio aparece na ferramenta com o UUID do ANCS em serviços solicitados. O anúncio não usa o nome `CB-Probe` ([contracts/ble-link.md](contracts/ble-link.md), nota da forma A).

**Leitura do resultado**:

| O que aconteceu | Conclusão |
|---|---|
| Anúncio visível | A forma A segue para o Experimento 2 |
| `ok: true`, mas nada aparece no iPhone | O anúncio é suprimido com o Android conectado. A forma A é registrada como "não funcionou", com o motivo |
| `ok: false` | Registrar o erro; a forma A não funciona neste relógio |

Para confirmar a causa no segundo caso, afaste o Android até o app oficial mostrar o relógio desconectado e repita. Isso é só diagnóstico: não desfaz o pareamento.

## Experimento 2: primeiro link em cada forma (User Story 1)

Faça uma vez para a forma B e uma para a forma A, se ela passou no Experimento 1. Entre uma e outra, remova o bond no relógio e no iPhone ("Esquecer este dispositivo"). O pareamento com o Android não é tocado.

1. No iPhone, abra o `ios-probe` no papel da forma (`link-peripheral` para B, `link-central` para A) e deixe em primeiro plano.
2. No relógio, inicie uma sessão `exploratory` com a forma escolhida.
3. Na primeira tentativa, recuse o pareamento no iPhone. Confira o app oficial no Android.
4. Tente de novo e confirme o pareamento nos dois aparelhos.
5. No iPhone, agende 5 notificações de teste com intervalo de 1 minuto.
6. Remova uma delas da Central de Notificações do iPhone.
7. No iPhone, reagende uma notificação de teste já entregue, com o mesmo identificador.
8. No iPhone, dispare a rajada de 20 notificações em 1 minuto.
9. Confira o app oficial no Android.

**Resultado esperado**:
- A recusa gera `pairing_failed`, o relógio volta a procurar e o app oficial continua mostrando o relógio conectado.
- Na segunda tentativa, o registro mostra `link_connected`, `bond_state: bonded` e `link_ready`, nessa ordem.
- A tela do relógio mostra o link ativo e desde quando.
- Cada notificação gera `ancs_event: added` e `ancs_attrs` com o `testSeq` em poucos segundos.
- A remoção gera `ancs_event: removed` com o mesmo `uid`.
- O reagendamento gera `modified`, ou `removed` seguido de `added`. Anote na ficha qual dos dois aconteceu.
- A rajada gera os 20 números de sequência no registro. Se faltar algum, anote quais.
- O app oficial continua mostrando o relógio conectado.

**Anote na ficha**: se apareceu um segundo aviso de compartilhamento de notificações no iPhone e como estava a opção "Compartilhar Notificações do Sistema".

**Se nenhuma forma chegar a `link_ready`**: a validação termina aqui, com veredito "inviável" e o registro do que foi tentado.

## Experimento 3: reconexão e papel do app no iPhone (User Stories 3 e 4)

Para cada forma que funcionou, repita a matriz abaixo. Cada célula tem pelo menos 5 tentativas. Em cada tentativa, marque no relógio duas vezes: antes de provocar a interrupção e no momento em que a desfaz (iPhone de volta ao alcance, Bluetooth religado). O tempo de reconexão é contado a partir da segunda marcação. No reinício do relógio, basta a primeira; o próprio boot serve de segunda.

| Interrupção | Como provocar |
|---|---|
| Perda de alcance | Afastar o iPhone até o link cair e voltar |
| Bluetooth do iPhone | Desligar e religar pela Central de Controle; repetir pelos Ajustes |
| Bluetooth do relógio | Desligar e religar |
| Reinício do relógio | Reiniciar e não abrir o protótipo |

Condições do app do iPhone, uma rodada da matriz para cada:

| Condição | Papel | Estado |
|---|---|---|
| App sustentando o link | `link-central` ou `link-peripheral` | Segundo plano, tela bloqueada |
| App só notificando | `notifier-only` | Segundo plano, tela bloqueada |
| App encerrado | qualquer | Encerrado à força |

Nas duas últimas condições, o link é criado antes com o app no papel de link. Para passar a `notifier-only`, troque o papel e reabra o app.

Faça também, uma vez por forma:
- reiniciar o iPhone (antes e depois do primeiro desbloqueio);
- afastar o celular Android com o link do iPhone ativo, e depois o inverso: afastar o iPhone com o Android por perto;
- colocar o relógio em economia de bateria e no carregador;
- por último, remover o bond no iPhone.

Em toda sessão deste experimento, classifique na ficha cada desconexão do Android.

**Resultado esperado**:
- Para cada tentativa, o relatório mostra o tempo entre a segunda marcação e o `link_ready`. A SC-004 é atingida quando todas as tentativas de um tipo voltam sozinhas em até 2 minutos.
- Ao afastar um dos celulares, o link com o outro não cai.
- Ao remover o bond, o registro mostra `bond_lost` e nenhuma tentativa de reconexão depois.

**Saída deste experimento**: a forma recomendada, a estratégia de reconexão e a resposta sobre a necessidade do app no iPhone.

## Experimento 4: sessão de 8 horas (User Stories 1, 2 e 3)

Só para a forma recomendada, na condição do app do iPhone que o Experimento 3 apontou.

1. Carregue os três aparelhos. No iPhone, agende 48 notificações de teste com intervalo de 10 minutos e anote a hora da primeira, mostrada pelo app.
2. No relógio, inicie uma sessão `endurance`.
3. No celular Android, agende no **CB Notifier** 48 notificações com intervalo de 10 minutos.
4. Use o relógio normalmente por 8 horas, sem abrir o protótipo. A cada 2 horas, faça a verificação do lado Android e anote na ficha, com a hora.
5. Encerre a sessão, copie o registro, conte as `CB-AND` no painel do relógio com `tools/count-mirrored.sh` e gere o relatório com `--ios-sent 48 --ios-start <hora> --ios-interval 10 --android-sent 48 --android-received <N>`.
6. Para cada desconexão do Android, preencha a classificação na ficha, comparando com a sessão de controle.

**Resultado esperado**:

| Critério | O que o relatório precisa mostrar |
|---|---|
| SC-001 | 8 horas ou mais de sessão, sem intervenção manual e sem lacunas de registro maiores que 5 minutos |
| SC-002 | Nenhuma desconexão do Android classificada como atribuível |
| SC-003 | 48 de 48 notificações `CB-AND` |
| SC-005 | 95% ou mais das notificações `CB-IOS` geradas com o link ativo, entregues ao vivo (46 de 48, se o link não caiu) |

Se o celular Android precisar sair do alcance do `adb` durante o dia, envie as notificações de teste do Android em blocos e some as quantidades.

## Experimento 4b: dados para o plano B (só se a conexão dupla falhar)

Faça este experimento se nenhuma forma chegou a `link_ready` com o Android conectado, se o link causou desconexões atribuíveis do Android ou se ficou instável. Ele não constrói a alternância; só mede se ela é possível ([research.md](research.md), R14). O relógio continua pareado com o Android o tempo todo.

1. No relógio, inicie uma sessão do tipo `switch`.
2. Desligue o Bluetooth do celular Android e marque no relógio.
3. Estabeleça o link com o iPhone pela forma que chegou mais longe e agende 5 notificações de teste.
4. Religue o Bluetooth do Android e marque no relógio. Depois da marcação, não faça mais nada no relógio: a volta ao Android tem de acontecer sozinha.
5. Repita os passos 2 a 4 pelo menos 3 vezes, sem refazer o pareamento com o iPhone.

**Resultado esperado**: o relatório e a ficha respondem:

| Pergunta | De onde vem a resposta |
|---|---|
| O link com o iPhone funciona com o Android desconectado? | `link_ready` e `ancs_attrs` com `testSeq` |
| O relógio volta ao Android sozinho? Em quanto tempo? | `companion_link: connected` depois da marcação, ou o app oficial |
| O bond com o iPhone sobrevive à troca? | Ausência de `bond_lost` e de novo diálogo de pareamento na repetição |
| Quanto leva a troca em cada sentido? | Intervalo entre a marcação e `link_ready`, e entre a marcação e `companion_link: connected` |

Se o link com o iPhone não funcionar nem com o Android desconectado, registre isso: o plano B, nesse formato, também não é viável.

## Experimento 5: veredito e documentação (User Story 5)

1. Escreva `specs/001-dual-link-validation/evidence/verdict.md`, no formato de [contracts/session-report.md](contracts/session-report.md). Se a conexão dupla falhou, inclua os resultados do Experimento 4b e aponte a alternância entre Android e iOS como o caminho a seguir.
2. Crie `docs/adr/0005-iniciador-da-conexao-com-o-iphone.md`, com a forma escolhida e a necessidade do app no iPhone.
3. Atualize o status da `docs/adr/0002-conexao-dupla-ble.md` para "aceita" ou "rejeitada". Se for "rejeitada", troque a alternativa citada nas consequências pela alternância entre Android e iOS e registre a adoção do plano B numa ADR, como pede o princípio I da constituição.
4. Em `docs/arquitetura.md`, substitua a seção "Questão em aberto: quem inicia a conexão com o iPhone" pela decisão.

**Resultado esperado**: lendo só `docs/` e `evidence/verdict.md`, dá para responder se a conexão dupla é viável, quem inicia a conexão e se é preciso um app no iPhone (SC-006).

## Depois da validação

Remova o protótipo do relógio e do iPhone e apague o bond entre eles, a menos que a próxima spec vá reutilizá-lo. O código em `prototypes/` não é copiado para `wear/` nem para `ios/` (FR-023).
