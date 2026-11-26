# Proposal

## Why

O gráfico de receita recorrente mensal na Visão geral da plataforma apresenta três problemas visuais e de coleta de dados: exibe espaço vazio à direita após o último registro disponível, deixa lacunas entre o último fechamento mensal (outubro) e o dia atual quando o servidor fica desligado na virada da meia-noite, e posiciona as bolinhas de foco no fim do mês enquanto os rótulos dos meses ficam no meio — fazendo as bolinhas aparecerem entre dois meses no eixo horizontal.

## What Changes

- **Recuperação automática de dias perdidos no servidor (desenvolvimento e produção):** além da tarefa agendada da meia-noite (`00:00` em `America/Sao_Paulo`), o servidor passa a preencher na inicialização e na execução da rotina diária qualquer dia civil fechado sem registro em `daily_platform_snapshots` (tabela de amostras diárias no banco de dados), gravando para cada dia perdido o valor salvo do dia anterior (ou do último fechamento mensal anterior quando a tabela diária ainda estiver vazia, sem criar meses anteriores à primeira referência existente).
- **Alinhamento mensal no início do mês (eixo horizontal e bolinhas de foco):** mover os pontos mensais históricos, os rótulos dos meses (`ago`, `set`, `out`, `nov`) e as bolinhas de foco para o início de cada mês (dia `01` ou primeiro ponto disponível do mês), para que cada bolinha fique alinhada na vertical do respectivo rótulo do mês.
- **Corte de espaço vazio à direita no gráfico:** ajustar a escala horizontal (`startTime` e `endTime`, início e fim do eixo X) para terminar no último ponto com valor registrado, evitando faixa vazia à direita quando não houver dados posteriores.
- **Conexão e preenchimento contínuos sobre dias salvos:** manter a exibição de cada ponto diário disponível dentro da janela retida e verificar o comportamento em testes de servidor, checagens da interface (`typecheck` e `lint`) e no navegador.

## Capabilities

### New Capabilities
- `daily-snapshot-catchup-and-chart-alignment`: preenchimento automático de dias fechados perdidos usando a receita do dia anterior e alinhamento do gráfico de receita recorrente ao início de cada mês sem sobra vazia à direita.

### Modified Capabilities
<!-- Nenhuma capability arquivada em openspec/specs/ existe ainda; os requisitos novos atualizam o comportamento implementado pela mudança anterior add-daily-revenue-chart-history. -->

## Impact

- **Servidor (Java / Spring Boot):** `DailyRevenueSnapshotJob.java`, `PlatformReadRepository.java`, `PlatformReadService.java` (se necessário para expor ou manter coerência com o último registro) e testes de integração em `backend/src/test/java/com/barberplatform/`.
- **Interface (React / TypeScript):** `frontend/src/features/platform/overview/components/RevenueChart.tsx` (cálculo de pontos, eixo X, marcadores de foco e rótulos mensais).
- **Documentação e verificação:** `docs/product-decisions.md` (registro da decisão atualizada de preenchimento de dias perdidos e alinhamento do gráfico) e `docs/verification.md`.
- **Banco de dados:** nenhuma nova migração de esquema é necessária; utiliza as tabelas existentes `daily_platform_snapshots` e `monthly_platform_snapshots`.
