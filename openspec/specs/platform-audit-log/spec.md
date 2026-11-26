# platform-audit-log Specification

## Purpose
TBD - created by archiving change add-platform-management-actions-and-audit. Update Purpose after archive.

## Requirements

### Requirement: Histórico imutável de ações administrativas da plataforma
O sistema MUST persistir um registro imutável para cada ação administrativa concluída no painel da plataforma, contendo identificador, autor (identificador, nome, e-mail e papel no momento da ação), tipo de ação, recurso alvo, barbearia associada (quando aplicável), motivo informado, estado anterior, novo estado e data/hora de execução.

#### Scenario: Gravação atômica do registro de auditoria
- **WHEN** uma ação de suspensão, reativação ou cancelamento de assinatura é concluída com sucesso
- **THEN** o registro correspondente é salvo na tabela de histórico de ações na mesma transação da mudança de estado, contendo o motivo exato e os estados anterior e novo

#### Scenario: Imutabilidade do histórico
- **WHEN** qualquer cliente tenta alterar ou excluir registros do histórico de ações pela API
- **THEN** o servidor não expõe operações de edição ou exclusão e recusa qualquer tentativa de escrita sobre o histórico

### Requirement: Consulta paginada e contextualizada do histórico de ações
O sistema MUST permitir que `PLATFORM_OWNER` e `PLATFORM_MANAGER` consultem o histórico de ações de forma paginada (ordenado do mais recente para o mais antigo, com filtro opcional por barbearia e tipo de ação) e visualizem os eventos recentes diretamente no detalhe de cada barbearia.

#### Scenario: Consultar lista geral paginada de histórico
- **WHEN** um `PLATFORM_OWNER` ou `PLATFORM_MANAGER` abre a consulta de histórico de ações com parâmetros válidos de página e tamanho
- **THEN** o servidor retorna os registros ordenados do mais recente ao mais antigo com total real de registros e metadados de paginação

#### Scenario: Visualizar histórico dentro do detalhe de uma barbearia
- **WHEN** um administrador abre o detalhe de uma barbearia que já sofreu suspensão, reativação ou cancelamento assistido
- **THEN** a interface exibe os registros recentes de histórico vinculados àquela barbearia com autor, ação, data/hora e motivo

#### Scenario: Bloquear acesso de contas de barbearia ao histórico da plataforma
- **WHEN** um `BARBERSHOP_OWNER` ou usuário não autenticado solicita a consulta do histórico de ações da plataforma
- **THEN** o servidor recusa a requisição com HTTP 403 ou HTTP 401 sem expor nenhum registro
