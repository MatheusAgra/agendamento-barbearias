# Tasks

## 1. Banco de dados e serviço de configurações da plataforma

- [x] 1.1 Verificar a última migração Flyway em `backend/src/main/resources/db/migration/` e criar a próxima migração `V*__create_platform_settings.sql` com a tabela singleton `platform_settings` (`id = 1`, `plan_name`, `plan_amount_minor > 0`, `grace_period_days` entre 0 e 30, `updated_at`, `updated_by_user_id`); verificar que a migração aplica no PostgreSQL de teste (`mvn -B test`).
- [x] 1.2 Implementar `PlatformSettingsService`, repositório e controlador (`GET /api/platform/settings` para `PLATFORM_OWNER` e `PLATFORM_MANAGER`; `PUT /api/platform/settings` exclusivo para `PLATFORM_OWNER`), usando `BillingProperties` e carência padrão `5` como fallback enquanto não houver registro salvo; atualizar `SecurityConfiguration.java` e verificar com testes de integração permissões, validações e fallback.
- [x] 1.3 Integrar `BillingService` a `PlatformSettingsService` para ler nome/valor do plano (aplicável apenas a novas assinaturas) e `gracePeriodDays` dinamicamente, expondo `gracePeriodDays` em `BillingStatusResponse`; verificar com testes em `OwnerBillingAndOnboardingIntegrationTest` que assinaturas existentes mantêm seu valor antigo e que mudanças na carência (incluindo `0` e `7` dias) alteram corretamente o estado de acesso.

## 2. Fechamento mensal automático e correção da suíte de testes

- [x] 2.1 Implementar o fechamento mensal automático em `monthly_platform_snapshots` (agendado no início de cada mês civil em `America/Sao_Paulo` e com recuperação segura na inicialização/rotina periódica usando a amostra diária do último dia do mês ou última referência salva, sem sobrescrever meses existentes nem inventar histórico em base vazia); verificar com testes de integração no PostgreSQL real cobrindo virada normal de mês, recuperação após servidor desligado e plataforma nova sem histórico.
- [x] 2.2 Corrigir a asserção desatualizada em `PlatformApiIntegrationTest.java` (validando `months=3` como HTTP 200 e um período inválido como `months=2` como HTTP 400); verificar que toda a suíte `mvn -B test` passa com 0 falhas.

## 3. Interface: página de configurações, carência dinâmica e limpeza da navegação

- [x] 3.1 Ativar a rota `/platform/settings` em `PlatformShell.tsx` e `App.tsx`, criar a página `frontend/src/features/platform/settings/` com formulário editável para `PLATFORM_OWNER` (nome do plano, valor mensal em R$, dias de carência com aviso de efeito imediato) e visualização somente leitura para `PLATFORM_MANAGER`; verificar com `npm.cmd run check:frontend`.
- [x] 3.2 Remover o item "Central de ajuda" (`help`) e qualquer mensagem residual de item indisponível de `PlatformShell.tsx` (preservando a navegação existente caso `team` ainda esteja pendente de outra sessão); verificar com `npm.cmd run check:frontend`.
- [x] 3.3 Atualizar `frontend/src/features/barbershop/BarbershopDashboardPage.tsx` e `barbershopApi.ts` para consumir `gracePeriodDays` retornado pelo servidor no lugar da constante fixa `GRACE_TOTAL_DAYS = 5` (incluindo o caso `gracePeriodDays === 0`); verificar com `npm.cmd run check:frontend` e `npm.cmd run build:frontend`.

## 4. Verificação integrada e documentação

- [x] 4.1 Executar `mvn -B test` (confirmando 100% de aprovação), `npm.cmd run check:frontend` e `npm.cmd run build:frontend`, inspecionar no navegador a página de Configurações (como dono e como gerente), a barra lateral limpa e a régua de carência dinâmica, e registrar decisões e verificações reais em `docs/product-decisions.md` e `docs/verification.md`.
