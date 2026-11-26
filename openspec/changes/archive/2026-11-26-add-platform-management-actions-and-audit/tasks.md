# Tasks

## 1. Banco de dados e modelo de auditoria

- [x] 1.1 Verificar a última migração Flyway em `backend/src/main/resources/db/migration/` e criar a próxima migração `V*__create_platform_audit_logs.sql` com a tabela `platform_audit_logs` (autor, papel, ação, recurso alvo, `barbershop_id`, motivo, estado anterior/novo, `created_at` e índices por data e barbearia); verificar que a migração aplica sem erro no PostgreSQL de teste (`mvn -B test`).

## 2. Servidor: ações administrativas, bloqueio por suspensão e histórico

- [x] 2.1 Atualizar `SecurityConfiguration.java` para liberar explicitamente `POST /api/platform/barbershops/{id}/suspend`, `POST /api/platform/barbershops/{id}/reactivate`, `POST /api/platform/subscriptions/{id}/cancel` e `GET /api/platform/audit-logs` para `PLATFORM_OWNER` e `PLATFORM_MANAGER`, mantendo `denyAll()` para rotas não listadas; verificar com testes de integração que `BARBERSHOP_OWNER` e anônimos recebem HTTP 403/401 e que rotas não autorizadas continuam bloqueadas.
- [x] 2.2 Implementar suspensão e reativação de barbearias (`PlatformManagementService`, repositório e controlador) com `SELECT ... FOR UPDATE`, validação de motivo obrigatório (5 a 500 caracteres), rejeição de transições inválidas (`409`) e gravação atômica em `platform_audit_logs`; verificar com testes de integração contra PostgreSQL real cobrindo sucesso, motivo inválido, transição duplicada e auditoria gerada.
- [x] 2.3 Extrair e reutilizar o cancelamento integrado ao Asaas em `BillingService` para permitir `POST /api/platform/subscriptions/{id}/cancel` com motivo obrigatório e gravação de auditoria somente após confirmação do Asaas; verificar com testes usando `ControlledAsaasClient` cobrindo sucesso (mantendo acesso até o fim do período pago) e falha do Asaas (sem alterar estado local nem gravar auditoria).
- [x] 2.4 Atualizar `BarbershopService.updateMine` para recusar edições com HTTP 403 (`BARBERSHOP_SUSPENDED`) quando `barbershops.status = 'suspended'`; verificar com teste de integração de isolamento e bloqueio em `OwnerBillingAndOnboardingIntegrationTest`.
- [x] 2.5 Implementar consulta paginada de `GET /api/platform/audit-logs` (com filtros opcionais por `barbershopId` e `actionType`) e incluir eventos recentes no retorno de `GET /api/platform/barbershops/{id}`; verificar com testes de integração ordenação, paginação e recusa para `BARBERSHOP_OWNER`.

## 3. Interface: ações operacionais, histórico e aviso de suspensão

- [x] 3.1 Adicionar botões de suspender/reativar barbearia e cancelar assinatura em `frontend/src/features/platform/records/RecordDialog.tsx` (e fluxos relacionados), com diálogo de confirmação, campo de motivo obrigatório e atualização imediata da tela; verificar com `npm.cmd run check:frontend` e `npm.cmd run build:frontend`.
- [x] 3.2 Exibir o histórico de ações recentes no detalhe da barbearia e adicionar a página paginada de histórico (`/platform/audit-logs`) em `PlatformShell.tsx` e `App.tsx`, seguindo `docs/design-system.md`; verificar navegação, filtros e ausência de avisos em `npm.cmd run check:frontend`.
- [x] 3.3 Exibir aviso explícito de suspensão administrativa em `frontend/src/features/barbershop/BarbershopDashboardPage.tsx` e desabilitar o formulário de edição quando `profile.status === 'suspended'`; verificar com `npm.cmd run check:frontend` e `npm.cmd run build:frontend`.

## 4. Verificação integrada e documentação

- [x] 4.1 Executar a suíte completa do servidor (`mvn -B test`), checagens da interface (`npm.cmd run check:frontend` e `npm.cmd run build:frontend`), conferir fluxos reais no navegador (suspender, validar bloqueio no painel do dono, reativar, cancelar assinatura e consultar auditoria) e registrar decisões e resultados reais em `docs/product-decisions.md` e `docs/verification.md`.
