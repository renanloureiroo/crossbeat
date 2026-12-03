# Feature Specification: Validação da conexão dupla

**Feature Branch**: `001-dual-link-validation`

**Created**: 2026-11-26

**Status**: Draft

**Input**: User description: "Validação da conexão dupla: provar, no hardware real, que um Galaxy Watch 8 (Wear OS 6) pareado oficialmente com um celular Android consegue manter ao mesmo tempo um link BLE pareado (bond) com um iPhone e receber as notificações dele pelo ANCS, sem prejudicar o pareamento com o Android."

## Contexto

A conexão dupla é a principal hipótese técnica do Crossbeat e o diferencial do projeto ([ADR 0002](../../docs/adr/0002-conexao-dupla-ble.md), hoje com status "proposta"). Pela [constituição](../../.specify/memory/constitution.md) (princípio V, "Riscos primeiro"), ela precisa ser provada num protótipo descartável, no hardware real, antes de existir qualquer código de produto.

Esta spec descreve uma **validação**, não uma funcionalidade de produto. O que ela entrega é um veredito com evidências e as decisões de arquitetura que dependem dele. Se a hipótese falhar, o projeto é reavaliado antes de seguir.

O usuário desta spec é o desenvolvedor do projeto, que conduz os testes com os próprios aparelhos.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Receber notificações do iPhone com o relógio ainda pareado com o Android (Priority: P1)

O desenvolvedor tem um Galaxy Watch 8 já ativado e pareado com um celular Android. Sem desfazer esse pareamento, ele estabelece um link pareado e criptografado entre o relógio e um iPhone e passa a ver, em tempo real, um registro de cada notificação que chega no iPhone.

**Why this priority**: é a hipótese em si. Se o relógio não conseguir criar esse segundo link e receber as notificações do iPhone enquanto continua pareado com o Android, nada mais no projeto faz sentido como está desenhado.

**Independent Test**: com o relógio pareado com o Android, estabelecer o link com o iPhone, gerar uma notificação no iPhone e conferir que ela aparece no registro do relógio, enquanto o app oficial do relógio no Android continua mostrando o relógio como conectado.

**Acceptance Scenarios**:

1. **Given** o relógio pareado com o Android e sem vínculo com o iPhone, **When** o desenvolvedor inicia o pareamento com o iPhone e o confirma nos dois aparelhos, **Then** o link fica estabelecido e criptografado, e o relógio continua pareado e conectado ao Android.
2. **Given** o link com o iPhone estabelecido, **When** uma notificação chega no iPhone, **Then** o registro do relógio mostra o evento em poucos segundos, com o tipo (adicionada), a categoria e o identificador da notificação.
3. **Given** uma notificação já registrada, **When** ela é alterada ou removida no iPhone, **Then** o registro do relógio mostra o evento correspondente (modificada ou removida) com o mesmo identificador.
4. **Given** o link com o iPhone estabelecido, **When** o desenvolvedor consulta o estado do link no relógio, **Then** ele vê se o link está ativo e desde quando.

---

### User Story 2 - Confirmar que o lado Android segue intacto (Priority: P1)

Durante todo o período em que o link com o iPhone está ativo, o desenvolvedor verifica que o relógio continua funcionando normalmente com o Android: o app oficial segue conectado, as notificações do Android continuam chegando no relógio e os dados de saúde continuam sincronizando.

**Why this priority**: a conexão com o iPhone só tem valor se não custar nada ao pareamento oficial. Um link com o iPhone que derruba o Android invalida a hipótese tanto quanto um link que não se estabelece.

**Independent Test**: com o link com o iPhone ativo, enviar notificações de teste pelo Android em intervalos regulares e conferir, ao final do período, que todas chegaram ao relógio, que o app oficial não registrou desconexão e que a sincronização de saúde aconteceu.

**Acceptance Scenarios**:

