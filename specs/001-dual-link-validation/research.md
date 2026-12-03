# Research: Validação da conexão dupla

**Feature**: [spec.md](spec.md) | **Plano**: [plan.md](plan.md) | **Data**: 2026-11-26

Esta pesquisa foi feita em documentação e em relatos públicos. **Nada aqui foi testado no hardware.** Cada item traz o grau de confiança da fonte:

- **[primária]**: documentação da Apple, do Android ou resposta de engenheiro da Apple.
- **[secundária]**: fabricante, projeto open source ou relato de comunidade.
- **[não confirmado]**: afirmação sem fonte primária, que só o teste no relógio resolve.

Os projetos open source citados (WearBridge, watchbridge e outros) serviram só para entender o padrão de conexão. Nenhum código foi copiado e nenhum deles é dependência (FR-022).

## Resumo das decisões

| # | Tema | Decisão |
|---|---|---|
| R1 | Onde fica o código | Protótipo descartável em `prototypes/001-dual-link-validation/`, fora de `wear/` e `ios/` |
| R2 | Ordem dos experimentos | Primeiro o teste que pode derrubar a forma A: anunciar com o Android conectado |
| R3 | Forma A (relógio se anuncia) | Anúncio legado com *service solicitation* do ANCS; GATT server para receber a conexão e `connectGatt` no mesmo aparelho |
| R4 | Forma B (relógio conecta) | Scan pelo serviço do app de teste no iPhone; `connectGatt` e `createBond()` |
| R5 | Bond e descoberta do ANCS | `createBond()` a partir do relógio; redescobrir os serviços depois do bond, com novas tentativas |
| R6 | App mínimo no iPhone | Construir já no início, com três papéis selecionáveis; "sem app" é uma condição de teste, não o ponto de partida |
| R7 | Reconexão | Uma estratégia por forma, registrada em cada evento, com variantes medidas separadamente |
| R8 | Segundo plano e reboot | Foreground service `connectedDevice` e receiver de `BOOT_COMPLETED` |
| R9 | Registro de eventos | Arquivo JSONL só de acréscimo no relógio, com batimento a cada 60 s |
| R10 | Contagem das notificações do iPhone | Notificações locais numeradas, agendadas pelo app de teste; o relógio lê app e título pelo Control Point |
| R11 | Verificação do lado Android | Automática (estado do link e notificações espelhadas) mais conferência manual a cada 2 horas |
| R12 | Métricas | Script de análise no Mac, lendo o JSONL |
| R13 | Versões e ferramentas | Versões estáveis atuais de AGP, Kotlin, Compose for Wear OS e Xcode |
| R14 | Plano B | Se a conexão dupla falhar, o projeto segue com alternância fácil entre Android e iOS; a validação coleta os dados básicos para isso |

---

## R1. Onde fica o código do protótipo

**Decisão**: criar `prototypes/001-dual-link-validation/` com três partes: `wear-probe/` (app do relógio), `ios-probe/` (app do iPhone) e `tools/` (scripts do Mac). As pastas `wear/` e `ios/` continuam sem código.

**Motivo**: a FR-023 diz que o protótipo não é base do app. Mantê-lo fora das pastas de produto impede que ele vire o app por inércia e deixa claro o que pode ser apagado depois do veredito.

**Alternativas consideradas**:
- Colocar em `wear/` e `ios/`: rejeitada, porque mistura código descartável com o lugar do produto.
- Repositório separado: rejeitada, porque as evidências e a spec ficariam longe do código que as gerou (ADR 0001).

## R2. Ordem dos experimentos

**Decisão**: a validação começa pelo teste mais barato que pode invalidar a forma A: o relógio consegue anunciar enquanto está conectado ao Android?

**Motivo**: um projeto de terceiros (watchbridge) afirma, num comentário de código, que "o Wear OS suprime em silêncio o anúncio BLE quando o relógio tem conexão ativa com o celular companheiro" **[não confirmado]**. É uma única fonte, mas, se valer no Watch 8, a forma A falha exatamente no cenário da conexão dupla. Esse teste leva minutos e não precisa do app do iPhone: basta um scanner genérico no iPhone para ver se o anúncio aparece.

Nenhum dos projetos pesquisados documenta o relógio mantendo o Android e o iPhone ao mesmo tempo. O Merge afirma que faz isso, mas não publica como **[secundária]**. A hipótese do Crossbeat não tem evidência pública a favor nem contra.

