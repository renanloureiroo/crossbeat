# ios/: Crossbeat iOS

App iOS (Swift 6 + SwiftUI, iOS 17 ou superior). Ele torna o iPhone encontrável pelo relógio e carrega o serviço GATT do Crossbeat ([docs/protocolo.md](../docs/protocolo.md)). Notificações e música **não** passam por aqui: o relógio as recebe direto do ANCS e do AMS do iOS.

## O que o app faz

- Anuncia e publica o serviço do Crossbeat (`CBPeripheralManager`, modo `bluetooth-peripheral` com *state restoration*), para o relógio encontrar o iPhone e conectar ([ADR 0005](../docs/adr/0005-iniciador-da-conexao-com-o-iphone.md)).
- Faz o `Hello` com o relógio e troca as mensagens do protocolo v1.
- Grava no app Saúde o que chega do relógio (FC, passos, calorias, distância, andares, SpO2, sono e treinos), com `HKMetadataKeySyncIdentifier` e `HKMetadataKeySyncVersion`, e responde `HealthAck`.
- Buscar iPhone (toca um som gerado no próprio app por até 60 s) e Buscar relógio.
- Controle remoto da câmera, com a foto salva na Fototeca, a miniatura enviada ao relógio e o preview ao vivo no relógio enquanto ele pede (`PREVIEW_ON`).
- Contatos de um grupo no relógio e "Ligar para…" por notificação.
- Filtro de notificações por app (a lista de silenciados é do relógio; o iPhone propõe mudanças).
- Bateria do iPhone no relógio e do relógio no iPhone.
- "Buscar relógio" e "Parar de tocar" como App Intents, com atalhos prontos na Siri, no Spotlight e no app Atalhos.

Sem servidor e sem telemetria: nada sai do iPhone além do link Bluetooth com o relógio. Os registros do sistema (`os.Logger`) nunca incluem valores de saúde nem dados de contatos.

## Estrutura

```text
ios/
├── Crossbeat.xcodeproj          # projeto (grupo sincronizado: todo arquivo em Crossbeat/ entra no app)
├── Crossbeat/
│   ├── CrossbeatApp.swift       # @main e AppDelegate (inicia o Bluetooth no launch, para a restauração)
│   ├── AppModel.swift           # liga o link, a sessão e os recursos; despacha as mensagens
│   ├── AppIdentifier.swift      # identificador do app (do bundle id) para logs e preferências
│   ├── Link/
│   │   ├── PeripheralService.swift  # CBPeripheralManager: serviço, anúncio, restauração, envio com controle de fluxo
│   │   └── Session.swift            # remontagem por relógio, Hello, despacho e envio
│   ├── Health/
│   │   ├── HealthWriter.swift       # autorização, gravação no HealthKit, sono reprocessado, ack
│   │   ├── SourcePreferences.swift  # fonte por tipo (relógio ou Samsung Health)
│   │   └── SyncHistory.swift        # últimas 50 sincronizações (só contagens)
│   ├── Features/
│   │   ├── FindDevice.swift         # som gerado em código, sessão de áudio, notificação de reserva
│   │   ├── Camera/                  # CaptureEngine, CameraController, CameraView, CameraPreviewStream (preview ao vivo)
│   │   ├── Contacts.swift           # grupo, envio paginado, CallContact
│   │   ├── Filters.swift            # AppCatalog e NotificationFilter
│   │   ├── DeviceStatus.swift       # bateria nos dois sentidos
│   │   └── LocalNotifications.swift # notificações locais e abertura de tel:
│   ├── Intents/                     # App Intents "Buscar relógio" e "Parar de tocar" e os App Shortcuts
│   ├── Demo/                        # modo de demonstração (só em builds de depuração)
│   ├── Resources/Fonts/             # Space Grotesk (SpaceGrotesk.ttf) e a licença (OFL.txt)
│   └── UI/                          # Theme (tokens), CrossbeatMark (símbolo), Components e as abas Status, Saúde e Recursos
└── CrossbeatKit/                # pacote Swift local, sem frameworks da Apple além do Foundation
    ├── Sources/CrossbeatProtocol/   # codec protobuf, mensagens v1, framing, remontagem,
    │                                # mapeamento para o HealthKit, paginação de contatos, regra do sono
    └── Tests/CrossbeatProtocolTests # Swift Testing, contra protocol/testvectors/vectors.json
```

O codec é próprio e as mensagens são escritas à mão ([ADR 0006](../docs/adr/0006-codec-do-protocolo.md)). Se o `.proto` mudar, atualize `CrossbeatKit/Sources/CrossbeatProtocol/` e rode os testes: eles codificam e decodificam todos os vetores.