1. **Given** o link com o iPhone ativo, **When** uma notificação chega no Android, **Then** ela aparece no relógio como aparecia antes da validação.
2. **Given** o link com o iPhone ativo por várias horas, **When** o desenvolvedor abre o app oficial do relógio no Android, **Then** o relógio aparece como conectado e não há registro de desconexão no período.
3. **Given** o link com o iPhone ativo por várias horas, **When** o desenvolvedor confere os dados de saúde no Android, **Then** os dados do período foram sincronizados normalmente.
4. **Given** uma desconexão do lado Android durante o teste, **When** o desenvolvedor analisa o ocorrido, **Then** ele consegue dizer se ela é atribuível ao link com o iPhone (por exemplo, repetindo a situação sem o link) ou a outra causa (alcance, bateria, Bluetooth desligado).

---

### User Story 3 - Medir a estabilidade e a reconexão do link (Priority: P2)

O desenvolvedor deixa o link com o iPhone funcionando por um período longo de uso normal e obtém, ao final, uma medição de quanto tempo o link durou, quantas vezes caiu e se voltou sozinho. Ele também provoca as interrupções típicas do dia a dia e observa se o link se recupera sem intervenção.

**Why this priority**: um link que funciona por alguns minutos prova que a conexão é possível, mas não que é utilizável. Reconexão e funcionamento em segundo plano são requisitos do projeto, não extras. Esta história depende da primeira, por isso vem depois dela.

**Independent Test**: manter o link ativo por um dia de uso, provocar cada interrupção prevista e conferir, pelo registro, a duração do link, o número de quedas e o tempo de cada reconexão.

**Acceptance Scenarios**:

1. **Given** o link ativo e o protótipo em segundo plano, **When** o desenvolvedor usa o relógio normalmente por 8 horas, **Then** as notificações do iPhone continuam sendo registradas durante todo o período, sem que ele precise reabrir ou reconfigurar nada.
2. **Given** o link ativo, **When** o iPhone sai do alcance e volta, **Then** o link é restabelecido sozinho e o registro mostra a hora da queda e a da reconexão.
3. **Given** o link ativo, **When** o Bluetooth do iPhone ou do relógio é desligado e religado, **Then** o link é restabelecido sozinho.
4. **Given** o link ativo, **When** o relógio é reiniciado, **Then** o link é restabelecido sozinho, sem que o desenvolvedor abra o protótipo.
5. **Given** um período de teste encerrado, **When** o desenvolvedor consulta o registro, **Then** ele obtém a duração total do link, o número de quedas e o tempo de cada reconexão.

---

### User Story 4 - Decidir quem inicia a conexão e se é preciso um app no iPhone (Priority: P2)

O desenvolvedor testa as duas formas de iniciar a conexão, (A) o relógio se anuncia e o iPhone conecta, e (B) o relógio procura o iPhone e conecta nele, e registra qual funciona e com que estabilidade. Ele também verifica se o link se sustenta sozinho ou se é necessário um app mínimo do Crossbeat no iPhone para criá-lo e mantê-lo.

**Why this priority**: é a questão em aberto da arquitetura, e a resposta define o que precisa ser construído em seguida. Só pode ser respondida depois que pelo menos uma das formas funcionar (história 1).

**Independent Test**: executar o mesmo roteiro de pareamento, recebimento de notificações e reconexão em cada uma das formas e comparar os resultados lado a lado.

**Acceptance Scenarios**:

1. **Given** o relógio pareado com o Android, **When** o desenvolvedor tenta estabelecer o link pela forma A, **Then** o resultado (funcionou ou não, e por quê) fica registrado.
2. **Given** o relógio pareado com o Android, **When** o desenvolvedor tenta estabelecer o link pela forma B, **Then** o resultado (funcionou ou não, e por quê) fica registrado.
3. **Given** um link já estabelecido e nenhum app do Crossbeat sustentando-o no iPhone (app encerrado, ou aberto só para gerar notificações de teste), **When** o link cai e o iPhone está com a tela bloqueada, **Then** fica registrado se o link volta sozinho ou se precisa de algo no iPhone para voltar.
4. **Given** os resultados das duas formas, **When** o desenvolvedor os compara, **Then** ele consegue apontar a forma recomendada e dizer se um app mínimo no iPhone é necessário.

