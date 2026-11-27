# Design

## Context

Veja `proposal.md` para a motivação. Atualmente:
- `BillingProperties` lê `planName` e `planAmountMinor` exclusivamente de variáveis de ambiente/YAML (`app.billing.*`).
- `BillingService` usa a constante fixa `GRACE_PERIOD_DAYS = 5`, e `BarbershopDashboardPage.tsx` usa a constante fixa `GRACE_TOTAL_DAYS = 5`.
- `DailyRevenueSnapshotJob` grava apenas `daily_platform_snapshots`; nada grava automaticamente em `monthly_platform_snapshots`.
- `PlatformShell.tsx` ainda mantém o item `help` ("Central de ajuda") e a lógica de `unavailableItem`.
- `PlatformApiIntegrationTest.java` linha 318–321 ainda espera `400 Bad Request` para `months=3`, quebrando a suíte desde a entrega do período de 3 meses.

## Goals / Non-Goals

**Goals:**
- Persistir configurações editáveis da plataforma em tabela dedicada (`platform_settings`), preservando as propriedades atuais como fallback inicial.
- Garantir isolamento comercial: alterar nome/valor do plano muda somente novas assinaturas; alterar dias de carência passa a refletir dinamicamente no cálculo de acesso e na régua exibida ao dono da barbearia.
- Automatizar o fechamento mensal em `monthly_platform_snapshots` com recuperação segura após indisponibilidade do servidor, sem inventar histórico anterior à primeira referência real.
- Fechar o painel administrativo removendo itens indisponíveis da navegação e deixando 100% da suíte de testes passando.

**Non-Goals:**
- Suporte a múltiplos planos ou planos anuais (mantido o plano único mensal aprovado).
- Edição de chaves secretas ou credenciais do Asaas pela interface web (credenciais permanecem em variáveis de ambiente do servidor por segurança).
- Módulo de chamados/tickets de suporte (Central de ajuda removida do menu nesta versão).

## Decisions

1. **Tabela `platform_settings` singleton (próxima migração Flyway disponível, prevista `V6`)**
   - *Decisão:* criar tabela `platform_settings` com `id SMALLINT PRIMARY KEY CHECK (id = 1)`, `plan_name VARCHAR(120) NOT NULL`, `plan_amount_minor BIGINT NOT NULL CHECK (plan_amount_minor > 0)`, `grace_period_days INTEGER NOT NULL CHECK (grace_period_days BETWEEN 0 AND 30)`, `updated_at TIMESTAMPTZ NOT NULL`, `updated_by_user_id UUID REFERENCES users (id)`.
   - *Semente e fallback:* a migração não fixa preço comercial em código; na leitura (`PlatformSettingsService`), se ainda não existir linha em `platform_settings`, o servidor usa os valores de `BillingProperties` (com carência padrão `5`). Ao salvar pela primeira vez na tela de Configurações, o registro `id = 1` é criado/atualizado com `INSERT ... ON CONFLICT (id) DO UPDATE`.
   - *Alternativa considerada:* salvar chave-valor genérico (`key`/`value` em texto). Rejeitada por perder tipagem forte e restrições no PostgreSQL.

2. **Propagação segura das configurações para `BillingService` e interface do dono**
   - *Decisão:* `BillingService` consulta `PlatformSettingsService` (ou interface de leitura compartilhada) para obter `planName`, `planAmountMinor` e `gracePeriodDays`.
   - *Regra de não-retroatividade:* novas assinaturas gravam `plan_name` e `amount_minor` no momento do checkout (como já ocorre em `subscriptions`), portanto assinaturas existentes mantêm seu próprio `plan_name` e `amount_minor` inalterados.
   - *Carência na interface do dono:* adicionar `gracePeriodDays` em `BillingStatusResponse` para que `BarbershopDashboardPage.tsx` substitua `GRACE_TOTAL_DAYS = 5` pelo valor real retornado pelo servidor (inclusive tratando `gracePeriodDays == 0`, quando o atraso bloqueia no dia seguinte ao vencimento sem carência).

3. **Fechamento mensal automático (`monthly_platform_snapshots`)**
   - *Decisão:* complementar `DailyRevenueSnapshotJob` (ou criar `MonthlyRevenueSnapshotJob` coordenado com o mesmo `businessClock` em `America/Sao_Paulo`) com:
     - Agendamento no início de cada mês civil (`0 1 0 1 * *`, zona `America/Sao_Paulo`) e recuperação na inicialização (`ApplicationReadyEvent`) + rotina horária de verificação.
     - Para cada mês encerrado `M` sem registro em `monthly_platform_snapshots` (entre o mês seguinte ao último snapshot mensal/primeira referência existente e o mês anterior ao mês atual):
       - Se existir amostra diária do último dia civil de `M` em `daily_platform_snapshots`, usar esse valor de receita; caso contrário, se for o fechamento imediato na virada do mês (`M == currentMonth.minusMonths(1)`), capturar `monthlyRecurringRevenueMinor()` e `activeBarbershops()` atuais; se houver meses intermediários perdidos com servidor desligado, propagar a última receita mensal/diária conhecida sem inventar histórico anterior à primeira referência existente no banco.
     - Inserção idempotente com `ON CONFLICT (period_month) DO NOTHING`.

4. **Permissões de Configurações e remoção de itens indisponíveis**
   - *Decisão:* `GET /api/platform/settings` permitido para `PLATFORM_OWNER` e `PLATFORM_MANAGER`; `PUT /api/platform/settings` permitido exclusivamente para `PLATFORM_OWNER` (`PLATFORM_MANAGER` recebe `403 Forbidden` e vê os campos em modo somente leitura na interface).
   - Remover `help` ("Central de ajuda") e o estado `unavailableItem` de `PlatformShell.tsx` (considerando que "Equipe e acessos" é ativado na Change 2 e "Configurações" nesta Change 3).

5. **Correção do teste desatualizado**
   - *Decisão:* em `PlatformApiIntegrationTest.paginationRejectsInvalidRangesAndDetailReturnsNotFound`, substituir a expectativa incorreta de `months=3` retornando `400` por dois testes explícitos: `months=3` retornando `200 OK` e `months=2` (inválido) retornando `400 Bad Request`.

## Risks / Trade-offs

- **Alterar `grace_period_days` para um valor menor com barbearias em carência** → O efeito é imediato na próxima avaliação de `BillingService.status`, podendo mover barbearias que já ultrapassaram o novo prazo para `BLOCKED`; exibir aviso claro na tela de Configurações antes de salvar.
- **Execução da Change 3 antes da Change 2** → Em `PlatformShell.tsx`, remover `help` imediatamente; manter a ativação de `team` sob responsabilidade da Change 2 (se `team` ainda não estiver implementado quando Change 3 rodar, não quebrar a navegação).
- **Conflito de numeração de migração Flyway entre sessões** → Conferir a última migração existente em `backend/src/main/resources/db/migration/` antes de criar `V*__*.sql`.
