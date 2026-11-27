# Design

## Context

Veja [proposal.md](proposal.md) para a motivação e o escopo funcional desta mudança.

O estado atual do projeto (`V1__create_platform_read_model.sql`, `V2__create_daily_platform_snapshots.sql`, `SecurityConfiguration.java`, `SessionController.java` e `PlatformReadRepository.java`) foi construído para o painel somente leitura da plataforma (`PLATFORM_OWNER` e `PLATFORM_MANAGER`). Nele:

- `users` já aceita o papel `BARBERSHOP_OWNER`, mas `SessionController.login` ainda bloqueia esse papel.
- `barbershops` possui `id`, `name`, `city`, `state`, `status` e `created_at`, sem vínculo com `users`, sem `phone` e sem `slug`.
- `subscriptions.barbershop_id` e `invoices.barbershop_id` são `NOT NULL`, com chave estrangeira composta `invoices_subscription_barbershop_fk` apontando para `subscriptions(id, barbershop_id)`.
- `PlatformReadRepository` usa `JOIN barbershops b ON b.id = i.barbershop_id` nas listagens de cobranças e `SELECT COALESCE(SUM(amount_minor), 0) FROM subscriptions WHERE status = 'active'` na receita recorrente mensal.

## Goals / Non-Goals

**Goals:**
- Garantir que nenhuma barbearia seja criada sem pagamento confirmado pelo servidor via aviso autenticado do Asaas.
- Garantir isolamento estrito entre barbearias: toda operação privada resolve o estabelecimento a partir da sessão autenticada no servidor.
- Manter compatibilidade integral com `PlatformReadRepository` e os testes existentes do painel da plataforma.
- Definir contratos explícitos de banco e API (interface entre servidor e navegador) para permitir implementação coordenada por subagentes sob demanda.

**Non-Goals:**
- Coletar dados brutos de cartão de crédito na aplicação (toda entrada de pagamento ocorre na página hospedada do Asaas).
- Implementar múltiplos planos, múltiplos gerentes/barbeiros por barbearia, catálogo, agenda ou página pública nesta entrega.
- Depender de chamadas reais à internet ou ao ambiente externo do Asaas na suíte automatizada de testes.

## Decisions

### 1. Evolução do esquema no PostgreSQL (`V3__add_billing_and_barbershop_onboarding.sql`)

**Decisão:** Estender as tabelas existentes em vez de criar um modelo paralelo de assinaturas, preservando compatibilidade com o painel da plataforma:
- Em `users`: adicionar `document_number VARCHAR(14)` (somente dígitos, CPF de 11 ou CNPJ de 14 dígitos, opcional para contas administrativas já existentes e obrigatório no cadastro de `BARBERSHOP_OWNER`) e `asaas_customer_id VARCHAR(80) UNIQUE`.
- Em `barbershops`: adicionar `owner_user_id UUID UNIQUE REFERENCES users(id)` (garante 1:1 no banco), `phone VARCHAR(32)` e `slug VARCHAR(100)` com índice único em `LOWER(slug)` e restrição de formato kebab-case (`^[a-z0-9]+(?:-[a-z0-9]+)*$`).
- Em `subscriptions`: adicionar `owner_user_id UUID REFERENCES users(id)`, `asaas_subscription_id VARCHAR(80) UNIQUE`, `checkout_url TEXT`, `current_period_end DATE`, `cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE`, e tornar `barbershop_id` anulável enquanto o dono ainda não concluiu o cadastro da barbearia.
- Em `invoices`: adicionar `owner_user_id UUID REFERENCES users(id)`, `asaas_payment_id VARCHAR(80) UNIQUE`, `invoice_url TEXT`, e tornar `barbershop_id` anulável antes do cadastro da barbearia. Ajustar a chave estrangeira composta para continuar impedindo que uma cobrança aponte para barbearia diferente da assinatura assim que `barbershop_id` for preenchido (e exigir consistência via `CHECK` + atualização atômica na criação da barbearia).
- Nova tabela `billing_webhook_events`: `provider_event_id VARCHAR(120) PRIMARY KEY`, `event_type VARCHAR(80) NOT NULL`, `received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`, `payload JSONB NOT NULL` — garante idempotência (processamento único por evento) no banco.

**Alternativa considerada:** Criar tabelas separadas para checkout/assinaturas pré-cadastro e copiar para `subscriptions`/`invoices` depois. Descartada por duplicar estado financeiro, complicar estornos/atrasos antes do onboarding e quebrar a fonte única da receita recorrente mensal.