---

### User Story 5 - Registrar o veredito e as decisões (Priority: P3)

Com os testes concluídos, o desenvolvedor registra o veredito da validação e atualiza a documentação do projeto, de modo que qualquer pessoa que leia o repositório saiba se a conexão dupla é viável e como ela será feita.

**Why this priority**: sem o registro, a validação não destrava o resto do projeto. Vem por último porque depende das evidências das outras histórias.

**Independent Test**: ler apenas a documentação do repositório e responder: a conexão dupla é viável? Quem inicia a conexão? É preciso um app no iPhone? Com base em quais evidências?

**Acceptance Scenarios**:

1. **Given** os testes concluídos, **When** o desenvolvedor registra o resultado, **Then** existe um veredito explícito (viável, viável com ressalvas ou inviável) acompanhado das evidências: duração dos testes, quedas, reconexões e o que aconteceu no lado Android.
2. **Given** o veredito registrado, **When** alguém consulta as decisões de arquitetura, **Then** encontra uma decisão nova dizendo quem inicia a conexão e se o app mínimo no iPhone é necessário, e a ADR 0002 com status "aceita" ou "rejeitada".
3. **Given** o veredito registrado, **When** alguém lê a documentação de arquitetura, **Then** a seção "Questão em aberto: quem inicia a conexão com o iPhone" está resolvida.
4. **Given** um veredito "inviável", **When** o desenvolvedor registra o resultado, **Then** o registro descreve o que falhou e deixa claro que o projeto precisa ser reavaliado antes de qualquer outra funcionalidade.

---

### Edge Cases

- O pareamento com o iPhone é recusado ou falha no meio: o protótipo deve registrar a falha e permitir uma nova tentativa, sem afetar o pareamento com o Android.
- O vínculo é removido em um dos lados (por exemplo, "Esquecer este dispositivo" no iPhone): o registro deve mostrar que o link não pode mais ser restabelecido sozinho, em vez de tentar reconectar para sempre em silêncio.
- O iPhone é reiniciado ou fica com a tela bloqueada por muito tempo: registrar se o link volta sozinho.
- Chegam muitas notificações em sequência no iPhone: registrar se algum evento é perdido.
- O Android sai do alcance enquanto o iPhone está por perto, e o contrário: o link que continua ao alcance não deve cair por causa do outro.
- O relógio entra em modo de economia de bateria ou é colocado para carregar: registrar o efeito sobre o link.
- Nenhuma das duas formas de iniciar a conexão funciona: o veredito é "inviável" e a validação termina com o registro do que foi tentado.
- O consumo de bateria do relógio parece anormal durante os testes: anotar a observação no veredito, mesmo sem medição formal.
- O registro de eventos fica muito grande num teste longo: nenhuma parte do período de teste pode ser perdida.

## Requirements *(mandatory)*

### Functional Requirements

**Link com o iPhone**

- **FR-001**: O protótipo DEVE permitir estabelecer um link pareado e criptografado entre o relógio e o iPhone enquanto o relógio continua pareado oficialmente com o Android.
- **FR-002**: Nenhuma etapa da validação PODE exigir desparear, redefinir ou reconfigurar o relógio em relação ao Android.
- **FR-003**: O protótipo DEVE mostrar ao desenvolvedor o estado atual do link com o iPhone (ativo ou inativo) e desde quando.
- **FR-004**: O protótipo DEVE permitir tentar as duas formas de iniciar a conexão: (A) o relógio se anuncia e o iPhone conecta; (B) o relógio procura o iPhone e conecta nele.

