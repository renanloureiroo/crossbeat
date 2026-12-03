# wear/: Crossbeat Wear

App Wear OS (Kotlin + Compose for Wear OS) para o Galaxy Watch 8 (Wear OS 7, API 37). É o coração do Crossbeat: o relógio continua pareado com o Android e, ao mesmo tempo, mantém um link BLE próprio com o iPhone ([ADR 0005](../docs/adr/0005-iniciador-da-conexao-com-o-iphone.md)).

## Responsabilidades

- Link BLE com o iPhone: pareamento, bond, reconexão sozinha e sobrevivência a reboot ([spec 002](../specs/002-iphone-link-mvp/spec.md))
- Cliente ANCS (notificações e chamadas) e AMS (música)
- Tela de chamada, notificações e tela/tile de música
- Superfícies do próprio Wear OS: controle de mídia do sistema, estilos de chamada e de conversa nas notificações e o tile "Buscar iPhone" ([spec 006](../specs/006-visual-identity-and-release/spec.md), US5)
- Canal do serviço GATT do Crossbeat (framing, remontagem e `Hello`, [protocolo](../docs/protocolo.md)), usado pela saúde e pelos extras
- Health Services e recebimento de dados do `android-bridge` via Data Layer (specs 003 e 004)

## Compilar e testar

Requisitos: JDK 17 ou superior e o Android SDK com a plataforma 37 (o caminho vai em `local.properties`, chave `sdk.dir`).

```sh
cd wear
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Os testes unitários rodam na JVM e cobrem o que é lógica pura: framing e remontagem contra os vetores de `protocol/testvectors/vectors.json`, o codec do Wire contra todos os vetores de mensagem, os parsers do ANCS e do AMS, a fila GATT e os mapeamentos das superfícies do sistema (sessão de mídia, estilo da notificação e estado do tile "Buscar iPhone"). O comportamento BLE só é validado no hardware real.

O APK de debug fica em `app/build/outputs/apk/debug/app-debug.apk`. O `applicationId` é `com.renanloureiroo.crossbeat` (o mesmo do `android-bridge`); o pacote do código continua `dev.crossbeat.wear`.

Para conferir tudo de uma vez (testes, debug, release sem assinatura, lint e o mostrador):

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug :watchface:assembleDebug
```

## Instalar no relógio

1. No relógio, ative as opções do desenvolvedor (Configurações > Sobre o relógio > Software > toque 5 vezes em "Versão do software") e depois **Depuração ADB** e **Depurar por Wi-Fi**.
2. Pareie o adb com o relógio (Opções do desenvolvedor > Depurar por Wi-Fi > Parear novo dispositivo):

   ```sh
   adb pair <ip>:<porta-de-pareamento>
   adb connect <ip>:<porta>
   ```

