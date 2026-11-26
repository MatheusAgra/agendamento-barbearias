# platform-team-management Specification

## Purpose
TBD - created by archiving change add-platform-team-and-account-recovery. Update Purpose after archive.

## Requirements

### Requirement: Gestão da equipe da plataforma restrita ao dono da plataforma
O sistema MUST restringir todas as operações da área "Equipe e acessos" (`/api/platform/team/**`) exclusivamente ao papel `PLATFORM_OWNER`, recusando no servidor qualquer tentativa de leitura ou escrita por `PLATFORM_MANAGER`, `BARBERSHOP_OWNER` ou usuários anônimos.

#### Scenario: Dono lista contas da plataforma
- **WHEN** um `PLATFORM_OWNER` autenticado acessa a tela "Equipe e acessos"
- **THEN** o servidor retorna todas as contas administrativas (`PLATFORM_OWNER` e `PLATFORM_MANAGER`) com nome, e-mail, papel, estado (ativa, convite pendente ou desativada) e data de criação

#### Scenario: Gerente tenta acessar rotas de equipe da plataforma
- **WHEN** um `PLATFORM_MANAGER` autenticado tenta consultar ou alterar `/api/platform/team/**`
- **THEN** o servidor recusa a requisição com HTTP 403 e a interface não exibe ações administrativas de equipe para esse papel

### Requirement: Criação de novo gerente com convite por link único
O sistema MUST permitir que o `PLATFORM_OWNER` cadastre um novo `PLATFORM_MANAGER` informando nome e e-mail único, criando a conta em estado desativado (`enabled = false`) até a ativação pelo convidado e retornando um link temporário de uso único para definição da senha.

#### Scenario: Criar gerente com e-mail inédito
- **WHEN** um `PLATFORM_OWNER` cria um gerente com nome válido e e-mail ainda não cadastrado
- **THEN** o servidor cria o usuário com papel `PLATFORM_MANAGER` e `enabled = false`, gera um link temporário de ativação válido por 24 horas e retorna esse link uma única vez na resposta

#### Scenario: Recusar criação com e-mail duplicado
- **WHEN** um `PLATFORM_OWNER` tenta criar um gerente usando um e-mail já existente (independentemente de maiúsculas/minúsculas)
- **THEN** o servidor recusa a operação com HTTP 409 sem criar duplicata nem alterar a conta existente

### Requirement: Ativação, desativação e revogação imediata de sessão de gerentes
O sistema MUST permitir que o `PLATFORM_OWNER` desative ou reative contas de `PLATFORM_MANAGER`, impedindo a desativação da própria conta ou do último `PLATFORM_OWNER` ativo, e revogando imediatamente o acesso de qualquer sessão aberta de uma conta desativada.

#### Scenario: Desativar gerente com sessão aberta
- **WHEN** o `PLATFORM_OWNER` desativa a conta de um `PLATFORM_MANAGER` que já estava autenticado no painel
- **THEN** a próxima requisição autenticada desse gerente é recusada imediatamente com HTTP 401 e sua sessão é invalidada no servidor

#### Scenario: Impedir autodesativação ou remoção do último dono
- **WHEN** um `PLATFORM_OWNER` tenta desativar a própria conta ou a última conta `PLATFORM_OWNER` ativa
- **THEN** o servidor recusa a operação com HTTP 409 mantendo a conta ativa