**Notificações do iPhone**

- **FR-005**: O protótipo DEVE registrar cada evento de notificação do iPhone (adicionada, modificada e removida) com o tipo do evento, a categoria, o identificador da notificação e a hora em que foi recebido.
- **FR-006**: O desenvolvedor DEVE conseguir acompanhar esses eventos em tempo real, no relógio ou num registro acessível pelo computador.
- **FR-007**: A validação NÃO precisa exibir as notificações do iPhone como notificações do relógio, nem permitir ações sobre elas.

**Estabilidade e reconexão**

- **FR-008**: O protótipo DEVE continuar recebendo e registrando eventos com o app em segundo plano e a tela do relógio apagada.
- **FR-009**: O protótipo DEVE tentar restabelecer o link sozinho depois de uma queda, incluindo perda de alcance, Bluetooth desligado e religado e reinício do relógio.
- **FR-010**: O protótipo DEVE registrar cada queda e cada reconexão do link, com a hora e, quando disponível, o motivo.
- **FR-011**: Ao final de um período de teste, o desenvolvedor DEVE conseguir obter a duração total do link, o número de quedas e o tempo de cada reconexão.
- **FR-012**: O registro de eventos DEVE sobreviver ao reinício do relógio e cobrir todo o período de teste.

**Lado Android**

- **FR-013**: A validação DEVE incluir um roteiro para verificar, durante cada período de teste, que o app oficial do relógio no Android continua conectado, que as notificações do Android chegam ao relógio e que os dados de saúde sincronizam.
- **FR-014**: Toda desconexão do lado Android ocorrida durante os testes DEVE ser registrada e classificada como atribuível ou não ao link com o iPhone.

**Comparação e decisão**

- **FR-015**: A validação DEVE registrar, para cada forma de iniciar a conexão, se funcionou, com que estabilidade e quais foram as limitações encontradas.
- **FR-016**: A validação DEVE determinar se o link pode ser criado e mantido sem um app do Crossbeat no iPhone ou se um app mínimo é necessário.

**Entregáveis**

- **FR-017**: A validação DEVE terminar com um veredito explícito, entre "viável", "viável com ressalvas" e "inviável", acompanhado das evidências.
- **FR-018**: A validação DEVE produzir uma nova decisão de arquitetura (ADR) que registre quem inicia a conexão e se o app mínimo no iPhone é necessário.
- **FR-019**: A validação DEVE atualizar o status da ADR 0002 para "aceita" ou "rejeitada" e resolver a seção "Questão em aberto" da documentação de arquitetura.

**Restrições**

- **FR-020**: Toda evidência DEVE vir de testes em hardware real; resultados de simulador ou emulador não contam.
- **FR-021**: Os registros de teste DEVEM ficar apenas nos aparelhos e no computador do desenvolvedor, sem servidor e sem telemetria.
- **FR-022**: A validação NÃO PODE instalar nem depender de Merge, LibreWear ou WearBridge. Ferramentas genéricas de inspeção Bluetooth no iPhone podem ser usadas somente como apoio de desenvolvimento.
- **FR-023**: O código do protótipo é descartável: não precisa de arquitetura final, testes automatizados nem interface de produto, e não deve ser tratado como base do app.

### Key Entities

- **Link com o iPhone**: a conexão pareada e criptografada entre o relógio e o iPhone. Tem estado (ativo ou inativo), hora de início e a forma pela qual foi iniciado (A ou B).
- **Evento de notificação**: um aviso vindo do iPhone de que uma notificação foi adicionada, modificada ou removida. Tem tipo, categoria, identificador e hora de recebimento.
- **Evento de link**: uma queda ou reconexão do link com o iPhone. Tem hora e, quando disponível, o motivo.
- **Sessão de teste**: um período contínuo de validação. Tem início, fim, a forma de conexão usada, se havia app do Crossbeat no iPhone e as observações do lado Android.
- **Verificação do lado Android**: uma conferência feita durante a sessão. Registra se o app oficial estava conectado, se as notificações do Android chegaram e se a saúde sincronizou.
- **Veredito**: a conclusão da validação (viável, viável com ressalvas ou inviável), com as evidências, a forma de conexão recomendada e a necessidade ou não de um app no iPhone.