**Alternativas consideradas**: começar pela forma A completa, com bond e ANCS. Rejeitada, porque gastaria dias antes de descobrir um bloqueio que um scanner mostra em minutos.

## R3. Forma A: o relógio se anuncia e o iPhone conecta

**Decisão**:
- Anúncio legado e conectável (`BluetoothLeAdvertiser.startAdvertising`), com o UUID do ANCS em *service solicitation* no pacote de anúncio e o nome do aparelho no *scan response*.
- O relógio abre um `BluetoothGattServer` só para ser avisado da conexão recebida. Ao receber `onConnectionStateChange(CONNECTED)`, para o anúncio e chama `connectGatt` no mesmo `BluetoothDevice`, com `TRANSPORT_LE`, para atuar como cliente GATT sobre o link que já existe.
- O anúncio é iniciado uma vez por tentativa de conexão, sem ciclos rápidos de liga e desliga.

**Motivo**:
- `addServiceSolicitationUuid` existe desde a API 31 **[primária]**. O UUID de 128 bits ocupa 18 dos 31 bytes do anúncio legado, por isso o nome vai no *scan response*.
- O padrão "GATT server para receber, `connectGatt` para descobrir" é usado por um projeto num Galaxy Watch7 com Wear OS 6 **[secundária]**. Não há documentação do Android que garanta que `connectGatt` reaproveita o link **[não confirmado]**.
- Um relato no fórum da Samsung fala em erro de "too many advertisers" depois de centenas de ciclos de anúncio, com o Bluetooth quebrado até reiniciar **[secundária]**. Daí a regra de não ciclar.
- A especificação do ANCS não menciona *service solicitation* **[primária, negativa]**. É uma convenção dos exemplos de fabricantes (Nordic, ESP-IDF), não um requisito da Apple.

**A verificar no hardware**: se o Watch 8 anuncia com o Android conectado (R2); se `connectGatt` funciona sobre a conexão recebida e com qual valor de `autoConnect`; se o link cai quando nenhum cliente o assume.

**Alternativas consideradas**:
- `AdvertisingSet` (anúncio estendido): rejeitada, porque não há evidência de que o iOS aceite *solicitation* em PDUs estendidos.
- Parear pelos Ajustes do iPhone, sem app: mantida só como observação. Há relatos de que o iOS 18 deixou de listar periféricos com *solicitation* do ANCS nos Ajustes **[secundária]**, e a Apple diz que a reconexão BLE precisa de um app ou de o acessório continuar procurando **[primária]**.

## R4. Forma B: o relógio procura o iPhone e conecta

**Decisão**:
- O app de teste do iPhone anuncia um serviço próprio do protótipo pelo `CBPeripheralManager` (UUID em [contracts/ble-link.md](contracts/ble-link.md)).
- O relógio escaneia com filtro por esse UUID, chama `connectGatt(autoConnect=false, TRANSPORT_LE)`, descobre os serviços e segue para o bond (R5).
- O primeiro pareamento é feito com o app do iPhone em primeiro plano.

**Motivo**:
- É o fluxo do WearBridge, testado em Pixel Watch 2 e em "Galaxy Watch" com iOS 26 **[secundária]**.
- Em segundo plano, o iOS tira o nome do anúncio e move os UUIDs de serviço para uma área que só aparelhos Apple decodificam **[primária]**. O relógio não consegue filtrar pelo UUID com o app em segundo plano, e por isso o primeiro pareamento exige o app aberto.
- Um engenheiro da Apple afirma que, para o ANCS, o acessório "deve ser central" **[primária]**, o que contradiz as diretrizes de acessórios da própria Apple e os exemplos da Nordic e da Espressif. O que fica confirmado é que o ANCS funciona com o relógio como central; se funciona também com o relógio como peripheral é o que a forma A vai mostrar.

**A verificar no hardware**: se o relógio reencontra o iPhone com o app em segundo plano ou encerrado (R7); se o Wear OS 7 resolve o endereço privado do iPhone depois do bond.

**Alternativas consideradas**: escanear pelos dados de fabricante da Apple (0x004C) para achar o iPhone sem app. Mantida como variante de reconexão, não como caminho principal, porque não identifica qual iPhone é o do desenvolvedor.

## R5. Bond e descoberta do ANCS

