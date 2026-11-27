# Histórico de verificações

Este documento mantém os resultados por etapa. As afirmações de ausência de aplicação nas seções de preparação descrevem aquele momento; o primeiro incremento implementado está registrado na última seção.

## Preparação inicial

Escopo: somente arquivos, dependências e configurações. Não existem funcionalidades nem testes de aplicação.

Data: 11/11/2026. Não interpretar resolução de dependências, construção vazia ou validação de configuração como teste de segurança, isolamento, pagamento ou concorrência.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| Inspeção inicial | Pasta sem projeto ou histórico existente | Nenhum arquivo de projeto precisou ser substituído |
| `npm.cmd install --no-audit` | Dependências instaladas e versões registradas | Verificação de vulnerabilidades não executada |
| `npm.cmd run check:frontend` | Passou | Conferência de tipos e regras somente da configuração existente |
| `npm.cmd run build:frontend` | Passou | Gerou somente o documento vazio, cerca de 0,40 kB |
| `.\mvnw.cmd verify` | Passou com Java 21 e Maven 3.9.12 | Nenhuma classe de aplicação nem teste; arquivo gerado não executável |
| `npm.cmd run spec -- --version` | OpenSpec 1.17.0 | Instalação local, sem substituir a global |
| `npm.cmd run spec:init` | Instruções do Codex geradas | Tentativa de remover instruções globais antigas foi bloqueada; arquivos preservados |
| `npm.cmd run spec:list` | Nenhuma mudança ativa | Nenhuma implementação foi proposta automaticamente |
| `npm.cmd run spec -- list --specs` | Nenhuma especificação | Não existem funcionalidades consolidadas |
| `npm.cmd run spec:validate` | Nenhum item para validar, saída 0 | Não constitui aprovação ou validação de funcionalidades |
| `docker compose config --quiet` | Configuração válida com variáveis temporárias | Não inicia nem conecta ao banco |
| Configuração sem senha | Recusada com saída 1 | Confirma que a configuração exige uma senha local própria |
| Repositório fornecido | Acesso confirmado, inicialmente vazio e público | Nenhum histórico remoto a integrar; visibilidade preservada |

## Ambiente e limitações

A máquina tinha Node.js 24.13.1 e npm 11.8.0. O Java encontrado no caminho padrão era Java 8 e não havia Maven nesse caminho. Para verificar o servidor, foram baixadas cópias portáteis de Java 21 e Maven 3.9.12 em uma pasta temporária fora do repositório. Os arquivos foram conferidos com os valores oficiais de integridade, sem instalar ferramentas globais. A equipe deverá disponibilizar Java 21 no próprio ambiente.

O comando do Maven incluído no projeto fixa a versão 3.9.12 e registra SHA-256 (valor para conferir a integridade do arquivo). A distribuição usada foi previamente verificada contra o valor SHA-512 oficial. O banco não foi iniciado: o serviço do Docker não estava disponível, mesmo após tentativa de iniciar o aplicativo instalado. A sintaxe da configuração foi verificada sem depender desse serviço.

Não foram criados nem executados testes de funcionalidades, acesso, isolamento, concorrência, integração com banco ou pagamentos. Não existe aplicação para esses testes. Também não houve implantação, cadastro real, consumo de mídia paga ou criação de um repositório remoto novo.

O arquivo `.env` não foi criado e nenhuma senha foi gravada no projeto. As variáveis usadas na conferência do arquivo do banco eram temporárias e não foram usadas para iniciar um serviço.

## Planejamento posterior do painel e sistema de design

Data: 11/11/2026. Escopo desta etapa: sincronização local, referência aprovada, documentação e conferência da política de referências. Fluxo Tradicional escolhido explicitamente. Os resultados da preparação acima pertencem à entrega anterior; não foram repetidos nem apresentados como novos testes.

| Verificação desta etapa | Resultado | Limite |
| --- | --- | --- |
| Sincronização do repositório informado | Cópia local obtida de `origin/main`, revisão `02ac573` | Alterações novas permanecem locais |
| Preservação da imagem | SHA-256 igual a `89494a68d26523074634d93a4191f1ede14fbc9b9fae70f87d8d9fddc9810930` | Confere integridade do arquivo, não precisão dos dados ilustrados |
| Sintaxe do comando de política | `node --check scripts/check-reference-policy.mjs` passou | Não demonstra proteção remota |
| Permissão em desenvolvimento | Consulta com destino `develop` passou | Referências são permitidas fora da `main` |
| Árvore atual da main remota | Consulta com destino `main` e revisão `origin/main` passou | A revisão consultada não contém `references/` |
| Alternância real entre main e develop | Pasta ausente na `main`, inclusive no disco, e imagem restaurada ao retornar à `develop` | Conferido após registro local dos arquivos; `main` preservada |
| Integração integral de develop para main | Consulta da revisão `develop` com destino `main` recusada como esperado | Demonstra que a entrega precisa excluir a referência da revisão final |
| Pasta local destinada à main | Consulta com destino `main`, com a pasta presente, recusada como esperado | Testa recusa de referência ainda não registrada ou local |
| Revisão inexistente e argumentos inválidos | Recusados como esperado | Erro de consulta não vira aprovação |
| Ligações e codificação dos documentos | Ligações locais conferidas e ausência de caracteres de substituição | Não é revisão completa de conteúdo ou de acessibilidade |
| Cores propostas do sistema visual | 30 pares de texto com contraste mínimo de 5,74:1; texto do botão, foco e limites de controles conferidos | Cálculo das cores documentadas; a página real ainda exige inspeção |

