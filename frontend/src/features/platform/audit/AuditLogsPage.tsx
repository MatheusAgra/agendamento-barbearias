import { useEffect, useRef, useState } from 'react';
import { errorMessage, HttpError } from '../../../shared/api/http';
import { useQuery } from '../../../shared/api/useQuery';
import { Feedback, LoadingBlock } from '../../../shared/components/Feedback';
import {
  AUDIT_ACTION_LABELS,
  formatAuditDateTime,
  formatAuditRole,
  formatAuditState,
  type AuditActionType,
  type AuditLogPage,
} from '../platformManagementApi';
import styles from './AuditLogsPage.module.css';

type AuditLogsPageProps = {
  initialBarbershopId?: string | null;
  onClearBarbershopFilter?: () => void;
  onSessionExpired: () => void;
};

type ActionFilter = '' | AuditActionType;

const ACTION_FILTERS: Array<{ value: ActionFilter; label: string }> = [
  { value: '', label: 'Todas' },
  { value: 'BARBERSHOP_SUSPENDED', label: 'Suspensão de barbearia' },
  { value: 'BARBERSHOP_REACTIVATED', label: 'Reativação de barbearia' },
  { value: 'SUBSCRIPTION_CANCELLED', label: 'Cancelamento de assinatura' },
];

const PAGE_SIZE = 20;

function getRangeStart(page: { total: number; page: number; size: number }) {
  return page.total === 0 ? 0 : page.page * page.size + 1;
}

function getRangeEnd(page: { total: number; page: number; size: number }) {
  return Math.min((page.page + 1) * page.size, page.total);
}