## Compilar e testar

Requisitos: Xcode com o SDK do iOS 17 ou mais novo (Swift 6).

```sh
# Testes do protocolo (rodam no macOS, sem simulador)
cd ios/CrossbeatKit
swift test

# App para o simulador, sem assinatura
cd ios
xcodebuild -project Crossbeat.xcodeproj -scheme Crossbeat \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
  CODE_SIGNING_ALLOWED=NO build
```

No simulador só dá para ver as telas: ele não tem Bluetooth, câmera nem bateria de verdade. O comportamento do link só vale no aparelho real.

## Identidade visual

O app usa só o tema escuro. Todas as cores, raios, espaçamentos e fontes ficam em [`Crossbeat/UI/Theme.swift`](Crossbeat/UI/Theme.swift), com os tokens da [spec 006](../specs/006-visual-identity-and-release/spec.md); as telas não usam cores soltas. O símbolo (dois anéis e o batimento) é desenhado em código por `CrossbeatMark`, sem imagem.

Os títulos usam a **Space Grotesk**, embutida em `Crossbeat/Resources/Fonts/SpaceGrotesk.ttf` (fonte variável, peso 700) e registrada pelo `UIAppFonts` do `Info.plist`. Ela é distribuída sob a SIL Open Font License 1.1; o texto da licença está em `Crossbeat/Resources/Fonts/OFL.txt` e vai dentro do app. Se a fonte não carregar, os títulos usam a fonte do sistema. O resto do texto é a fonte do sistema, e tudo acompanha o Dynamic Type.

## Modo de demonstração e capturas de tela

Só existe em builds de depuração (`#if DEBUG`). Com o argumento `-CrossbeatDemo YES`, o app mostra dados de exemplo (relógio conectado, permissões concedidas, histórico e apps) sem criar o `CBPeripheralManager` e sem tocar no HealthKit, nos Contatos, na câmera ou nas notificações. `-CrossbeatDemoTab status|saude|recursos` escolhe a aba inicial.

As capturas de `store/ios/pt-BR/` vêm do simulador do iPhone de 6,9" (1320 × 2868 px):

```sh
cd ios
xcodebuild -project Crossbeat.xcodeproj -scheme Crossbeat \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath build CODE_SIGNING_ALLOWED=NO build

DEVICE="iPhone 18 Pro Max"
xcrun simctl boot "$DEVICE"
xcrun simctl status_bar "$DEVICE" override --time "9:41" \
  --batteryState charged --batteryLevel 100 --cellularBars 4 --wifiBars 3
xcrun simctl install "$DEVICE" build/Build/Products/Debug-iphonesimulator/Crossbeat.app
for shot in "status 01-status" "saude 02-saude" "recursos 03-recursos"; do
  set -- $shot
  xcrun simctl terminate "$DEVICE" com.renanloureiroo.crossbeat 2>/dev/null
  xcrun simctl launch "$DEVICE" com.renanloureiroo.crossbeat \
    -CrossbeatDemo YES -CrossbeatDemoTab "$1" -AppleLanguages "(pt-BR)" -AppleLocale pt_BR
  sleep 4
  xcrun simctl io "$DEVICE" screenshot "../store/ios/pt-BR/$2.png"
done
xcrun simctl shutdown "$DEVICE"
```

## Atalhos (App Intents)

"Buscar relógio" e "Parar de tocar" aparecem no Spotlight, na Siri ("Buscar relógio com Crossbeat") e no app Atalhos, sem configuração. Eles rodam no próprio app, em segundo plano, e usam o mesmo caminho do botão da aba Recursos. Se o iOS precisar abrir o app em segundo plano para o atalho, o link sobe como numa restauração do Bluetooth e o atalho espera até 6 segundos pelo relógio; sem relógio, responde "Relógio fora de alcance". O atalho nunca pede a permissão de Bluetooth: se ela ainda não foi dada, responde "Abra o Crossbeat e permita o Bluetooth".

## Assinar com um time pessoal e rodar no iPhone