### 2. Fronteira de integração com o Asaas (`billing`)

**Decisão:** Isolar a comunicação HTTP com o Asaas atrás de uma interface `AsaasClient` (implementação real com `RestClient` do Spring apontando para `ASAAS_BASE_URL` e chave `ASAAS_API_KEY`; implementação falsa controlada apenas no escopo de teste).
- Plano único configurável por propriedades do servidor (`app.billing.plan-name` e `app.billing.plan-amount-minor`, ambos validados na inicialização quando a cobrança estiver ativa; nenhum preço comercial fixado em código).
- Na criação da assinatura no Asaas, enviar `cycle=MONTHLY` e restringir os meios de pagamento aceitos a Pix e cartão de crédito (ou `billingType` configurado conforme escolha do dono entre `PIX` e `CREDIT_CARD` na tela de checkout, usando a `invoiceUrl` hospedada pelo Asaas).
- Nunca confiar em parâmetros de retorno na URL do navegador para ativar assinatura.

**Alternativa considerada:** Embutir SDK de terceiros ou aceitar envio de dados de cartão pelo frontend. Descartada para evitar dependência extra e escopo de segurança PCI (norma de proteção de dados de cartão).

### 3. Segurança de sessão e autenticação de webhooks (`shared/security` e `identity`)

**Decisão:**
- Habilitar `BARBERSHOP_OWNER` em `SessionController.login`, mantendo `POST /api/auth/register` aberto para criação de conta com proteção **CSRF** (proteção contra pedidos forjados por outros sites) via `GET /api/session`.
- Em `SecurityConfiguration`:
  - `POST /api/auth/register`: `permitAll()` (com CSRF ativo).
  - `/api/billing/**` e `/api/barbershop/**`: `hasAuthority("BARBERSHOP_OWNER")`.
  - `/api/platform/**`: continua restrito a `PLATFORM_OWNER` e `PLATFORM_MANAGER` (somente `GET`).
  - `POST /api/webhooks/asaas`: `permitAll()` e excluído de CSRF (`ignoringRequestMatchers`), protegido por validação obrigatória do cabeçalho `asaas-access-token` usando comparação em tempo constante (`MessageDigest.isEqual`) contra `ASAAS_WEBHOOK_TOKEN`. Se o token não estiver configurado no servidor, o endpoint recusa todas as chamadas.

### 4. Derivação determinística de carência (5 dias), bloqueio e cancelamento

**Decisão:** Calcular o estado efetivo de acesso no servidor a partir da data civil atual em `America/Sao_Paulo` (usando `BusinessClock` já existente) combinada com os registros de `subscriptions` e `invoices`:
- **Atraso**: uma fatura `open` com `balance_minor > 0` fica em atraso quando `due_date < today`.
- **Carência**: dias em atraso = `ChronoUnit.DAYS.between(due_date, today)`.
  - De `1` a `5` dias corridos: estado `grace_period` (aviso visível no painel, operação liberada).
  - `>= 6` dias corridos (`today > due_date.plusDays(5)`): estado `blocked` (servidor recusa alterações no painel da barbearia e bloqueará novos agendamentos nos próximos módulos com HTTP `402` ou `403` com código explícito `SUBSCRIPTION_BLOCKED`).
- **Cancelamento**: ao cancelar, o servidor chama o cancelamento da assinatura no Asaas, grava `cancel_at_period_end = true` e mantém acesso até `current_period_end` (inclusive). Quando `today > current_period_end`, o estado passa a `cancelled_expired` e o acesso operacional é bloqueado até nova assinatura ser paga e confirmada.

**Alternativa considerada:** Depender exclusivamente de um job agendado diário para suspender contas. Descartada porque falhas ou atrasos no agendador deixariam contas inadimplentes ativas; a avaliação determinística por data civil garante consistência imediata em toda requisição.

### 5. Contratos de API entre servidor e interface

