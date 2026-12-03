# Implementation Plan: Buscar aparelho, câmera, contatos, filtros e complicações

**Branch**: `005-companion-extras` | **Date**: 2026-11-27 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/005-companion-extras/spec.md`

## Summary

No relógio, o pacote `extras/` implementa cada recurso sobre o `CrossbeatChannel` e o `AncsClient` (filtro). No iOS, cada recurso é um módulo pequeno ligado à `Session`: `FindDevice` (AVAudioPlayer), `Camera` (AVCaptureSession + PhotoKit), `Contacts` (CNContactStore + UserNotifications), `Filters` (lista e envio) e `DeviceStatus` (UIDevice).

## Technical Context

**Language/Version**: Kotlin 2.4, Swift 6

**Primary Dependencies**: Compose for Wear OS, `watchface-complications-data-source-ktx` 1.3, DataStore; AVFoundation, Photos, Contacts, UserNotifications, SwiftUI

**Storage**: DataStore no relógio (apps vistos, silenciados, contatos, bateria do par); UserDefaults no iOS (grupo de contatos)

**Testing**: testes JVM para o filtro e o catálogo; `swift test` para a paginação de contatos (lógica no `CrossbeatKit`); o resto no hardware

**Target Platform**: Wear OS 7; iOS 17+

**Constraints**: câmera só com o app iOS em primeiro plano; miniatura de até 8 KiB; contatos em páginas de 20

## Constitution Check

| Princípio | Situação | Como o plano atende |
|---|---|---|
| III. Sem servidor | Atende | Contatos e fotos só passam pelo link BLE e ficam nos aparelhos |
| VI. Protocolo | Atende | Usa as mensagens v1 já definidas |
| Permissões sob demanda | Atende | Câmera, Fototeca e Contatos pedidos na primeira vez que o recurso é usado, com explicação |

## Project Structure

```text
wear/app/src/main/kotlin/dev/crossbeat/wear/extras/
├── FindPhoneScreen.kt, FindWatchActivity.kt
├── AppFilterStore.kt, AppFilterScreen.kt
├── CameraRemoteScreen.kt
├── ContactsScreen.kt, ContactsStore.kt
├── PeerStatus.kt (DeviceStatus nos dois sentidos)
├── PhoneBatteryComplicationService.kt, LinkStatusComplicationService.kt
└── ExtrasModule.kt (liga tudo ao canal)

ios/Crossbeat/Features/
├── FindDevice.swift, Camera/ (CameraController.swift, CameraView.swift)
├── Contacts.swift, Filters.swift, DeviceStatus.swift
ios/CrossbeatKit/Sources/CrossbeatProtocol/ContactsPaging.swift
```

## Decisões de desenho

- **Filtro aplicado no relógio**, na resposta de atributos do ANCS (o AppIdentifier só vem nela), antes de mostrar a notificação. Chamadas (`IncomingCall`) nunca são filtradas.
- **Catálogo**: cada AppIdentifier novo entra no catálogo; o relógio manda `AppCatalog` no início da sessão e quando muda.
- **Som no iPhone**: `AVAudioSession(.playback)` + `AVAudioPlayer` com um tom gerado em código (sem arquivo de áudio de terceiros), em loop por até 60 s.
- **Complicações**: `ComplicationDataSourceUpdateRequester` chamado quando a bateria do par ou o estado do link mudam.