Não foram instaladas dependências nem repetidas as conferências da interface ou do servidor: não houve alteração nos componentes, classes ou funcionalidades. Não há tela implementada para inspecionar no navegador. A verificação preparada para o GitHub não foi executada remotamente e não foi configurada como obrigatória na `main`.

## Primeiro incremento: acesso e consulta da plataforma

Data: 11/11/2026, horário de Brasília. Fluxo Tradicional. Código bruto dividido entre três subagentes Luna com esforço extra alto; integração, revisão de lógica, segurança e acabamento visual feitas pelo agente principal. Escopo autorizado: entrada individual por e-mail e senha e consultas da plataforma, sem alterações comerciais.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| `npm.cmd run check:frontend` | Tipos e regras de código passaram | Não substitui uso da interface |
| `npm.cmd run build:frontend` | Aplicação compilada para distribuição | Não houve implantação pública |
| `mvn -B -q test`, Java 21, PostgreSQL real | 10 testes passaram; nenhuma falha, erro ou teste ignorado | Banco local; esquema separado `backend_test`, protegido antes de limpar dados |
| `mvn -B -q package -DskipTests` | Arquivo executável gerado após os 10 testes | Essa segunda execução apenas empacota; não conta como nova execução dos testes |
| Entrada e sessão | Testes cobrem senha, proteção contra pedidos forjados, troca do identificador de sessão, saída, acesso anônimo e papéis permitidos | Sem provedor externo; não há cadastro público ou acesso alternativo |
| Consultas e isolamento | Testes cobrem cálculos, histórico ausente, zeros, filtros, paginação, busca literal, parâmetros inválidos, registro inexistente, bloqueio de alterações e vínculo de cobrança ao estabelecimento da assinatura | Não existem reservas nem pagamentos para testar concorrência |
| Data de referência | Teste do servidor atravessa a meia-noite sem misturar datas na resposta; conferência do formatador diferencia instante em Brasília de vencimento civil | Não há rotina automática de fechamento mensal |
| Navegador: aplicação conectada | Entrada correta e incorreta, estado vazio, busca, detalhes, filtros, cobranças vencidas, assinaturas, paginação e saída conferidos | Dados fictícios inseridos explicitamente no banco local para revisão |
| Navegador: versão compilada, porta 4173 | Entrada, consultas, paginação e troca de período 6/12 meses funcionaram com o servidor real | Execução local, sem comprovar configuração de hospedagem futura |
| Teclado e tamanhos | Foco preservado após busca, paginação e troca de período; Escape fecha detalhes/menu e devolve foco; larguras 390, 768 e 1440 inspecionadas | Revisão manual; não constitui auditoria completa com leitores de tela |
| Arquivos privados no servidor de desenvolvimento | Acesso direto a `.local/platform.env` passou de exposição indevida a resposta 403 após bloquear `.local` e arquivos de ambiente | Página e consultas continuaram respondendo; credenciais permanecem fora do controle de versões |
| Referências e alterações | Política de referências permitida na linha da funcionalidade; `git diff --check` e ligações locais dos documentos passaram | Sem nova execução remota de verificação nem publicação desta implementação |

A preparação anterior foi superada: Docker Desktop, PostgreSQL e servidor Java estão ativos localmente. A interface de desenvolvimento está em `http://127.0.0.1:5173/`; o servidor atende em `127.0.0.1:8080`. A prévia visual isolada foi substituída pela aplicação conectada. Os comandos para reproduzir e provisionar uma conta estão em [Primeiro incremento](platform-overview.md).

Correções resultantes da revisão: pedidos antigos não substituem filtros novos; dados privados são descartados após perda de permissão; detalhes de barbearia respeitam o formato real da resposta; ações comerciais são recusadas no servidor mesmo com proteção de formulário válida; cobrança e assinatura não podem apontar para barbearias diferentes; indicadores usam uma única data de referência; a legenda da posição atual respeita Brasília, inclusive após meia-noite UTC. O servidor copia o arquivo executável para dentro do contêiner antes de iniciar, permitindo recompilar sem alterar o arquivo aberto pelo processo.

