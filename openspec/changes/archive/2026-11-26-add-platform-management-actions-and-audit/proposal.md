# Proposal

## Why

O painel de administrador geral hoje é 100% somente leitura: donos e gerentes da plataforma conseguem consultar barbearias, assinaturas e cobranças, mas não conseguem suspender uma barbearia por violação ou suporte, reativá-la após regularização nem cancelar uma assinatura em nome do estabelecimento. Além disso, sem um histórico imutável de ações administrativas (auditoria), não há rastreabilidade de quem executou alterações sensíveis nem do motivo.

## What Changes

- Liberar ações operacionais de escrita no painel da plataforma para `PLATFORM_OWNER` e `PLATFORM_MANAGER`, exigindo motivo obrigatório e confirmação explícita:
  - Suspender barbearia ativa (`status` passa de `active` para `suspended`).
  - Reativar barbearia suspensa (`status` passa de `suspended` para `active`).
  - Cancelar assinatura ativa no Asaas (cancelando a renovação futura e mantendo o acesso até o fim do período já pago, seguindo a regra comercial já aprovada).
- Garantir efeito operacional real da suspensão: enquanto `barbershops.status` for `suspended`, o servidor bloqueia alterações cadastrais do dono da barbearia e o painel da barbearia exibe aviso claro de suspensão administrativa.
- Criar histórico de ações administrativas (auditoria) persistido no banco de dados PostgreSQL, registrando autor, papel, tipo de ação, recurso alvo, barbearia associada, motivo, estado anterior/novo e data/hora em `America/Sao_Paulo`, com consulta na interface (no detalhe da barbearia e em lista paginada de histórico).
- Manter estornos financeiros, reemissão e confirmação manual de cobranças fora desta mudança (operações financeiras manuais continuam no painel do próprio Asaas).

## Capabilities

### New Capabilities
- `platform-barbershop-actions`: suspensão e reativação de barbearias pela equipe da plataforma com efeito imediato no servidor, além de cancelamento assistido de assinatura ativa integrado ao Asaas.
- `platform-audit-log`: registro persistente e consulta paginada do histórico de ações administrativas executadas no painel da plataforma.

### Modified Capabilities
<!-- Nenhuma especificação principal em openspec/specs/ sofre alteração de requisito existente. -->

## Impact

- **Banco de dados:** nova migração Flyway (controle versionado do banco) criando a tabela `platform_audit_logs` com índices por data e por barbearia.
- **Servidor (`backend`):**
  - `shared/security/SecurityConfiguration.java`: liberar apenas os endpoints de ação operacional para `PLATFORM_OWNER` e `PLATFORM_MANAGER`, mantendo `denyAll()` como padrão para qualquer outra rota de `/api/platform/**`.
  - `platform/`: novos serviços, repositório e controlador de ações administrativas e leitura de auditoria.
  - `billing/BillingService.java`: reutilizar o cancelamento integrado ao Asaas para cancelamento iniciado pelo suporte da plataforma.
  - `barbershops/BarbershopService.java`: impedir edição da barbearia pelo dono quando `status` for `suspended`.
- **Interface (`frontend`):**
  - `features/platform/records/RecordDialog.tsx` e `features/platform/overview/`: botões de ação com modal de confirmação e campo de motivo obrigatório, mais exibição do histórico de ações da barbearia.
  - `features/platform/`: seção ou rota dedicada para consultar o histórico geral de ações administrativas.
  - `features/barbershop/BarbershopDashboardPage.tsx`: aviso visual claro quando a barbearia estiver suspensa pela plataforma.
- **Decisões de produto:** registrar a aprovação destas regras em `docs/product-decisions.md` ao implementar.
