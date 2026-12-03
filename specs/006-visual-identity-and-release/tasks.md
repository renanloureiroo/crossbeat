---

description: "Tarefas da identidade visual, do mostrador e da preparação para as lojas"
---

# Tasks: Identidade visual, mostrador e preparação para as lojas

**Input**: [spec.md](spec.md), [plan.md](plan.md)

## Phase 1: US1 - Identidade nos três apps (P1)

- [X] T001 Ícone do símbolo nos três apps (adaptativo e monocromático no Android, 1024 px no iOS)
- [X] T002 [P] iOS: `ios/Crossbeat/UI/Theme.swift`, Space Grotesk embutida e as três abas conforme o desenho
- [X] T003 [P] Relógio: tema em `wear/.../ui/theme/`, Space Grotesk, telas de início, chamada, música, saúde e extras conforme o desenho; símbolo monocromático nas notificações, no tile e nas complicações
- [X] T004 [P] Bridge: tema escuro com os tokens em `android-bridge/.../ui/theme/`

## Phase 2: US2 - Calorias ativas (P2)

- [X] T005 Bridge: leitura das calorias ativas por hora, mapeamento e marca d'água, com testes
- [X] T006 iOS: Samsung Health como fonte padrão das calorias ativas e a linha correspondente na aba Saúde
- [ ] T007 (hardware) Comparar um dia de calorias ativas entre o Samsung Health e o Apple Health

## Phase 3: US3 - Mostrador (P3)

- [X] T008 Módulo `wear/watchface` em Watch Face Format com hora, data, símbolo, modo ambiente e dois espaços de complicação
- [ ] T009 (hardware) Instalar e selecionar o mostrador no relógio

## Phase 3b: US5 - Experiência nativa (P1)

- [X] T016 Relógio: `MediaSession` e notificação de mídia para a música do iPhone
- [X] T017 Relógio: `CallStyle` na chamada e `MessagingStyle` nas conversas
- [X] T018 Relógio: tile "Buscar iPhone"
- [X] T019 iOS: App Intents "Buscar relógio" e "Parar de tocar", com App Shortcuts
- [ ] T020 (hardware) Conferir cada superfície nativa no relógio e no iPhone

## Phase 4: US4 - Testar e publicar (P1)

- [X] T010 [P] Modo de demonstração em builds de depuração nos três apps
- [X] T011 [P] Capturas de tela do iPhone (6,9") em `store/ios/pt-BR/`
- [X] T012 [P] Capturas do celular e do relógio, ícone 512 e arte de destaque em `store/android/`
- [X] T013 Textos das fichas em português em `store/`
- [ ] T014 iOS: `ITSAppUsesNonExemptEncryption`, assinatura de distribuição e envio ao TestFlight
- [ ] T015 (hardware) Instalar pelo TestFlight e parear com o relógio (spec 002 T017)
