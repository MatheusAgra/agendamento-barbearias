import type { OverviewData } from '../overview.types';
import { formatCurrency, formatDate } from './overviewFormat';
import styles from './OverduePanel.module.css';

interface OverduePanelProps {
  invoices: OverviewData['overdueInvoices'];
  total: number;
  onViewAll: () => void;
  onViewInvoice: (id: string) => void;
}

function initials(name: string): string {
  return name
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0].toLocaleUpperCase('pt-BR'))
    .join('');
}

function overdueText(days: number): string {
  return `${new Intl.NumberFormat('pt-BR').format(days)} ${days === 1 ? 'dia' : 'dias'} em atraso`;
}

export function OverduePanel({
  invoices,
  total,
  onViewAll,
  onViewInvoice,
}: OverduePanelProps) {
  const hasOverdue = total > 0;

  return (
    <section className={styles.panel} aria-labelledby="overdue-panel-title">
      <header className={styles.header}>
        <h2 className={styles.title} id="overdue-panel-title">
          Precisa de atenção
        </h2>
        <p className={`${styles.count} ${hasOverdue ? styles.hasOverdue : ''}`}>
          {hasOverdue && <span className={styles.dot} aria-hidden="true" />}
          {new Intl.NumberFormat('pt-BR').format(total)}{' '}
          {total === 1 ? 'cobrança em atraso' : 'cobranças em atraso'}
        </p>
      </header>

      {!hasOverdue ? (
        <p className={styles.emptyState} role="status">
          Nenhuma cobrança em atraso.
        </p>
      ) : invoices.length === 0 ? (
        <p className={styles.emptyState} role="status">
          Há cobranças em atraso, mas nenhuma foi carregada nesta lista.
        </p>
      ) : (
        <ul className={styles.invoiceList}>
          {invoices.map((invoice) => (
            <li className={styles.invoiceItem} key={invoice.id}>
              <button
                className={styles.invoiceButton}
                type="button"
                onClick={() => onViewInvoice(invoice.id)}
                aria-label={`Abrir cobrança da ${invoice.barbershopName}, ${formatCurrency(invoice.amountMinor)}, ${overdueText(invoice.daysOverdue)}, vencida em ${formatDate(invoice.dueDate)}`}
              >
                <span className={styles.initials} aria-hidden="true">
                  {initials(invoice.barbershopName)}
                </span>
                <span className={styles.invoiceIdentity}>
                  <strong>{invoice.barbershopName}</strong>
                </span>
                <span className={styles.amount}>
                  <span>{formatCurrency(invoice.amountMinor)}</span>
                  <small>{overdueText(invoice.daysOverdue)}</small>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}

      {hasOverdue && (
        <button className={styles.viewAll} type="button" onClick={onViewAll}>
          Ver cobranças
          <svg aria-hidden="true" viewBox="0 0 20 20" width="18" height="18">
            <path
              d="M4 10h11M10 5l5 5-5 5"
              fill="none"
              stroke="currentColor"
              strokeLinecap="round"
              strokeLinejoin="round"
              strokeWidth="1.6"
            />
          </svg>
        </button>
      )}
    </section>
  );
}
