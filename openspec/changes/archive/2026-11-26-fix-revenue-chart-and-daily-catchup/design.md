# Design

## Context

Ver motivação e problemas observados em `proposal.md`.

Atualmente:
- `DailyRevenueSnapshotJob` executa apenas com `@Scheduled(cron = "0 0 0 * * *")`, sem recuperar dias fechados perdidos quando o servidor esteve desligado à meia-noite.
- `RevenueChart.tsx` posiciona pontos mensais em `lastOfMonth`, marcadores de foco em `finalIndexByMonth`, rótulos de mês no dia `15` e o limite direito (`endTime`) sempre em `businessDate`, gerando desalinhamento dos pontos de foco e espaço vazio quando há dias sem valor à direita.

## Goals / Non-Goals

**Goals:**
- Garantir recuperação idempotente de dias fechados perdidos na inicialização da aplicação e antes da captura da meia-noite, tanto em desenvolvimento quanto em produção, herdando a receita do dia anterior salvo.
- Alinhar rótulos mensais, pontos mensais e bolinhas de foco no início de cada mês (`YYYY-MM-01`, ou primeiro dia disponível do mês).
- Encerrar o eixo horizontal no último ponto com valor registrado para eliminar espaço vazio à direita.

**Non-Goals:**
- Alterar o esquema do banco de dados (`V1`/`V2`/`V3` permanecem intactas).
- Reconstituir valores anteriores à primeira referência histórica existente no banco (caso de banco totalmente vazio sem snapshots mensais nem diários).
- Alterar regras de assinatura, cobrança ou faturamento.

## Decisions

1. **Recuperação de dias perdidos no servidor (`DailyRevenueSnapshotJob` + `PlatformReadRepository`):**
   - Extrair método transacional de recuperação (`backfillMissedClosedDays`) acionado no evento `ApplicationReadyEvent` (inicialização do servidor, exceto quando executando em modo utilitário sem servidor web como `--app.provision-platform-user=true` — já que `ApplicationReadyEvent` também pode ser protegido verificando ou mantendo idempotência segura) e no início de `captureClosedBusinessDay()`.
   - Lógica de origem da receita do dia anterior:
     1. Buscar o registro mais recente em `daily_platform_snapshots` (data e valor).
     2. Se existir, preencher de `max(lastDailyDate + 1 dia, firstRetainedDate)` até o limite superior (`yesterday` na recuperação ou `yesterday - 1 dia` no fechamento da meia-noite) com esse último valor diário salvo.
     3. Se `daily_platform_snapshots` estiver vazio, buscar o último fechamento em `monthly_platform_snapshots` anterior ao mês atual; se existir, preencher de `max(latestMonthlyMonth.plusMonths(1).atDay(1), firstRetainedDate)` até o limite superior com esse valor mensal.
     4. Se ambas as tabelas estiverem vazias, não inventar dados históricos.
   - Em `captureClosedBusinessDay()` (00:00), após recuperar eventuais dias anteriores perdidos, gravar `yesterday` com `repository.monthlyRecurringRevenueMinor()` e remover registros anteriores a `firstRetainedDate`.
   - Alternativa descartada: calcular histórico retroativo a partir de `subscriptions.created_at`. Motivo: `subscriptions` não guarda histórico de mudanças de status/valor por data.

2. **Alinhamento no início do mês e limite direito (`RevenueChart.tsx`):**
   - `buildChartPoints`: para meses representados em granularidade mensal (`granularity: 'monthly'`), usar `monthStart` (`YYYY-MM-01`) como `date`, coerente com `period_month` do banco.
   - `monthMarkerIndices`: usar `firstIndexByMonth` (primeiro ponto com valor não nulo de cada mês) em vez de `finalIndexByMonth`.
   - `monthLabels`: posicionar cada rótulo em `monthStart` (`YYYY-MM-01`), garantindo que cada bolinha de foco fique exatamente acima do rótulo do respectivo mês. Ajustar ancoragem/margem direita (`PLOT.right` / `textAnchor`) para evitar corte quando o último ponto estiver próximo ao início do mês.
   - Eixo X sem espaço vazio à direita: encontrar o último índice com `amountMinor !== null`, aparar pontos nulos posteriores (se houver) e definir `endTime` pela data desse último ponto válido (e `startTime` pela data do primeiro ponto do período).

## Risks / Trade-offs

- [Ao preencher `01/11`–`19/11` com o fechamento de outubro (R$ 23.541,59) e mostrar `20/11` com R$ 25.472,00, a linha terá um degrau no último dia] → Comportamento fiel ao solicitado pelo usuário ("salvar a receita do dia anterior") e ao estado real conhecido em `20/11`.
- [Teste de integração `PlatformApiIntegrationTest.paginationRejectsInvalidRangesAndDetailReturnsNotFound` espera `400` para `months=3` enquanto `PlatformReadService` já aceita `3`] → Verificar a execução de `.\mvnw.cmd test` e reportar fielmente se esse teste preexistente falhar sem mascarar resultados.