Limitações desta entrega: histórico anterior depende de registros mensais já persistidos e exibe lacunas quando faltam; o produtor automático desses registros ainda precisa ser implementado. Cadastro, edição, cancelamento, recebimento, permissões editáveis e recuperação de senha não fazem parte deste incremento. Os valores mostrados na revisão são fictícios e não definem preços comerciais. Arquivos locais de credenciais, dados e capturas de revisão não devem ser publicados. A implementação permanece na linha local `feature/platform-overview`, sem novo envio ao repositório remoto nesta etapa.

## Ações da conta na barra lateral

Data: 11/11/2026. Conferência por leitura do código: o perfil recebe nome, e-mail e papel da sessão; a saída continua usando o fluxo `signOut` existente e sua mensagem de erro. O menu tem fechamento por Escape e clique fora, e o perfil retorna o foco ao resumo ao fechar.

Não foram executados typecheck, lint, build, testes ou inspeção no navegador nesta etapa. A interação por teclado, o foco visível e a apresentação visual ainda não foram conferidos em execução.

## Histórico diário da receita recorrente

Data: 11/11/2026. Foi feita uma leitura do código da migração, da rotina agendada, da resposta da Visão geral e da montagem do gráfico, comparando esses trechos com os critérios da mudança OpenSpec.

Não foram executados testes, typecheck, lint, build, migração em banco ou inspeção no navegador nesta etapa. A execução à meia-noite, a retenção no PostgreSQL, a resposta integrada da API e as interações visuais e acessíveis do gráfico ainda não foram confirmadas em execução.

## Correção do erro no período de 3 meses

Data: 11/11/2026, horário de Brasília. No navegador local, o resumo e as cobranças falhavam no período de 3 meses; ao mudar para 6 meses, os indicadores e cobranças carregaram. A leitura do código confirmou que a versão atual do servidor aceita 3, 6 e 12 meses. O comportamento indicava uma instância anterior do servidor em execução.

O servidor foi recompilado pelo Maven no contêiner Java 21, sem executar testes, e o contêiner local foi reiniciado. O log confirmou a inicialização e a aplicação da migração até a versão 2. A sessão web anterior terminou com o reinício.

Não foi feita uma nova entrada no navegador após o reinício. Portanto, a resposta autenticada de 3 meses na interface ainda precisa ser conferida após novo login; este registro não afirma que houve verificação visual final da correção.

## Cobrança Asaas e cadastro de barbearias (`add-billing-and-barbershop-onboarding`)

Data: 19/11/2026, horário de Brasília. Fluxo OpenSpec com três subagentes **Gemini 4 Hydrogen (High)** (`backend-core`, `frontend-ui` e `verifier` independente). Telas novas da interface refatoradas com a skill `unslop` dentro da família visual escura grafite/azul de `docs/design-system.md`.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| `mvn -B test` (Java 21.0.10, PostgreSQL 18.6, Flyway `V1`+`V2`+`V3` em `backend_test`) | `AsaasHttpClientTest` 2/2, `BrazilianDocumentValidatorTest` 2/2, `OwnerBillingAndOnboardingIntegrationTest` 6/6 passaram; `PlatformApiIntegrationTest` 9/10 | Falha pré-existente em `PlatformApiIntegrationTest` linha 317 (`months=3` esperando HTTP 400 quando `PlatformReadService.java` linha 47 da mudança anterior já aceita `months=3`) |
| `mvn -B -q package -DskipTests` (contêiner Maven 3.9.12 / Java 21) | Executável recompilado e contêiner `backend` reiniciado | Empacotamento não substitui nova execução da suíte |
| `npm.cmd run check:frontend` | Passou (`tsc --noEmit` e `eslint . --max-warnings 0`, saída 0) | Não substitui inspeção visual no navegador |
| `npm.cmd run build:frontend` | Passou (saída 0, bundle `dist/` gerado) | Execução local, sem publicação |
| `npm.cmd run check:references` | Passou (saída 0) | Política local conferida |
| `git diff --check` | Passou (saída 0) | Conferência de formatação de diff |

Correções encontradas pela revisão independente (`verifier`) e aplicadas antes do fechamento:
- Interface (`BarbershopDashboardPage.tsx`): separados os estados de inadimplência (`grace_period`/`blocked`, que usam o link da fatura em aberto `checkoutUrl` e atualização de status) do encerramento pós-cancelamento (`cancelled_expired`, que gera nova cobrança em `POST /api/billing/checkout`), evitando HTTP 409; ajustada hierarquia de cabeçalho em `BarbershopPreviewCard.tsx` (`<h2>`).
- Servidor (`AsaasWebhookController.java`): passou a receber corpo bruto (`String rawBody`), validar o cabeçalho `asaas-access-token` com `MessageDigest.isEqual` antes de desserializar JSON (garantindo HTTP 401 mesmo para corpo ausente ou JSON inválido) e persistir o JSON original em `billing_webhook_events.payload`.

