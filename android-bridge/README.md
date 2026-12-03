# android-bridge/: Crossbeat Bridge

App Android (Kotlin + Compose Material 3) que roda no celular pareado oficialmente com o Galaxy Watch. Specs: [004-samsung-health-bridge](../specs/004-samsung-health-bridge/spec.md) e [006-visual-identity-and-release](../specs/006-visual-identity-and-release/spec.md) (identidade visual, calorias ativas e modo de demonstração).

## Por que existe

Os estágios do sono, o SpO2 e os treinos do Samsung Health não ficam disponíveis para apps de terceiros no relógio. Eles só podem ser lidos no Android, pelo **Samsung Health Data SDK** ([docs/saude.md](../docs/saude.md)). As calorias ativas também vêm daqui, porque o relógio só informa o total com a energia basal. A bridge lê esses dados e os entrega ao relógio, que os repassa ao iPhone pela fila da saúde ([spec 003](../specs/003-health-to-apple-health/spec.md)).

## O que a bridge faz

1. A cada hora (WorkManager, sem exigir rede) e quando o usuário toca em **Sincronizar agora**, lê do Samsung Health, por tipo (sono, SpO2, treinos), tudo desde a marca d'água menos 36 horas. Na primeira execução, lê os últimos 7 dias. O trabalho periódico é agendado na primeira abertura do app.
2. Converte cada item para as mensagens v1 do protocolo (`HealthSample` e `Workout`, com `source = SOURCE_SAMSUNG_HEALTH` e o `sync_id` de [docs/protocolo.md](../docs/protocolo.md#saúde)). A `sync_version` é a data de atualização do registro no Samsung Health, em segundos.
3. Procura o relógio pela capacidade `crossbeat_wear` e manda lotes de até 50 itens em `/crossbeat/v1/health/batch`, pelo `MessageClient`.
4. Espera o `HealthAck` em `/crossbeat/v1/health/ack` por até 30 s por lote.
5. Só avança a marca d'água de um tipo quando todos os itens enviados foram confirmados. Se o relógio estiver fora de alcance ou não confirmar, tenta de novo na próxima execução.

### Calorias ativas

As calorias ativas ([spec 006](../specs/006-visual-identity-and-release/spec.md), US2) seguem uma regra própria, porque uma hora encerrada não é reprocessada:

- A bridge lê o total por hora do resumo de atividade do Samsung Health (`ActivitySummaryType.TOTAL_ACTIVE_CALORIES_BURNED`, agrupado por hora local) e só considera **horas já encerradas** (`fim <= agora`).
- A janela começa na marca d'água truncada para a hora, sem as 36 horas de releitura. Na primeira execução, 7 dias atrás.
- Cada hora com mais de 0 kcal vira um `HealthSample` do tipo `HEALTH_TYPE_ACTIVE_CALORIES`, com `sync_id = sh:3:<início>:<fim>` (em ms) e `sync_version = 1`. Horas sem energia não são enviadas.
- A marca d'água avança para o fim da última hora confirmada pelo relógio. Horas vazias no fim da janela são lidas de novo na próxima execução.
- O tipo usa a permissão de leitura do resumo de atividade (`DataTypes.ACTIVITY_SUMMARY`); quem já tinha concedido as outras três precisa tocar em **Conceder permissões** de novo.

A tela do app tem um cartão de estado (Samsung Health, permissões e relógio), avisos para o que falta resolver (SDK ausente, permissões que faltam, relógio fora de alcance), a última leitura de cada tipo (hora e resultado) e o botão **Sincronizar agora**.

Não há servidor nem telemetria: os dados vão do Samsung Health ao relógio pela Data Layer, sem sair dos dispositivos, e não são gravados em log.

## Samsung Health Data SDK (AAR)

O SDK é distribuído só como um arquivo AAR, sem repositório Maven, e **a licença da Samsung não permite redistribuí-lo**. Por isso ele não está no repositório: `app/libs/.gitignore` ignora qualquer `*.aar`.

1. Baixe o **Samsung Health Data SDK** (versão 1.1) em [developer.samsung.com/health/data](https://developer.samsung.com/health/data/overview.html), aceitando a licença.
2. Copie o arquivo `samsung-health-data-api-<versão>.aar` para `android-bridge/app/libs/`.
3. Compile de novo. O Gradle detecta o AAR e usa `app/src/samsung/` (leitura real, com `gson` como dependência do SDK). Sem o AAR, usa `app/src/samsungStub/`, e o app mostra "Samsung Health Data SDK ausente". `BuildConfig.HAS_SAMSUNG_SDK` indica qual foi usado.

> A implementação de `app/src/samsung/` foi escrita contra a referência pública da API e ainda não foi compilada com o AAR. O cabeçalho do arquivo lista as chamadas não conferidas. Na primeira compilação com o AAR, corrija o que o compilador apontar.

## Developer Mode for Data Read

Sem aprovação da Samsung como parceiro, o Samsung Health só entrega dados a apps de terceiros com o modo de desenvolvedor ligado (uso pessoal, assumido no risco 7 do plano):

1. No Samsung Health, toque em **⋮** → **Configurações** → **Sobre o Samsung Health**.
2. Toque 10 vezes, rápido, na linha da versão, até aparecer **Developer mode (Samsung Health Data SDK)**.
3. Abra esse item, aceite o aviso e ligue **Developer Mode for Data Read**.

O SDK não funciona em emulador; use um celular Samsung com o Samsung Health 6.30.2 ou mais novo.

## Mesmo `applicationId` e mesma assinatura do relógio

A Wearable Data Layer só entrega mensagens entre apps com o mesmo nome de pacote e a mesma assinatura ([ADR 0007](../docs/adr/0007-mesmo-application-id-no-relogio-e-na-bridge.md)):

- `wear/` e `android-bridge/` usam `applicationId = "com.renanloureiroo.crossbeat"`. O `namespace` e os pacotes do código continuam `dev.crossbeat.bridge`; por isso, no `adb`, o componente é `com.renanloureiroo.crossbeat/dev.crossbeat.bridge.MainActivity`.
- Em debug, compile **os dois apps na mesma máquina**, para que usem a mesma chave de debug (`~/.android/debug.keystore`). Relógio e bridge vindos de máquinas diferentes não se enxergam.

## Compilar e instalar

```bash
cd android-bridge
./gradlew :app:testDebugUnitTest          # testes JVM (mapeador, marca d'água, envio, sincronização)
./gradlew :app:assembleDebug              # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug               # instala no celular conectado por adb
./gradlew :app:lintDebug                  # lint
```

Os testes, a compilação e o lint passam sem o AAR.

## Identidade visual

O tema fica em `app/src/main/kotlin/dev/crossbeat/bridge/ui/theme/` ([spec 006](../specs/006-visual-identity-and-release/spec.md), FR-001 e FR-002):

- `Color.kt` tem todos os tokens da identidade (`CrossbeatColors`) e o `ColorScheme` escuro do Material 3 montado com eles. É o único lugar com cores em hexadecimal; as telas usam os tokens ou os papéis do tema. `res/values/colors.xml` repete só o fundo da janela e o do ícone, que o Android precisa antes de o Compose desenhar.
- `Type.kt` usa a Space Grotesk nos títulos e a fonte do sistema no resto. Se a fonte embutida não carregar, o Compose cai na fonte do sistema.
- `Theme.kt` aplica o tema. O app é só escuro e desenha de borda a borda, com as barras do sistema transparentes e ícones claros.
- O vermelho (`Danger`) só chega a 4,4:1 sobre um cartão; por isso ele aparece como marca ao lado do texto, nunca como cor do texto. Os demais pares usados passam de 4,5:1, e os botões têm pelo menos 52 dp de altura.

A fonte é a [Space Grotesk](https://github.com/google/fonts/tree/main/ofl/spacegrotesk) (arquivo variável em `app/src/main/res/font/space_grotesk.ttf`), sob a SIL Open Font License 1.1. O texto da licença está em [`licenses/SpaceGrotesk-OFL.txt`](licenses/SpaceGrotesk-OFL.txt).

## Modo de demonstração

Só existe em builds de depuração (`app/src/debug/`; em `app/src/release/` há um gêmeo que nunca liga) e serve para as capturas de tela da loja ([spec 006](../specs/006-visual-identity-and-release/spec.md), FR-004):

```bash
adb shell am start -n com.renanloureiroo.crossbeat/dev.crossbeat.bridge.MainActivity --ez demo true
```

A tela aparece preenchida com dados de exemplo (SDK presente, permissões concedidas, relógio ao alcance e últimas leituras). Nesse modo o app não chama o Samsung Health Data SDK, não agenda nada no WorkManager e não usa a Data Layer; um worker que já estivesse agendado termina sem fazer nada enquanto a demonstração estiver ativa. Para sair, feche o app (`adb shell am force-stop com.renanloureiroo.crossbeat`) e abra de novo.

A captura da ficha da Play Store fica em [`store/android/phone/`](../store/android/phone/).

## Como verificar

1. Instale o app do relógio (`wear/`) e a bridge, compilados na mesma máquina.
2. Abra o **Crossbeat Bridge** no celular:
   - Samsung Health: "Disponível" (se aparecer "SDK ausente", falta o AAR).
   - Toque em **Conceder permissões** e permita sono, SpO2, exercícios e o resumo de atividade no Samsung Health. A linha "Permissões" passa a mostrar "Permitidas".
   - Relógio: "Ao alcance" (senão, confira o pareamento, o app do relógio e a assinatura).
3. Toque em **Sincronizar agora**. Em "Última leitura", cada tipo (sono, SpO2, treinos e calorias ativas) deve mostrar a hora e "Enviado e confirmado", com a contagem de itens, ou "Nada novo". Depois de uma falha, a linha mostra também até quando os dados já foram confirmados.
4. Para acompanhar a execução periódica: `adb shell dumpsys jobscheduler | grep -A5 com.renanloureiroo.crossbeat`.

## Estrutura

```text
app/src/main/kotlin/dev/crossbeat/bridge/
├── BridgeApplication.kt     # singletons
├── MainActivity.kt          # agenda o worker de 1 h (fora do modo de demonstração)
├── ui/                      # tela, estado e ui/theme/ (tokens, tipografia, tema)
├── model/                   # SleepStageRecord, Spo2Record, WorkoutRecord, ActiveCaloriesRecord (independentes do SDK)
├── HealthMapper.kt          # modelos -> HealthSample/Workout
├── SamsungHealthSource.kt   # interface do leitor
├── samsung/SamsungNames.kt  # nomes dos enums do SDK -> modelos
├── WatermarkStore.kt        # regra da marca d'água + DataStore
├── WatchSender.kt           # CapabilityClient + MessageClient + espera do ack
├── SyncEngine.kt            # uma passada de sincronização por tipo
└── SyncWorker.kt            # CoroutineWorker (periódico e sob demanda)
app/src/samsung/kotlin/.../samsung/SdkSamsungHealthSource.kt      # com o AAR
app/src/samsungStub/kotlin/.../samsung/SdkSamsungHealthSource.kt  # sem o AAR
app/src/debug/kotlin/.../demo/DemoMode.kt                         # modo de demonstração
app/src/release/kotlin/.../demo/DemoMode.kt                       # gêmeo sem efeito
```
