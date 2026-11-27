# account-password-links Specification

## Purpose
TBD - created by archiving change add-platform-team-and-account-recovery. Update Purpose after archive.

## Requirements

### Requirement: Emissão segura de links temporários de ativação e redefinição de senha
O sistema MUST gerar tokens de uso único com alta entropia criptográfica para ativação de novo gerente (`INVITE`) ou redefinição de senha (`PASSWORD_RESET`), armazenar apenas o hash criptográfico (SHA-256) no banco de dados com validade de 24 horas e invalidar automaticamente tokens anteriores ainda não utilizados da mesma conta.

#### Scenario: Gerar link de redefinição de senha para conta existente
- **WHEN** o `PLATFORM_OWNER` solicita um novo link de redefinição de senha para um gerente da plataforma
- **THEN** o servidor invalida links pendentes anteriores daquela conta, persiste apenas o hash do novo token com expiração de 24 horas e retorna o link completo uma única vez para cópia

#### Scenario: Token em texto puro não é reexibido em consultas posteriores
- **WHEN** o `PLATFORM_OWNER` recarrega a lista de contas da equipe após fechar o modal de criação ou redefinição
- **THEN** a resposta da API não contém o token em texto puro de nenhum link emitido anteriormente

### Requirement: Definição e redefinição de senha via link público de uso único
O sistema MUST disponibilizar validação e consumo do link temporário em rota pública (`/set-password?token=...`), ativando a conta convidada ou atualizando a senha da conta existente, marcando o token como utilizado e rejeitando tokens inválidos, expirados ou reutilizados com mensagem uniforme.

#### Scenario: Convidado define senha com link válido
- **WHEN** um gerente convidado abre um link `INVITE` válido e envia uma senha com pelo menos 8 caracteres (e no máximo 72 bytes UTF-8)
- **THEN** o servidor salva o hash `BCrypt` da nova senha, marca a conta como `enabled = true`, registra `used_at` no token e permite o login imediato com o e-mail e a senha escolhidos

#### Scenario: Reutilizar ou usar link expirado
- **WHEN** alguém tenta validar ou consumir um token inexistente, expirado há mais de 24 horas ou já utilizado
- **THEN** o servidor recusa a operação com HTTP 400 ou HTTP 410 e mensagem uniforme indicando link inválido ou expirado, sem alterar nenhuma conta

### Requirement: Troca voluntária da própria senha pelo usuário autenticado
O sistema MUST permitir que qualquer usuário autenticado da plataforma altere sua própria senha a partir do diálogo de perfil, exigindo a confirmação da senha atual válida antes de salvar a nova senha.

#### Scenario: Troca da própria senha com senha atual correta
- **WHEN** um usuário autenticado informa corretamente sua senha atual e uma nova senha válida (8+ caracteres, máximo 72 bytes UTF-8)
- **THEN** o servidor atualiza o hash da senha, rotaciona os identificadores de sessão/CSRF e mantém o usuário autenticado com a nova credencial

#### Scenario: Recusa com senha atual incorreta
- **WHEN** um usuário autenticado tenta alterar a própria senha informando a senha atual incorreta
- **THEN** o servidor recusa com HTTP 400 ou HTTP 403 e mantém a senha anterior inalterada
