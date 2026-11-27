# Proposal

## Why

Hoje a plataforma possui apenas o painel administrativo somente leitura (`identity` e `platform`). Ainda não existe caminho para um dono de barbearia criar sua conta, contratar a assinatura mensal com verificação real de pagamento no servidor e cadastrar o próprio estabelecimento com isolamento de dados.

Esta mudança implementa o núcleo comercial e cadastral necessário para destravar os próximos módulos (`catalog`, `scheduling` e página pública), usando as decisões de produto aprovadas em `docs/product-decisions.md` em 19/11/2026.

## What Changes

- **Cadastro e entrada de donos de barbearia (`identity`)**: permitir criação de conta `BARBERSHOP_OWNER` (nome, e-mail, senha e CPF ou CNPJ) e habilitar o login dessa conta na sessão existente, mantendo bloqueio total a `/api/platform/**`.
- **Assinatura mensal via Asaas (`billing`)**: criar cliente e assinatura mensal no Asaas (plano único com nome e valor configuráveis no servidor), redirecionando o dono para a tela de pagamento hospedada do Asaas com suporte a Pix e cartão de crédito.
- **Confirmação de pagamento por webhook (`billing`)**: receber avisos automáticos do Asaas em endpoint dedicado, validar o token de autenticação do webhook no servidor, garantir idempotência (não processar o mesmo evento duas vezes) e atualizar assinatura e faturas no PostgreSQL.
- **Regras de atraso, cancelamento e reativação (`billing`)**: aplicar carência de 5 dias corridos após o vencimento civil (fuso `America/Sao_Paulo`) com aviso no painel e bloqueio automático após o prazo; no cancelamento, manter acesso até o fim do período já pago e permitir reativação mediante nova cobrança no Asaas.
- **Cadastro da barbearia pós-pagamento (`barbershops`)**: liberar a criação de 1 barbearia por conta `BARBERSHOP_OWNER` exclusivamente quando houver pagamento confirmado no servidor, salvando nome, cidade, estado (UF), telefone/WhatsApp e endereço público curto (`slug` único), vinculando assinatura e faturas à barbearia na mesma transação.
- **Interface do dono (`frontend`)**: adicionar telas de cadastro de conta, acompanhamento/pagamento da assinatura, formulário de cadastro da barbearia pós-pagamento e painel inicial da barbearia (incluindo avisos de carência, estado bloqueado e cancelamento/reativação), seguindo o sistema visual em `docs/design-system.md`.

### Decisões aprovadas vs. limites fora do escopo

- **Aprovadas**: provedor Asaas com tela hospedada; Pix e cartão de crédito; fluxo conta → pagamento → cadastro da barbearia; plano único mensal com nome e valor configuráveis no servidor; carência de 5 dias corridos seguida de bloqueio; cancelamento até o fim do período pago com reativação por nova cobrança; 1 conta de dono para 1 barbearia; campos iniciais nome, cidade, UF, telefone/WhatsApp e `slug`.
- **Fora do escopo desta mudança**: múltiplos planos, cadastro de barbeiros/gerentes adicionais, catálogo de serviços (`catalog`), agenda/reservas (`scheduling`), página pública de divulgação (`public`), recuperação de senha por e-mail e ações de escrita no painel da plataforma.

## Capabilities

### New Capabilities

- `owner-subscription-billing`: criação de conta do dono, contratação de assinatura mensal única via Asaas (Pix e cartão), confirmação de pagamento por webhook autenticado e idempotente, carência de 5 dias corridos com bloqueio automático após inadimplência, cancelamento ao fim do ciclo pago e reativação.
- `barbershop-onboarding`: liberação do cadastro da barbearia condicionada à confirmação real de pagamento no servidor, vínculo 1:1 entre conta de dono e barbearia, unicidade de `slug` e isolamento estrito dos dados privados da barbearia.

### Modified Capabilities

<!-- Nenhuma capacidade em openspec/specs/ existe ainda para ser modificada. -->

## Impact

- **Banco de dados (PostgreSQL / Flyway)**: nova migração (`V3__...`) adicionando dados de pagador/Asaas, tabela de idempotência de webhooks, vínculo `owner_user_id` e campos `phone`/`slug` em `barbershops`, e suporte transitório a `subscriptions`/`invoices` antes da criação da barbearia.
- **Servidor (Java / Spring Boot)**: novos pacotes de código em `billing` e `barbershops`, ajustes em `identity` (`SessionController` e registro de conta) e `shared/security` (`SecurityConfiguration` para `/api/auth/register`, `/api/billing/**`, `/api/barbershop/**` e `/api/webhooks/asaas`).
- **Interface (React / TypeScript / CSS Modules)**: novas rotas e telas em `frontend/src/features/auth` e `frontend/src/features/barbershop`, com redirecionamento por papel e estado da assinatura em `App.tsx`.
- **Verificação**: testes de integração com PostgreSQL real cobrindo fluxo completo com cliente Asaas simulado em teste, autenticação e idempotência de webhooks, recusa de cadastro sem pagamento, regras de carência/bloqueio/cancelamento e isolamento entre duas barbearias.
