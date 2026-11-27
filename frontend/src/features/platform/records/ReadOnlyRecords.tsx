import { useEffect, useRef, useState } from 'react';
import { errorMessage, HttpError } from '../../../shared/api/http';
import { useQuery } from '../../../shared/api/useQuery';
import { Feedback, LoadingBlock } from '../../../shared/components/Feedback';
import { Icon } from '../../../shared/components/Icon';
import type { Session } from '../../auth/session';
import { cancelPlatformSubscription } from '../platformManagementApi';
import { ActionConfirmDialog } from './ActionConfirmDialog';
import styles from './ReadOnlyRecords.module.css';

type Page<T> = {
  items: T[];
  total: number;
  page: number;
  size: number;
};

type SubscriptionRecord = {
  id: string;
  barbershopId: string;
  barbershopName: string;
  planName: string;
  amountMinor: number;
  status: 'active' | 'pending' | 'cancelled';
  nextDueDate: string | null;
};

type InvoiceRecord = {
  id: string;
  barbershopId: string;
  barbershopName: string;
  amountMinor: number;
  balanceMinor: number;
  dueDate: string;
  status: 'open' | 'paid' | 'cancelled';
  overdue: boolean;
};

type ReadOnlyRecordsProps = {
  kind: 'subscriptions' | 'billing';
  session: Session;
  initialOverdueOnly?: boolean;
  onSessionExpired: () => void;
};

const pageSize = 10;
const currencyFormatter = new Intl.NumberFormat('pt-BR', {
  style: 'currency',
  currency: 'BRL',
});
const dateFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
});

function formatCurrency(amountMinor: number) {
  return currencyFormatter.format(amountMinor / 100);
}

function formatDate(value: string | null) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : dateFormatter.format(date);
}

function getRangeStart(page: { total: number; page: number; size: number }) {
  return page.total === 0 ? 0 : page.page * page.size + 1;
}

function getRangeEnd(page: { total: number; page: number; size: number }) {
  return Math.min((page.page + 1) * page.size, page.total);
}

function formatCount(total: number, singular: string, plural: string) {
  return `${total} ${total === 1 ? singular : plural}`;
}

