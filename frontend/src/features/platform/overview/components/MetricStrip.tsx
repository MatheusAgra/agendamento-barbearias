import type { OverviewData } from '../overview.types';
import {
  formatSummaryCurrency,
  formatDate,
  previousMonthLabel,
} from './overviewFormat';
import styles from './MetricStrip.module.css';

interface MetricStripProps {
  data: OverviewData;
}

function formatPercent(
  value: number | null,
  previousMonth: string,
): string | null {
  if (value === null) return null;
  if (value === 0) return 'Sem variação no período';

  const sign = value > 0 ? '+' : '−';
  const amount = new Intl.NumberFormat('pt-BR', {
    maximumFractionDigits: 1,
  }).format(Math.abs(value));
  return `${sign}${amount}% em relação a ${previousMonth}`;
}

function formatBarbershopChange(value: number | null): string | null {
  if (value === null) return null;
  if (value === 0) return 'Sem variação no período';

  const amount = new Intl.NumberFormat('pt-BR').format(Math.abs(value));
  return `${amount} a ${value > 0 ? 'mais' : 'menos'} que no mês anterior`;
}

function pluralize(value: number, singular: string, plural: string): string {
  return `${new Intl.NumberFormat('pt-BR').format(value)} ${value === 1 ? singular : plural}`;
}

export function MetricStrip({ data }: MetricStripProps) {
  const revenueChange = formatPercent(
    data.revenueChangePercent,
    previousMonthLabel(data.asOf),
  );
  const barbershopChange = formatBarbershopChange(data.barbershopChange);

  return (
    <section className={styles.section} aria-label="Indicadores da plataforma">
      <div className={styles.metrics}>
        <article className={`${styles.metric} ${styles.primaryMetric}`}>
          <h2 className={styles.label}>Receita recorrente mensal</h2>
          <p className={styles.value}>
            {formatSummaryCurrency(
              data.monthlyRecurringRevenueMinor,
              data.currency,
            )}
          </p>
          {revenueChange && (
            <p
              className={`${styles.context} ${data.revenueChangePercent === 0 ? styles.neutral : data.revenueChangePercent! > 0 ? styles.positive : styles.negative}`}
            >
              {revenueChange}
            </p>
          )}
        </article>

        <article className={styles.metric}>
          <h2 className={styles.label}>Barbearias ativas</h2>
          <p className={styles.value}>
            {new Intl.NumberFormat('pt-BR').format(data.activeBarbershops)}
          </p>
          {barbershopChange && (
            <p
              className={`${styles.context} ${data.barbershopChange === 0 ? styles.neutral : styles.secondary}`}
            >
              {barbershopChange}
            </p>
          )}
        </article>

        <article className={styles.metric}>
          <h2 className={styles.label}>Assinaturas ativas</h2>
          <p className={styles.value}>
            {new Intl.NumberFormat('pt-BR').format(data.activeSubscriptions)}
          </p>
          <p className={`${styles.context} ${styles.secondary}`}>
            Situação ativa
          </p>
        </article>

        <article className={styles.metric}>
          <h2 className={styles.label}>Em atraso</h2>
          <p className={styles.value}>
            {formatSummaryCurrency(data.overdueAmountMinor, data.currency)}
          </p>
          <p
            className={`${styles.context} ${data.overdueCount > 0 ? styles.warning : styles.secondary}`}
          >
            {data.overdueCount > 0 && (
              <span className={styles.statusDot} aria-hidden="true" />
            )}
            {pluralize(
              data.overdueCount,
              'cobrança vencida',
              'cobranças vencidas',
            )}
          </p>
        </article>
      </div>
      <p className={styles.freshness}>
        Posição em {formatDate(data.asOf, { timeZone: 'America/Sao_Paulo' })}
      </p>
    </section>
  );
}
