# platform-barbershop-actions Specification

## Purpose
TBD - created by archiving change add-platform-management-actions-and-audit. Update Purpose after archive.

## Requirements

### Requirement: Equipe da plataforma pode suspender e reativar barbearias com motivo obrigatório
O sistema MUST permitir que contas autenticadas com papel `PLATFORM_OWNER` ou `PLATFORM_MANAGER` suspendam uma barbearia ativa (`active` → `suspended`) ou reativem uma barbearia suspensa (`suspended` → `active`), exigindo um motivo textual não vazio (entre 5 e 500 caracteres) e rejeitando transições inválidas ou acessos sem permissão.

#### Scenario: Suspender barbearia ativa com sucesso
- **WHEN** um `PLATFORM_OWNER` ou `PLATFORM_MANAGER` autenticado envia uma solicitação de suspensão para uma barbearia com estado `active` informando um motivo válido
- **THEN** o servidor altera o estado da barbearia para `suspended`, grava o evento no histórico de ações (auditoria) e retorna o estado atualizado

#### Scenario: Reativar barbearia suspensa com sucesso
- **WHEN** um `PLATFORM_OWNER` ou `PLATFORM_MANAGER` autenticado envia uma solicitação de reativação para uma barbearia com estado `suspended` informando um motivo válido
- **THEN** o servidor altera o estado da barbearia para `active`, grava o evento no histórico de ações e retorna o estado atualizado

#### Scenario: Recusar suspensão sem motivo válido ou em transição inválida
- **WHEN** um administrador tenta suspender uma barbearia sem motivo (ou com motivo menor que 5 caracteres) ou tenta suspender uma barbearia que já está em estado `suspended`
- **THEN** o servidor rejeita a operação (HTTP 400 para motivo inválido, HTTP 409 para transição inválida) sem alterar o estado nem gravar auditoria

#### Scenario: Recusar conta de barbearia ou sessão anônima
- **WHEN** um `BARBERSHOP_OWNER` ou cliente não autenticado tenta chamar qualquer rota de suspensão ou reativação da plataforma
- **THEN** o servidor recusa a requisição (HTTP 403 ou HTTP 401) sem alterar dados

### Requirement: Barbearia suspensa bloqueia operações do dono no servidor e exibe aviso no painel
O sistema MUST impedir alterações cadastrais da barbearia pelo `BARBERSHOP_OWNER` enquanto o estado da barbearia for `suspended`, além de exibir um aviso claro de suspensão administrativa no painel da barbearia.

#### Scenario: Dono tenta editar dados da própria barbearia enquanto suspensa
- **WHEN** um `BARBERSHOP_OWNER` cuja barbearia está com estado `suspended` tenta salvar alterações cadastrais
- **THEN** o servidor recusa a operação com HTTP 403 e código de erro indicando suspensão administrativa, mantendo os dados inalterados

#### Scenario: Dono visualiza o painel com a barbearia suspensa
- **WHEN** um `BARBERSHOP_OWNER` acessa o painel da barbearia enquanto o estado cadastral é `suspended`
- **THEN** a interface exibe aviso explícito de que a barbearia foi suspensa pela plataforma e desabilita a edição dos dados até a reativação

### Requirement: Equipe da plataforma pode cancelar assinatura ativa no Asaas com motivo obrigatório
O sistema MUST permitir que `PLATFORM_OWNER` e `PLATFORM_MANAGER` cancelem uma assinatura ativa em nome da barbearia, chamando o provedor Asaas para encerrar a renovação futura, preservando o acesso até o fim do período já pago e registrando o motivo no histórico de ações.

#### Scenario: Cancelamento assistido de assinatura ativa
- **WHEN** um `PLATFORM_OWNER` ou `PLATFORM_MANAGER` cancela uma assinatura com estado `active` informando um motivo válido
- **THEN** o servidor solicita o cancelamento da recorrência no Asaas, marca a assinatura como cancelada ao fim do período pago e grava o evento no histórico de ações

#### Scenario: Falha de comunicação com o Asaas no cancelamento assistido
- **WHEN** o provedor Asaas retorna erro ou indisponibilidade durante o cancelamento iniciado pela equipe da plataforma
- **THEN** o servidor retorna erro controlado sem alterar o estado local da assinatura nem gravar auditoria de cancelamento

#### Scenario: Operações financeiras manuais continuam fora do painel
- **WHEN** um usuário tenta acionar rotas não autorizadas em `/api/platform/**` (como estorno ou confirmação manual de fatura)
- **THEN** o servidor mantém a recusa padrão (`denyAll`) para qualquer operação não liberada explicitamente
