import {
  useEffect,
  useId,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent,
  type PointerEvent,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import type { Session } from '../auth/session';
import {
  formatCompactCurrency,
  formatCurrency,
} from '../platform/overview/components/overviewFormat';
import {
  getBarbershopReports,
  listBarbershopNotifications,
  type BarbershopReportDailyPoint,
  type BarbershopReportsResponse,
  type NotificationDeliveryItem,
  type NotificationDeliveryStatus,
  type NotificationEventType,
} from './schedulingApi';
import styles from './BarbershopReportsPage.module.css';

type BarbershopReportsPageProps = {
  session: Session;
  onSessionExpired: () => void;
};

type ReportsTab = 'reports' | 'notifications';

const shortDayFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: 'short',
  timeZone: 'UTC',
});

const fullDayFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
});

const timestampFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  timeZone: 'America/Sao_Paulo',
});

function getSaoPauloTodayIso(): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Sao_Paulo',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
}

function shiftIsoDate(isoDate: string, days: number): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate);
  if (!match) return isoDate;
  const date = new Date(
    Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]) + days),
  );
  return date.toISOString().slice(0, 10);
}

function formatDayShort(isoDate: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate);
  if (!match) return isoDate;
  const date = new Date(
    Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3])),
  );
  return shortDayFormatter.format(date).replace('.', '');
}

function formatDayFull(isoDate: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate);
  if (!match) return isoDate;
  const date = new Date(
    Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3])),
  );
  return fullDayFormatter.format(date).replace('.', '');
}

function formatTimestamp(isoTimestamp: string): string {
  const date = new Date(isoTimestamp);
  if (Number.isNaN(date.getTime())) return '—';
  return timestampFormatter.format(date).replace('.', '');
}

function formatPercent(value: number): string {
  const safe = Number.isFinite(value) ? value : 0;
  return new Intl.NumberFormat('pt-BR', {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  }).format(safe);
}

function formatNotificationEvent(eventType: NotificationEventType): string {
  switch (eventType) {
    case 'BOOKING_CONFIRMED':
      return 'Agendamento confirmado';
    case 'BOOKING_CANCELLED':
      return 'Agendamento cancelado';
    case 'BOOKING_REMINDER':
      return 'Lembrete de horário';
    case 'STAFF_INVITE':
      return 'Convite de equipe';
    case 'PASSWORD_RESET':
      return 'Redefinição de senha';
    default:
      return eventType;
  }
}

function notificationStatusMeta(status: NotificationDeliveryStatus): {
  label: string;
  className: string;
} {
  switch (status) {
    case 'SENT':
      return { label: 'Enviado', className: styles.statusSent };
    case 'LOGGED':
      return { label: 'Registrado local', className: styles.statusLogged };
    case 'FAILED':
      return { label: 'Falhou', className: styles.statusFailed };
  }
}