Limitações reais desta etapa:
- A integração HTTP com o Asaas foi testada com cliente simulado controlado (`ControlledAsaasClient` e `MockRestServiceServer`); ainda não foi feita chamada ao sandbox real externo do Asaas nem configuradas credenciais reais em `.local/platform.env`.
- Ainda não foi realizada inspeção visual manual em navegador real (390, 768 e 1440 px) das novas telas (`/register`, `/onboarding/billing`, `/onboarding/barbershop` e `/barbershop`).
- `PlatformApiIntegrationTest` linha 317 precisa ser atualizado em entrega dedicada à revisão da mudança anterior (`add-daily-revenue-chart-history`).

## Recuperação diária e alinhamento do gráfico (`fix-revenue-chart-and-daily-catchup`)

Data: 20/11/2026, horário de Brasília. Fluxo OpenSpec.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| `mvn -B test` (Java 21, Maven 3.9.12, PostgreSQL 18.6 em `backend_test`) | 23/24 testes passaram; os 4 novos testes de recuperação diária em `PlatformApiIntegrationTest` passaram (`recoverMissedDaysFillsGapWithPreviousDaysSavedRevenue`, `recoverMissedDaysStartsFromLatestMonthlySnapshotWhenDailyTableIsEmpty`, `recoverMissedDaysDoesNotInventHistoryWhenNoSnapshotExists`, `captureClosedBusinessDayFillsMissedDaysAndCapturesYesterdayLiveRevenue`) | Falha pré-existente mantida em `PlatformApiIntegrationTest` linha 321 (`months=3` esperando HTTP 400 enquanto `PlatformReadService` já aceita `months=3`) |
| `npm.cmd run check:frontend` | Passou (`tsc --noEmit` e `eslint . --max-warnings 0`, saída 0) | Não substitui inspeção visual |
| `npm.cmd run build:frontend` | Passou (saída 0, bundle `dist/` gerado) | Execução local, sem publicação |
| `npm.cmd run check:references` | Passou (saída 0) | Conferência de política local |
| Reconstrução do servidor e reinício (`mvn -B package -DskipTests` + `backend` saudável) | Executável atualizado e contêiner `barber-platform-local-backend-1` saudável | Empacotamento com `-DskipTests` após a rodada de testes acima |
| Banco local (`daily_platform_snapshots`) | 19 linhas gravadas automaticamente na inicialização (`2026-11-01` a `2026-11-19`, todas com `2354159`, herdado do fechamento de `2026-10-01`) | Dados demonstrativos locais |
| Navegador integrado (`http://127.0.0.1:5173/platform/overview`) | Verificado nos períodos `3 meses`, `6 meses` e `12 meses`: bolinhas e rótulos mensais alinhados na mesma coordenada `x` no início de cada mês (`62`, `217`, `367`, `522` em `3 meses`), linha contínua até `20/11` (`x=617`) sem lacuna nem espaço vazio à direita; `GET /api/platform/overview` `200 OK` e console sem erros | Verificado na conta local de revisão em largura desktop; comportamento após virada real da meia-noite coberto pelo teste de integração `captureClosedBusinessDayFillsMissedDaysAndCapturesYesterdayLiveRevenue`, sem aguardar 00:00 em tempo real |

## Equipe da plataforma e recuperação de acesso (`add-platform-team-and-account-recovery`)

Data: 21/11/2026, horário de Brasília. Fluxo OpenSpec com Swarm de dois agentes **Gemini 4 Hydrogen (High)** (`backend-dev` e `frontend-dev`) e integração/revisão pelo agente coordenador.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| `mvn -B test` (Java 21.0.10, PostgreSQL 18.6, Flyway `V1`..`V6` em `backend_test`) | 39/40 testes passaram: `PlatformTeamAndRecoveryIntegrationTest` 5/5, `OwnerBillingAndOnboardingIntegrationTest` 9/9, `AsaasHttpClientTest` 2/2, `BrazilianDocumentValidatorTest` 2/2, `PlatformApiIntegrationTest` 21/22 | 1 falha fora do escopo desta mudança em `PlatformApiIntegrationTest.settingsReturnsFallbackAllowsOwnerUpdateBlocksManagerAndValidatesInputs` linha 859 (`$.updatedAt` esperado `-03:00` vs retornado `Z`, da mudança paralela de configurações) |
| Cobertura de `PlatformTeamAndRecoveryIntegrationTest` | Permissões estritas `PLATFORM_OWNER` vs `PLATFORM_MANAGER`/`BARBERSHOP_OWNER` (`403`)/anônimo (`401`), CSRF, e-mail duplicado (`409`), armazenamento apenas de hash SHA-256, ativação via `INVITE`, expiração/reuso com mensagem uniforme, invalidação de tokens anteriores, revogação imediata de sessão (`401`), proteção contra autodesativação e último dono (`409`) e troca da própria senha com rotação de sessão/CSRF | Testes integrados via MockMvc contra PostgreSQL real |
| `npm.cmd run check:frontend` | Passou (`tsc --noEmit` e `eslint . --max-warnings 0`, saída 0) | Não substitui uso real no navegador |
| `npm.cmd run build:frontend` | Passou (`vite build`, saída 0, bundle `dist/` gerado) | Execução local, sem publicação |
| Reconstrução e subida local (`mvn -B clean package -DskipTests` + contêiner `backend` + Vite em `127.0.0.1:5173`) | Executável recompilado, contêiner `barber-platform-local-backend-1` iniciado e interface ativa em `http://127.0.0.1:5173/` | Empacotamento com `-DskipTests` após a rodada de testes acima |
| Validação ponta a ponta no navegador integrado (`http://127.0.0.1:5173`, executada em 26/11/2026) | 11/11 etapas passaram sem erros de JavaScript no console: login de `PLATFORM_OWNER`, acesso a `/platform/team` com marcador `(Você)` sem autodesativação, criação de `Gerente Teste E2E` (`POST /api/platform/team` `201`), exibição única e cópia do link `/set-password?token=...`, status `Convite pendente`, ativação em `/set-password` (`200`), recusa na reutilização do link (`"Link inválido ou expirado."`), login como `PLATFORM_MANAGER` sem item `Equipe e acessos` e acesso direto a `/platform/team` bloqueado na interface (`"Acesso restrito ao dono da plataforma"`), troca da própria senha em `Meu perfil` (`POST /api/session/password` `204`) e novo login com a senha atualizada, desativação pelo dono (`200`, status `Desativada`) e recusa de novo login (`401`) | Conta de teste `gerente.e2e.20261126@example.test` criada no banco local de desenvolvimento (permanece desativada); revogação imediata de sessão já aberta na próxima requisição coberta no teste integrado `disableRevokesActiveSessionImmediatelyEnableRestoresAccessAndProtectsSelfAndLastOwner` |

