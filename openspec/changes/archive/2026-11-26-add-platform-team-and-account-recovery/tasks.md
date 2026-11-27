# Tasks

## 1. Banco de dados e tokens de uso único

- [x] 1.1 Verificar a última migração Flyway em `backend/src/main/resources/db/migration/` e criar a próxima migração `V*__create_account_action_tokens.sql` com a tabela `account_action_tokens` (`id`, `user_id`, `token_hash` único, `purpose` em `INVITE`/`PASSWORD_RESET`, `expires_at`, `used_at`, `created_by_user_id`, `created_at`) e suporte a invalidação de sessão (`session_version` em `users` ou checagem equivalente); verificar que a migração aplica no PostgreSQL de teste (`mvn -B test`).

## 2. Servidor: equipe da plataforma, revogação de sessão e links de senha

- [x] 2.1 Atualizar `SecurityConfiguration.java` para restringir `/api/platform/team/**` exclusivamente a `PLATFORM_OWNER`, liberar `GET /api/auth/password-links/validate` e `POST /api/auth/password-links/consume` como rotas públicas e liberar `POST /api/session/password` para usuários autenticados; adicionar filtro/verificação que invalida imediatamente a sessão (`401`) caso `users.enabled` passe para `false` ou `session_version` mude; verificar com testes de segurança cobrindo `PLATFORM_OWNER`, `PLATFORM_MANAGER`, `BARBERSHOP_OWNER` e anônimos.
- [x] 2.2 Implementar gestão de equipe em `identity/` (`GET /api/platform/team`, `POST /api/platform/team`, `POST /api/platform/team/{id}/disable`, `POST /api/platform/team/{id}/enable`, `POST /api/platform/team/{id}/reset-link`), impedindo e-mail duplicado (`409`), autodesativação (`409`) e desativação do último `PLATFORM_OWNER` ativo (`409`), retornando o link único apenas na resposta de emissão; registrar no histórico de ações caso `platform_audit_logs` já exista; verificar com testes de integração no PostgreSQL real.
- [x] 2.3 Implementar serviço de tokens (`SecureRandom` + hash SHA-256, validade de 24h, invalidação de tokens pendentes anteriores da mesma conta) e consumo em `/api/auth/password-links/consume` (validando senha com mínimo 8 caracteres e máximo 72 bytes UTF-8, gravando `BCrypt`, ativando conta convidada `enabled = true` e marcando `used_at`); verificar com testes de integração cobrindo convite, redefinição, expiração, reutilização e mensagem uniforme de erro.
- [x] 2.4 Implementar `POST /api/session/password` para troca voluntária da própria senha exigindo senha atual válida e rotacionando sessão/CSRF; verificar com teste de integração cobrindo senha atual correta, incorreta e login subsequente com a nova senha.

## 3. Interface: tela de equipe, link público de senha e troca no perfil

- [x] 3.1 Ativar o item "Equipe e acessos" (`/platform/team`) em `PlatformShell.tsx` e `App.tsx` (exibindo-o apenas para `PLATFORM_OWNER`) e criar a página de equipe (`frontend/src/features/platform/team/`) com listagem, cadastro de gerente, desativação/reativação e modal de exibição única do link temporário com botão de copiar; verificar com `npm.cmd run check:frontend`.
- [x] 3.2 Criar a página pública `/set-password` (`frontend/src/features/auth/`) para validar o token na entrada, definir/redefinir a senha e direcionar ao login com feedback claro; verificar com `npm.cmd run check:frontend`.
- [x] 3.3 Adicionar formulário de "Alterar senha" no diálogo "Meu perfil" em `PlatformShell.tsx` (validando senha atual, nova senha e confirmação); verificar com `npm.cmd run check:frontend` e `npm.cmd run build:frontend`.

## 4. Verificação integrada e documentação

- [x] 4.1 Executar `mvn -B test`, `npm.cmd run check:frontend` e `npm.cmd run build:frontend`, validar no navegador o fluxo completo (criar gerente, copiar link, ativar conta em `/set-password`, entrar como gerente, desativar pelo dono e confirmar perda imediata de acesso, e trocar própria senha) e atualizar `docs/product-decisions.md` e `docs/verification.md`.
