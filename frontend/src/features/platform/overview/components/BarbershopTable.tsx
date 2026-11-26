import type {
  BarbershopFilter,
  BarbershopPage,
  BarbershopRow,
} from '../overview.types';
import { formatCurrency, formatDate } from './overviewFormat';
import styles from './BarbershopTable.module.css';

interface BarbershopTableProps {
  data: BarbershopPage;
  query: string;
  onQueryChange: (value: string) => void;
  filter: BarbershopFilter;
  onFilterChange: (value: BarbershopFilter) => void;
  onPageChange: (page: number) => void;
  onView: (id: string) => void;
  loading?: boolean;
  error?: string;
  onRetry?: () => void;
}

const FILTERS: Array<{ value: BarbershopFilter; label: string }> = [
  { value: 'all', label: 'Todas' },
  { value: 'active', label: 'Ativas' },
  { value: 'overdue', label: 'Em atraso' },
  { value: 'cancelled', label: 'Assinatura cancelada' },
];

const SUBSCRIPTION_STATUS: Record<
  Exclude<BarbershopRow['subscriptionStatus'], null>,
  { label: string; className: string }
> = {
  active: { label: 'Ativa', className: 'active' },
  pending: { label: 'Pendente', className: 'pending' },
  cancelled: { label: 'Cancelada', className: 'cancelled' },
};

function getLocation(row: BarbershopRow): string | null {
  const city = row.city?.trim();
  const state = row.state?.trim();
  if (city && state) return `${city}, ${state}`;
  return city || state || null;
}

function getInitials(name: string): string {
  return name
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0].toLocaleUpperCase('pt-BR'))
    .join('');
}