function escapeCsvCell(value: string | number): string {
  const text = String(value);
  if (/[",\r\n]/.test(text)) {
    return `"${text.replace(/"/g, '""')}"`;
  }
  return text;
}

function buildReportsCsv(report: BarbershopReportsResponse): string {
  const rows: string[] = [];
  const pushRow = (...cells: (string | number)[]) => {
    rows.push(cells.map(escapeCsvCell).join(','));
  };

  pushRow('Relatório da barbearia', `${report.from} a ${report.to}`);
  pushRow('Indicador', 'Valor');
  pushRow('Faturamento realizado', formatCurrency(report.summary.realizedRevenueMinor));
  pushRow('Faturamento previsto', formatCurrency(report.summary.projectedRevenueMinor));
  pushRow('Ticket médio', formatCurrency(report.summary.averageTicketMinor));
  pushRow('Taxa de comparecimento (%)', formatPercent(report.summary.attendanceRatePercent));
  pushRow('Total de atendimentos', report.summary.totalAppointments);
  pushRow('Concluídos', report.summary.completedAppointments);
  pushRow('Confirmados', report.summary.confirmedAppointments);
  pushRow('Cancelados', report.summary.cancelledAppointments);
  pushRow('Faltas', report.summary.noShowAppointments);

  rows.push('');
  pushRow('Serviços mais realizados');
  pushRow('Serviço', 'Concluídos', 'Total', 'Participação (%)', 'Receita realizada');
  for (const item of report.topServices) {
    pushRow(
      item.serviceName,
      item.completedCount,
      item.totalCount,
      formatPercent(item.sharePercent),
      formatCurrency(item.revenueMinor),
    );
  }

  rows.push('');
  pushRow('Desempenho por barbeiro');
  pushRow('Barbeiro', 'Concluídos', 'Confirmados', 'Cancelados', 'Faltas', 'Receita realizada');
  for (const barber of report.barberPerformance) {
    pushRow(
      barber.barberName,
      barber.completedCount,
      barber.confirmedCount,
      barber.cancelledCount,
      barber.noShowCount,
      formatCurrency(barber.revenueMinor),
    );
  }

  rows.push('');
  pushRow('Série diária');
  pushRow('Data', 'Concluídos', 'Confirmados', 'Cancelados', 'Faltas', 'Receita realizada');
  for (const point of report.dailySeries) {
    pushRow(
      point.date,
      point.completedCount,
      point.confirmedCount,
      point.cancelledCount,
      point.noShowCount,
      formatCurrency(point.realizedRevenueMinor),
    );
  }

  return `\uFEFF${rows.join('\r\n')}`;
}

export function BarbershopReportsPage({
  session,
  onSessionExpired,
}: BarbershopReportsPageProps) {
  const todayIso = useMemo(() => getSaoPauloTodayIso(), []);
  const last7Start = useMemo(() => shiftIsoDate(todayIso, -6), [todayIso]);
  const last30Start = useMemo(() => shiftIsoDate(todayIso, -29), [todayIso]);
  const monthStart = useMemo(() => `${todayIso.slice(0, 7)}-01`, [todayIso]);

  const [activeTab, setActiveTab] = useState<ReportsTab>('reports');
  const [fromDate, setFromDate] = useState(last30Start);
  const [toDate, setToDate] = useState(todayIso);

  const [report, setReport] = useState<BarbershopReportsResponse | null>(null);
  const [reportLoading, setReportLoading] = useState(true);
  const [reportError, setReportError] = useState<string | null>(null);
  const [reportRevision, setReportRevision] = useState(0);

  const [notifications, setNotifications] = useState<NotificationDeliveryItem[]>(
    [],
  );
  const [notificationsLoading, setNotificationsLoading] = useState(false);
  const [notificationsError, setNotificationsError] = useState<string | null>(
    null,
  );
  const [notificationsLoaded, setNotificationsLoaded] = useState(false);
  const [notificationsRevision, setNotificationsRevision] = useState(0);

  const sessionUserId = session.user?.id ?? '';

  useEffect(() => {
    const controller = new AbortController();
    setReportLoading(true);
    setReportError(null);

    getBarbershopReports({ from: fromDate, to: toDate }, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) setReport(data);
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        if (cause instanceof HttpError && cause.status === 401) {
          onSessionExpired();
          return;
        }
        setReportError(errorMessage(cause));
      })
      .finally(() => {
        if (!controller.signal.aborted) setReportLoading(false);
      });

    return () => controller.abort();
  }, [fromDate, toDate, reportRevision, sessionUserId, onSessionExpired]);

  useEffect(() => {
    if (activeTab !== 'notifications') return;
    const controller = new AbortController();
    setNotificationsLoading(true);
    setNotificationsError(null);

    listBarbershopNotifications(50, controller.signal)
      .then((res) => {
        if (controller.signal.aborted) return;
        setNotifications(res.items);
        setNotificationsLoaded(true);
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        if (cause instanceof HttpError && cause.status === 401) {
          onSessionExpired();
          return;
        }
        setNotificationsError(errorMessage(cause));
      })
      .finally(() => {
        if (!controller.signal.aborted) setNotificationsLoading(false);
      });

    return () => controller.abort();
  }, [activeTab, notificationsRevision, sessionUserId, onSessionExpired]);

  function handleExportCsv() {
    if (!report) return;
    const csvContent = buildReportsCsv(report);
    const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = `relatorio-${report.from}-a-${report.to}.csv`;
    document.body.appendChild(anchor);
    anchor.click();
    document.body.removeChild(anchor);
    URL.revokeObjectURL(url);
  }

  const activePreset =
    fromDate === last7Start && toDate === todayIso
      ? '7d'
      : fromDate === last30Start && toDate === todayIso
        ? '30d'
        : fromDate === monthStart && toDate === todayIso
          ? 'month'
          : null;

  return (
    <div className={styles.page}>
      <header className={styles.pageHeader}>
        <div>
          <h1>Relatórios e notificações</h1>
          <p className={styles.subtitle}>
            Acompanhe o faturamento realizado, comparecimento, ranking da equipe
            e disparos de lembrete.
          </p>
        </div>

        {activeTab === 'reports' ? (
          <button
            className={styles.secondaryButtonHeader}
            disabled={reportLoading || !report}
            onClick={handleExportCsv}
            type="button"
          >
            <Icon name="download" size={16} strokeWidth={1.7} />
            <span>Exportar CSV</span>
          </button>
        ) : (
          <button
            className={styles.secondaryButtonHeader}
            disabled={notificationsLoading}
            onClick={() => setNotificationsRevision((value) => value + 1)}
            type="button"
          >
            <Icon name="refresh" size={16} strokeWidth={1.6} />
            <span>
              {notificationsLoading ? 'Atualizando…' : 'Atualizar registro'}
            </span>
          </button>
        )}
      </header>

      <div
        aria-label="Seções de relatórios"
        className={styles.tabBar}
        role="tablist"
      >
        <button
          aria-selected={activeTab === 'reports'}
          className={`${styles.tabButton} ${
            activeTab === 'reports' ? styles.tabActive : ''
          }`}
          onClick={() => setActiveTab('reports')}
          role="tab"
          type="button"
        >
          <Icon name="barChart" size={16} strokeWidth={1.6} />
          <span>Desempenho e receita</span>
        </button>

        <button
          aria-selected={activeTab === 'notifications'}
          className={`${styles.tabButton} ${
            activeTab === 'notifications' ? styles.tabActive : ''
          }`}
          onClick={() => setActiveTab('notifications')}
          role="tab"
          type="button"
        >
          <Icon name="bell" size={16} strokeWidth={1.6} />
          <span>Registro de notificações</span>
          {notificationsLoaded ? (
            <span className={styles.tabCount}>{notifications.length}</span>
          ) : null}
        </button>
      </div>

      {activeTab === 'reports' ? (
        <>
          <section
            aria-label="Período do relatório"
            className={styles.filtersCard}
          >
            <div
              aria-label="Atalhos de período"
              className={styles.presetGroup}
              role="group"
            >
              <button
                aria-pressed={activePreset === '7d'}
                className={`${styles.presetButton} ${
                  activePreset === '7d' ? styles.presetButtonActive : ''
                }`}
                onClick={() => {
                  setFromDate(last7Start);
                  setToDate(todayIso);
                }}
                type="button"
              >
                Últimos 7 dias
              </button>
              <button
                aria-pressed={activePreset === '30d'}
                className={`${styles.presetButton} ${
                  activePreset === '30d' ? styles.presetButtonActive : ''
                }`}
                onClick={() => {
                  setFromDate(last30Start);
                  setToDate(todayIso);
                }}
                type="button"
              >
                Últimos 30 dias
              </button>
              <button
                aria-pressed={activePreset === 'month'}
                className={`${styles.presetButton} ${
                  activePreset === 'month' ? styles.presetButtonActive : ''
                }`}
                onClick={() => {
                  setFromDate(monthStart);
                  setToDate(todayIso);
                }}
                type="button"
              >
                Este mês
              </button>
            </div>

            <div className={styles.dateInputs}>
              <div className={styles.dateField}>
                <label htmlFor="reports-from-date">De</label>
                <input
                  id="reports-from-date"
                  type="date"
                  value={fromDate}
                  onChange={(event) => {
                    const nextFrom = event.target.value;
                    if (!nextFrom) return;
                    setFromDate(nextFrom);
                    if (nextFrom > toDate) setToDate(nextFrom);
                  }}
                />
              </div>

              <div className={styles.dateField}>
                <label htmlFor="reports-to-date">Até</label>
                <input
                  id="reports-to-date"
                  min={fromDate}
                  type="date"
                  value={toDate}
                  onChange={(event) => {
                    const nextTo = event.target.value;
                    if (!nextTo) return;
                    setToDate(nextTo < fromDate ? fromDate : nextTo);
                  }}
                />
              </div>
            </div>
          </section>

          {reportLoading && !report ? (
            <div className={styles.loadingWrap}>
              <LoadingBlock label="Calculando indicadores da barbearia" />
            </div>
          ) : reportError && !report ? (
            <Feedback
              title="Não foi possível carregar os relatórios"
              description={reportError}
              onRetry={() => setReportRevision((value) => value + 1)}
            />
          ) : report ? (
            <>
              {reportError ? (
                <p className={styles.errorBanner} role="alert">
                  {reportError}
                </p>
              ) : null}

              <section
                aria-label="Resumo financeiro e operacional"
                className={styles.kpiStrip}
              >
                <article className={`${styles.kpiCard} ${styles.kpiPrimary}`}>
                  <span className={styles.kpiLabel}>Faturamento realizado</span>
                  <strong className={styles.kpiValue}>
                    {formatCurrency(report.summary.realizedRevenueMinor)}
                  </strong>
                  <span className={styles.kpiContext}>
                    {report.summary.completedAppointments} atendimento
                    {report.summary.completedAppointments === 1 ? '' : 's'}{' '}
                    concluído
                    {report.summary.completedAppointments === 1 ? '' : 's'}
                  </span>
                </article>

                <article className={styles.kpiCard}>
                  <span className={styles.kpiLabel}>Faturamento previsto</span>
                  <strong className={styles.kpiValue}>
                    {formatCurrency(report.summary.projectedRevenueMinor)}
                  </strong>
                  <span className={styles.kpiContext}>
                    {report.summary.confirmedAppointments} confirmado
                    {report.summary.confirmedAppointments === 1 ? '' : 's'} no
                    período
                  </span>
                </article>

                <article className={styles.kpiCard}>
                  <span className={styles.kpiLabel}>Ticket médio</span>
                  <strong className={styles.kpiValue}>
                    {formatCurrency(report.summary.averageTicketMinor)}
                  </strong>
                  <span className={styles.kpiContext}>
                    Por atendimento concluído
                  </span>
                </article>

                <article className={styles.kpiCard}>
                  <span className={styles.kpiLabel}>
                    Taxa de comparecimento
                  </span>
                  <strong className={styles.kpiValue}>
                    {formatPercent(report.summary.attendanceRatePercent)}%
                  </strong>
                  <span className={styles.kpiContext}>
                    {report.summary.noShowAppointments} falta
                    {report.summary.noShowAppointments === 1 ? '' : 's'} ·{' '}
                    {report.summary.cancelledAppointments} cancelado
                    {report.summary.cancelledAppointments === 1 ? '' : 's'}
                  </span>
                </article>

                <article className={styles.kpiCard}>
                  <span className={styles.kpiLabel}>Total de atendimentos</span>
                  <strong className={styles.kpiValue}>
                    {report.summary.totalAppointments}
                  </strong>
                  <span className={styles.kpiContext}>
                    {formatDayShort(report.from)} – {formatDayShort(report.to)}
                  </span>
                </article>
              </section>

              <DailyPerformanceChart
                dailySeries={report.dailySeries}
                from={report.from}
                loading={reportLoading}
                to={report.to}
              />

              <div className={styles.rankingsGrid}>
                <section
                  aria-labelledby="top-services-heading"
                  className={styles.tablePanel}
                >
                  <div className={styles.tableHeading}>
                    <h2 id="top-services-heading">Serviços mais realizados</h2>
                    <p>Distribuição por atendimento concluído</p>
                  </div>

                  {report.topServices.length === 0 ? (
                    <div className={styles.emptyTableState} role="status">
                      Nenhum serviço registrado no período selecionado.
                    </div>
                  ) : (
                    <div
                      className={styles.tableScroller}
                      role="region"
                      tabIndex={0}
                    >
                      <table className={styles.dataTable}>
                        <thead>
                          <tr>
                            <th scope="col">Serviço</th>
                            <th className={styles.numCol} scope="col">
                              Concluídos
                            </th>
                            <th className={styles.numCol} scope="col">
                              Total
                            </th>
                            <th className={styles.numCol} scope="col">
                              Part.
                            </th>
                            <th className={styles.numCol} scope="col">
                              Receita
                            </th>
                          </tr>
                        </thead>
                        <tbody>
                          {report.topServices.map((service) => (
                            <tr key={service.serviceId}>
                              <th scope="row">{service.serviceName}</th>
                              <td className={styles.numCol}>
                                {service.completedCount}
                              </td>
                              <td className={styles.numCol}>
                                {service.totalCount}
                              </td>
                              <td className={styles.numCol}>
                                {formatPercent(service.sharePercent)}%
                              </td>
                              <td className={styles.numCol}>
                                {formatCurrency(service.revenueMinor)}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </section>

                <section
                  aria-labelledby="barber-perf-heading"
                  className={styles.tablePanel}
                >
                  <div className={styles.tableHeading}>
                    <h2 id="barber-perf-heading">Desempenho por barbeiro</h2>
                    <p>Atendimentos e receita por profissional</p>
                  </div>

                  {report.barberPerformance.length === 0 ? (
                    <div className={styles.emptyTableState} role="status">
                      Nenhum atendimento por barbeiro no período selecionado.
                    </div>
                  ) : (
                    <div
                      className={styles.tableScroller}
                      role="region"
                      tabIndex={0}
                    >
                      <table className={styles.dataTable}>
                        <thead>
                          <tr>
                            <th scope="col">Barbeiro</th>
                            <th className={styles.numCol} scope="col">
                              Concl.
                            </th>
                            <th className={styles.numCol} scope="col">
                              Conf.
                            </th>
                            <th className={styles.numCol} scope="col">
                              Canc.
                            </th>
                            <th className={styles.numCol} scope="col">
                              Faltas
                            </th>
                            <th className={styles.numCol} scope="col">
                              Receita
                            </th>
                          </tr>
                        </thead>
                        <tbody>
                          {report.barberPerformance.map((barber) => (
                            <tr key={barber.barberId}>
                              <th scope="row">{barber.barberName}</th>
                              <td className={styles.numCol}>
                                {barber.completedCount}
                              </td>
                              <td className={styles.numCol}>
                                {barber.confirmedCount}
                              </td>
                              <td className={styles.numCol}>
                                {barber.cancelledCount}
                              </td>
                              <td className={styles.numCol}>
                                {barber.noShowCount}
                              </td>
                              <td className={styles.numCol}>
                                {formatCurrency(barber.revenueMinor)}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </section>
              </div>
            </>
          ) : null}
        </>
      ) : notificationsLoading && !notificationsLoaded ? (
        <div className={styles.loadingWrap}>
          <LoadingBlock label="Carregando registro de notificações" />
        </div>
      ) : notificationsError && !notificationsLoaded ? (
        <Feedback
          title="Não foi possível carregar as notificações"
          description={notificationsError}
          onRetry={() => setNotificationsRevision((value) => value + 1)}
        />
      ) : notifications.length === 0 ? (
        <section className={styles.emptyCard}>
          <div className={styles.emptyIcon} aria-hidden="true">
            <Icon name="bell" size={22} strokeWidth={1.6} />
          </div>
          <h2>Nenhuma notificação registrada ainda</h2>
          <p>
            Quando houver confirmações, cancelamentos ou lembretes automáticos
            de agendamentos, os registros de e-mail e WhatsApp aparecerão aqui.
          </p>
        </section>
      ) : (
        <section
          aria-labelledby="notifications-log-heading"
          className={styles.tablePanel}
        >
          <div className={styles.tableHeading}>
            <h2 id="notifications-log-heading">Últimas 50 notificações</h2>
            <p>
              Histórico de envios de confirmação, cancelamento e lembrete por
              e-mail e WhatsApp
            </p>
          </div>

          {notificationsError ? (
            <p className={styles.errorBanner} role="alert">
              {notificationsError}
            </p>
          ) : null}

          <div className={styles.notificationsList}>
            {notifications.map((item) => {
              const statusMeta = notificationStatusMeta(item.status);
              return (
                <article key={item.id} className={styles.notificationRow}>
                  <div className={styles.notificationTop}>
                    <div className={styles.notificationChannelRow}>
                      <span className={styles.channelBadge}>
                        <Icon
                          name={item.channel === 'EMAIL' ? 'mail' : 'phone'}
                          size={14}
                          strokeWidth={1.7}
                        />
                        <span>
                          {item.channel === 'EMAIL' ? 'E-mail' : 'WhatsApp'}
                        </span>
                      </span>
                      <strong className={styles.eventTitle}>
                        {formatNotificationEvent(item.eventType)}
                      </strong>
                    </div>

                    <div className={styles.notificationMetaRight}>
                      <span
                        className={`${styles.statusBadge} ${statusMeta.className}`}
                      >
                        <span
                          className={styles.statusDot}
                          aria-hidden="true"
                        />
                        <span>{statusMeta.label}</span>
                      </span>
                      <span className={styles.notificationDate}>
                        {formatTimestamp(item.createdAt)}
                      </span>
                    </div>
                  </div>

                  <div className={styles.notificationRecipient}>
                    <span>
                      Para:{' '}
                      <strong>
                        {item.recipientName || item.recipientAddress}
                      </strong>
                      {item.recipientName ? ` (${item.recipientAddress})` : ''}
                    </span>
                    {item.subject ? (
                      <span className={styles.notificationSubject}>
                        Assunto: {item.subject}
                      </span>
                    ) : null}
                  </div>

                  {item.errorMessage ? (
                    <p className={styles.notificationError}>
                      Detalhe da falha: {item.errorMessage}
                    </p>
                  ) : null}
                </article>
              );
            })}
          </div>
        </section>
      )}
    </div>
  );
}

type DailyPerformanceChartProps = {
  dailySeries: BarbershopReportDailyPoint[];
  from: string;
  to: string;
  loading: boolean;
};

const CHART_HEIGHT = 188;
const PLOT = { left: 64, right: 18, top: 18, bottom: 30 };

function niceStep(raw: number): number {
  if (!Number.isFinite(raw) || raw <= 0) return 1;
  const magnitude = 10 ** Math.floor(Math.log10(raw));
  const normalized = raw / magnitude;
  const factor =
    normalized <= 1 ? 1 : normalized <= 2 ? 2 : normalized <= 5 ? 5 : 10;
  return factor * magnitude;
}

function DailyPerformanceChart({
  dailySeries,
  from,
  to,
  loading,
}: DailyPerformanceChartProps) {
  const chartRef = useRef<HTMLDivElement>(null);
  const [chartWidth, setChartWidth] = useState(720);
  const [activeIndex, setActiveIndex] = useState<number>(
    Math.max(0, dailySeries.length - 1),
  );
  const titleId = useId();
  const tooltipId = `${titleId}-tooltip`;

  useEffect(() => {
    setActiveIndex(Math.max(0, dailySeries.length - 1));
  }, [dailySeries]);

  useLayoutEffect(() => {
    const element = chartRef.current;
    if (!element) return;
    const resize = () => setChartWidth(Math.max(260, element.clientWidth));
    resize();
    const observer = new ResizeObserver(resize);
    observer.observe(element);
    return () => observer.disconnect();
  }, [dailySeries.length]);

  const width = chartWidth;
  const plotWidth = Math.max(40, width - PLOT.left - PLOT.right);
  const plotHeight = CHART_HEIGHT - PLOT.top - PLOT.bottom;
  const plotBottom = CHART_HEIGHT - PLOT.bottom;

  const maxRevenueReais = useMemo(() => {
    const highest = dailySeries.reduce(
      (maxValue, point) =>
        Math.max(maxValue, point.realizedRevenueMinor / 100),
      0,
    );
    if (highest <= 0) return 100;
    const step = niceStep(highest / 4);
    return Math.max(step, Math.ceil((highest * 1.1) / step) * step);
  }, [dailySeries]);

  const yTicks = useMemo(() => {
    const step = maxRevenueReais / 4;
    return [0, step, step * 2, step * 3, maxRevenueReais].map((val) =>
      Number(val.toPrecision(8)),
    );
  }, [maxRevenueReais]);

  const barSlotWidth =
    dailySeries.length > 0 ? plotWidth / dailySeries.length : plotWidth;
  const barWidth = Math.max(
    4,
    Math.min(28, barSlotWidth * 0.64),
  );

  const labelStride = Math.max(1, Math.ceil(dailySeries.length / 6));
  const clampedActive =
    dailySeries.length === 0
      ? -1
      : Math.min(Math.max(0, activeIndex), dailySeries.length - 1);
  const activePoint = clampedActive >= 0 ? dailySeries[clampedActive] : null;

  const activeX =
    clampedActive >= 0
      ? PLOT.left + (clampedActive + 0.5) * barSlotWidth
      : PLOT.left;
  const activeY = activePoint
    ? PLOT.top +
      ((maxRevenueReais - activePoint.realizedRevenueMinor / 100) /
        maxRevenueReais) *
        plotHeight
    : plotBottom;

  function selectNearestBar(clientX: number) {
    const rect = chartRef.current?.getBoundingClientRect();
    if (!rect || dailySeries.length === 0) return;
    const svgX = ((clientX - rect.left) / rect.width) * width;
    const ratio = (svgX - PLOT.left) / plotWidth;
    const index = Math.min(
      dailySeries.length - 1,
      Math.max(0, Math.floor(ratio * dailySeries.length)),
    );
    setActiveIndex(index);
  }

  function handleKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
    if (dailySeries.length === 0) return;
    let next: number | null = null;
    if (event.key === 'ArrowRight') {
      next = Math.min(dailySeries.length - 1, clampedActive + 1);
    } else if (event.key === 'ArrowLeft') {
      next = Math.max(0, clampedActive - 1);
    } else if (event.key === 'Home') {
      next = 0;
    } else if (event.key === 'End') {
      next = dailySeries.length - 1;
    }
    if (next !== null) {
      event.preventDefault();
      setActiveIndex(next);
    }
  }

  const activeAccessibleLabel = activePoint
    ? `${formatDayFull(activePoint.date)}: ${formatCurrency(activePoint.realizedRevenueMinor)}, ${activePoint.completedCount} concluído${activePoint.completedCount === 1 ? '' : 's'}`
    : 'Sem dados no período';

  return (
    <section
      aria-busy={loading}
      aria-labelledby={`${titleId}-title`}
      className={styles.chartPanel}
    >
      <div className={styles.chartHeader}>
        <div>
          <h2 className={styles.chartTitle} id={`${titleId}-title`}>
            Receita realizada e atendimentos por dia
          </h2>
          <p className={styles.chartSubtitle}>
            Período de {formatDayFull(from)} a {formatDayFull(to)}
          </p>
        </div>
      </div>

      {dailySeries.length === 0 ? (
        <div className={styles.chartEmpty} role="status">
          Nenhum atendimento registrado no período selecionado.
        </div>
      ) : (
        <>
          <div
            className={styles.chartWrap}
            ref={chartRef}
            onPointerMove={(event: PointerEvent<HTMLDivElement>) =>
              selectNearestBar(event.clientX)
            }
          >
            <svg
              aria-label={`Gráfico diário de receita realizada de ${formatDayFull(from)} a ${formatDayFull(to)}`}
              className={styles.chart}
              preserveAspectRatio="none"
              role="img"
              viewBox={`0 0 ${width} ${CHART_HEIGHT}`}
            >
              {yTicks.map((tick) => {
                const y =
                  PLOT.top +
                  ((maxRevenueReais - tick) / maxRevenueReais) * plotHeight;
                return (
                  <g key={tick}>
                    <line
                      className={styles.gridLine}
                      x1={PLOT.left}
                      x2={width - PLOT.right}
                      y1={y}
                      y2={y}
                    />
                    <text
                      className={styles.axisLabel}
                      textAnchor="end"
                      x={PLOT.left - 10}
                      y={y + 4}
                    >
                      {formatCompactCurrency(tick)}
                    </text>
                  </g>
                );
              })}

              {dailySeries.map((point, index) => {
                const centerX = PLOT.left + (index + 0.5) * barSlotWidth;
                const valueReais = point.realizedRevenueMinor / 100;
                const barHeight = Math.max(
                  valueReais > 0 ? 3 : 0,
                  (valueReais / maxRevenueReais) * plotHeight,
                );
                const barY = plotBottom - barHeight;
                const isSelected = index === clampedActive;

                return (
                  <g key={point.date}>
                    <rect
                      className={
                        isSelected ? styles.barActive : styles.barDefault
                      }
                      height={barHeight}
                      rx={3}
                      width={barWidth}
                      x={centerX - barWidth / 2}
                      y={barY}
                    />
                    {index % labelStride === 0 ||
                    index === dailySeries.length - 1 ? (
                      <text
                        className={styles.axisLabel}
                        textAnchor={
                          index === dailySeries.length - 1 &&
                          centerX > width - PLOT.right - 20
                            ? 'end'
                            : 'middle'
                        }
                        x={centerX}
                        y={CHART_HEIGHT - 10}
                      >
                        {formatDayShort(point.date)}
                      </text>
                    ) : null}
                  </g>
                );
              })}
            </svg>

            <button
              aria-describedby={activePoint ? tooltipId : undefined}
              aria-label={`${activeAccessibleLabel}. Use as setas para navegar pelos dias.`}
              className={styles.chartTarget}
              onClick={(event) => selectNearestBar(event.clientX)}
              onKeyDown={handleKeyDown}
              onPointerDown={(event) => selectNearestBar(event.clientX)}
              style={{
                left: `${(PLOT.left / width) * 100}%`,
                right: `${(PLOT.right / width) * 100}%`,
                top: `${(PLOT.top / CHART_HEIGHT) * 100}%`,
                bottom: `${(PLOT.bottom / CHART_HEIGHT) * 100}%`,
              }}
              type="button"
            >
              <span className={styles.srOnly}>
                Navegar pelos dias do gráfico. Dia selecionado:{' '}
                {activeAccessibleLabel}.
              </span>
            </button>

            {activePoint ? (
              <div
                className={styles.tooltip}
                id={tooltipId}
                role="tooltip"
                style={{
                  left: `${Math.min(width - 115, Math.max(115, activeX))}px`,
                  top: `${Math.max(28, activeY)}px`,
                }}
              >
                <span className={styles.tooltipDate}>
                  {formatDayFull(activePoint.date)}
                </span>
                <strong>
                  {formatCurrency(activePoint.realizedRevenueMinor)}
                </strong>
                <span className={styles.tooltipCount}>
                  {activePoint.completedCount} concluído
                  {activePoint.completedCount === 1 ? '' : 's'}
                  {activePoint.confirmedCount > 0
                    ? ` · ${activePoint.confirmedCount} conf.`
                    : ''}
                </span>
              </div>
            ) : null}
          </div>

          <details className={styles.dataDisclosure}>
            <summary>Ver valores diários em tabela</summary>
            <div className={styles.disclosureScroll}>
              <table className={styles.disclosureTable}>
                <thead>
                  <tr>
                    <th scope="col">Data</th>
                    <th className={styles.numCol} scope="col">
                      Concluídos
                    </th>
                    <th className={styles.numCol} scope="col">
                      Confirmados
                    </th>
                    <th className={styles.numCol} scope="col">
                      Faltas
                    </th>
                    <th className={styles.numCol} scope="col">
                      Receita realizada
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {dailySeries.map((point) => (
                    <tr key={point.date}>
                      <th scope="row">{formatDayFull(point.date)}</th>
                      <td className={styles.numCol}>{point.completedCount}</td>
                      <td className={styles.numCol}>{point.confirmedCount}</td>
                      <td className={styles.numCol}>{point.noShowCount}</td>
                      <td className={styles.numCol}>
                        {formatCurrency(point.realizedRevenueMinor)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </details>
        </>
      )}
    </section>
  );
}