export function ReadOnlyRecords({
  kind,
  session,
  initialOverdueOnly = false,
  onSessionExpired,
}: ReadOnlyRecordsProps) {
  const [searchInput, setSearchInput] = useState('');
  const [queryText, setQueryText] = useState('');
  const [page, setPage] = useState(0);
  const [overdueOnly, setOverdueOnly] = useState(initialOverdueOnly);
  const [revision, setRevision] = useState(0);
  const [sessionExpired, setSessionExpired] = useState(false);
  const [cancelTarget, setCancelTarget] = useState<SubscriptionRecord | null>(
    null,
  );
  const [cancelBusy, setCancelBusy] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);
  const cancelTriggerRef = useRef<HTMLButtonElement | null>(null);
  const sessionExpiredNotified = useRef(false);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setQueryText(searchInput.trim());
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  useEffect(() => {
    setOverdueOnly(initialOverdueOnly);
    setPage(0);
  }, [initialOverdueOnly, kind]);

  const query = new URLSearchParams({
    page: String(page),
    size: String(pageSize),
    q: queryText,
  });
  if (kind === 'billing') query.set('overdueOnly', String(overdueOnly));
  const path = `/api/platform/${kind === 'subscriptions' ? 'subscriptions' : 'invoices'}?${query.toString()}`;
  const requestPath = sessionExpired ? null : path;

  const subscriptionQuery = useQuery<Page<SubscriptionRecord>>(
    kind === 'subscriptions' ? requestPath : null,
    revision,
  );
  const invoiceQuery = useQuery<Page<InvoiceRecord>>(
    kind === 'billing' ? requestPath : null,
    revision,
  );

  const currentError =
    kind === 'subscriptions' ? subscriptionQuery.error : invoiceQuery.error;
  const loading =
    kind === 'subscriptions' ? subscriptionQuery.loading : invoiceQuery.loading;
  const searchPending = searchInput.trim() !== queryText;
  const data =
    kind === 'subscriptions' ? subscriptionQuery.data : invoiceQuery.data;

  useEffect(() => {
    if (!(currentError instanceof HttpError) || currentError.status !== 401) {
      return;
    }

    setSessionExpired(true);
    if (!sessionExpiredNotified.current) {
      sessionExpiredNotified.current = true;
      onSessionExpired();
    }
  }, [currentError, onSessionExpired]);

  useEffect(() => {
    if (!data) return;
    const lastValidPage = Math.max(0, Math.ceil(data.total / data.size) - 1);
    const returnedPage = Math.min(data.page, lastValidPage);
    if (returnedPage !== page) setPage(returnedPage);
  }, [data, page]);

  const title = kind === 'subscriptions' ? 'Assinaturas' : 'Cobranças';
  const description =
    kind === 'subscriptions'
      ? 'Consulte os planos, valores, próximas cobranças e cancele assinaturas ativas.'
      : 'Consulte valores, vencimentos e situações das cobranças.';
  const noun = kind === 'subscriptions' ? 'assinatura' : 'cobrança';
  const nounPlural = kind === 'subscriptions' ? 'assinaturas' : 'cobranças';

  async function handleConfirmCancelSubscription(reason: string) {
    if (!cancelTarget || cancelBusy) return;

    setCancelBusy(true);
    setCancelError(null);
    setActionSuccess(null);

    try {
      await cancelPlatformSubscription(session, cancelTarget.id, reason);
      const barbershopLabel = cancelTarget.barbershopName || 'a barbearia';
      setCancelTarget(null);
      setActionSuccess(
        `Assinatura de ${barbershopLabel} cancelada. A renovação futura no Asaas foi encerrada.`,
      );
      setRevision((value) => value + 1);
    } catch (error: unknown) {
      if (error instanceof HttpError && error.status === 401) {
        setCancelTarget(null);
        setSessionExpired(true);
        if (!sessionExpiredNotified.current) {
          sessionExpiredNotified.current = true;
          onSessionExpired();
        }
        return;
      }
      setCancelError(errorMessage(error));
    } finally {
      setCancelBusy(false);
    }
  }

  function changeSearch(value: string) {
    setSearchInput(value);
    setPage(0);
  }

  function changeOverdueFilter(value: boolean) {
    setOverdueOnly(value);
    setPage(0);
  }

  function retry() {
    setRevision((value) => value + 1);
  }

  function renderSubscriptions(records: Page<SubscriptionRecord>) {
    if (records.items.length === 0) {
      return (
        <div className={styles.emptyState} role="status">
          <strong>Nenhuma assinatura encontrada.</strong>
          <span>
            {queryText
              ? 'Ajuste a busca para consultar outros resultados.'
              : 'Não há assinaturas para exibir neste momento.'}
          </span>
        </div>
      );
    }

    return (
      <div
        aria-label="Tabela de assinaturas com rolagem horizontal"
        className={styles.tableScroller}
        role="region"
        tabIndex={0}
      >
        <table className={styles.table}>
          <caption className={styles.visuallyHidden}>
            Assinaturas cadastradas na plataforma
          </caption>
          <thead>
            <tr>
              <th scope="col">Barbearia</th>
              <th scope="col">Plano</th>
              <th className={styles.numeric} scope="col">
                Valor
              </th>
              <th scope="col">Situação</th>
              <th scope="col">Próxima cobrança</th>
              <th scope="col">Ações</th>
            </tr>
          </thead>
          <tbody>
            {records.items.map((record) => (
              <tr key={record.id}>
                <th className={styles.identityCell} scope="row">
                  <span className={styles.barbershopMark} aria-hidden="true">
                    {record.barbershopName
                      .trim()
                      .charAt(0)
                      .toLocaleUpperCase('pt-BR') || '—'}
                  </span>
                  <span className={styles.identityText}>
                    <strong>
                      {record.barbershopName || 'Barbearia sem nome'}
                    </strong>
                  </span>
                </th>
                <td>{record.planName || '—'}</td>
                <td className={styles.numeric}>
                  {formatCurrency(record.amountMinor)}
                </td>
                <td>
                  <span
                    className={`${styles.status} ${styles[`subscription_${record.status}`]}`}
                  >
                    <span className={styles.statusDot} aria-hidden="true" />
                    {record.status === 'active'
                      ? 'Ativa'
                      : record.status === 'pending'
                        ? 'Pendente'
                        : 'Cancelada'}
                  </span>
                </td>
                <td>{formatDate(record.nextDueDate)}</td>
                <td>
                  {record.status === 'active' ? (
                    <button
                      className={styles.rowActionButton}
                      type="button"
                      aria-label={`Cancelar assinatura de ${record.barbershopName || 'barbearia'}`}
                      onClick={(event) => {
                        cancelTriggerRef.current = event.currentTarget;
                        setCancelError(null);
                        setActionSuccess(null);
                        setCancelTarget(record);
                      }}
                    >
                      Cancelar
                    </button>
                  ) : (
                    <span className={styles.noAction}>—</span>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    );
  }

  function renderInvoices(records: Page<InvoiceRecord>) {
    if (records.items.length === 0) {
      return (
        <div className={styles.emptyState} role="status">
          <strong>
            {queryText
              ? 'Nenhuma cobrança encontrada.'
              : overdueOnly
                ? 'Nenhuma cobrança em atraso.'
                : 'Nenhuma cobrança encontrada.'}
          </strong>
          <span>
            {queryText
              ? 'Ajuste a busca para consultar outros resultados.'
              : overdueOnly
                ? 'Não há cobranças em atraso para exibir.'
                : 'Não há cobranças para exibir neste momento.'}
          </span>
        </div>
      );
    }

    return (
      <div
        aria-label="Tabela de cobranças com rolagem horizontal"
        className={styles.tableScroller}
        role="region"
        tabIndex={0}
      >
        <table className={styles.table}>
          <caption className={styles.visuallyHidden}>
            Cobranças emitidas para as barbearias da plataforma
          </caption>
          <thead>
            <tr>
              <th scope="col">Barbearia</th>
              <th scope="col">Vencimento</th>
              <th className={styles.numeric} scope="col">
                Valor
              </th>
              <th className={styles.numeric} scope="col">
                Saldo em aberto
              </th>
              <th scope="col">Situação</th>
            </tr>
          </thead>
          <tbody>
            {records.items.map((record) => {
              const statusLabel =
                record.status === 'paid'
                  ? 'Paga'
                  : record.status === 'cancelled'
                    ? 'Cancelada'
                    : record.overdue
                      ? 'Em atraso'
                      : 'Em aberto';
              const statusClass =
                record.status === 'paid'
                  ? styles.invoice_paid
                  : record.status === 'cancelled'
                    ? styles.invoice_cancelled
                    : record.overdue
                      ? styles.invoice_overdue
                      : styles.invoice_open;

              return (
                <tr key={record.id}>
                  <th className={styles.identityCell} scope="row">
                    <span className={styles.barbershopMark} aria-hidden="true">
                      {record.barbershopName
                        .trim()
                        .charAt(0)
                        .toLocaleUpperCase('pt-BR') || '—'}
                    </span>
                    <span className={styles.identityText}>
                      <strong>
                        {record.barbershopName || 'Barbearia sem nome'}
                      </strong>
                    </span>
                  </th>
                  <td>{formatDate(record.dueDate)}</td>
                  <td className={styles.numeric}>
                    {formatCurrency(record.amountMinor)}
                  </td>
                  <td className={styles.numeric}>
                    {formatCurrency(record.balanceMinor)}
                  </td>
                  <td>
                    <span className={`${styles.status} ${statusClass}`}>
                      <span className={styles.statusDot} aria-hidden="true" />
                      {statusLabel}
                    </span>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    );
  }

  const currentData = data;
  const showLoading = searchPending || loading;
  const showError =
    currentError !== null && currentError !== undefined && !showLoading;
  const retryableError = !(
    currentError instanceof HttpError &&
    (currentError.status === 401 || currentError.status === 403)
  );

  return (
    <section aria-labelledby="records-title" className={styles.page}>
      <div className={styles.pageHeading}>
        <div>
          <p className={styles.eyebrow}>Gestão da plataforma</p>
          <h1 id="records-title">{title}</h1>
          <p className={styles.description}>{description}</p>
        </div>
      </div>

      <section
        aria-label={`Consulta de ${nounPlural}`}
        className={styles.recordsPanel}
      >
        <div className={styles.panelHeading}>
          <div>
            <h2>{title}</h2>
            <p aria-live="polite">
              {!sessionExpired && currentData && !searchPending
                ? `${formatCount(currentData.total, noun, nounPlural)} encontrada${currentData.total === 1 ? '' : 's'}`
                : 'Consulte os registros disponíveis.'}
            </p>
          </div>
          {kind === 'billing' ? (
            <div
              aria-label="Filtrar cobranças"
              className={styles.filterTabs}
              role="group"
            >
              <button
                aria-pressed={!overdueOnly}
                className={!overdueOnly ? styles.filterSelected : ''}
                onClick={() => changeOverdueFilter(false)}
                type="button"
              >
                Todas
              </button>
              <button
                aria-pressed={overdueOnly}
                className={overdueOnly ? styles.filterSelected : ''}
                onClick={() => changeOverdueFilter(true)}
                type="button"
              >
                Em atraso
              </button>
            </div>
          ) : null}
        </div>

        <div className={styles.toolbar}>
          <label className={styles.searchField}>
            <span>
              Buscar {kind === 'subscriptions' ? 'assinaturas' : 'cobranças'}
            </span>
            <input
              autoComplete="off"
              onChange={(event) => changeSearch(event.currentTarget.value)}
              placeholder="Nome da barbearia ou identificador"
              type="search"
              value={searchInput}
            />
          </label>
          {searchInput ? (
            <button
              className={styles.clearButton}
              onClick={() => changeSearch('')}
              type="button"
            >
              Limpar busca
            </button>
          ) : null}
        </div>

        {actionSuccess ? (
          <p className={styles.successBanner} role="status">
            <Icon name="check" size={16} strokeWidth={1.6} />
            <span>{actionSuccess}</span>
          </p>
        ) : null}

        {sessionExpired ? (
          <Feedback
            title="Sua sessão foi encerrada."
            description="Entre novamente para consultar estes registros."
          />
        ) : showLoading ? (
          <LoadingBlock label={`Carregando ${nounPlural}`} />
        ) : showError ? (
          <Feedback
            title={`Não foi possível carregar ${nounPlural}.`}
            description={errorMessage(currentError)}
            onRetry={retryableError ? retry : undefined}
          />
        ) : kind === 'subscriptions' && subscriptionQuery.data ? (
          renderSubscriptions(subscriptionQuery.data)
        ) : kind === 'billing' && invoiceQuery.data ? (
          renderInvoices(invoiceQuery.data)
        ) : (
          <LoadingBlock label={`Carregando ${nounPlural}`} />
        )}

        {!sessionExpired ? (
          <footer className={styles.pagination}>
            <p>
              {showLoading
                ? 'Atualizando consulta…'
                : showError || !currentData
                  ? 'Consulta indisponível'
                  : currentData.total === 0
                    ? 'Nenhum registro encontrado'
                    : `Exibindo ${getRangeStart(currentData)}–${getRangeEnd(currentData)} de ${currentData.total}`}
            </p>
            <div className={styles.paginationControls}>
              <button
                aria-label="Ir para a página anterior"
                aria-disabled={page <= 0 || showLoading || showError}
                onClick={() => {
                  if (page > 0 && !showLoading && !showError)
                    setPage((value) => value - 1);
                }}
                type="button"
              >
                Anterior
              </button>
              <span>
                {currentData
                  ? `Página ${currentData.page + 1} de ${Math.max(1, Math.ceil(currentData.total / currentData.size))}`
                  : `Página ${page + 1}`}
              </span>
              <button
                aria-label="Ir para a próxima página"
                aria-disabled={
                  !currentData ||
                  (currentData.page + 1) * currentData.size >=
                    currentData.total ||
                  showLoading ||
                  showError
                }
                onClick={() => {
                  if (
                    currentData &&
                    !showLoading &&
                    !showError &&
                    (currentData.page + 1) * currentData.size <
                      currentData.total
                  )
                    setPage((value) => value + 1);
                }}
                type="button"
              >
                Próxima
              </button>
            </div>
          </footer>
        ) : null}
      </section>
      {cancelTarget ? (
        <ActionConfirmDialog
          title="Cancelar assinatura"
          description={`A renovação automática do plano ${cancelTarget.planName} para ${cancelTarget.barbershopName || 'esta barbearia'} será cancelada no Asaas. O acesso permanece ativo até o fim do período já pago.`}
          confirmLabel="Confirmar cancelamento"
          submittingLabel="Cancelando…"
          variant="danger"
          busy={cancelBusy}
          submitError={cancelError}
          returnFocusRef={cancelTriggerRef}
          onClose={() => {
            if (!cancelBusy) {
              setCancelTarget(null);
              setCancelError(null);
            }
          }}
          onConfirm={handleConfirmCancelSubscription}
        />
      ) : null}
    </section>
  );
}