export function BarbershopTable({
  data,
  query,
  onQueryChange,
  filter,
  onFilterChange,
  onPageChange,
  onView,
  loading = false,
  error,
  onRetry,
}: BarbershopTableProps) {
  const pageCount = data.size > 0 ? Math.ceil(data.total / data.size) : 0;
  const currentPageIndex =
    pageCount > 0 ? Math.min(Math.max(0, data.page), pageCount - 1) : 0;
  const firstItem =
    data.total === 0 ? 0 : currentPageIndex * Math.max(data.size, 1) + 1;
  const lastItem = Math.min(
    (currentPageIndex + 1) * Math.max(data.size, 1),
    data.total,
  );
  const hasCriteria = query.trim().length > 0 || filter !== 'all';

  return (
    <section
      className={styles.panel}
      aria-labelledby="barbershop-table-title"
      aria-busy={loading}
    >
      <header className={styles.header}>
        <div>
          <h2 className={styles.title} id="barbershop-table-title">
            Barbearias
          </h2>
          <p className={styles.subtitle}>
            Acompanhe os estabelecimentos da plataforma
          </p>
        </div>
        <label className={styles.search}>
          <svg aria-hidden="true" viewBox="0 0 20 20" width="18" height="18">
            <circle
              cx="8.5"
              cy="8.5"
              r="5.5"
              fill="none"
              stroke="currentColor"
              strokeWidth="1.5"
            />
            <path
              d="m13 13 4 4"
              fill="none"
              stroke="currentColor"
              strokeLinecap="round"
              strokeWidth="1.5"
            />
          </svg>
          <span className={styles.srOnly}>Buscar barbearias</span>
          <input
            type="search"
            value={query}
            onChange={(event) => onQueryChange(event.currentTarget.value)}
            placeholder="Buscar barbearia"
            aria-label="Buscar barbearias"
          />
        </label>
      </header>

      <div
        className={styles.filters}
        role="group"
        aria-label="Filtrar barbearias"
      >
        {FILTERS.map((option) => (
          <button
            className={styles.filterButton}
            type="button"
            aria-pressed={filter === option.value}
            key={option.value}
            onClick={() => onFilterChange(option.value)}
          >
            {option.label}
          </button>
        ))}
      </div>

      <div className={styles.tableScroll}>
        <table className={styles.table}>
          <caption className={styles.srOnly}>Lista de barbearias</caption>
          <thead>
            <tr>
              <th scope="col" className={styles.identityHeader}>
                Barbearia
              </th>
              <th scope="col">Plano</th>
              <th scope="col">Assinatura</th>
              <th scope="col">Próxima cobrança</th>
              <th scope="col" className={styles.numericHeader}>
                Valor
              </th>
              <th scope="col">
                <span className={styles.srOnly}>Ação</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((row) => {
              const location = getLocation(row);
              const subscriptionStatus = row.subscriptionStatus
                ? SUBSCRIPTION_STATUS[row.subscriptionStatus]
                : null;

              return (
                <tr key={row.id}>
                  <th scope="row" className={styles.identityCell}>
                    <span className={styles.initials} aria-hidden="true">
                      {getInitials(row.name)}
                    </span>
                    <span className={styles.identity}>
                      <button
                        className={styles.nameButton}
                        type="button"
                        onClick={() => onView(row.id)}
                      >
                        {row.name}
                      </button>
                      <span className={styles.location}>
                        {location ?? 'Localização não informada'}
                      </span>
                    </span>
                  </th>
                  <td data-label="Plano">{row.planName ?? '—'}</td>
                  <td data-label="Assinatura">
                    <div className={styles.statusList}>
                      {subscriptionStatus ? (
                        <span
                          className={`${styles.status} ${styles[subscriptionStatus.className]}`}
                        >
                          <span
                            className={styles.statusDot}
                            aria-hidden="true"
                          />
                          {subscriptionStatus.label}
                        </span>
                      ) : (
                        <span className={styles.unreported}>Não informada</span>
                      )}
                      {row.hasOverdueInvoice && (
                        <span className={styles.overdue}>
                          Cobrança em atraso
                        </span>
                      )}
                    </div>
                  </td>
                  <td data-label="Próxima cobrança" className={styles.dateCell}>
                    {row.nextDueDate ? (
                      formatDate(row.nextDueDate)
                    ) : (
                      <span className={styles.unreported}>—</span>
                    )}
                  </td>
                  <td data-label="Valor" className={styles.numericCell}>
                    {row.amountMinor === null ? (
                      <span className={styles.unreported}>—</span>
                    ) : (
                      formatCurrency(row.amountMinor)
                    )}
                  </td>
                  <td className={styles.actionCell}>
                    <button
                      className={styles.openButton}
                      type="button"
                      aria-label={`Abrir detalhes da barbearia ${row.name}`}
                      onClick={() => onView(row.id)}
                    >
                      <svg
                        aria-hidden="true"
                        viewBox="0 0 16 16"
                        width="18"
                        height="18"
                      >
                        <circle cx="8" cy="3" r="1.1" fill="currentColor" />
                        <circle cx="8" cy="8" r="1.1" fill="currentColor" />
                        <circle cx="8" cy="13" r="1.1" fill="currentColor" />
                      </svg>
                    </button>
                  </td>
                </tr>
              );
            })}
            {data.items.length === 0 && (
              <tr>
                <td className={styles.emptyCell} colSpan={6}>
                  {error ? (
                    <div className={styles.emptyContent} role="alert">
                      <span>{error}</span>
                      {onRetry ? (
                        <button
                          className={styles.clearButton}
                          type="button"
                          onClick={onRetry}
                        >
                          Tentar novamente
                        </button>
                      ) : null}
                    </div>
                  ) : loading ? (
                    <span role="status">Carregando barbearias…</span>
                  ) : hasCriteria ? (
                    <div className={styles.emptyContent}>
                      <span>
                        Nenhuma barbearia encontrada com esses critérios.
                      </span>
                      <button
                        className={styles.clearButton}
                        type="button"
                        onClick={() => {
                          onQueryChange('');
                          onFilterChange('all');
                        }}
                      >
                        Limpar busca e filtros
                      </button>
                    </div>
                  ) : (
                    <span>Nenhuma barbearia cadastrada.</span>
                  )}
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      <footer className={styles.footer}>
        <p className={styles.resultCount} aria-live="polite">
          {loading
            ? 'Atualizando consulta…'
            : error
              ? 'Consulta indisponível'
              : data.total === 0
                ? '0 barbearias'
                : `Exibindo ${new Intl.NumberFormat('pt-BR').format(firstItem)}–${new Intl.NumberFormat('pt-BR').format(lastItem)} de ${new Intl.NumberFormat('pt-BR').format(data.total)} barbearias`}
        </p>
        {(pageCount > 1 || loading) && (
          <nav
            className={styles.pagination}
            aria-label="Paginação das barbearias"
          >
            <button
              className={styles.pageButton}
              type="button"
              aria-disabled={currentPageIndex <= 0 || loading}
              onClick={() => {
                if (!loading && currentPageIndex > 0)
                  onPageChange(currentPageIndex - 1);
              }}
              aria-label="Página anterior"
            >
              Anterior
            </button>
            <span className={styles.pageStatus}>
              {loading
                ? 'Atualizando…'
                : `Página ${currentPageIndex + 1} de ${pageCount}`}
            </span>
            <button
              className={styles.pageButton}
              type="button"
              aria-disabled={currentPageIndex >= pageCount - 1 || loading}
              onClick={() => {
                if (!loading && currentPageIndex < pageCount - 1)
                  onPageChange(currentPageIndex + 1);
              }}
              aria-label="Próxima página"
            >
              Próxima
            </button>
          </nav>
        )}
      </footer>
    </section>
  );
}
