# platform-settings Specification

## Purpose
TBD - created by archiving change add-platform-settings-monthly-closing-and-polish. Update Purpose after archive.

## Requirements

### Requirement: Consulta e edição controlada das configurações da plataforma
O sistema MUST disponibilizar a consulta das configurações comerciais e operacionais da plataforma (nome do plano mensal, valor mensal em centavos e dias de carência por atraso) para `PLATFORM_OWNER` e `PLATFORM_MANAGER`, restringindo a edição exclusivamente ao `PLATFORM_OWNER`.

#### Scenario: Dono atualiza configurações válidas
- **WHEN** um `PLATFORM_OWNER` envia nome de plano válido (1 a 120 caracteres), valor mensal positivo em centavos e dias de carência entre 0 e 30
- **THEN** o servidor persiste as configurações em `platform_settings` com data/hora e autor da alteração e retorna os valores atualizados

#### Scenario: Gerente consulta em modo somente leitura e tem escrita bloqueada
- **WHEN** um `PLATFORM_MANAGER` acessa a página de configurações ou envia uma requisição de atualização
- **THEN** a consulta retorna HTTP 200 exibindo os valores em modo somente leitura, enquanto qualquer requisição `PUT` é recusada pelo servidor com HTTP 403

#### Scenario: Fallback inicial antes da primeira edição
- **WHEN** a tabela `platform_settings` ainda não possui registro gravado
- **THEN** o servidor utiliza o nome e valor configurados nas propriedades de cobrança do servidor e 5 dias como padrão de carência, sem exigir preço comercial fixado em código

### Requirement: Alteração de plano vale apenas para novas assinaturas e carência aplica-se dinamicamente
O sistema MUST aplicar alterações de nome e valor do plano mensal somente às novas assinaturas criadas a partir da atualização, sem modificar assinaturas já existentes, enquanto a quantidade de dias de carência configurada passa a governar o cálculo de acesso e a exibição de carência para as barbearias.

#### Scenario: Nova assinatura usa o plano atualizado sem alterar assinaturas antigas
- **WHEN** o `PLATFORM_OWNER` altera o valor mensal do plano e uma nova barbearia inicia uma assinatura
- **THEN** a nova assinatura é criada com o novo nome e valor, enquanto assinaturas criadas anteriormente preservam seu nome e valor originais

#### Scenario: Alteração dos dias de carência reflete no cálculo de bloqueio e na interface do dono
- **WHEN** o `PLATFORM_OWNER` altera os dias de carência (por exemplo, de 5 para 7 dias ou para 0 dias)
- **THEN** o cálculo de estado de acesso da assinatura e a régua/mensagem de carência no painel do dono da barbearia passam a refletir o novo total de dias retornado pelo servidor
