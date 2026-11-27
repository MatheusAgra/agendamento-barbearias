# Proposal

## Why

Três pendências impedem declarar o painel de administrador geral concluído:
1. O item "Configurações" aparece indisponível no menu lateral, e alterar nome/valor do plano mensal ou dias de carência exige mexer em arquivo de configuração ou código do servidor.
2. O item "Central de ajuda" também aparece indisponível na barra lateral, deixando um botão sem função no painel finalizado.
3. A tabela `monthly_platform_snapshots` (histórico mensal da receita recorrente) ainda não possui rotina automática de fechamento mensal — apenas a captura diária existe — e o teste `PlatformApiIntegrationTest` ainda contém uma asserção desatualizada esperando HTTP 400 para `months=3`.

## What Changes

- Ativar a página "Configurações" (`/platform/settings`) no painel da plataforma:
  - `PLATFORM_OWNER` pode consultar e editar o nome do plano mensal único, o valor mensal em reais (armazenado em centavos inteiros) e os dias de carência após o vencimento civil.
  - `PLATFORM_MANAGER` pode consultar as configurações em modo somente leitura, sem permissão de edição no servidor.
  - Alterações de nome e valor do plano passam a valer **somente para novas assinaturas**, sem modificar assinaturas já contratadas.
  - A quantidade de dias de carência configurada passa a ser usada dinamicamente pelo cálculo de acesso em `BillingService` (substituindo a constante fixa `GRACE_PERIOD_DAYS = 5`).
- Implementar rotina automática de fechamento mensal (`monthly_platform_snapshots`) na virada de mês no fuso `America/Sao_Paulo`, com recuperação automática na inicialização caso o servidor estivesse fora do ar na virada do mês — preservando a regra de não inventar histórico anterior à primeira referência existente.
- Corrigir a asserção desatualizada em `PlatformApiIntegrationTest` (validando `months=3` como `200 OK` e testando um valor realmente inválido, como `months=2`, como `400 Bad Request`).
- Remover o item "Central de ajuda" (e qualquer estado residual de item indisponível) da barra lateral em `PlatformShell.tsx`, deixando o painel 100% funcional sem itens de espaço reservado.

## Capabilities

### New Capabilities
- `platform-settings`: persistência e edição controlada das configurações comerciais e operacionais da plataforma (nome/valor do plano mensal para novas assinaturas e dias de carência por atraso).
- `platform-monthly-revenue-closing`: fechamento mensal automático e recuperação segura de snapshots mensais em `monthly_platform_snapshots`, acompanhado do acabamento final do painel e da correção da suíte de testes de período.

### Modified Capabilities
<!-- Nenhuma especificação principal em openspec/specs/ sofre alteração de requisito existente. -->

## Impact

- **Banco de dados:** nova migração Flyway criando a tabela `platform_settings` (registro único com validações no banco para valor positivo, nome não vazio e carência entre 0 e 30 dias).
- **Servidor (`backend`):**
  - `shared/security/SecurityConfiguration.java`: permitir `GET /api/platform/settings` para `PLATFORM_OWNER` e `PLATFORM_MANAGER` e `PUT /api/platform/settings` exclusivamente para `PLATFORM_OWNER`.
  - `billing/BillingService.java` e `billing/BillingProperties.java`: ler nome/valor do plano e dias de carência a partir das configurações persistidas, usando `BillingProperties` (e carência padrão 5) como semente/fallback inicial.
  - `platform/DailyRevenueSnapshotJob.java` (ou rotina dedicada `MonthlyRevenueSnapshotJob`): consolidar `monthly_platform_snapshots` no fechamento de cada mês civil encerrado.
  - `test/.../PlatformApiIntegrationTest.java`: atualizar o teste de `months=3` e adicionar testes para fechamento mensal e configurações.
- **Interface (`frontend`):**
  - `features/platform/PlatformShell.tsx` e `app/App.tsx`: ativar `/platform/settings` e remover o item indisponível "Central de ajuda" e a lógica de itens indisponíveis.
  - `features/platform/settings/`: nova página de configurações com edição para `PLATFORM_OWNER` e visualização somente leitura para `PLATFORM_MANAGER`.
  - `features/barbershop/BarbershopDashboardPage.tsx`: usar o total de dias de carência vindo do servidor em vez da constante fixa `GRACE_TOTAL_DAYS = 5` no texto e na régua visual.
- **Decisões de produto:** registrar a aprovação destas regras em `docs/product-decisions.md` ao implementar.
