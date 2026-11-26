import { useEffect, useState } from 'react';
import { useQuery } from '../../../shared/api/useQuery';
import { HttpError, errorMessage } from '../../../shared/api/http';
import { Feedback, LoadingBlock } from '../../../shared/components/Feedback';
import type { Session } from '../../auth/session';
import { MetricStrip } from './components/MetricStrip';
import { RevenueChart } from './components/RevenueChart';
import { OverduePanel } from './components/OverduePanel';
import { BarbershopTable } from './components/BarbershopTable';
import type { BarbershopPage, OverviewData } from './overview.types';
import { RecordDialog } from '../records/RecordDialog';
import styles from './OverviewPage.module.css';

type Filter = 'all' | 'active' | 'overdue' | 'cancelled';
type OverviewPageProps = {
  session: Session;
  listOnly?: boolean;
  initialQuery?: string;
  onViewAllInvoices: () => void;
  onViewAuditHistory?: (barbershopId: string) => void;
  onSessionExpired: () => void;
};

export function OverviewPage({
  session,
  listOnly = false,
  initialQuery = '',
  onViewAllInvoices,
  onViewAuditHistory,
  onSessionExpired,
}: OverviewPageProps) {
  const [months, setMonths] = useState<3 | 6 | 12>(3);
  const [query, setQuery] = useState(initialQuery);
  const [debouncedQuery, setDebouncedQuery] = useState(initialQuery);
  const [filter, setFilter] = useState<Filter>('all');
  const [page, setPage] = useState(0);
  const [revision, setRevision] = useState(0);
  const [detail, setDetail] = useState<{
    kind: 'barbershop' | 'invoice';
    id: string;
  } | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 250);
    return () => window.clearTimeout(timer);
  }, [query]);

  const overview = useQuery<OverviewData>(
    listOnly ? null : `/api/platform/overview?months=${months}`,
    revision,
  );
  const params = new URLSearchParams({
    q: debouncedQuery,
    filter,
    page: String(page),
    size: listOnly ? '12' : '4',
  });
  const barbershops = useQuery<BarbershopPage>(
    `/api/platform/barbershops?${params}`,
    revision,
  );

  useEffect(() => {
    if (
      [overview.error, barbershops.error].some(
        (error) => error instanceof HttpError && error.status === 401,
      )
    )
      onSessionExpired();
  }, [overview.error, barbershops.error, onSessionExpired]);

  function changeFilter(value: Filter) {
    setFilter(value);
    setPage(0);
  }

  const monthLabel = overview.data
    ? new Intl.DateTimeFormat('pt-BR', {
        month: 'long',
        year: 'numeric',
        timeZone: 'America/Sao_Paulo',
      }).format(new Date(overview.data.asOf))
    : null;
  const updatedAt = overview.data
    ? new Intl.DateTimeFormat('pt-BR', {
        hour: '2-digit',
        minute: '2-digit',
        timeZone: 'America/Sao_Paulo',
      }).format(new Date(overview.data.asOf))
    : null;

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div>
          <p className={styles.eyebrow}>
            {listOnly ? 'GESTÃO DA PLATAFORMA' : 'VISÃO GERAL'}
          </p>
          <h1>{listOnly ? 'Barbearias' : 'Seu negócio, em perspectiva.'}</h1>
          <p className={styles.description}>
            {listOnly
              ? 'Acompanhe os estabelecimentos da plataforma.'
              : 'Barbearias, assinaturas e receita em um só lugar.'}
          </p>
        </div>
        <div className={styles.headerActions}>
          {monthLabel ? (
            <div className={styles.date}>
              <svg
                aria-hidden="true"
                width="17"
                height="17"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.6"
              >
                <rect x="3" y="5" width="18" height="16" rx="2" />
                <path d="M16 3v4M8 3v4M3 11h18" />
              </svg>
              <span>{monthLabel}</span>
            </div>
          ) : null}
          <button
            className={styles.newButton}
            type="button"
            disabled
            aria-describedby="read-only-note"
          >
            <span aria-hidden="true">+</span> Nova barbearia
          </button>
        </div>
      </header>
      <p className={styles.accessNote} id="read-only-note">
        Cadastro de novas barbearias ainda não está disponível; suspensão,
        reativação e cancelamento de assinatura estão nos detalhes.
      </p>

      {!listOnly ? (
        <>
          {overview.error ? (
            <Feedback
              title="Não foi possível atualizar o resumo"
              description={errorMessage(overview.error)}
              onRetry={() => setRevision((value) => value + 1)}
            />
          ) : null}
          {overview.data ? (
            <MetricStrip data={overview.data} />
          ) : overview.loading ? (
            <div className={styles.metricLoading}>
              <LoadingBlock label="Carregando indicadores" />
            </div>
          ) : null}
          <div className={styles.mainGrid} aria-busy={overview.loading}>
            <RevenueChart
              history={overview.data?.history ?? []}
              dailyHistory={overview.data?.dailyHistory ?? []}
              businessDate={overview.data?.businessDate ?? ''}
              currentRevenueMinor={
                overview.data?.monthlyRecurringRevenueMinor ?? 0
              }
              months={months}
              onMonthsChange={setMonths}
              loading={overview.loading && !overview.data}
              failed={Boolean(overview.error && !overview.data)}
            />
            {overview.data ? (
              <OverduePanel
                invoices={overview.data.overdueInvoices}
                total={overview.data.overdueCount}
                onViewAll={onViewAllInvoices}
                onViewInvoice={(id) => setDetail({ kind: 'invoice', id })}
              />
            ) : overview.loading ? (
              <LoadingBlock label="Carregando cobranças" />
            ) : (
              <Feedback
                title="Cobranças indisponíveis"
                description="Tente atualizar os dados novamente."
              />
            )}
          </div>
        </>
      ) : null}

      <BarbershopTable
        data={
          barbershops.data ?? {
            items: [],
            total: 0,
            page,
            size: listOnly ? 12 : 4,
          }
        }
        query={query}
        onQueryChange={setQuery}
        filter={filter}
        onFilterChange={changeFilter}
        onPageChange={setPage}
        onView={(id) => setDetail({ kind: 'barbershop', id })}
        loading={barbershops.loading || query !== debouncedQuery}
        error={barbershops.error ? errorMessage(barbershops.error) : undefined}
        onRetry={() => setRevision((value) => value + 1)}
      />
      <footer className={styles.updated}>
        <span className={styles.liveDot} aria-hidden="true" />
        {overview.loading || barbershops.loading
          ? 'Atualizando dados…'
          : updatedAt
            ? `Posição atual · atualizado às ${updatedAt}`
            : 'Dados da plataforma'}
        <button
          type="button"
          onClick={() => setRevision((value) => value + 1)}
          disabled={overview.loading || barbershops.loading}
        >
          Atualizar
        </button>
      </footer>
      {detail ? (
        <RecordDialog
          kind={detail.kind}
          id={detail.id}
          session={session}
          onClose={() => setDetail(null)}
          onSessionExpired={onSessionExpired}
          onMutated={() => setRevision((value) => value + 1)}
          onViewAuditHistory={onViewAuditHistory}
        />
      ) : null}
    </div>
  );
}