## Success Criteria *(mandatory)*

### Measurable Outcomes

Os critérios SC-001 a SC-005 definem quando a hipótese é considerada **comprovada**. SC-006 e SC-007 definem quando a **validação está concluída**, qualquer que seja o resultado.

- **SC-001**: O relógio recebe notificações do iPhone por pelo menos 8 horas seguidas de uso normal, sem intervenção manual do desenvolvedor.
- **SC-002**: Nessas 8 horas, não ocorre nenhuma desconexão entre o relógio e o Android que seja atribuível ao link com o iPhone.
- **SC-003**: Nessas 8 horas, 100% das notificações de teste enviadas pelo Android chegam ao relógio.
- **SC-004**: Depois de uma perda de alcance, de o Bluetooth ser desligado e religado ou de o relógio reiniciar, o link com o iPhone volta sozinho em até 2 minutos, em todas as tentativas de um conjunto de pelo menos 5 por tipo de interrupção.
- **SC-005**: Pelo menos 95% das notificações de teste geradas no iPhone enquanto o link estava ativo aparecem no registro do relógio no momento em que são geradas. As notificações geradas durante uma queda do link são reportadas à parte, com a indicação de quantas o relógio recuperou ao reconectar.
- **SC-006**: Ao final, uma pessoa que leia só a documentação do repositório consegue responder, sem falar com o desenvolvedor: se a conexão dupla é viável, quem inicia a conexão e se é preciso um app no iPhone.
- **SC-007**: O veredito está registrado com evidências de pelo menos uma sessão completa de 8 horas para a forma de conexão recomendada, ou com a descrição do que impediu essa sessão.

## Assumptions

- O Galaxy Watch 8 já está ativado e pareado com um celular Android, com o app oficial do relógio e a conta Samsung configurados. A ativação não faz parte desta validação.
- O desenvolvedor tem um iPhone físico com iOS 17 ou superior e um Mac, e consegue instalar apps de desenvolvimento no relógio e, se necessário, no iPhone.
- "Uso normal" significa o relógio no pulso durante um dia comum, com os dois celulares por perto na maior parte do tempo e saídas de alcance ocasionais.
- "Notificações de teste" são notificações geradas de propósito, em quantidade conhecida, para permitir a contagem em SC-003 e SC-005. As notificações do dia a dia também são registradas, mas não entram no cálculo dos percentuais.
- Uma desconexão do Android é "atribuível ao link com o iPhone" quando não tem outra causa evidente (alcance, bateria, Bluetooth desligado) e não se repete na mesma situação sem o link ativo.
- Se a validação mostrar que um app mínimo no iPhone é indispensável para criar ou manter o link, esse app faz parte do protótipo descartável desta validação, só com o necessário para sustentar o link.
- O veredito "viável com ressalvas" se aplica quando o link funciona mas algum critério de sucesso não é atingido por completo. As ressalvas são descritas no veredito e viram entrada para as próximas specs.
- Se a conexão dupla não funcionar ou não ficar estável, o projeto não é abandonado: a reavaliação parte de um modo de alternância fácil entre Android e iOS, em que o relógio fala com um celular por vez. Nesse caso, a validação registra também se o link com o iPhone funciona com o Android desconectado (sem desparear) e quanto tempo leva a troca. Construir a alternância fica para outra spec.
- Fora de escopo: exibir as notificações do iPhone como notificações do relógio, atender e recusar chamadas, controle de música, dados de saúde, o serviço próprio do Crossbeat entre relógio e iPhone e o seu protocolo, o app de ponte no Android e a medição formal de bateria.