3. Instale:

   ```sh
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

O Wi-Fi do relógio desliga sozinho quando ele está conectado ao celular; se a depuração cair, reative o Wi-Fi nas configurações do relógio. Mais detalhes em [docs/desenvolvimento.md](../docs/desenvolvimento.md#relógio-wear).

Para acompanhar o link: `adb logcat -s Crossbeat`. O log traz estados, UIDs e categorias, nunca o conteúdo das notificações.

## Parear com o iPhone

1. No iPhone, abra o app **Crossbeat** e deixe-o em primeiro plano (em segundo plano o iOS esconde o anúncio do serviço).
2. No relógio, abra o Crossbeat e toque em **Parear iPhone**. Na primeira vez, o app explica e pede as permissões de Bluetooth (procurar e conectar) e de notificações.
3. Escolha o iPhone na lista. O iPhone pede a confirmação do pareamento; aceite.
4. Em seguida o iOS pergunta se o relógio pode **compartilhar as notificações do sistema**; permita. Se o aviso não aparecer ou for recusado, a tela inicial do relógio mostra "Permita as notificações no iPhone" (Ajustes > Bluetooth > o relógio > Compartilhar Notificações do Sistema). O relógio tenta assinar o ANCS de novo a cada 15 s e reconecta uma vez para pegar a autorização.
5. Para que a tela de chamada abra em tela cheia, permita a "tela de chamada" quando a tela inicial pedir (Android 14 ou superior restringe esse recurso).

Depois do pareamento, o link volta sozinho depois de quedas por alcance, Bluetooth desligado e reinício do relógio. Para desfazer, use **Esquecer iPhone** no menu; se o iPhone esquecer o relógio, o relógio mostra "Pareamento perdido" e pede um novo pareamento.

## Identidade visual

Tema, fonte e componentes seguem a [spec 006](../specs/006-visual-identity-and-release/spec.md):

- `ui/theme/CrossbeatTheme.kt` é o único arquivo com cores: os tokens da identidade (`CrossbeatColors`), o esquema de cores do Material 3 para Wear, a tipografia e o `CrossbeatTheme { }`, usado por todas as activities e telas. O fundo do relógio é preto puro. As telas não declaram cores próprias.
- `ui/Components.kt` tem as peças comuns: o símbolo (`CrossbeatMark`, desenhado em Canvas), `Chip` (botão de largura total nos estilos neutro, principal, destaque e perigo), `RoundIconButton`, `ScreenTitle`, `Notice`, `Warning` e `LabeledValue`. As telas de chamada, de música e o visor da câmera têm tamanhos fixos (botões de 72, 56 e 76 dp) reduzidos por `screenScale()` nos relógios pequenos, sem passar do mínimo de 48 dp de toque.
- Títulos e numerais usam a Space Grotesk, embutida em `app/src/main/res/font/space_grotesk.ttf` (fonte variável; os pesos saem de `FontVariation.weight`). O texto corrido usa a fonte do sistema. Se o arquivo não carregar, o app cai na fonte do sistema. A licença (SIL OFL 1.1) está em [`licenses/SpaceGrotesk-OFL.txt`](licenses/SpaceGrotesk-OFL.txt).
- O símbolo monocromático `ic_stat_crossbeat` (a linha do batimento) é o ícone das notificações do iPhone e da notificação de mídia (com a cor azul do tema), da notificação do serviço, dos tiles de música e "Buscar iPhone" e das duas complicações. Os dois tiles usam o esquema de cores de `ui/theme/CrossbeatTileColors.kt`, derivado do tema. `ic_stat_crossbeat_off` é a versão sem batimento, usada pela complicação quando não há conexão.

## Superfícies nativas do Wear OS

Onde o Wear OS tem uma superfície própria, o Crossbeat a usa; as telas do app ficam para o que o sistema não cobre ([spec 006](../specs/006-visual-identity-and-release/spec.md), US5).

- **Controle de mídia do sistema** (`media/IphoneMediaSession.kt`): enquanto o link está de pé e o iOS informa um player (nome do player, título ou reprodução em andamento), o app mantém uma `MediaSession` ativa com faixa, artista, álbum e duração, o estado com posição e velocidade e só as ações que o iOS anunciou (tocar, pausar, tocar/pausar, próxima, anterior). Os botões do controle de mídia do relógio viram comandos do AMS. O volume da sessão é remoto e relativo (`VolumeProvider`): as teclas e a tela de volume do relógio mandam `VolumeUp` e `VolumeDown` ao iPhone. A notificação `MediaStyle` ligada à sessão (canal `iphone_media`, importância baixa) abre a tela de música do Crossbeat. Sessão e notificação somem quando o link cai ou o player some. O relógio não toca áudio, então não há serviço em primeiro plano `mediaPlayback`: a sessão vive no processo que o `LinkService` (`connectedDevice`) mantém. As regras ficam em `MediaSessionMapper.kt`, sem Android.
- **Chamada**: a notificação usa `CallStyle.forIncomingCall`, com Atender (ação positiva do ANCS) e Recusar (negativa) nos botões do sistema, e continua abrindo a `IncomingCallActivity` em tela cheia. O sistema recusa uma `CallStyle` sem full-screen intent, por isso ele vai sempre; numa chamada que já existia ao conectar a notificação sai no canal silencioso, de importância baixa, que nunca abre a tela cheia.
- **Conversas**: as notificações da categoria Social do ANCS com remetente (título) e texto usam `MessagingStyle`, com uma mensagem por notificação. As demais categorias continuam com título e texto expansível. Dispensar segue mandando a ação negativa e a ação positiva segue como botão. Nenhum atalho de conversa é publicado, para o conteúdo não ir para o disco. A escolha do estilo fica em `notify/NotificationKind.kt`.
- **Tile "Buscar iPhone"** (`extras/FindPhoneTileService.kt`): um botão grande que faz o iPhone tocar; enquanto toca, vira "Parar"; sem sessão com o iPhone, fica neutro com "iPhone fora de alcance" (ou "Atualize o app do iPhone") e abre a tela do app. Usa o mesmo `FindPhoneController` da tela, e o app pede a atualização do tile quando o toque ou a sessão mudam.

## Modo de demonstração

Só existe em builds de depuração (`app/src/debug/.../demo/DemoHooks.kt`; o `src/release` tem um gêmeo vazio, então nada disso vai para o release). Mostra as telas reais com dados de exemplo, sem ligar o link nem o serviço em primeiro plano e sem pedir permissões de saúde:

```sh
adb shell am start -S -n com.renanloureiroo.crossbeat/dev.crossbeat.wear.ui.MainActivity --es demo home
```

O `-S` encerra o app antes de abrir, para o estado pedido sempre valer. Estados:

| Estado | O que mostra |
|---|---|
| `home` | Tela inicial conectada |
| `media` | Música tocando |
| `call` | Chamada recebida |
| `camera` | Câmera no modo "Câmera do Crossbeat", com um preview de exemplo desenhado no próprio código de depuração |
| `camera_native` | Câmera no modo "Câmera do iPhone" |
| `notification` | Tela inicial e uma mensagem de exemplo (estilo de conversa), publicada pelo mesmo caminho das notificações do iPhone. Precisa da permissão: `adb shell pm grant com.renanloureiroo.crossbeat android.permission.POST_NOTIFICATIONS` |
| `call_notification` | Tela inicial e uma chamada de exemplo no estilo de chamada do sistema. A tela cheia que ela abre fecha na hora, porque a chamada não existe. Precisa da mesma permissão |
| `media_system` | Tela inicial; publica a faixa de exemplo na sessão de mídia do sistema, com a notificação de mídia (a mesma permissão) |
| `find_tile`, `find_tile_ringing` | Tela inicial; fixam o tile "Buscar iPhone" no estado "Buscar iPhone" ou "Parar" até o app ser encerrado |
| `watchface` | Tela inicial; também dá valores de exemplo às duas complicações ("Conectado" e bateria do iPhone em 87%). A bateria de exemplo fica gravada até o iPhone mandar outra |

Os botões das telas de demonstração não fazem nada.

### Capturas de tela da Play Store

As capturas de `store/android/wear/` (454 × 454 px) vieram do emulador do Wear OS 7 (imagem `system-images;android-37.0;android-wear-signed;arm64-v8a`, perfil `wearos_large_round`), com o APK de depuração e o modo de demonstração:

```sh
emulator -avd crossbeat_wear -port 5582 -no-window -no-audio -no-boot-anim &
adb -s emulator-5582 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5582 shell settings put system time_12_24 24
adb -s emulator-5582 shell am start -S -n com.renanloureiroo.crossbeat/dev.crossbeat.wear.ui.MainActivity --es demo home
adb -s emulator-5582 exec-out screencap -p > ../store/android/wear/01-inicio.png
```

A da notificação (`02`) é a bandeja do sistema (deslizar para cima no mostrador). A do controle de mídia do sistema (`08`) usa o estado `media_system` e depois abre o controle de mídia do Wear OS:

```sh
adb -s emulator-5582 shell am start -n com.google.android.wearable.media.sessions/com.google.android.clockwork.media.umo.UmoActivity
```

A do tile (`09`) usa o estado `find_tile` e depois as ferramentas de depuração de tiles (só funcionam com o APK de depuração):

```sh
adb -s emulator-5582 shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE \
  --es operation add-tile --ecn component com.renanloureiroo.crossbeat/dev.crossbeat.wear.extras.FindPhoneTileService