- `POST /api/auth/register` — cria conta `BARBERSHOP_OWNER` (`name`, `email`, `password`, `documentNumber`). Retorna `201`.
- `GET /api/billing/status` — retorna estado consolidado do dono autenticado (`accessState`, `canCreateBarbershop`, `hasBarbershop`, `planName`, `planAmountMinor`, `subscription`, `overdueDays`, `graceDaysRemaining`, `checkoutUrl`).
- `POST /api/billing/checkout` — inicia assinatura mensal (ou reativação após cancelamento) escolhendo `billingMethod` (`PIX` ou `CREDIT_CARD`). Retorna `{ subscriptionId, checkoutUrl, status }`.
- `POST /api/billing/subscription/cancel` — cancela renovação futura no Asaas mantendo acesso até `current_period_end`.
- `POST /api/webhooks/asaas` — recebe eventos do Asaas (`PAYMENT_CREATED`, `PAYMENT_CONFIRMED`, `PAYMENT_RECEIVED`, `PAYMENT_OVERDUE`, `PAYMENT_DELETED`, `SUBSCRIPTION_DELETED`).
- `POST /api/barbershop` — cria a barbearia do dono autenticado (`name`, `city`, `state`, `phone`, `slug`) somente se `canCreateBarbershop == true` e ainda não possuir barbearia. Vincula `barbershop_id` na assinatura e faturas existentes na mesma transação.
- `GET /api/barbershop` — retorna os dados da barbearia do dono autenticado (`404` se ainda não cadastrada).
- `PUT /api/barbershop` — atualiza dados da própria barbearia (`name`, `city`, `state`, `phone`, `slug`), bloqueado quando `accessState` for `blocked` ou `cancelled_expired`.

### 6. Interface do dono (`frontend`)

**Decisão:** Expandir `App.tsx` para rotear por papel autenticado:
- Visitante anônimo: `/login` e `/register` (cadastro de dono de barbearia).
- `PLATFORM_OWNER` / `PLATFORM_MANAGER`: fluxo atual em `/platform/*` sem alterações de comportamento.
- `BARBERSHOP_OWNER`: consulta `GET /api/billing/status` e direciona automaticamente:
  - Sem pagamento confirmado → `/onboarding/billing` (resumo do plano configurado pelo servidor, escolha entre Pix ou Cartão, botão para pagar no Asaas e botão de atualizar status).
  - Pagamento confirmado sem barbearia → `/onboarding/barbershop` (formulário com nome, cidade, UF, telefone/WhatsApp e endereço curto `/b/<slug>`).
  - Barbearia cadastrada → `/barbershop` (painel inicial da barbearia com edição dos dados cadastrais, banner de aviso em caso de carência de 5 dias, tela/estado de bloqueio após a carência e gestão de cancelamento/reativação da assinatura).

## Risks / Trade-offs

- **Risco:** Faturas ou assinaturas sem `barbershop_id` causarem erro no painel administrativo da plataforma (`PlatformReadRepository`). → **Mitigação:** Manter `JOIN barbershops` nas consultas que exigem nome da barbearia e adicionar teste de regressão garantindo que `PlatformReadRepository` continue funcionando com assinaturas pendentes de onboarding.
- **Risco:** Dono clicar duas vezes em "Assinar" e criar duas assinaturas no Asaas. → **Mitigação:** Reutilizar a assinatura `pending` existente (retornando sua `checkoutUrl`) quando já houver tentativa em aberto para o mesmo dono, com travamento transacional/índice único parcial para assinatura não cancelada por `owner_user_id`.
- **Risco:** Webhook chegar fora de ordem ou repetido (`PAYMENT_CONFIRMED` antes de `PAYMENT_CREATED`, ou entrega duplicada). → **Mitigação:** Persistir `provider_event_id` em `billing_webhook_events` antes das atualizações e fazer `UPSERT` (inserir ou atualizar) idempotente da fatura pelo `asaas_payment_id`.
- **Risco:** Vazamento de dados entre barbearias em endpoints futuros ou atuais. → **Mitigação:** Não aceitar `barbershopId` na URL nem no corpo das rotas privadas do dono; derivar sempre de `owner_user_id = principal.id()` e cobrir com testes de integração usando duas contas `BARBERSHOP_OWNER` distintas.

## Migration Plan

1. Aplicar a migração `V3__add_billing_and_barbershop_onboarding.sql` via Flyway. Todas as novas colunas em tabelas existentes são adicionadas de forma compatível com os registros atuais (`V1`/`V2`).
2. Configurar variáveis de ambiente no servidor (`ASAAS_BASE_URL`, `ASAAS_API_KEY`, `ASAAS_WEBHOOK_TOKEN`, `BILLING_PLAN_NAME`, `BILLING_PLAN_AMOUNT_MINOR`) sem gravar segredos no repositório.
3. Em caso de necessidade de reversão antes de dados em produção, manter o código de `platform` intacto e desabilitar o tráfego para `/api/billing/**`, `/api/barbershop/**` e `/api/webhooks/asaas`.
