# Design

## Context

Veja `proposal.md` para a motivação. Hoje `users` já possui as colunas `id`, `email`, `display_name`, `password_hash`, `role` (`PLATFORM_OWNER`, `PLATFORM_MANAGER`, `BARBERSHOP_OWNER`) e `enabled`. A autenticação usa sessão HTTP (`JSESSIONID`) com `SecurityContextRepository` e `BCryptPasswordEncoder(12)`, mas uma conta desativada após já ter entrado no sistema continuaria usando o `AccountPrincipal` em memória na sessão até sair ou a sessão expirar, caso não haja checagem de `enabled` nas requisições ou invalidação.

## Goals / Non-Goals

**Goals:**
- Restringir toda a gestão de equipe da plataforma (`/api/platform/team/**`) estritamente a `PLATFORM_OWNER` no servidor.
- Permitir criar gerentes e redefinir senhas por meio de links temporários de uso único sem depender de servidor de envio de e-mail externo.
- Garantir revogação imediata de acesso quando uma conta de gerente é desativada ou tem sua senha redefinida.
- Impedir que o último `PLATFORM_OWNER` ativo fique bloqueado ou se desative por acidente.

**Non-Goals:**
- Envio automático de e-mails por SMTP ou provedor externo (fica para uma etapa futura quando o canal transacional for definido).
- Auto-recuperação anônima de senha por e-mail na tela de login para `BARBERSHOP_OWNER` (sem canal de e-mail verificado, emitir link sem validação do dono seria inseguro).
- Promoção de gerentes a `PLATFORM_OWNER` pela interface (novos donos continuam provisionados deliberadamente, reduzindo superfície de risco).

## Decisions

1. **Tabela `account_action_tokens` com armazenamento apenas de hash SHA-256 (próxima migração Flyway disponível, prevista `V5`)**
   - *Decisão:* gerar token aleatório de 32 bytes (`SecureRandom`) codificado em Base64 URL-safe, retornar o link completo com o token **uma única vez** na resposta da API para o `PLATFORM_OWNER` copiar, e persistir no banco apenas o hash SHA-256 (`token_hash` único), `user_id`, `purpose` (`INVITE` | `PASSWORD_RESET`), `expires_at` (padrão 24 horas), `used_at`, `created_by_user_id` e `created_at`.
   - *Alternativa considerada:* salvar o token em texto puro para poder reexibir depois. Rejeitada porque exporia credenciais de tomada de conta em caso de leitura indevida do banco ou logs. Caso o dono perca o link, basta gerar um novo link (invalidando os anteriores não usados do mesmo usuário).

2. **Estado da conta recém-convidada**
   - *Decisão:* ao criar um gerente em `POST /api/platform/team`, inserir o usuário em `users` com `role = 'PLATFORM_MANAGER'`, `enabled = FALSE` e `password_hash` derivado de segredo aleatório inutilizável, e emitir um token `INVITE` válido por 24 horas. Somente quando o convidado conclui `POST /api/auth/password-links/consume` definindo sua senha (mínimo 8 caracteres, máximo 72 bytes UTF-8) a conta passa para `enabled = TRUE` e o token recebe `used_at = NOW()`.
   - *Benefício:* contas convidadas que nunca foram ativadas não podem autenticar e aparecem claramente como "Convite pendente" na tela de equipe.

3. **Revogação imediata de sessões ao desativar conta ou redefinir senha**
   - *Decisão:* adicionar um filtro leve (ou verificação no carregamento do contexto de segurança / `OncePerRequestFilter` após autenticação) que valida no banco se `users.enabled = TRUE` (ou um campo `session_version` incrementado ao desativar/redefinir senha) para sessões autenticadas. Se a conta estiver desativada ou a versão da sessão divergir, invalidar a `HttpSession`, limpar o `SecurityContext` e responder `401 Unauthorized`.
   - *Alternativa considerada:* esperar a sessão expirar naturalmente. Rejeitada porque um gerente removido continuaria operando o painel até o fim do tempo limite da sessão.

4. **Troca da própria senha no diálogo "Meu perfil"**
   - *Decisão:* expor `POST /api/session/password` para usuários autenticados, exigindo senha atual válida (`PasswordEncoder.matches`), nova senha (8+ caracteres, ≤ 72 bytes UTF-8), atualizando `password_hash` e preservando a sessão atual (rotacionando o identificador de sessão/CSRF).

5. **Integração opcional com auditoria**
   - *Decisão:* se a tabela `platform_audit_logs` (Change 1) já existir quando esta mudança for implementada, registrar também criação de gerente, geração de link de redefinição e ativação/desativação de conta no histórico de ações.

## Risks / Trade-offs

- **Compartilhamento manual do link temporário** → O link é exibido uma única vez em modal com aviso explícito de segurança ("Envie por canal privado; expira em 24 horas e funciona uma única vez") e botão de copiar.
- **Força bruta contra o endpoint público `/api/auth/password-links/**`** → Token de 256 bits de entropia inviabiliza adivinhação; mensagens de erro para token inexistente, expirado ou já usado devem ser uniformes ("Link inválido ou expirado") para não vazar metadados.
- **Conflito de numeração de migração Flyway entre sessões** → Conferir a última migração em `backend/src/main/resources/db/migration/` antes de nomear o novo arquivo `V*__*.sql`.