1. Abra `ios/Crossbeat.xcodeproj` no Xcode.
2. Em **Settings > Accounts**, entre com o seu Apple ID (um time pessoal gratuito serve).
3. No alvo **Crossbeat**, aba **Signing & Capabilities**, escolha o seu time em **Team** e deixe **Automatically manage signing** ligado.
4. O bundle id do projeto é `com.renanloureiroo.crossbeat`. Se o Xcode disser que ele não está disponível para o seu time, troque por um seu (por exemplo, `com.seunome.crossbeat`). O relógio não depende do bundle id do app iOS, só do UUID do serviço.
5. Confira que a capability **HealthKit** continua na lista (ela vem do `Crossbeat.entitlements`).
6. No iPhone, ative **Ajustes > Privacidade e Segurança > Modo de Desenvolvedor** e reinicie quando pedir.
7. Conecte o iPhone, escolha-o como destino e rode (⌘R). Na primeira vez, autorize o certificado em **Ajustes > Geral > VPN e Gerenciamento de Dispositivos**.

Com um time gratuito, o app instalado vale por 7 dias; depois disso, rode de novo pelo Xcode.

## Parear com o relógio

1. Abra o Crossbeat no iPhone e toque em **Permitir Bluetooth** na aba Status.
2. Deixe o app aberto na tela: na primeira vez, o iOS só mostra o iPhone ao relógio com o app em primeiro plano.
3. Abra o Crossbeat no relógio e toque em **Parear iPhone**. Confirme o pareamento nos dois aparelhos.
4. Quando o iOS perguntar, permita **compartilhar as notificações** com o relógio.

A aba Status mostra o estado do link (aguardando, conectado desde, desconectado desde), o nome e a bateria do relógio.

## Permissões

Todas são pedidas na hora do uso, com explicação na tela.

| Permissão | Quando é pedida | Para quê |
|---|---|---|
| Bluetooth | Botão **Permitir Bluetooth** (Status) | Anunciar o serviço e manter o link, também em segundo plano |
| Saúde (gravação) | Botão **Permitir gravar no app Saúde** (Saúde) | Gravar os dados do relógio e do Samsung Health |
| Câmera | Primeira vez que a câmera abre | Controle remoto da câmera |
| Fototeca (só adicionar) | Primeira foto | Salvar as fotos |
| Contatos | Botão **Permitir acesso aos contatos** (Recursos) | Mandar ao relógio o grupo escolhido |
| Notificações | Botão **Permitir notificações do Crossbeat** (Recursos) | "Ligar para…" e o aviso de Buscar iPhone quando o som não toca |
| Compartilhar notificações | Pelo iOS, depois do pareamento | O relógio ler as notificações do iPhone pelo ANCS |

Os modos de segundo plano usados são `bluetooth-peripheral` (link) e `audio` (Buscar iPhone com o app em segundo plano).

## Comportamentos que vale saber

- **Fonte de cada dado:** passos e distância vêm do relógio por padrão; calorias ativas vêm do Samsung Health, porque o relógio não as envia. A escolha é por tipo, na aba Saúde, e uma escolha já gravada é mantida.
- **Saúde:** o app só confirma (`HealthAck`) o que gravou, o que ignorou pela fonte escolhida, o que é inválido, o que é de um tipo negado no app Saúde e o que o HealthKit recusa como repetido. Tipos ainda não autorizados ficam na fila do relógio até você permitir.
- **Sono reprocessado:** antes de gravar estágios de sono, o app apaga os estágios que ele mesmo gravou antes, que se sobrepõem aos novos, têm outro `sync_id` e versão menor.
- **Treinos:** gravados com `HKWorkoutBuilder`, com as amostras de calorias e distância associadas. A distância só vai para caminhada, corrida, trilha, ciclismo e natação, que têm tipo de distância no HealthKit do iOS 17.
- **Câmera:** com o app em segundo plano, o relógio recebe "abra o Crossbeat no iPhone" (`APP_NOT_ACTIVE`).
- **Preview da câmera:** entre `PREVIEW_ON` e `PREVIEW_OFF` (ou até a câmera fechar ou a sessão cair), o app manda `CameraPreview`: JPEG quadrado de até 240 px e 5 KiB, espelhado na câmera frontal. É de melhor esforço: no máximo 5 quadros por segundo, um quadro só é montado depois que o anterior foi entregue ao link, nenhum quadro fica em fila e qualquer outra mensagem passa na frente do próximo quadro. `PREVIEW_ON` com a câmera fechada é ignorado (a resposta traz `ready = false`).
- **Contatos:** "Todos" manda até 200 contatos. O iOS não dá acesso aos Favoritos do app Telefone; para uma lista curta, crie um grupo (no iCloud.com, por exemplo) e escolha-o.
- **Filtros:** o relógio é o dono da lista. O iPhone mostra o estado do último `AppCatalog`; ao mudar um app, manda a lista proposta e espera o relógio confirmar com um novo catálogo.