**Decisão**:
1. Depois de conectar, descobrir os serviços. O ANCS ausente nessa primeira descoberta é o caso normal.
2. Se o aparelho não está pareado nem pareando, chamar `createBond()`. O iPhone mostra o diálogo de pareamento.
3. Com `BOND_BONDED`, esperar cerca de 1 segundo e redescobrir os serviços, com até 3 tentativas.
4. Assinar o Data Source e depois o Notification Source. O link só é considerado **pronto** quando o Notification Source está assinado.
5. Assinar também o *Service Changed* do GATT e redescobrir quando ele disparar.

**Motivo**:
- "Todas as características exigem autorização" e o ANCS "não tem presença garantida"; o cliente deve assinar o *Service Changed* **[primária]**.
- As diretrizes de acessórios da Apple dizem que o acessório deve iniciar o pareamento ao receber *Insufficient Authentication* **[primária]**. Os projetos de referência chamam `createBond()` direto e redescobrem depois **[secundária]**.
- O iPhone usa endereço privado que muda de tempos em tempos **[primária]**. O relógio guarda o endereço do aparelho pareado, não o nome.

**A verificar no hardware**:
- Se uma simples redescoberta basta depois do bond ou se é preciso reconectar.
- Se o iPhone mostra um segundo aviso, de compartilhamento de notificações, e qual é o estado inicial de "Compartilhar Notificações do Sistema" em *Ajustes → Bluetooth → (i)* **[não confirmado]**.
- Se o bond com o iPhone é tolerado pelo sistema da Samsung ou removido por ele.

**Alternativas consideradas**: usar `BluetoothGatt.refresh()` por reflexão para limpar o cache. Fica como último recurso, porque é API oculta.

## R6. App mínimo no iPhone

**Decisão**: construir o app de teste do iPhone (`ios-probe`) junto com o do relógio. Ele tem três papéis, escolhidos na tela e gravados em cada sessão:

| Papel | O que faz com o Bluetooth | Serve para |
|---|---|---|
| `link-central` | `CBCentralManager`: procura o relógio, conecta e mantém um `connect` pendente | Forma A |
| `link-peripheral` | `CBPeripheralManager`: anuncia o serviço do protótipo | Forma B |
| `notifier-only` | Nenhum. Não cria nenhum gerenciador de Bluetooth | Condição "sem app sustentando o link" |

Em todos os papéis, o app agenda as notificações de teste (R10). A resposta à FR-016 vem de comparar as sessões com `link-*` e as sessões com `notifier-only` ou com o app encerrado.

"Sem app sustentando o link" significa uma de duas condições, sempre depois de o link já ter sido criado: o app encerrado à força, ou o app reaberto do zero no papel `notifier-only`. Trocar de papel encerra os gerenciadores de Bluetooth, cancela as conexões pendentes e exige reabrir o app. No papel `notifier-only`, o app não declara identificador de restauração, para o iOS não o relançar com um link antigo.

Detalhes do papel `link-central`:
- `connect` com `CBConnectPeripheralOptionRequiresANCS` e `CBConnectPeripheralOptionEnableAutoReconnect`.
- Modo de segundo plano `bluetooth-central` e *state restoration* (`CBCentralManagerOptionRestoreIdentifierKey`).
- Scan com `CBCentralManagerScanOptionSolicitedServiceUUIDsKey` para achar o relógio pelo UUID solicitado. Depois do primeiro contato, usa o identificador salvo e `retrievePeripherals(withIdentifiers:)`.
- Mostra `ancsAuthorized` na tela.

Detalhes do papel `link-peripheral`: modo `bluetooth-peripheral` e *state restoration* (`CBPeripheralManagerOptionRestoreIdentifierKey`).

**Motivo**:
- A Apple afirma que, pelos Ajustes, só o lado Bluetooth clássico conecta, e que a reconexão BLE precisa de um app ou de o acessório continuar procurando **[primária]**. A forma A provavelmente não se cria sem app.
- A forma B precisa do app em primeiro plano ao menos para o primeiro pareamento (R4).
- O app também resolve a geração das notificações de teste sem servidor.
- "Pedidos de conexão não expiram" e a restauração de estado cobre periféricos pendentes e conectados **[primária]**.
- Um app de terceiros não consegue consumir o ANCS nem precisa de *entitlement* para isso **[primária]**. O app só segura o link; quem lê o ANCS é o relógio.

