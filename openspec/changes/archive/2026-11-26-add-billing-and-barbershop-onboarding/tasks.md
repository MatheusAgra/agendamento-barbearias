# Tasks

## 1. Migração do banco e compatibilidade com a plataforma

- [x] 1.1 Criar `backend/src/main/resources/db/migration/V3__add_billing_and_barbershop_onboarding.sql` adicionando `document_number` e `asaas_customer_id` em `users`, `owner_user_id` (único), `phone` e `slug` (único e normalizado) em `barbershops`, suporte transitório sem `barbershop_id` e campos Asaas/cancelamento em `subscriptions` e `invoices`, e a tabela `billing_webhook_events`; verificar com a aplicação da migração em PostgreSQL real e confirmar que `PlatformApiIntegrationTest` continua passando sem regressões.

## 2. Conta e sessão de donos de barbearia (`identity` e `shared/security`)

- [x] 2.1 Implementar o cadastro público de `BARBERSHOP_OWNER` (`POST /api/auth/register`) validando nome, e-mail normalizado único, senha (12 a 72 bytes UTF-8) e CPF ou CNPJ válido, e habilitar `BARBERSHOP_OWNER` em `SessionController.login`; verificar com teste de integração cobrindo criação, recusa de e-mail duplicado, login com rotação de sessão e bloqueio HTTP 403 em `/api/platform/**`.
- [x] 2.2 Configurar `SecurityConfiguration` para exigir CSRF em `/api/auth/register`, exigir papel `BARBERSHOP_OWNER` em `/api/billing/**` e `/api/barbershop/**`, e liberar `POST /api/webhooks/asaas` sem sessão nem CSRF (delegando a autenticação ao cabeçalho `asaas-access-token`); verificar com testes de autorização anônima, `BARBERSHOP_OWNER` e `PLATFORM_OWNER`/`PLATFORM_MANAGER`.

## 3. Integração Asaas, webhooks e regras de assinatura (`billing`)

- [x] 3.1 Implementar a fronteira `AsaasClient` (`RestClient` HTTP com propriedades `app.billing.*` e `app.asaas.*`, sem preço comercial fixado em código) e um cliente controlado apenas para testes; verificar com teste unitário/integração validando rejeição de configuração inválida e envio correto dos campos de cliente e assinatura mensal (Pix e cartão).
- [x] 3.2 Implementar `GET /api/billing/status`, `POST /api/billing/checkout` (reutilizando tentativa pendente para evitar duplicidade) e `POST /api/billing/subscription/cancel` (mantendo acesso até `current_period_end` e permitindo reativação por nova cobrança); verificar com testes de integração no PostgreSQL cobrindo assinatura pendente, ativa, cancelada dentro do ciclo pago, expirada e reativação.
- [x] 3.3 Implementar `POST /api/webhooks/asaas` com validação em tempo constante do cabeçalho `asaas-access-token`, persistência idempotente em `billing_webhook_events` e atualização de faturas/assinaturas (`PAYMENT_CREATED`, `PAYMENT_CONFIRMED`, `PAYMENT_RECEIVED`, `PAYMENT_OVERDUE`, `PAYMENT_DELETED`, `SUBSCRIPTION_DELETED`); verificar com testes de integração cobrindo token inválido (401), confirmação de pagamento, entrega duplicada idempotente e eventos fora de ordem.
- [x] 3.4 Implementar o cálculo determinístico de inadimplência no fuso `America/Sao_Paulo` (carência de 5 dias corridos com aviso e bloqueio automático a partir do 6º dia de atraso até quitação); verificar com testes usando relógio controlado (`BusinessClock`) no 1º dia, 5º dia, 6º dia e após confirmação do pagamento da fatura vencida.

## 4. Cadastro da barbearia e isolamento entre estabelecimentos (`barbershops`)

- [x] 4.1 Implementar `POST /api/barbershop`, `GET /api/barbershop` e `PUT /api/barbershop` resolvendo sempre a barbearia pelo `principal.id()` no servidor, exigindo assinatura confirmada para criar, aplicando limite 1:1 no banco, validando e normalizando `slug` (sem rotas reservadas) e vinculando `barbershop_id` em `subscriptions` e `invoices` na mesma transação; verificar com testes de integração no PostgreSQL cobrindo recusa antes do pagamento (403), criação pós-pagamento, recusa de segunda barbearia (409), `slug` duplicado (409) ou inválido (400) e bloqueio de edição quando inadimplente após carência.
- [x] 4.2 Adicionar testes dedicados de isolamento entre duas contas `BARBERSHOP_OWNER` distintas (tentativa de ler ou alterar dados da outra barbearia mesmo conhecendo o identificador e tentativa de `PLATFORM_OWNER` acessar `/api/barbershop/**` ou `/api/billing/**`), confirmando que cada dono enxerga e altera apenas a própria barbearia.

## 5. Interface do dono da barbearia (`frontend`)

- [x] 5.1 Implementar a tela de cadastro de conta (`/register`) e ajustar o roteamento em `App.tsx` para direcionar `BARBERSHOP_OWNER` conforme `GET /api/billing/status` (`/onboarding/billing`, `/onboarding/barbershop` ou `/barbershop`) sem alterar o fluxo de `PLATFORM_*`; verificar com `npm.cmd run check:frontend` e `npm.cmd run build:frontend`.
- [x] 5.2 Implementar as telas de assinatura/pagamento (`/onboarding/billing`), cadastro da barbearia pós-pagamento (`/onboarding/barbershop`) e painel inicial da barbearia (`/barbershop` com edição de perfil, banner de carência de 5 dias, estado bloqueado e cancelamento/reativação) seguindo `docs/design-system.md` com CSS Modules; verificar com `npm.cmd run check:frontend`, `npm.cmd run build:frontend` e inspeção visual responsiva (computador e celular).

## 6. Verificação integrada e documentação

- [x] 6.1 Executar a suíte completa do servidor no PostgreSQL real, `npm.cmd run check:frontend`, `npm.cmd run build:frontend` e `npm.cmd run check:references`, e registrar os resultados reais e limitações em `docs/verification.md` e `.env.example` (somente chaves de exemplo, sem segredos).

## Workflow follow-up

- Revisar a entrega com agente dedicado de segurança/isolamento antes de arquivar a mudança OpenSpec.
- Arquivar `add-billing-and-barbershop-onboarding` após todas as verificações em execução passarem.
