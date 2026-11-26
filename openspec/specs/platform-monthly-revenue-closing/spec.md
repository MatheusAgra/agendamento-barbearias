# platform-monthly-revenue-closing Specification

## Purpose
TBD - created by archiving change add-platform-settings-monthly-closing-and-polish. Update Purpose after archive.

## Requirements

### Requirement: Fechamento mensal automático e recuperação segura da receita recorrente
O sistema MUST gravar automaticamente o fechamento mensal em `monthly_platform_snapshots` para cada mês civil encerrado no fuso `America/Sao_Paulo`, recuperando meses fechados perdidos na inicialização sem sobrescrever registros existentes e sem fabricar histórico anterior à primeira referência real do banco.

#### Scenario: Fechamento mensal normal na virada do mês
- **WHEN** a rotina mensal executa no início de um novo mês civil em `America/Sao_Paulo`
- **THEN** o servidor grava em `monthly_platform_snapshots` o registro do mês civil que acabou de encerrar com a receita recorrente mensal e a contagem de barbearias ativas, de forma idempotente

#### Scenario: Recuperação após servidor desligado na virada do mês
- **WHEN** o servidor inicia após ficar fora do ar durante a virada do mês e já existe referência anterior (snapshot mensal ou diário)
- **THEN** o servidor preenche o fechamento do mês encerrado ausente usando a amostra diária do último dia do mês (quando disponível) ou a última referência salva, sem sobrescrever meses já gravados

#### Scenario: Plataforma nova sem nenhuma referência histórica
- **WHEN** o servidor inicia em uma base sem snapshots mensais nem diários anteriores
- **THEN** o servidor não fabrica registros mensais passados artificiais

### Requirement: Acabamento final da navegação administrativa e validação de períodos na suíte de testes
O sistema MUST remover itens indisponíveis residuais da barra lateral do painel da plataforma (incluindo "Central de ajuda") e validar na suíte de testes automatizados que o período de 3 meses é aceito enquanto períodos fora de `{3, 6, 12}` são recusados.

#### Scenario: Barra lateral sem itens de espaço reservado
- **WHEN** um `PLATFORM_OWNER` ou `PLATFORM_MANAGER` abre o painel da plataforma
- **THEN** o menu lateral exibe apenas páginas implementadas e funcionais, sem o item "Central de ajuda" nem mensagens de funcionalidade indisponível

#### Scenario: Verificação automatizada de períodos válidos e inválidos da visão geral
- **WHEN** a suíte de testes do servidor executa contra `GET /api/platform/overview`
- **THEN** a requisição com `months=3` é verificada como HTTP 200 e uma requisição com período inválido (como `months=2`) é verificada como HTTP 400