export function AuditLogsPage({
  initialBarbershopId = null,
  onClearBarbershopFilter,
  onSessionExpired,
}: AuditLogsPageProps) {
  const [actionType, setActionType] = useState<ActionFilter>('');
  const [barbershopId, setBarbershopId] = useState(
    initialBarbershopId?.trim() ?? '',
  );
  const [page, setPage] = useState(0);
  const [revision, setRevision] = useState(0);
  const [sessionExpired, setSessionExpired] = useState(false);
  const sessionExpiredNotified = useRef(false);

  useEffect(() => {
    setBarbershopId(initialBarbershopId?.trim() ?? '');
    setPage(0);
  }, [initialBarbershopId]);

  const queryParams = new URLSearchParams({
    page: String(page),
    size: String(PAGE_SIZE),
  });
  if (actionType) queryParams.set('actionType', actionType);
  if (barbershopId) queryParams.set('barbershopId', barbershopId);
  const requestPath = sessionExpired
    ? null
    : `/api/platform/audit-logs?${queryParams.toString()}`;

  const { data, loading, error } = useQuery<AuditLogPage>(
    requestPath,
    revision,
  );

  useEffect(() => {
    if (!(error instanceof HttpError) || error.status !== 401) {
      return;
    }

    setSessionExpired(true);
    if (!sessionExpiredNotified.current) {
      sessionExpiredNotified.current = true;
      onSessionExpired();
    }
  }, [error, onSessionExpired]);

  useEffect(() => {
    if (!data) return;
    const lastValidPage = Math.max(0, Math.ceil(data.total / data.size) - 1);
    const returnedPage = Math.min(data.page, lastValidPage);
    if (returnedPage !== page) setPage(returnedPage);
  }, [data, page]);

  function changeActionType(next: ActionFilter) {
    setActionType(next);
    setPage(0);
  }

  function clearBarbershopFilter() {
    setBarbershopId('');
    setPage(0);
    onClearBarbershopFilter?.();
  }

  const showError = error !== null && error !== undefined && !loading;
  const retryableError = !(
    error instanceof HttpError &&
    (error.status === 401 || error.status === 403)
  );
  const filteredBarbershopName =
    barbershopId && data?.items.find((item) => item.barbershopName)?.barbershopName;
  const hasFilters = Boolean(actionType || barbershopId);

  return (
    <section aria-labelledby="audit-logs-title" className={styles.page}>
      <div className={styles.pageHeading}>
        <div>
          <p className={styles.eyebrow}>GESTÃO DA PLATAFORMA</p>
          <h1 id="audit-logs-title">Histórico</h1>
          <p className={styles.description}>
            Registro das ações administrativas realizadas sobre barbearias e
            assinaturas.
          </p>
        </div>
      </div>

      <section
        aria-label="Registro de auditoria da plataforma"
        className={styles.panel}
      >
        <div className={styles.panelHeading}>
          <div>
            <h2>Ações administrativas</h2>
            <p aria-live="polite">
              {!sessionExpired && data
                ? `${data.total} ${data.total === 1 ? 'registro encontrado' : 'registros encontrados'}`
                : 'Consulte o histórico de alterações.'}
            </p>
          </div>

          <div
            aria-label="Filtrar por tipo de ação"
            className={styles.filterTabs}
            role="group"
          >
            {ACTION_FILTERS.map((option) => {
              const selected = actionType === option.value;
              return (
                <button
                  key={option.label}
                  aria-pressed={selected}
                  className={selected ? styles.filterSelected : ''}
                  onClick={() => changeActionType(option.value)}
                  type="button"
                >
                  {option.label}
                </button>
              );
            })}
          </div>
        </div>

        {barbershopId ? (
          <div className={styles.activeFilterBar} role="status">
            <span>
              Filtrando por barbearia:{' '}
              <strong>{filteredBarbershopName || barbershopId}</strong>
            </span>
            <button
              className={styles.clearFilterButton}
              onClick={clearBarbershopFilter}
              type="button"
            >
              Limpar filtro
            </button>
          </div>
        ) : null}

        {sessionExpired ? (
          <Feedback
            title="Sua sessão foi encerrada."
            description="Entre novamente para consultar o histórico."
          />
        ) : loading ? (
          <LoadingBlock label="Carregando histórico administrativo" />
        ) : showError ? (
          <Feedback
            title="Não foi possível carregar o histórico."
            description={errorMessage(error)}
            onRetry={
              retryableError ? () => setRevision((v) => v + 1) : undefined
            }
          />
        ) : data && data.items.length === 0 ? (
          <div className={styles.emptyState} role="status">
            <strong>Nenhum registro de ação encontrado.</strong>
            <span>
              {hasFilters
                ? 'Ajuste ou limpe os filtros para consultar outros registros.'
                : 'As suspensões, reativações e cancelamentos realizados aparecerão aqui.'}
            </span>
            {hasFilters ? (
              <button
                className={styles.clearFilterButton}
                onClick={() => {
                  setActionType('');
                  if (barbershopId) {
                    clearBarbershopFilter();
                  } else {
                    setPage(0);
                  }
                }}
                type="button"
              >
                Limpar filtros
              </button>
            ) : null}
          </div>
        ) : data ? (
          <div
            aria-label="Tabela do histórico administrativo com rolagem horizontal"
            className={styles.tableScroller}
            role="region"
            tabIndex={0}
          >
            <table className={styles.table}>
              <caption className={styles.visuallyHidden}>
                Histórico paginado de ações administrativas da plataforma
              </caption>
              <thead>
                <tr>
                  <th scope="col">Data e hora</th>
                  <th scope="col">Ação</th>
                  <th scope="col">Barbearia</th>
                  <th scope="col">Responsável</th>
                  <th scope="col">Motivo</th>
                  <th scope="col">Transição</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((item) => (
                  <tr key={item.id}>
                    <td className={styles.dateTimeCell}>
                      {formatAuditDateTime(item.createdAt)}
                    </td>
                    <td>
                      <span
                        className={`${styles.actionPill} ${styles[`action_${item.actionType}`] ?? ''}`}
                      >
                        <span className={styles.actionDot} aria-hidden="true" />
                        {AUDIT_ACTION_LABELS[item.actionType] ?? item.actionType}
                      </span>
                    </td>
                    <td className={styles.barbershopName}>
                      {item.barbershopName || item.barbershopId || '—'}
                    </td>
                    <td>
                      <div className={styles.actorCell}>
                        <strong>{item.actorName}</strong>
                        <span>{item.actorEmail}</span>
                        <span>{formatAuditRole(item.actorRole)}</span>
                      </div>
                    </td>
                    <td className={styles.reasonCell}>{item.reason}</td>
                    <td className={styles.transitionCell}>
                      {formatAuditState(item.previousState)} →{' '}
                      {formatAuditState(item.newState)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <LoadingBlock label="Carregando histórico administrativo" />
        )}

        {!sessionExpired ? (
          <footer className={styles.pagination}>
            <p>
              {loading
                ? 'Atualizando consulta…'
                : showError || !data
                  ? 'Consulta indisponível'
                  : data.total === 0
                    ? 'Nenhum registro encontrado'
                    : `Exibindo ${getRangeStart(data)}–${getRangeEnd(data)} de ${data.total}`}
            </p>
            <div className={styles.paginationControls}>
              <button
                aria-label="Ir para a página anterior"
                aria-disabled={page <= 0 || loading || showError}
                onClick={() => {
                  if (page > 0 && !loading && !showError) {
                    setPage((value) => value - 1);
                  }
                }}
                type="button"
              >
                Anterior
              </button>
              <span>
                {data
                  ? `Página ${data.page + 1} de ${Math.max(1, Math.ceil(data.total / data.size))}`
                  : `Página ${page + 1}`}
              </span>
              <button
                aria-label="Ir para a próxima página"
                aria-disabled={
                  !data ||
                  (data.page + 1) * data.size >= data.total ||
                  loading ||
                  showError
                }
                onClick={() => {
                  if (
                    data &&
                    !loading &&
                    !showError &&
                    (data.page + 1) * data.size < data.total
                  ) {
                    setPage((value) => value + 1);
                  }
                }}
                type="button"
              >
                Próxima
              </button>
            </div>
          </footer>
        ) : null}
      </section>
    </section>
  );
}