## Ações administrativas da plataforma e auditoria (`add-platform-management-actions-and-audit`)

Data: 21/11/2026, horário de Brasília. Fluxo OpenSpec com Swarm de dois agentes **Gemini 4 Hydrogen (High)** (`backend-worker` e `frontend-worker`) e integração/revisão pelo agente coordenador.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| `mvn -B test` (Java 21.0.10, PostgreSQL 18.6, Flyway `V1`..`V6` em `backend_test`) | 39/40 testes passaram: `AsaasHttpClientTest` 2/2, `BrazilianDocumentValidatorTest` 2/2, `OwnerBillingAndOnboardingIntegrationTest` 9/9 (incluindo `suspendedBarbershopBlocksOwnerEditsEvenWithActiveSubscription`), `PlatformTeamAndRecoveryIntegrationTest` 5/5, `PlatformApiIntegrationTest` 21/22 (todos os 4 novos testes de gestão/auditoria passaram: `platformManagementPermissionsCsrfAndDenyAllAreEnforced`, `suspendAndReactivateValidateReasonTransitionsAndRecordAudit`, `assistedSubscriptionCancellationSyncsAsaasAndRollsBackOnGatewayFailure`, `auditLogsQuerySupportsOrderingPaginationFiltersAndBarbershopDetailHistory`) | 1 falha fora do escopo desta mudança em `PlatformApiIntegrationTest.settingsReturnsFallbackAllowsOwnerUpdateBlocksManagerAndValidatesInputs` linha 859 (`$.updatedAt` esperado `-03:00` vs retornado `Z`, de outra mudança paralela) |
| Cobertura dos testes de gestão e auditoria | Permissões (`PLATFORM_OWNER`/`PLATFORM_MANAGER` liberados, `BARBERSHOP_OWNER` 403, anônimo 401), CSRF obrigatório, `denyAll()` preservado em rotas não listadas (inclusive estorno e escrita na auditoria), `SELECT ... FOR UPDATE`, motivo 5–500 caracteres (400), transições duplicadas (409), cancelamento assistido via `ControlledAsaasClient` com rollback em falha do Asaas, bloqueio `403 BARBERSHOP_SUSPENDED` no painel do dono e consulta paginada/filtrada de auditoria | Cancelamento no Asaas testado com `ControlledAsaasClient`; sem chamada ao sandbox real externo do Asaas |
| `npm.cmd run check:frontend` | Passou (`tsc --noEmit` e `eslint . --max-warnings 0`, saída 0) | Não substitui uso real no navegador |
| `npm.cmd run build:frontend` | Passou (`vite build`, 71 módulos transformados, saída 0) | Execução local, sem publicação |
| Reconstrução e subida local (`mvn -B -q package -DskipTests` + reinício de `barber-platform-local-backend-1` + Vite em `127.0.0.1:5173`) | Executável atualizado, contêiner `barber-platform-local-backend-1` iniciado em 5,1 s com Flyway validado até `V6` e interface ativa em `http://127.0.0.1:5173/` | Empacotamento com `-DskipTests` após a execução da suíte de testes |
| Validação ponta a ponta no navegador integrado (`http://127.0.0.1:5173/`, em 26/11/2026) | Verificado na conta local `PLATFORM_OWNER`: detalhe da barbearia (`Barbearia Central`), validação de motivo curto (`"abc"` bloqueado na interface), suspensão (`POST .../suspend` `200`, aviso de sucesso, troca de estado para `Suspensa`, botão `Reativar barbearia` e registro em `Histórico recente`), reativação (`POST .../reactivate` `200`, retorno a `Ativa`), consulta paginada em `/platform/audit-logs` com filtro por tipo de ação (`Suspensão de barbearia` → 1 registro; `Todas` → 2 registros), modal de cancelamento com motivo obrigatório em `/platform/subscriptions` e ausência de botões de estorno ou confirmação manual em `/platform/billing`; console sem erros | O envio real do cancelamento em `/platform/subscriptions` não foi submetido sobre dados demonstrativos (coberto por teste de integração com `ControlledAsaasClient`), e o bloqueio visual no painel de `BARBERSHOP_OWNER` não foi logado em sessão separada no navegador (bloqueio no servidor coberto por `suspendedBarbershopBlocksOwnerEditsEvenWithActiveSubscription`) |