**Riscos conhecidos**:
- Depois de o usuário encerrar o app à força, o iOS não o relança **[primária]**.
- Se o Bluetooth for desligado nos Ajustes, o app não é relançado; pela Central de Controle, é **[primária]**.
- Depois de reiniciar o iPhone, o relançamento só ocorre após o primeiro desbloqueio **[primária]**.
- A nota técnica TN3115 diz que, a partir do iOS 26, só apps que usam AccessorySetupKit são relançados em parte dessas situações **[primária]**; como isso se aplica a cada caso não ficou claro na pesquisa. A versão do iOS é gravada em cada sessão. Se a restauração não funcionar num iPhone com iOS 26, adotar o AccessorySetupKit vira uma variante a testar.

**Alternativas consideradas**:
- Começar sem app, com nRF Connect ou LightBlue: rejeitada como caminho principal. Essas ferramentas servem para o teste do anúncio (R2), mas não se sabe se levam ao bond e ao ANCS, e o iOS esconde o ANCS dos apps.
- Adotar o AccessorySetupKit desde o início: rejeitada, porque aumenta o escopo antes de sabermos se é necessário.

## R7. Reconexão

**Decisão**: cada forma tem uma estratégia principal. O que não for a principal é uma variante com nome próprio, medida em tentativas separadas.

| Forma | Estratégia principal | Variantes |
|---|---|---|
| A | Ao cair, o relógio volta a anunciar e espera o iPhone reconectar | `a-outbound`: depois do bond, o relógio chama `connectGatt(autoConnect=true)` no aparelho pareado |
| B | Ao cair, o relógio chama `connectGatt(autoConnect=true)` no aparelho pareado | `b-scan`: o relógio volta a escanear pelo serviço do protótipo ou pelos dados de fabricante da Apple |

Regras comuns:
- Ao ligar o Bluetooth do relógio e depois do boot, o relógio retoma a estratégia da forma configurada.
- Se o bond não existe mais (`BOND_NONE`), o relógio para de tentar e grava `bond_lost` (caso de borda da spec).
- Cada evento de link grava o papel de enlace do relógio e a estratégia em uso.

**Motivo**:
- Três projetos reconectam com `connectGatt(autoConnect=true)` no aparelho pareado e dizem não precisar de app no iPhone depois do bond **[secundária]**. Isso implica que o iPhone aceita conexões sem app anunciando, o que nenhuma fonte primária confirma **[não confirmado]**. Um deles admite que reiniciar o iPhone ou desligar o Bluetooth "geralmente exige reabrir o app uma vez".
- As diretrizes da Apple dizem que o iPhone "mantém a conexão com um acessório enquanto ele estiver pareado e usar um dos serviços disponíveis", entre eles o ANCS **[primária]**. O texto fala em manter, não em restabelecer.
- `EnableAutoReconnect` (iOS 17) faz o sistema reconectar quando o link cai **[primária]**; o comportamento depois de o app ser encerrado não é documentado.

**A verificar no hardware**: a matriz inteira de [quickstart.md](quickstart.md), por forma e por papel do app do iPhone.

**Alternativas consideradas**: uma estratégia única que mistura anúncio e conexão de saída. Rejeitada, porque não permitiria dizer qual das formas funcionou (FR-015).

## R8. Segundo plano e reinício do relógio