adb -s emulator-5582 shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI \
  --es operation show-tile --ei index 0
```

A do mostrador usa o estado `watchface` e depois:

```sh
adb -s emulator-5582 install -r watchface/build/outputs/apk/debug/watchface-debug.apk
adb -s emulator-5582 shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE \
  --es operation set-watchface --es watchFaceId com.renanloureiroo.crossbeat.watchface
```

O emulador do Wear OS segue o idioma do celular pareado e não tem celular, então os textos do sistema (a data do mostrador, "Now" e "Clear all" na bandeja, "Answer" e "Decline" na chamada) saem em inglês nas capturas.

## Mostrador (`watchface/`)

O módulo `:watchface` é o mostrador "Crossbeat" em [Watch Face Format](https://developer.android.com/training/wearables/wff): um pacote só de recursos (`android:hasCode="false"`), com `applicationId` próprio (`com.renanloureiroo.crossbeat.watchface`), porque o Google Play não aceita mostrador e lógica de app no mesmo pacote.

- `watchface/src/main/res/raw/watchface.xml`: o símbolo, a hora (segue o ajuste de 12/24 h do relógio), a data e dois espaços de complicação. No modo ambiente ficam só a hora, mais fina, e o contorno do símbolo.
- Espaço da esquerda: `RANGED_VALUE` ou `SHORT_TEXT`; vem com a **Bateria do iPhone** (`PhoneBatteryComplicationService` do app) e, sem o app instalado, com a bateria do relógio. Espaço da direita: `SHORT_TEXT` ou `MONOCHROMATIC_IMAGE`; vem com a **Conexão com o iPhone** (`LinkStatusComplicationService`) em `SHORT_TEXT` e, sem o app, com os passos. No emulador do Wear OS 7 o sistema ignorou esse provedor quando o tipo padrão era `MONOCHROMATIC_IMAGE`, por isso o padrão é `SHORT_TEXT`. Um espaço sem dado (bateria do iPhone ainda desconhecida) mostra só um anel apagado.
- Formato na versão 1 (Wear OS 4 em diante), declarada na propriedade `com.google.wear.watchface.format.version` do manifesto. A Space Grotesk vai em `res/font` (arquivos estáticos Medium e Bold, mesma licença OFL).

```sh
./gradlew :watchface:assembleDebug
adb install -r watchface/build/outputs/apk/debug/watchface-debug.apk
```

A imagem de `res/drawable/preview.png` é um desenho do mostrador às 10:08; refaça-a se o layout mudar.

Para validar o XML, use o validador do repositório [google/watchface](https://github.com/google/watchface/tree/main/third_party/wff): `java -jar wff-validator.jar 1 watchface/src/main/res/raw/watchface.xml`.

## Organização do código

Pacote `dev.crossbeat.wear` em `app/src/main/kotlin/`:

| Pacote | Conteúdo |
|---|---|
| `AppGraph`, `CrossbeatApplication` | Singletons do processo; `AppGraph.channel` é a fronteira com saúde e extras |
| `link/` | `IphoneScanner` (procura pelo UUID do serviço do Crossbeat), `LinkController` (bond, `connectGatt(autoConnect)`, MTU 247, descoberta, ordem ANCS → AMS → Crossbeat, espera crescente de 2 s a 60 s, bond perdido, esquecer), `GattSession` e `GattOperationQueue` (uma operação GATT por vez, timeout de 10 s), `PairingStore` (DataStore), `LinkState`, `LinkService` (primeiro plano `connectedDevice`), `BootReceiver`, `LinkModule` (montagem) |
| `ancs/` | Parsers do Notification Source e do Data Source (remontagem em vários pacotes), comandos do Control Point, `AncsClient`, cache de nomes de apps (`AppNameStore`) |
| `ams/` | Parser do Entity Update, `RemoteCommand`, `MediaState`, `AmsClient` |
| `channel/` | Contrato `CrossbeatChannel`, `Framing`, `Reassembler`, `GattCrossbeatChannel`, `ChannelFactory` |
| `notify/` | `IphoneNotificationPresenter` (canais `iphone` e `iphone_silent`, id = UID do ANCS; `CallStyle` na chamada e `MessagingStyle` nas conversas), `NotificationKind` (qual estilo cada notificação usa) e `NotificationActionReceiver` (ação positiva, dispensar = negativa) |
| `call/` | `IncomingCallActivity`: tela cheia, Atender/Recusar, fecha sozinha quando a chamada some do iPhone |
| `media/` | `MediaScreen`, `MediaTileService` (tile com faixa, artista, tocar/pausar e próxima), `IphoneMediaSession` (sessão de mídia do sistema e notificação `MediaStyle`) e `MediaSessionMapper` (estado do AMS → metadados, estado e ações; controles → comandos) |
| `ui/` | `MainActivity`, navegação, tela inicial com o estado do link, pareamento com pedido de permissões, "Esquecer iPhone", os componentes comuns (`Components.kt`) e o tema (`ui/theme/`) |
| `health/`, `extras/` | Specs 003, 004 e 005; em `extras/` também o tile "Buscar iPhone" (`FindPhoneTileService`, `FindPhoneTileState`) |

### Câmera (`extras/`)

A tela de câmera ([spec 005](../specs/005-companion-extras/spec.md), US3) tem dois modos, trocados por um seletor no alto da tela:

- **Câmera do iPhone** (padrão): o botão manda `VolumeUp` pelo Remote Command do AMS (`LinkModule.ams`), que o app Câmera da Apple trata como o disparador (foto, ou iniciar e parar o vídeo). Só precisa do link com o iPhone; o comando vai mesmo que o iOS não tenha anunciado `VolumeUp`. O timer de 3 ou 10 s conta no relógio e um segundo toque cancela. O relógio não sabe se a foto saiu: mostra "Comando enviado" ou, se a escrita falhar, "O iPhone não aceitou o comando" com a oferta do outro modo. Não há preview, porque o iOS não mostra o visor da Câmera a outros apps.
- **Câmera do Crossbeat**: a câmera do app iOS pelo canal do Crossbeat. `OPEN` só sai quando o usuário escolhe esse modo; `PREVIEW_ON` sai quando o iPhone avisa `ready = true` com a tela visível (e de novo a cada vez que `ready` volta); `PREVIEW_OFF` sai quando a tela some (segundo plano ou modo ambiente) e `CLOSE` ao sair do modo ou da tela. O preview ao vivo ocupa a tela redonda atrás dos controles, que ficam sobre um degradê escuro; só o quadro de maior `sequence` é mostrado.

As regras ficam em `CameraController.kt`, sem Android: `CameraController` (modo, timer, contagem, comandos), `CrossbeatCameraLink` (quais comandos cada transição pede) e `PreviewSequence` (quadro mais novo). `CameraRemote` guarda o último `CameraState` e o quadro decodificado; `CameraRemoteScreen.kt` só desenha. Os testes estão em `CameraControllerTest`.

Os testes ficam em `app/src/test/kotlin/` com a mesma divisão.

## Privacidade

Sem servidor e sem telemetria. O conteúdo das notificações fica só na memória e no sistema de notificações do relógio; em disco ficam apenas o iPhone pareado (endereço, nome, data) e o nome dos apps vistos pelo ANCS.