## Configurações da plataforma, fechamento mensal e acabamento do painel (`add-platform-settings-monthly-closing-and-polish`)

Data: 21/11/2026, horário de Brasília. Fluxo OpenSpec com Swarm de dois agentes **Gemini 4 Hydrogen (High)** (`backend-worker` e `frontend-worker`) e revisão/integração pelo agente coordenador.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| `mvn -B test` (Java 21.0.10, Maven 3.9.12, PostgreSQL 18.6, Flyway `V1`..`V6` em `backend_test`) | 40/40 testes passaram (`Failures: 0, Errors: 0, Skipped: 0`): `AsaasHttpClientTest` 2/2, `BrazilianDocumentValidatorTest` 2/2, `OwnerBillingAndOnboardingIntegrationTest` 9/9, `PlatformApiIntegrationTest` 22/22 e `PlatformTeamAndRecoveryIntegrationTest` 5/5 | Banco local de teste; integração externa com Asaas simulada por `ControlledAsaasClient` |
| Cobertura de testes adicionada/corrigida | Corrigido `months=3` (HTTP 200) e `months=2` (HTTP 400); cobertos fallback inicial de `platform_settings`, permissões `PLATFORM_OWNER` vs `PLATFORM_MANAGER` (HTTP 403 no `PUT`), validações de entrada (HTTP 400), não-retroatividade de plano em assinaturas antigas, carência dinâmica (`7` e `0` dias) em `BillingService`/`BillingStatusResponse`, e fechamento/recuperação mensal em `monthly_platform_snapshots` (virada de mês, recuperação após servidor desligado sem sobrescrever meses existentes e base vazia sem fabricar histórico) | Testes integrados via MockMvc contra PostgreSQL real |
| `npm.cmd run check:frontend` | Passou (`tsc --noEmit` e `eslint . --max-warnings 0`, saída 0) | Não substitui uso real no navegador |
| `npm.cmd run build:frontend` | Passou (`vite build`, 71 módulos transformados, saída 0) | Execução local, sem publicação |
| Reconstrução e reinício do servidor (`mvn -B -q package -DskipTests` + reinício de `barber-platform-local-backend-1`) | Executável atualizado e contêiner iniciado em 4,1 s com Flyway validado até `V6` no esquema `public`; Vite ativo em `http://127.0.0.1:5173/` | Empacotamento com `-DskipTests` após a suíte de 40/40 testes |
| Validação ponta a ponta no navegador (`http://127.0.0.1:5173/`, em 26/11/2026) | Verificados os três perfis sem erros de console (`0` erros): (1) `PLATFORM_OWNER` viu barra lateral limpa (sem "Central de ajuda" nem mensagens de indisponibilidade), carregou fallback inicial em `/platform/settings` (`Valor_Plano`, `199,00`, `5`), salvou `Plano Mensal Atualizado` / `219,90` / `7` (`PUT /api/platform/settings` HTTP 200) com aviso de sucesso e metadado de autor/data; (2) `PLATFORM_MANAGER` viu barra lateral limpa e `/platform/settings` em modo somente leitura com campos desabilitados e sem botão de salvar; (3) `BARBERSHOP_OWNER` em `/barbershop` manteve o plano antigo contratado (`Plano Antigo Preservado`, `R$ 149,00`) e exibiu a régua dinâmica de 7 dias (`Dia 2 de 7`, 7 blocos e texto `Restam 5 dias de carência` / `7 dias corridos`). Contas temporárias de revisão e registro de teste em `platform_settings` removidos ao final | Dados locais temporários usados na revisão; comportamento com carência `0` coberto pela suíte de integração `OwnerBillingAndOnboardingIntegrationTest` |

## Higienização do repositório, catálogo operacional e página pública da barbearia (`feature/barbershop-catalog-and-public-page`)