**Decisão**:
- Um foreground service do tipo `connectedDevice` é o dono do link e do registro.
- Um receiver de `BOOT_COMPLETED` inicia o serviço. O serviço também escuta `BluetoothAdapter.ACTION_STATE_CHANGED`, porque o Bluetooth pode ainda não estar pronto no boot.
- Permissões: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_SCAN`, `RECEIVE_BOOT_COMPLETED` e `POST_NOTIFICATIONS`.
- O app pede isenção de otimização de bateria na primeira execução.

**Motivo**:
- O tipo `connectedDevice` exige as permissões acima, e `BOOT_COMPLETED` continua podendo iniciar esse tipo de serviço no Android 15 e no 16 **[primária]**.
- Um serviço iniciado com o Bluetooth desligado não enxerga os aparelhos pareados **[secundária]**.
- Há relato de o Wear OS suspender BLE em segundo plano de forma agressiva **[secundária]**. O comportamento do Watch 8 em economia de bateria é **[não confirmado]** e é um caso de borda da spec.

**Alternativas consideradas**:
- `CompanionDeviceManager`: rejeitada para o protótipo. Ele não cria conexões, e não se sabe se existe no Galaxy Watch nem se detecta um iPhone com endereço rotativo.
- `OngoingActivity` no mostrador: dispensada. É acabamento de produto, e a notificação do serviço basta.

## R9. Registro de eventos

**Decisão**:
- Um arquivo JSONL por sessão no armazenamento interno do app do relógio, só de acréscimo, com `flush` e `fsync` a cada linha.
- Cada linha traz a hora do relógio de parede, o tempo desde o boot e um identificador do boot, para ordenar eventos mesmo se a hora mudar.
- Um evento `heartbeat` a cada 60 segundos. Um intervalo sem batimentos mostra que o serviço parou, e conta como lacuna no período de teste.
- Os mesmos eventos saem no `logcat` com a tag `CrossbeatProbe`, para acompanhar em tempo real (FR-006). A tela do relógio mostra o estado do link, desde quando, e os últimos eventos.
- O arquivo é copiado para o Mac com `adb exec-out run-as`. O formato está em [contracts/event-log.md](contracts/event-log.md).

**Motivo**: a FR-012 pede que o registro sobreviva ao reboot e cubra todo o período; o `logcat` sozinho é circular e se perde no reboot. JSONL não precisa de esquema nem de migração, e cada linha gravada fica íntegra mesmo se o processo morrer. Uma sessão de 8 horas gera poucos megabytes.

**Alternativas consideradas**:
- Room/SQLite: rejeitada, por ser mais código para um protótipo descartável.
- *HCI snoop log*: fica como apoio de diagnóstico. Não se sabe se o Watch 8 de varejo expõe a opção, e extrair o arquivo exige `adb bugreport`.

## R10. Contagem das notificações do iPhone

**Decisão**:
- O app do iPhone agenda notificações locais com título `CB-IOS #NNNN`, uma a cada 10 minutos: 48 numa sessão de 8 horas.
- Para cada evento *Added*, o relógio pede ao Control Point o identificador do app e o título. O título só é gravado quando o app é o `ios-probe`; para as demais notificações, grava só o identificador do app.
- A contagem usa os números de sequência recebidos, comparados com os agendados, e separa três classes: entregue ao vivo, recuperada na reconexão (recebida só com a marca *PreExisting*) e nunca vista.
- A SC-005 conta as entregues ao vivo sobre as geradas com o link ativo. O horário de cada notificação é conhecido pelo início do agendamento e pelo intervalo, e por isso dá para saber quais foram geradas durante uma queda.
- O app também dispara, a pedido, uma rajada de 20 notificações em 1 minuto e reagenda uma notificação com o mesmo identificador, para os casos de borda da spec.

**Motivo**:
- O Notification Source traz só o tipo do evento, a categoria e um identificador que vale apenas dentro da sessão **[primária]**. Sem o título, não há como saber qual notificação de teste chegou nem separar as de teste das do dia a dia.
- O iOS limita cada app a 64 notificações locais pendentes **[primária]**. Com o intervalo de 10 minutos, a sessão inteira cabe num único agendamento, sem depender de o app ser reaberto.
- Com 48 notificações, a SC-005 (95%) tolera a perda de 2.

**A verificar no hardware**: se notificações locais de um app em segundo plano aparecem no ANCS **[não confirmado]**, e o efeito dos modos de Foco. Alarmes do app Relógio não servem: há relato de que não chegam ao ANCS em iPhones mais novos **[secundária]**.

**Efeito no escopo**: a FR-007 dispensa exibir as notificações. Ler o título de teste pelo Control Point vai além do mínimo, mas é o que torna a SC-005 mensurável.

**Alternativas consideradas**:
- Contar eventos por janela de tempo: rejeitada, porque as notificações do dia a dia contaminam a contagem.
- Gerar as notificações com o app Atalhos: rejeitada, por não haver confirmação de que chegam ao ANCS e por não numerar.

## R11. Verificação do lado Android

**Decisão**: três fontes, da mais automática à mais manual.

1. **Estado do link com o Android**: o serviço do relógio escuta `ACTION_ACL_CONNECTED` e `ACTION_ACL_DISCONNECTED` e grava um evento `companion_link` só para o celular Android, que o desenvolvedor escolhe uma vez na lista de aparelhos pareados do relógio. Fones e outros aparelhos Bluetooth são ignorados.
2. **Notificações de teste do Android**: um script no Mac posta notificações `CB-AND #NNNN` no celular Android por `adb shell cmd notification post`. No relógio, um `NotificationListenerService` grava as notificações espelhadas cujo título começa com `CB-AND`.
3. **Conferência manual a cada 2 horas**: app oficial conectado, notificação recebida no relógio e dados de saúde sincronizados, anotados na ficha da sessão com a hora. A conferência não é marcada no relógio, para a sessão de 8 horas correr sem que o protótipo seja aberto (SC-001).

