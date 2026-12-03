# Experimento 1: o relógio anuncia com o Android conectado?

> **Feito duas vezes.** A primeira em 2026-11-26, no One UI 8 Watch (Android 16). O relógio foi atualizado em 2026-11-27 para One UI 9 Watch (Wear OS 7, Android 17, API 37, build L330XXU2BZJ7), e o experimento foi repetido no sistema novo (seção "Repetição no Wear OS 7", no fim). O resultado foi o mesmo.

Roteiro em [quickstart.md](../../quickstart.md), Experimento 1. Tarefa T014. Decide se a forma A segue para o Experimento 2 ([research.md](../../research.md), R2).

## Cabeçalho

| Item | Valor |
|---|---|
| Data | 2026-11-26, por volta das 22:40 (UTC−3) |
| Relógio | Galaxy Watch8 (SM-L330), Android 16 (API 36, Wear OS 6), build L330XXS2AZF4 |
| Celular Android | Galaxy S21 FE, pareado com o relógio (bond dual) |
| iPhone | iOS 27.2.1 |
| Ferramenta de inspeção no iPhone | nRF Connect (FR-022: só apoio de desenvolvimento) |
| `wear-probe` | 0.1.0 |
| Sessão | Nenhuma (registro em `idle.jsonl`) |

## O que foi feito

1. Com o relógio conectado ao celular Android, o anúncio da forma A foi iniciado pelo botão **Anunciar (forma A)**.
2. No iPhone, o nRF Connect procurou aparelhos com o filtro de nome "Galaxy".

## O que foi observado

| Fonte | Observação |
|---|---|
| Registro do relógio | `link_seeking` (`strategy: a-advertise`, `role: peripheral`) às 22:40:26, seguido de `advertise_result` com `ok: true` e `withName: true` |
| Estado do Bluetooth do relógio (`dumpsys bluetooth_manager`) | Um único anúncio ativo, iniciado às 22:40:26: legado, conectável, sem nome no pacote de anúncio e com o nome do relógio no *scan response* |
| Estado do Bluetooth do relógio, no mesmo momento | Celular Android com estado `Connected` desde 22:23 (perfil de mãos-livres), sem queda até a leitura |
| nRF Connect no iPhone | O relógio aparece como "Galaxy Watch8" e conectável, com **Solicited Services: Apple Notification Center Service** (UUID `7905F431-B5CE-4E99-A40F-4B1E122D00D0`) |
| App oficial no Android | O Galaxy Wearable mostrava o relógio conectado (conferido pelo desenvolvedor) |

## Leitura do resultado

| Caso do roteiro | Resultado |
|---|---|
| Anúncio visível | **Sim** |
| `ok: true`, mas nada aparece no iPhone | Não |
| `ok: false` | Não |

**Conclusão**: o Galaxy Watch8 anuncia com o celular Android conectado, com a *service solicitation* do ANCS visível no iPhone. O relato não confirmado de que o Wear OS suprime o anúncio com o celular companheiro conectado (research.md, R2) **não se confirmou neste relógio**. A forma A segue para o Experimento 2 (T044) e a T039 não é pulada.

## Observações

- O anúncio não usa o nome `CB-Probe`: o *scan response* leva o nome Bluetooth do próprio relógio ([contracts/ble-link.md](../../contracts/ble-link.md), nota da forma A). O relógio foi reconhecido pelo nome e pelo ANCS em serviços solicitados.
- O teste não estabeleceu conexão nem bond com o iPhone. Nenhum passo mexeu no pareamento com o Android (FR-002).

## Repetição no Wear OS 7 (2026-11-27)

| Item | Valor |
|---|---|
| Hora | por volta das 14:33 (UTC−3) |
| Relógio | Galaxy Watch8 (SM-L330), One UI 9 Watch, Wear OS 7, Android 17 (API 37), build L330XXU2BZJ7 |
| Celular Android | Galaxy S21 FE, Android 16, One UI 8.0, build G990EXXSPHZK2 |
| iPhone | iOS 27.2.1 |
| `wear-probe` | 0.3.0 (`targetSdk` 37) |

| Fonte | Observação |
|---|---|
| nRF Connect no iPhone, sem filtro | "Galaxy Watch8 (W2ED)", conectável, com **Solicited Services: Apple Notification Center Service**, a −57 dBm |
| Registro do relógio | `advertise_result` a conferir na próxima conexão `adb` |
| App oficial no Android | O Galaxy Wearable mostrava o relógio conectado (conferido pelo desenvolvedor) |

**Conclusão**: no Wear OS 7, o relógio continua anunciando com a *service solicitation* do ANCS, conectado ao Android. A forma A segue para o Experimento 2.