Data: 26/11/2026, horário de Brasília. Fluxo Tradicional com Swarm de dois agentes **Gemini 4 Hydrogen (XHigh)** (`backend-worker` e `frontend-worker`), integração pelo coordenador e verificação manual ponta a ponta com subagente `browser`.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| Arquivamento OpenSpec e higiene | 7 mudanças concluídas arquivadas em `openspec/changes/archive/`, 11 especificações consolidadas e validadas (`openspec validate --all`: 11/11), 17 `.gitkeep` obsoletos removidos, `develop` sincronizada com `origin/develop` (`943a862..5f9029f`) e nova branch criada a partir dela | Validação do OpenSpec manteve avisos informativos de `Purpose` padrão em especificações anteriores |
| `mvn -B test` (Java 21, Maven 3.9.12, PostgreSQL 18.6, Flyway `V1`..`V7` em `backend_test`) | 47/47 testes passaram (`Failures: 0, Errors: 0, Skipped: 0`): `AsaasHttpClientTest` 2/2, `BarbershopCatalogAndPublicPageIntegrationTest` 7/7, `BrazilianDocumentValidatorTest` 2/2, `OwnerBillingAndOnboardingIntegrationTest` 9/9, `PlatformApiIntegrationTest` 22/22, `PlatformTeamAndRecoveryIntegrationTest` 5/5 | Banco local de teste; integração Asaas simulada por `ControlledAsaasClient` |
| Cobertura de `BarbershopCatalogAndPublicPageIntegrationTest` | CRUD e validações de serviços, barbeiros (`allServices` e `usesBarbershopHours`) e expediente semanal; isolamento estrito entre duas barbearias (404 em edição/exclusão cruzada e 400 ao tentar vincular serviço de outra barbearia); atualização do perfil público (`description`, `addressLine`, `neighborhood`, `instagramHandle`, `accentColor`); bloqueio de escrita (`403 BARBERSHOP_SUSPENDED` e `403 SUBSCRIPTION_BLOCKED`) e liberação em `grace_period`; endpoint público `GET /api/public/barbershops/{slug}` anônimo (`200`), ocultando inativos e telefone do barbeiro, `404` para slug inexistente e `503 BARBERSHOP_UNAVAILABLE` neutro para barbearia suspensa ou bloqueada | Testes integrados via MockMvc contra PostgreSQL real |
| `npm.cmd run check:frontend` e `npm.cmd run build:frontend` | Passaram (`tsc --noEmit`, `eslint . --max-warnings 0` e `vite build` com 87 módulos, saída 0) | Execução local, sem publicação |
| Reconstrução e subida local (`mvn -B -q package -DskipTests` + reinício de `barber-platform-local-backend-1` + Vite em `127.0.0.1:5173`) | Executável atualizado, Flyway aplicou `V7` no esquema `public` e servidor iniciou em 3,3 s | Empacotamento com `-DskipTests` após a suíte de 47/47 testes |
| Validação ponta a ponta no navegador (`http://127.0.0.1:5173/`, subagente `browser`) | 7/7 etapas passaram sem erros de console: login como dono e menu de 4 seções (`/barbershop`, `/barbershop/services`, `/barbershop/barbers`, `/barbershop/hours`), edição dos dados públicos + cor `Verde esmeralda` com prévia ao vivo, cadastro de serviços ativos e inativo, cadastro de barbeiros com todos os serviços/serviço específico e horário próprio, gravação do expediente com intervalo replicado, acesso direto à página pública `/b/barbearia-e2e-turbo` (mostrando apenas ativos, filtrando serviços por barbeiro, ocultando telefone interno do barbeiro, exibindo status ao vivo e horários com destaque do dia atual, sem rolagem horizontal em 1440x900 e 390x844), `503` neutro em `/b/barbearia-e2e-suspensa` e `404` em `/b/slug-inexistente-e2e`. Massa temporária removida do banco local ao final | Validação realizada em ambiente local; agendamento online ainda pertence à próxima frente (`scheduling`) |
| Conferência visual detalhada no navegador (`1440px`, `768px` e `390px`) | Inspecionadas as 4 telas do painel do dono e a vitrine pública `/b/barbearia-visual-check` (sem rolagem horizontal e com alinhamento confirmado inclusive dos campos de horário em `390px`). A inspeção visual identificou pontos de status invisíveis por nomes de classe com sublinhado incompatíveis com `localsConvention: 'camelCaseOnly'` (`livePill_open/break/closed` em `PublicBarbershopPage` e `dot_success/warning/danger` em `BarbershopDashboardPage`), corrigidos para camelCase (`livePillOpen/Break/Closed` e `dotSuccess/Warning/Danger`) e reconfirmados visualmente após `check:frontend` e `build:frontend` (saída `0`). Massa temporária removida ao final | Inspeção visual manual local; não substitui auditoria completa com leitores de tela |

## Fechamento completo da v1: agendamento online, contas operacionais, mídia, relatórios, notificações e preparo de produção (`feature/scheduling-and-v1-completion`)