Antes de qualquer teste com o iPhone, roda-se uma **sessão de controle** sem o link, para saber quantas desconexões do Android acontecem normalmente. É ela que permite classificar uma desconexão como atribuível ou não ao link (FR-014).

**Motivo**: a SC-003 exige 100% das notificações de teste do Android, e contar à mão em 8 horas é sujeito a erro. Nada disso exige um app do Crossbeat no Android, que está fora do escopo.

**A verificar no hardware** (com alternativa já definida):
- Se o app do relógio recebe os eventos de ACL do celular companheiro. Se não, vale só a conferência manual.
- Se o Galaxy Wearable espelha notificações postadas pelo `shell`. Se não, as notificações de teste passam a ser mensagens enviadas a si mesmo em horários fixos, por um app que já é espelhado.
- Se é possível conceder o acesso de leitura de notificações no relógio (`adb shell cmd notification allow_listener`). Se não, a contagem é manual.

**Alternativas consideradas**: um app mínimo no Android para gerar notificações. Rejeitada, porque o `android-bridge` está fora do escopo e o `adb` resolve.

**Resultado no hardware (2026-11-27, Galaxy Watch8 com S21 FE)**:
- Avisos de conexão com o celular Android: **funcionam**. O relógio grava `companion_link` para o celular escolhido.
- Notificações postadas pelo `shell`: **não são espelhadas**. O Galaxy Wearable só repassa os apps da lista dele, e o Shell não aparece nela.
- `NotificationListenerService` no relógio: **não vê notificações espelhadas**. O Galaxy Watch as mostra pelo painel próprio da Samsung (`WNoti`), fora do sistema de notificações do Android. Mensagem para si mesmo no WhatsApp não gera notificação e também não serve de alternativa.
- O registro do sistema do relógio (`logcat`, tag `WNoti`) anota cada notificação espelhada com o pacote e a chave (`0|<pacote>|<id>|<tag>|…`).

**Decisão revista**: um app mínimo de teste no celular Android (**CB Notifier**), descartável e dentro de `prototypes/`, agenda as notificações `CB-AND #NNNN`. Por ter ícone, o Galaxy Wearable o espelha. Isso não é o `android-bridge` e não é base de produto (FR-023).

**Como contar**: a primeira tentativa foi o `wear-probe` ler o `logcat` (tag `WNoti`) com a permissão `READ_LOGS` concedida pelo `adb`. No Wear OS 7 isso **não funciona**: desde o Android 13 o sistema pede uma aprovação na tela para cada app que lê o registro, e o Galaxy Watch nega o acesso sem mostrar o aviso. O registro também guarda só cerca de 5 minutos (1 MiB). A contagem passou a ser feita pelo Mac, no fim da sessão: o painel da Samsung guarda as notificações recebidas, e `tools/count-mirrored.sh` conta quantas do CB Notifier ele tem (`dumpsys` do `com.samsung.android.wearable.sysui`). O número vai para o `analyze.py` como `--android-received`. Limites: a contagem não diz quais números faltaram, e as notificações de teste não podem ser apagadas no celular nem no relógio durante a sessão.

## R12. Métricas

**Decisão**: um script Python (só biblioteca padrão) em `tools/` lê os arquivos JSONL e produz o relatório da sessão: duração do link, número de quedas, tempo de cada reconexão, percentual de notificações de teste entregues dos dois lados e lacunas no registro. O formato está em [contracts/session-report.md](contracts/session-report.md).

**Motivo**: a FR-011 pede esses números ao final de cada período. Calculá-los fora do relógio mantém o app do relógio pequeno e permite refazer a conta sem repetir a sessão.

**Alternativas consideradas**: calcular no próprio relógio. Rejeitada, porque um erro na conta obrigaria a reinstalar o app no meio da validação.

## R13. Versões e ferramentas

**Decisão**:

