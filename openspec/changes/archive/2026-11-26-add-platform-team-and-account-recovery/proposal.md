# Proposal

## Why

O menu lateral do painel da plataforma já exibe o item "Equipe e acessos" como indisponível, e hoje criar um novo administrador ou gerente exige executar um comando manual no servidor. Também não existe fluxo na aplicação para redefinir a senha de uma conta ou ativar novos gerentes sem expor senhas provisórias em texto simples, nem para desativar um gerente que deixou a equipe.

## What Changes

- Ativar a área "Equipe e acessos" (`/platform/team`) no painel da plataforma, restrita exclusivamente ao perfil `PLATFORM_OWNER` no servidor e na interface.
- Permitir ao `PLATFORM_OWNER`:
  - Listar contas da plataforma (`PLATFORM_OWNER` e `PLATFORM_MANAGER`) com nome, e-mail, papel, estado (ativa/pendente/desativada) e data de criação.
  - Cadastrar novo gerente (`PLATFORM_MANAGER`), gerando um link único e temporário de ativação/definição de senha para copiar e enviar manualmente (sem depender de servidor de envio de e-mail externo nesta etapa).
  - Gerar link temporário de redefinição de senha para contas existentes da plataforma.
  - Desativar e reativar contas de gerentes, impedindo desativar a própria conta ou o último `PLATFORM_OWNER` ativo, e revogando imediatamente o acesso de sessões ativas de contas desativadas.
- Criar rota pública de uso único (`/set-password?token=...`) para que o convidado ou usuário com link de recuperação defina sua senha respeitando as regras de segurança já adotadas (`BCrypt` e limite de 72 bytes UTF-8).
- Permitir que qualquer usuário autenticado da plataforma altere sua própria senha a partir do diálogo "Meu perfil", informando a senha atual.

## Capabilities

### New Capabilities
- `platform-team-management`: gestão de contas administrativas da plataforma pelo `PLATFORM_OWNER` (listagem, criação de gerentes, ativação/desativação e proteção contra perda de acesso do último dono).
- `account-password-links`: emissão de links temporários de uso único (com armazenamento apenas do hash criptográfico do token) para ativação de conta e redefinição de senha, além de troca voluntária da própria senha pelo usuário autenticado.

### Modified Capabilities
<!-- Nenhuma especificação principal em openspec/specs/ sofre alteração de requisito existente. -->

## Impact

- **Banco de dados:** nova migração Flyway criando a tabela `account_action_tokens` (hash SHA-256 do token, finalidade, validade, data de uso e autor da emissão).
- **Servidor (`backend`):**
  - `shared/security/SecurityConfiguration.java`: restringir `/api/platform/team/**` exclusivamente a `PLATFORM_OWNER`; liberar `GET/POST /api/auth/password-links/**` para consumo do token público; liberar troca da própria senha para usuários autenticados; garantir que contas desativadas (`enabled = false`) percam acesso imediatamente mesmo com sessão anterior aberta.
  - `identity/`: serviço e controlador de gestão de equipe da plataforma, emissão/validação/consumo de tokens de senha e troca da própria senha.
- **Interface (`frontend`):**
  - `features/platform/PlatformShell.tsx` e `app/App.tsx`: ativar rota `/platform/team` para `PLATFORM_OWNER` e adicionar rota pública `/set-password`.
  - `features/platform/team/`: nova tela de gestão da equipe, modal de criação de gerente e cópia segura do link único (exibido apenas uma vez).
  - `features/auth/`: nova tela de definição/redefinição de senha por link único e opção de alterar senha no diálogo "Meu perfil".
- **Decisões de produto:** registrar a aprovação destas regras em `docs/product-decisions.md` ao implementar.