Data: 27/11/2026, horário de Brasília. Fluxo Tradicional com 3 subagentes **Gemini 4 Hydrogen (XHigh)** (`backend-scheduling`, `frontend-public-auth` e `frontend-barber-panel`) e 2 subagentes **GPT 6.2 Sol (Medium)** (`backend-staff-media-recovery` e `prod-infra-and-docs`), integrados e verificados pelo agente coordenador.

| Verificação | Resultado | Limite |
| --- | --- | --- |
| `.\mvnw.cmd -B package` (compilação release Java 21, PostgreSQL 18.6, Flyway `V1`..`V8` em `backend_test`) | 59/59 testes passaram (`Failures: 0, Errors: 0, Skipped: 0`) e JAR executável gerado: `AsaasHttpClientTest` 2/2, `BarbershopCatalogAndPublicPageIntegrationTest` 7/7, `BrazilianDocumentValidatorTest` 2/2, `OwnerBillingAndOnboardingIntegrationTest` 9/9, `PlatformApiIntegrationTest` 22/22, `PlatformTeamAndRecoveryIntegrationTest` 5/5, `SchedulingAndNotificationsIntegrationTest` 7/7 e `StaffMediaAndRecoveryIntegrationTest` 5/5 | Banco PostgreSQL local de teste; envio real de SMTP/WhatsApp e integração Asaas real não disparados contra serviços externos |
| Cobertura de concorrência, isolamento e regras (`SchedulingAndNotificationsIntegrationTest` e `StaffMediaAndRecoveryIntegrationTest`) | Disponibilidade (expediente, almoço, expediente próprio, serviços por barbeiro, bloqueios pontuais, antecedência mínima e janela máxima); reserva pública sem login (barbeiro específico e "Qualquer profissional"); lookup por token SHA-256 e código + e-mail; cancelamento dentro/fora do prazo limite (`409 CANCELLATION_WINDOW_CLOSED`); **teste real multi-thread** (5 threads no mesmo horário, 2 threads em horários sobrepostos e 3 threads em "Qualquer profissional" com 2 barbeiros) validando `EXCLUDE USING gist` + `pg_advisory_xact_lock` (`409 TIME_SLOT_UNAVAILABLE`, sem deadlock); encaixe manual, transições, bloqueios, relatórios, lembretes idempotentes (`AppointmentReminderJob`); contas `BARBERSHOP_MANAGER` e `BARBERSHOP_BARBER`, isolamento cruzado entre barbearias e entre barbeiros, revogação imediata de sessão; upload/remoção de logo e avatar por assinatura real de bytes (JPEG/PNG/WEBP <= 2 MB, recusando SVG/HTML/inválidos); recuperação de senha (`/api/auth/forgot-password`) com resposta uniforme | Execução em ambiente local; validação no sandbox real do Asaas e inspeção visual interativa das novas telas no navegador permanecem pendentes |
| `npm.cmd run check:frontend` e `npm.cmd run build:frontend` | Passaram (`tsc --noEmit`, `eslint . --max-warnings 0` e `vite build` com 105 módulos, saída `0`) | Não substitui revisão manual interativa em navegador e leitores de tela |
| Subida local do servidor (`compose.yaml` + `compose.app.yaml`, Java 21.0.10, PostgreSQL 18.6) | Flyway aplicou `V8` no esquema `public` em 85 ms, servidor iniciou em 3,487 s; `GET /api/health` retornou `status=UP, database=UP` e `GET /api/public/platform-info` retornou `200 OK` com plano e carência ativos | Ambiente local; validação das imagens Docker de produção (`compose.prod.yaml`) limitada à conferência de sintaxe |
| `docker compose -f compose.prod.yaml config --quiet`, `npm.cmd run check:references` e `git diff --check` | Passaram com saída `0` | `compose.prod.yaml` validado em sintaxe com variáveis temporárias, sem execução em servidor público |

Correção encontrada pela suíte de concorrência real e aplicada antes do fechamento:
- `SchedulingRepository.java` e `SchedulingService.java`: sob reservas simultâneas parcialmente sobrepostas para o mesmo barbeiro, duas transações podiam cruzar `ShareLock` no índice `GiST` (`appointments_no_overlap_per_barber`) gerando deadlock `40P01`. Foi adicionado bloqueio transacional por barbeiro (`pg_advisory_xact_lock(hashtextextended(...))`) dentro da transação de inserção, preservando a restrição `EXCLUDE USING gist` no PostgreSQL e tratando `PessimisticLockingFailureException` como proteção adicional.

Limitações conhecidas desta etapa:
- Validação real no sandbox/produção do Asaas foi explicitamente adiada pelo usuário.
- Envio real de e-mails (SMTP) e mensagens (WhatsApp webhook) depende de credenciais externas na implantação; localmente as entregas ficam registradas em `notification_deliveries` com status `LOGGED`.
- Ainda não foi realizada inspeção visual manual no navegador das telas novas desta entrega (landing page, fluxo público de reserva/cancelamento, agenda, relatórios e equipe da barbearia).