| Item | Versão |
|---|---|
| Android Gradle Plugin | 9.5.x (exige Gradle 9.6 e JDK 17) |
| Kotlin | 2.4.x |
| `compileSdk` / `targetSdk` | 37 / 37 (Wear OS 7, Android 17). Em 2026-11-26 era 37 / 36 para o Wear OS 6; o relógio foi atualizado para One UI 9 Watch em 2026-11-27 e o protótipo passou a declarar a API 37, para seguir as regras da plataforma atual |
| Compose for Wear OS (`compose-material3`) | 1.7.x |
| Xcode e Swift | Versão estável atual; alvo iOS 17 |
| Python | 3 (o do sistema) |
| `adb` | 30.0.0 ou superior, por Wi-Fi |

As versões exatas são confirmadas na criação dos projetos. Fixadas em 2026-11-26: AGP 9.5.3, Gradle 9.9.2, Kotlin 2.4.21 (Kotlin embutido do AGP 9 com o plugin do compilador do Compose), `compose-material3` 1.7.2, Xcode 27.2 com Swift 6 e alvo iOS 17. O protótipo não usa bibliotecas de terceiros para BLE.

**Motivo**: são as versões estáveis encontradas em 2026-11-26. Usar só as APIs da plataforma evita que o comportamento de uma biblioteca se confunda com o comportamento do relógio.

**Assinatura do app do iPhone**: nada na pesquisa exige conta paga para instalar no próprio aparelho. Com a conta gratuita, o app expira em 7 dias, o que basta para uma sessão de 8 horas, mas exige reinstalar ao longo da validação.

## R14. Plano B: alternância entre Android e iOS

**Decisão**: se a conexão dupla não funcionar ou não ficar estável, o Crossbeat não é abandonado. O plano B é um modo de **alternância fácil**: o relógio fala com um celular por vez, e trocar de um para o outro deve ser simples e rápido. A decisão é do desenvolvedor, tomada em 2026-11-26.

Esta validação não constrói a alternância. Ela só coleta, a baixo custo, o que a próxima spec vai precisar saber, e **apenas se a conexão dupla falhar** (veredito "inviável", ou "viável com ressalvas" por instabilidade):

- O link com o iPhone funciona quando o Android está desconectado (Bluetooth do Android desligado, sem desparear)?
- Quando o Bluetooth do Android volta, o relógio reconecta a ele sozinho? Em quanto tempo?
- O bond com o iPhone continua válido depois de o relógio voltar ao Android, ou é preciso parear de novo a cada troca?
- Quanto tempo leva uma troca completa em cada sentido?

**Motivo**: a conexão simultânea continua sendo o objetivo e o diferencial, mas a alternância ainda entrega valor. As quatro perguntas acima usam o mesmo protótipo e o mesmo registro, e levam menos de uma hora. Respondê-las agora evita uma segunda rodada de protótipo só para saber se o plano B é possível.

**Limite**: nenhum desses testes desfaz o pareamento com o Android (FR-002). Se a alternância só for possível despareando o relógio, isso é registrado como conclusão, sem ser executado.

**Constituição**: o princípio I (versão 2.0.0) prevê o plano B e exige, para adotá-lo, o veredito desta validação e uma ADR. A regra de não desparear o relógio do Android vale também para a alternância.

**Alternativas consideradas**:
- Usar só o iPhone depois da ativação, como a ADR 0002 cita hoje: preterida pelo desenvolvedor, porque abre mão do ecossistema Samsung.
- Não coletar nada sobre o plano B agora: rejeitada, pelo custo de repetir a montagem do protótipo.

## Riscos que só o hardware resolve

Em ordem de quem pode derrubar a hipótese primeiro:

1. O Watch 8 pode não anunciar com o Android conectado (bloqueia a forma A).
2. Dois links BLE ao mesmo tempo podem ser instáveis, ou o sistema da Samsung pode derrubar o link ou o bond "estranho" (bloqueia a hipótese).
3. O relógio pode não reencontrar o iPhone depois de o endereço mudar (bloqueia a reconexão da forma B).
4. O iOS pode não restabelecer o link sem um app em execução, e o iOS 26 pode não relançar um app que não usa AccessorySetupKit.
5. `connectGatt` sobre uma conexão recebida pode não funcionar no One UI Watch.
6. O ANCS pode não aparecer depois do bond sem reconectar.
7. O serviço do relógio pode ser suspenso em economia de bateria ou fora do pulso.
8. As notificações locais podem não chegar ao ANCS em quantidade exata.
