# Design

## Context

Veja `proposal.md` para a motivação. Atualmente `SecurityConfiguration` bloqueia qualquer requisição não-`GET` em `/api/platform/**` com `denyAll()`, `PlatformReadService` oferece apenas consultas, `BarbershopService.updateMine` verifica somente o estado da assinatura (sem checar `barbershops.status`), e `BillingService.cancelSubscription` aceita apenas o `ownerUserId` autenticado.

## Goals / Non-Goals

**Goals:**
- Permitir suspensão/reativação de barbearias e cancelamento de assinaturas por `PLATFORM_OWNER` e `PLATFORM_MANAGER` com validação estrita no servidor e proteção CSRF (proteção contra pedidos forjados).
- Bloquear efetivamente alterações do dono da barbearia no servidor quando `barbershops.status = 'suspended'`, mantendo coerência com futuros agendamentos públicos.
- Registrar todas as ações administrativas em uma tabela imutável `platform_audit_logs` dentro da mesma transação da mudança de estado (ou imediatamente após a confirmação do Asaas no caso de cancelamento de assinatura).
- Expor o histórico de ações de forma paginada e também contextualizada no detalhe da barbearia.

**Non-Goals:**
- Estorno de cobranças, geração manual de faturas ou confirmação manual de pagamento (continuam no painel do Asaas).
- Encerramento definitivo (`closed`) ou exclusão física de barbearias nesta entrega.
- Alteração de planos ou preços (coberto na mudança de configurações da plataforma).

## Decisions

1. **Rotas explícitas em `SecurityConfiguration` mantendo `denyAll()` como fallback**
   - *Decisão:* liberar especificamente `POST /api/platform/barbershops/{id}/suspend`, `POST /api/platform/barbershops/{id}/reactivate`, `POST /api/platform/subscriptions/{id}/cancel` e `GET /api/platform/audit-logs` para `PLATFORM_OWNER` e `PLATFORM_MANAGER`, mantendo `.requestMatchers("/api/platform/**").denyAll()` por último.
   - *Alternativa considerada:* liberar qualquer `POST/PUT` em `/api/platform/**`. Rejeitada para evitar exposição acidental de futuras rotas sem revisão explícita de papel.

2. **Separação entre estado cadastral da barbearia e estado financeiro da assinatura**
   - *Decisão:* suspender/reativar altera exclusivamente `barbershops.status` (`active` ↔ `suspended`), sem cancelar automaticamente a assinatura no Asaas; o cancelamento de assinatura é uma ação separada e explícita.
   - *Motivo:* preserva a regra de `docs/product-decisions.md` de que barbearia, assinatura e cobrança são objetos distintos, permitindo suspender temporariamente por suporte/moderação sem destruir o vínculo financeiro.
   - *Efeito no dono da barbearia:* `BarbershopService.updateMine` passa a rejeitar edições com `403 BARBERSHOP_SUSPENDED` quando `status = 'suspended'`, e `BarbershopDashboardPage` exibe alerta dedicado de suspensão administrativa.

3. **Reuso do cancelamento integrado ao Asaas em `BillingService`**
   - *Decisão:* extrair método interno/de serviço em `BillingService` para cancelar uma assinatura específica por `subscriptionId` (chamando `asaasClient.cancelSubscription` quando houver `asaas_subscription_id` e marcando `cancel_at_period_end = TRUE` e `status = 'cancelled'`), reutilizado tanto pelo dono quanto pelo serviço administrativo da plataforma.
   - *Alternativa considerada:* duplicar a chamada ao Asaas dentro do módulo `platform`. Rejeitada para manter uma única fronteira de cobrança no módulo `billing`.

4. **Tabela imutável `platform_audit_logs` (próxima migração Flyway disponível, prevista `V4`)**
   - *Decisão:* criar tabela `platform_audit_logs` com colunas `id`, `actor_user_id`, `actor_name`, `actor_email`, `actor_role`, `action_type`, `target_type`, `target_id`, `barbershop_id` (opcional), `reason`, `previous_state`, `new_state`, `created_at`.
   - *Motivo:* armazenar snapshot de nome/e-mail/papel do autor garante integridade histórica mesmo que o usuário mude de nome ou seja desativado no futuro. A gravação ocorre na mesma transação da alteração no banco para não perder rastreabilidade.

5. **Interface alinhada ao sistema visual existente (`docs/design-system.md`)**
   - *Decisão:* adicionar ações no diálogo de detalhe da barbearia (`RecordDialog.tsx`) e no detalhe/linha de assinatura, sempre abrindo um diálogo de confirmação com campo de motivo obrigatório (mínimo 5, máximo 500 caracteres). Adicionar aba ou página de "Histórico" (`/platform/audit-logs`) na navegação da plataforma e exibir os eventos recentes da barbearia dentro do detalhe da própria barbearia.

## Risks / Trade-offs

- **Falha de rede com o Asaas no cancelamento assistido** → Executar a chamada ao Asaas antes de efetivar a gravação final da auditoria e do estado local; se o Asaas falhar, retornar erro controlado (`502`/`503`) sem alterar o estado local nem gravar auditoria falsa.
- **Concorrência entre dois administradores atuando na mesma barbearia/assinatura** → Usar bloqueio pessimista (`SELECT ... FOR UPDATE`) no registro alvo durante a transição de estado e rejeitar transições inválidas com `409 Conflict` (ex.: suspender barbearia já suspensa).
- **Conflito de numeração de migração Flyway entre sessões** → Antes de criar o arquivo `V*__*.sql`, verificar a última migração existente em `backend/src/main/resources/db/migration/` e usar o próximo número sequencial.
