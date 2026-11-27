import {
  useEffect,
  useId,
  useMemo,
  useRef,
  useState,
  type FormEvent,
  type MouseEvent,
  type RefObject,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import { digitsOnly, formatBrazilPhone } from '../auth/document';
import type { AccountRole, Session } from '../auth/session';
import { formatCurrency } from '../platform/overview/components/overviewFormat';
import {
  listBarbershopBarbers,
  listBarbershopServices,
  type BarbershopBarberItem,
  type BarbershopServiceItem,
  type BillingStatusResponse,
} from './barbershopApi';
import { formatDurationMinutes } from './catalogHelpers';
import { OwnerLockBanner } from './OwnerLockBanner';
import {
  createManualAppointment,
  createTimeBlock,
  deleteTimeBlock,
  listBarbershopAppointments,
  listTimeBlocks,
  updateAppointmentStatus,
  type BarbershopAppointmentItem,
  type BarbershopAppointmentStatus,
  type TimeBlockItem,
} from './schedulingApi';
import styles from './BarbershopAppointmentsPage.module.css';

type BarbershopAppointmentsPageProps = {
  session: Session;
  role: AccountRole;
  ownBarberId?: string | null;
  editBlocked: boolean;
  isSuspended: boolean;
  isBillingBlocked: boolean;
  onGoToOverview?: () => void;
  onRefreshBilling: () => Promise<BillingStatusResponse | null>;
  onReloadProfile: () => void;
  onSessionExpired: () => void;
};

type AgendaTab = 'appointments' | 'blocks';
type StatusFilter = 'all' | BarbershopAppointmentStatus;

const shortDateFormatter = new Intl.DateTimeFormat('pt-BR', {
  weekday: 'short',
  day: '2-digit',
  month: 'short',
  timeZone: 'UTC',
});

const dateTimeSaoPauloFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: 'short',
  hour: '2-digit',
  minute: '2-digit',
  timeZone: 'America/Sao_Paulo',
});

const timeSaoPauloFormatter = new Intl.DateTimeFormat('pt-BR', {
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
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

function formatAppointmentDate(isoDate: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate);
  if (!match) return isoDate;
  const date = new Date(
    Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3])),
  );
  return shortDateFormatter.format(date).replace('.', '');
}

function formatSaoPauloTime(isoTimestamp: string): string {
  const parsed = new Date(isoTimestamp);
  if (Number.isNaN(parsed.getTime())) return '';
  return timeSaoPauloFormatter.format(parsed);
}

function formatSaoPauloDateTime(isoTimestamp: string): string {
  const parsed = new Date(isoTimestamp);
  if (Number.isNaN(parsed.getTime())) return isoTimestamp;
  return dateTimeSaoPauloFormatter.format(parsed).replace('.', '');
}

function buildCustomerWhatsappUrl(
  phone: string,
  customerName: string,
  date: string,
  time: string,
): string {
  const digits = digitsOnly(phone);
  const fullDigits =
    digits.length === 10 || digits.length === 11 ? `55${digits}` : digits;
  const firstName = customerName.trim().split(/\s+/)[0] || customerName;
  const text = `Olá, ${firstName}! Sobre seu agendamento em ${formatAppointmentDate(date)} às ${time}.`;
  return `https://wa.me/${fullDigits}?text=${encodeURIComponent(text)}`;
}

function statusBadgeMeta(status: BarbershopAppointmentStatus): {
  label: string;
  className: string;
} {
  switch (status) {
    case 'confirmed':
      return { label: 'Confirmado', className: styles.statusConfirmed };
    case 'completed':
      return { label: 'Concluído', className: styles.statusCompleted };
    case 'cancelled':
      return { label: 'Cancelado', className: styles.statusCancelled };
    case 'no_show':
      return { label: 'Falta', className: styles.statusNoShow };
  }
}

function handleBackdropClick(
  event: MouseEvent<HTMLDialogElement>,
  onClose: () => void,
) {
  if (event.target !== event.currentTarget) return;
  const rect = event.currentTarget.getBoundingClientRect();
  if (
    event.clientX < rect.left ||
    event.clientX > rect.right ||
    event.clientY < rect.top ||
    event.clientY > rect.bottom
  ) {
    onClose();
  }
}

export function BarbershopAppointmentsPage({
  session,
  role,
  ownBarberId,
  editBlocked,
  isSuspended,
  isBillingBlocked,
  onGoToOverview,
  onRefreshBilling,
  onReloadProfile,
  onSessionExpired,
}: BarbershopAppointmentsPageProps) {
  const todayIso = useMemo(() => getSaoPauloTodayIso(), []);
  const tomorrowIso = useMemo(() => shiftIsoDate(todayIso, 1), [todayIso]);
  const nextWeekEndIso = useMemo(() => shiftIsoDate(todayIso, 6), [todayIso]);

  const isBarberRole = role === 'BARBERSHOP_BARBER';
  const missingOwnBarber = isBarberRole && !ownBarberId;

  const [fromDate, setFromDate] = useState(todayIso);
  const [toDate, setToDate] = useState(nextWeekEndIso);
  const [selectedBarberId, setSelectedBarberId] = useState('');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('all');
  const [activeTab, setActiveTab] = useState<AgendaTab>('appointments');

  const [appointments, setAppointments] = useState<BarbershopAppointmentItem[]>(
    [],
  );
  const [timeBlocks, setTimeBlocks] = useState<TimeBlockItem[]>([]);
  const [services, setServices] = useState<BarbershopServiceItem[]>([]);
  const [barbers, setBarbers] = useState<BarbershopBarberItem[]>([]);

  const [catalogLoaded, setCatalogLoaded] = useState(false);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  const [busyAppointmentId, setBusyAppointmentId] = useState<string | null>(
    null,
  );
  const [busyBlockId, setBusyBlockId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  const [manualDialogOpen, setManualDialogOpen] = useState(false);
  const [blockDialogOpen, setBlockDialogOpen] = useState(false);
  const [cancelTarget, setCancelTarget] =
    useState<BarbershopAppointmentItem | null>(null);
  const [deleteBlockTarget, setDeleteBlockTarget] =
    useState<TimeBlockItem | null>(null);

  const manualButtonRef = useRef<HTMLButtonElement>(null);
  const newBlockButtonRef = useRef<HTMLButtonElement>(null);
  const cancelReturnFocusRef = useRef<HTMLElement | null>(null);
  const deleteBlockReturnFocusRef = useRef<HTMLElement | null>(null);

  const effectiveBarberFilter = isBarberRole
    ? (ownBarberId ?? '')
    : selectedBarberId;

  useEffect(() => {
    if (missingOwnBarber) {
      setLoading(false);
      return;
    }

    const controller = new AbortController();
    setLoading(true);
    setLoadError(null);

    const catalogPromises = catalogLoaded
      ? null
      : Promise.all([
          listBarbershopServices(controller.signal),
          listBarbershopBarbers(controller.signal),
        ]);

    Promise.all([
      listBarbershopAppointments(
        {
          from: fromDate,
          to: toDate,
          barberId: effectiveBarberFilter || undefined,
        },
        controller.signal,
      ),
      listTimeBlocks(
        {
          from: fromDate,
          to: toDate,
          barberId: effectiveBarberFilter || undefined,
        },
        controller.signal,
      ),
      catalogPromises,
    ])
      .then(([appointmentsRes, blocksRes, catalogRes]) => {
        if (controller.signal.aborted) return;
        setAppointments(appointmentsRes.items);
        setTimeBlocks(blocksRes.items);
        if (catalogRes) {
          setServices(catalogRes[0].items);
          setBarbers(catalogRes[1].items);
          setCatalogLoaded(true);
        }
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        if (cause instanceof HttpError && cause.status === 401) {
          onSessionExpired();
          return;
        }
        setLoadError(errorMessage(cause));
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });

    return () => controller.abort();
  }, [
    fromDate,
    toDate,
    effectiveBarberFilter,
    revision,
    catalogLoaded,
    missingOwnBarber,
    onSessionExpired,
  ]);

  const barbersById = useMemo(
    () => new Map(barbers.map((item) => [item.id, item])),
    [barbers],
  );

  const ownBarberName =
    (ownBarberId ? barbersById.get(ownBarberId)?.name : null) ??
    session.user?.name ??
    'Meu perfil';

  const summary = useMemo(() => {
    let confirmed = 0;
    let completed = 0;
    let cancelled = 0;
    let noShow = 0;
    let projectedMinor = 0;
    let realizedMinor = 0;

    for (const item of appointments) {
      if (item.status === 'confirmed') {
        confirmed += 1;
        projectedMinor += item.servicePriceMinor;
      } else if (item.status === 'completed') {
        completed += 1;
        realizedMinor += item.servicePriceMinor;
      } else if (item.status === 'cancelled') {
        cancelled += 1;
      } else if (item.status === 'no_show') {
        noShow += 1;
      }
    }

    return {
      confirmed,
      completed,
      cancelled,
      noShow,
      projectedMinor,
      realizedMinor,
    };
  }, [appointments]);

  const filteredAppointments = useMemo(() => {
    if (statusFilter === 'all') return appointments;
    return appointments.filter((item) => item.status === statusFilter);
  }, [appointments, statusFilter]);

  async function handleMutationError(cause: unknown) {
    if (cause instanceof HttpError && cause.status === 401) {
      onSessionExpired();
      return;
    }
    if (
      cause instanceof HttpError &&
      (cause.status === 402 || cause.status === 403)
    ) {
      onReloadProfile();
      await onRefreshBilling();
    }
    setActionError(errorMessage(cause));
  }

  async function handleQuickStatusChange(
    appointment: BarbershopAppointmentItem,
    nextStatus: 'completed' | 'no_show',
  ) {
    if (editBlocked || busyAppointmentId) return;
    setBusyAppointmentId(appointment.id);
    setActionError(null);
    setActionSuccess(null);

    try {
      const updated = await updateAppointmentStatus(session, appointment.id, {
        status: nextStatus,
      });
      setAppointments((current) =>
        current.map((item) => (item.id === updated.id ? updated : item)),
      );
      setActionSuccess(
        nextStatus === 'completed'
          ? `Atendimento de ${updated.customerName} marcado como concluído.`
          : `Falta registrada para ${updated.customerName}.`,
      );
    } catch (cause) {
      await handleMutationError(cause);
    } finally {
      setBusyAppointmentId(null);
    }
  }

  const activePreset =
    fromDate === todayIso && toDate === todayIso
      ? 'today'
      : fromDate === tomorrowIso && toDate === tomorrowIso
        ? 'tomorrow'
        : fromDate === todayIso && toDate === nextWeekEndIso
          ? 'next7'
          : null;

  return (
    <div className={styles.page}>
      <header className={styles.pageHeader}>
        <div>
          <h1>{isBarberRole ? 'Minha agenda' : 'Agenda'}</h1>
          <p className={styles.subtitle}>
            {isBarberRole
              ? `Seus atendimentos, encaixes e bloqueios de horário (${ownBarberName}).`
              : 'Acompanhe reservas online, lance encaixes manuais e gerencie bloqueios de horário.'}
          </p>
        </div>

        <div className={styles.headerActions}>
          <button
            className={styles.secondaryButtonHeader}
            disabled={editBlocked || missingOwnBarber}
            onClick={() => {
              setActionError(null);
              setActionSuccess(null);
              setBlockDialogOpen(true);
            }}
            ref={newBlockButtonRef}
            type="button"
          >
            <Icon name="ban" size={16} strokeWidth={1.7} />
            <span>Novo bloqueio</span>
          </button>

          <button
            className={styles.primaryButton}
            disabled={editBlocked || missingOwnBarber}
            onClick={() => {
              setActionError(null);
              setActionSuccess(null);
              setManualDialogOpen(true);
            }}
            ref={manualButtonRef}
            type="button"
          >
            <Icon name="plus" size={16} strokeWidth={1.8} />
            <span>Novo encaixe</span>
          </button>
        </div>
      </header>

      <OwnerLockBanner
        isSuspended={isSuspended}
        isBillingBlocked={isBillingBlocked}
        onGoToOverview={onGoToOverview}
      />

      {missingOwnBarber ? (
        <Feedback
          title="Perfil de barbeiro não vinculado"
          description="Esta conta de barbeiro ainda não está vinculada a um profissional da barbearia. Peça ao proprietário para verificar os acessos da equipe."
        />
      ) : (
        <>
          <section
            aria-label="Indicadores do período selecionado"
            className={styles.kpiStrip}
          >
            <article className={styles.kpiItem}>
              <span className={styles.kpiLabel}>Confirmados</span>
              <strong className={styles.kpiValue}>{summary.confirmed}</strong>
              <span className={styles.kpiContext}>
                Previsto: {formatCurrency(summary.projectedMinor)}
              </span>
            </article>

            <article className={styles.kpiItem}>
              <span className={styles.kpiLabel}>Concluídos</span>
              <strong className={styles.kpiValue}>{summary.completed}</strong>
              <span className={styles.kpiContext}>Atendimentos realizados</span>
            </article>

            <article className={styles.kpiItem}>
              <span className={styles.kpiLabel}>Receita realizada</span>
              <strong className={styles.kpiValue}>
                {formatCurrency(summary.realizedMinor)}
              </strong>
              <span className={styles.kpiContext}>
                Total previsto + realizado:{' '}
                {formatCurrency(summary.realizedMinor + summary.projectedMinor)}
              </span>
            </article>

            <article className={styles.kpiItem}>
              <span className={styles.kpiLabel}>Cancelados e faltas</span>
              <strong className={styles.kpiValue}>
                {summary.cancelled + summary.noShow}
              </strong>
              <span className={styles.kpiContext}>
                {summary.cancelled} cancelado{summary.cancelled === 1 ? '' : 's'}{' '}
                · {summary.noShow} falta{summary.noShow === 1 ? '' : 's'}
              </span>
            </article>
          </section>

          <section
            aria-label="Filtros da agenda"
            className={styles.filtersCard}
          >
            <div className={styles.presetsRow}>
              <div
                aria-label="Atalhos de período"
                className={styles.presetGroup}
                role="group"
              >
                <button
                  aria-pressed={activePreset === 'today'}
                  className={`${styles.presetButton} ${
                    activePreset === 'today' ? styles.presetButtonActive : ''
                  }`}
                  onClick={() => {
                    setFromDate(todayIso);
                    setToDate(todayIso);
                  }}
                  type="button"
                >
                  Hoje
                </button>
                <button
                  aria-pressed={activePreset === 'tomorrow'}
                  className={`${styles.presetButton} ${
                    activePreset === 'tomorrow' ? styles.presetButtonActive : ''
                  }`}
                  onClick={() => {
                    setFromDate(tomorrowIso);
                    setToDate(tomorrowIso);
                  }}
                  type="button"
                >
                  Amanhã
                </button>
                <button
                  aria-pressed={activePreset === 'next7'}
                  className={`${styles.presetButton} ${
                    activePreset === 'next7' ? styles.presetButtonActive : ''
                  }`}
                  onClick={() => {
                    setFromDate(todayIso);
                    setToDate(nextWeekEndIso);
                  }}
                  type="button"
                >
                  Próximos 7 dias
                </button>
              </div>

              <button
                className={styles.refreshButton}
                disabled={loading}
                onClick={() => setRevision((value) => value + 1)}
                type="button"
              >
                <Icon name="refresh" size={15} strokeWidth={1.6} />
                <span>Atualizar</span>
              </button>
            </div>

            <div className={styles.filterControls}>
              <div className={styles.filterField}>
                <label htmlFor="agenda-from-date">De</label>
                <input
                  id="agenda-from-date"
                  type="date"
                  value={fromDate}
                  onChange={(event) => {
                    const nextFrom = event.target.value;
                    if (!nextFrom) return;
                    setFromDate(nextFrom);
                    if (nextFrom > toDate) {
                      setToDate(nextFrom);
                    }
                  }}
                />
              </div>

              <div className={styles.filterField}>
                <label htmlFor="agenda-to-date">Até</label>
                <input
                  id="agenda-to-date"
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

              {!isBarberRole ? (
                <div className={styles.filterField}>
                  <label htmlFor="agenda-barber-filter">Barbeiro</label>
                  <select
                    id="agenda-barber-filter"
                    value={selectedBarberId}
                    onChange={(event) =>
                      setSelectedBarberId(event.target.value)
                    }
                  >
                    <option value="">Todos os barbeiros</option>
                    {barbers.map((barber) => (
                      <option key={barber.id} value={barber.id}>
                        {barber.name}
                        {!barber.active ? ' (inativo)' : ''}
                      </option>
                    ))}
                  </select>
                </div>
              ) : null}

              <div className={styles.filterField}>
                <label htmlFor="agenda-status-filter">Situação</label>
                <select
                  id="agenda-status-filter"
                  value={statusFilter}
                  onChange={(event) =>
                    setStatusFilter(event.target.value as StatusFilter)
                  }
                >
                  <option value="all">Todos</option>
                  <option value="confirmed">Confirmados</option>
                  <option value="completed">Concluídos</option>
                  <option value="cancelled">Cancelados</option>
                  <option value="no_show">Faltas</option>
                </select>
              </div>
            </div>
          </section>

          <div
            aria-label="Visões da agenda"
            className={styles.tabBar}
            role="tablist"
          >
            <button
              aria-selected={activeTab === 'appointments'}
              className={`${styles.tabButton} ${
                activeTab === 'appointments' ? styles.tabActive : ''
              }`}
              onClick={() => setActiveTab('appointments')}
              role="tab"
              type="button"
            >
              <span>Agendamentos</span>
              <span className={styles.tabCount}>
                {filteredAppointments.length}
              </span>
            </button>

            <button
              aria-selected={activeTab === 'blocks'}
              className={`${styles.tabButton} ${
                activeTab === 'blocks' ? styles.tabActive : ''
              }`}
              onClick={() => setActiveTab('blocks')}
              role="tab"
              type="button"
            >
              <span>Bloqueios e folgas</span>
              <span className={styles.tabCount}>{timeBlocks.length}</span>
            </button>
          </div>

          {actionError ? (
            <p className={styles.errorBanner} role="alert">
              {actionError}
            </p>
          ) : null}

          {actionSuccess ? (
            <p className={styles.successBanner} role="status">
              <Icon name="check" size={16} strokeWidth={1.7} />
              <span>{actionSuccess}</span>
            </p>
          ) : null}

          {loading ? (
            <div className={styles.loadingWrap}>
              <LoadingBlock label="Carregando agendamentos e bloqueios" />
            </div>
          ) : loadError ? (
            <Feedback
              title="Não foi possível carregar a agenda"
              description={loadError}
              onRetry={() => setRevision((value) => value + 1)}
            />
          ) : activeTab === 'appointments' ? (
            filteredAppointments.length === 0 ? (
              <section className={styles.emptyCard}>
                <div className={styles.emptyIcon} aria-hidden="true">
                  <Icon name="calendar" size={22} strokeWidth={1.6} />
                </div>
                <h2>
                  {appointments.length === 0
                    ? 'Nenhum agendamento neste período'
                    : 'Nenhum agendamento para o filtro selecionado'}
                </h2>
                <p>
                  {appointments.length === 0
                    ? 'Ajuste o intervalo de datas acima ou registre um encaixe manual para este período.'
                    : 'Limpe o filtro de situação para visualizar todos os atendimentos deste intervalo.'}
                </p>
                {appointments.length === 0 ? (
                  <button
                    className={styles.primaryButton}
                    disabled={editBlocked}
                    onClick={() => setManualDialogOpen(true)}
                    type="button"
                  >
                    <Icon name="plus" size={16} strokeWidth={1.8} />
                    <span>Registrar encaixe</span>
                  </button>
                ) : (
                  <button
                    className={styles.secondaryButton}
                    onClick={() => setStatusFilter('all')}
                    type="button"
                  >
                    Mostrar todos
                  </button>
                )}
              </section>
            ) : (
              <section
                aria-label="Lista de agendamentos"
                className={styles.appointmentsList}
              >
                {filteredAppointments.map((item) => {
                  const statusMeta = statusBadgeMeta(item.status);
                  const isBusy = busyAppointmentId === item.id;
                  const endTimeText = formatSaoPauloTime(item.endsAt);

                  return (
                    <article
                      key={item.id}
                      className={styles.appointmentCard}
                    >
                      <div className={styles.appointmentTop}>
                        <div className={styles.timeAndCode}>
                          <strong className={styles.dateHeading}>
                            {formatAppointmentDate(item.date)} · {item.time}
                            {endTimeText ? ` – ${endTimeText}` : ''}
                          </strong>
                          <span className={styles.bookingCode}>
                            {item.bookingCode}
                          </span>
                        </div>

                        <div className={styles.badgesRow}>
                          <span className={styles.sourceBadge}>
                            {item.source === 'public_online'
                              ? 'Online'
                              : 'Manual'}
                          </span>
                          <span
                            className={`${styles.statusBadge} ${statusMeta.className}`}
                          >
                            <span
                              className={styles.statusDot}
                              aria-hidden="true"
                            />
                            <span>{statusMeta.label}</span>
                          </span>
                        </div>
                      </div>

                      <div className={styles.appointmentGrid}>
                        <div className={styles.detailBlock}>
                          <span className={styles.detailLabel}>
                            Serviço e profissional
                          </span>
                          <strong className={styles.detailPrimary}>
                            {item.serviceName}
                          </strong>
                          <span className={styles.detailSecondary}>
                            {formatDurationMinutes(item.serviceDurationMinutes)}{' '}
                            · {formatCurrency(item.servicePriceMinor)} ·{' '}
                            {item.barberName}
                          </span>
                        </div>

                        <div className={styles.detailBlock}>
                          <span className={styles.detailLabel}>Cliente</span>
                          <strong className={styles.detailPrimary}>
                            {item.customerName}
                          </strong>
                          <div className={styles.customerContactRow}>
                            <a
                              className={styles.whatsappLink}
                              href={buildCustomerWhatsappUrl(
                                item.customerPhone,
                                item.customerName,
                                item.date,
                                item.time,
                              )}
                              rel="noopener noreferrer"
                              target="_blank"
                            >
                              <Icon name="phone" size={14} strokeWidth={1.7} />
                              <span>
                                {formatBrazilPhone(item.customerPhone)}
                              </span>
                            </a>
                            <span className={styles.customerEmail}>
                              {item.customerEmail}
                            </span>
                          </div>
                        </div>
                      </div>

                      {item.notes ? (
                        <p className={styles.notesLine}>
                          <strong>Observação:</strong> {item.notes}
                        </p>
                      ) : null}

                      {item.status === 'cancelled' &&
                      item.cancellationReason ? (
                        <p className={styles.cancelReasonLine}>
                          <strong>Motivo do cancelamento:</strong>{' '}
                          {item.cancellationReason}
                        </p>
                      ) : null}

                      {item.status === 'confirmed' ? (
                        <div className={styles.cardActions}>
                          <button
                            className={styles.successOutlineButton}
                            disabled={editBlocked || Boolean(busyAppointmentId)}
                            onClick={() =>
                              void handleQuickStatusChange(item, 'completed')
                            }
                            type="button"
                          >
                            <Icon name="check" size={15} strokeWidth={1.8} />
                            <span>{isBusy ? 'Salvando…' : 'Concluir'}</span>
                          </button>

                          <button
                            className={styles.secondaryButton}
                            disabled={editBlocked || Boolean(busyAppointmentId)}
                            onClick={() =>
                              void handleQuickStatusChange(item, 'no_show')
                            }
                            type="button"
                          >
                            <Icon name="alert" size={15} strokeWidth={1.7} />
                            <span>Marcar falta</span>
                          </button>

                          <button
                            className={styles.dangerOutlineButton}
                            disabled={editBlocked || Boolean(busyAppointmentId)}
                            onClick={(event) => {
                              cancelReturnFocusRef.current =
                                event.currentTarget;
                              setActionError(null);
                              setActionSuccess(null);
                              setCancelTarget(item);
                            }}
                            type="button"
                          >
                            <Icon name="close" size={15} strokeWidth={1.7} />
                            <span>Cancelar</span>
                          </button>
                        </div>
                      ) : null}
                    </article>
                  );
                })}
              </section>
            )
          ) : timeBlocks.length === 0 ? (
            <section className={styles.emptyCard}>
              <div className={styles.emptyIcon} aria-hidden="true">
                <Icon name="clock" size={22} strokeWidth={1.6} />
              </div>
              <h2>Nenhum bloqueio registrado neste período</h2>
              <p>
                Registre feriados, folgas, almoços extras ou compromissos para
                impedir agendamentos nesses horários.
              </p>
              <button
                className={styles.primaryButton}
                disabled={editBlocked}
                onClick={() => setBlockDialogOpen(true)}
                type="button"
              >
                <Icon name="plus" size={16} strokeWidth={1.8} />
                <span>Criar bloqueio</span>
              </button>
            </section>
          ) : (
            <section
              aria-label="Lista de bloqueios e folgas"
              className={styles.blocksList}
            >
              {timeBlocks.map((block) => {
                const scopeLabel = block.barberId
                  ? block.barberName ||
                    barbersById.get(block.barberId)?.name ||
                    'Barbeiro'
                  : 'Toda a barbearia';
                const canDelete =
                  !editBlocked &&
                  (!isBarberRole || block.barberId === ownBarberId);
                const isBusy = busyBlockId === block.id;

                return (
                  <article key={block.id} className={styles.blockCard}>
                    <div className={styles.blockMain}>
                      <div className={styles.blockScopeRow}>
                        <span
                          className={`${styles.scopeBadge} ${
                            !block.barberId ? styles.scopeShop : ''
                          }`}
                        >
                          {scopeLabel}
                        </span>
                        <span className={styles.blockRange}>
                          {formatSaoPauloDateTime(block.startsAt)} até{' '}
                          {formatSaoPauloDateTime(block.endsAt)}
                        </span>
                      </div>
                      <p className={styles.blockReason}>{block.reason}</p>
                    </div>

                    {canDelete ? (
                      <button
                        className={styles.dangerOutlineButton}
                        disabled={Boolean(busyBlockId)}
                        onClick={(event) => {
                          deleteBlockReturnFocusRef.current =
                            event.currentTarget;
                          setActionError(null);
                          setActionSuccess(null);
                          setDeleteBlockTarget(block);
                        }}
                        type="button"
                      >
                        <Icon name="trash" size={15} strokeWidth={1.6} />
                        <span>{isBusy ? 'Removendo…' : 'Remover'}</span>
                      </button>
                    ) : null}
                  </article>
                );
              })}
            </section>
          )}
        </>
      )}

      {manualDialogOpen ? (
        <ManualAppointmentDialog
          barbers={barbers}
          defaultDate={todayIso}
          isBarberRole={isBarberRole}
          ownBarberId={ownBarberId ?? null}
          ownBarberName={ownBarberName}
          returnFocusRef={manualButtonRef}
          services={services}
          session={session}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onClose={() => setManualDialogOpen(false)}
          onCreated={(created) => {
            setManualDialogOpen(false);
            setActiveTab('appointments');
            if (created.date >= fromDate && created.date <= toDate) {
              setAppointments((current) =>
                [...current, created].sort((a, b) =>
                  a.startsAt.localeCompare(b.startsAt),
                ),
              );
            } else {
              setFromDate(created.date);
              setToDate(created.date);
            }
            setActionSuccess(
              `Encaixe ${created.bookingCode} criado para ${created.customerName} em ${formatAppointmentDate(created.date)} às ${created.time}.`,
            );
          }}
          onSessionExpired={onSessionExpired}
        />
      ) : null}

      {blockDialogOpen ? (
        <TimeBlockDialog
          barbers={barbers}
          defaultDate={todayIso}
          isBarberRole={isBarberRole}
          ownBarberId={ownBarberId ?? null}
          ownBarberName={ownBarberName}
          returnFocusRef={newBlockButtonRef}
          session={session}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onClose={() => setBlockDialogOpen(false)}
          onCreated={(created) => {
            setBlockDialogOpen(false);
            setActiveTab('blocks');
            setTimeBlocks((current) =>
              [...current, created].sort((a, b) =>
                a.startsAt.localeCompare(b.startsAt),
              ),
            );
            setRevision((value) => value + 1);
            setActionSuccess(`Bloqueio "${created.reason}" registrado.`);
          }}
          onSessionExpired={onSessionExpired}
        />
      ) : null}

      {cancelTarget ? (
        <CancelAppointmentDialog
          appointment={cancelTarget}
          returnFocusRef={cancelReturnFocusRef}
          session={session}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onCancelled={(updated) => {
            setAppointments((current) =>
              current.map((item) => (item.id === updated.id ? updated : item)),
            );
            setCancelTarget(null);
            setActionSuccess(
              `Agendamento ${updated.bookingCode} de ${updated.customerName} cancelado.`,
            );
          }}
          onClose={() => setCancelTarget(null)}
          onSessionExpired={onSessionExpired}
        />
      ) : null}

      {deleteBlockTarget ? (
        <DeleteTimeBlockDialog
          block={deleteBlockTarget}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onClose={() => setDeleteBlockTarget(null)}
          onDeleted={(deletedId) => {
            setBusyBlockId(null);
            setTimeBlocks((current) =>
              current.filter((item) => item.id !== deletedId),
            );
            setDeleteBlockTarget(null);
            setActionSuccess('Bloqueio de horário removido.');
          }}
          onSessionExpired={onSessionExpired}
          returnFocusRef={deleteBlockReturnFocusRef}
          session={session}
        />
      ) : null}
    </div>
  );
}

type ManualAppointmentDialogProps = {
  session: Session;
  services: BarbershopServiceItem[];
  barbers: BarbershopBarberItem[];
  isBarberRole: boolean;
  ownBarberId: string | null;
  ownBarberName: string;
  defaultDate: string;
  returnFocusRef: RefObject<HTMLButtonElement | null>;
  onClose: () => void;
  onCreated: (created: BarbershopAppointmentItem) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function ManualAppointmentDialog({
  session,
  services,
  barbers,
  isBarberRole,
  ownBarberId,
  ownBarberName,
  defaultDate,
  returnFocusRef,
  onClose,
  onCreated,
  onBlockedError,
  onSessionExpired,
}: ManualAppointmentDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const serviceSelectRef = useRef<HTMLSelectElement>(null);

  const activeServices = useMemo(
    () => services.filter((item) => item.active),
    [services],
  );
  const activeBarbers = useMemo(
    () => barbers.filter((item) => item.active),
    [barbers],
  );

  const [serviceId, setServiceId] = useState(activeServices[0]?.id ?? '');
  const eligibleBarbers = useMemo(() => {
    if (!serviceId) return activeBarbers;
    return activeBarbers.filter(
      (barber) => barber.allServices || barber.serviceIds.includes(serviceId),
    );
  }, [activeBarbers, serviceId]);

  const [barberId, setBarberId] = useState(() =>
    isBarberRole
      ? (ownBarberId ?? '')
      : (activeBarbers.find(
          (b) =>
            !activeServices[0] ||
            b.allServices ||
            b.serviceIds.includes(activeServices[0].id),
        )?.id ?? ''),
  );
  const [date, setDate] = useState(defaultDate);
  const [time, setTime] = useState('14:00');
  const [customerName, setCustomerName] = useState('');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState('');
  const [notes, setNotes] = useState('');

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const errorId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    serviceSelectRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  function handleServiceChange(nextServiceId: string) {
    setServiceId(nextServiceId);
    setError(null);
    if (!isBarberRole) {
      const nextEligible = activeBarbers.filter(
        (b) => b.allServices || b.serviceIds.includes(nextServiceId),
      );
      if (!nextEligible.some((b) => b.id === barberId)) {
        setBarberId(nextEligible[0]?.id ?? '');
      }
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const targetBarberId = isBarberRole ? (ownBarberId ?? '') : barberId;
    const cleanName = customerName.trim();
    const phoneDigits = digitsOnly(customerPhone);
    const cleanEmail = customerEmail.trim();
    const cleanNotes = notes.trim();

    if (!serviceId) {
      setError('Selecione um serviço ativo.');
      return;
    }
    if (!targetBarberId) {
      setError('Selecione um barbeiro disponível para este serviço.');
      return;
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
      setError('Informe a data do atendimento.');
      return;
    }
    if (!/^\d{2}:\d{2}$/.test(time)) {
      setError('Informe o horário do atendimento.');
      return;
    }
    if (cleanName.length < 2 || cleanName.length > 140) {
      setError('Informe o nome do cliente (entre 2 e 140 caracteres).');
      return;
    }
    if (phoneDigits.length < 10 || phoneDigits.length > 11) {
      setError('Informe um telefone ou WhatsApp válido com DDD.');
      return;
    }
    if (!cleanEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(cleanEmail)) {
      setError('Informe um e-mail válido do cliente.');
      return;
    }
    if (cleanNotes.length > 400) {
      setError('As observações devem ter no máximo 400 caracteres.');
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      const created = await createManualAppointment(session, {
        serviceId,
        barberId: targetBarberId,
        date,
        time,
        customerName: cleanName,
        customerPhone: formatBrazilPhone(phoneDigits),
        customerEmail: cleanEmail,
        notes: cleanNotes || null,
      });
      onCreated(created);
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        await onBlockedError();
      }
      setError(errorMessage(cause));
    } finally {
      setSubmitting(false);
    }
  }

  const missingPrerequisites =
    activeServices.length === 0 ||
    (!isBarberRole && eligibleBarbers.length === 0);

  return (
    <dialog
      aria-labelledby="manual-appointment-title"
      className={styles.dialog}
      onCancel={(event) => {
        if (submitting) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (!submitting) handleBackdropClick(event, onClose);
      }}
      ref={dialogRef}
    >
      <header className={styles.dialogHeader}>
        <div>
          <p>AGENDAMENTO MANUAL</p>
          <h2 id="manual-appointment-title">Novo encaixe</h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.dialogClose}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </header>

      <form
        className={styles.dialogForm}
        noValidate
        onSubmit={(event) => void handleSubmit(event)}
        aria-describedby={error ? errorId : undefined}
      >
        {activeServices.length === 0 ? (
          <p className={styles.warningNote} role="status">
            Cadastre e ative pelo menos um serviço antes de lançar um encaixe.
          </p>
        ) : null}

        <div className={styles.rowTwo}>
          <div className={styles.field}>
            <label htmlFor="manual-service">Serviço</label>
            <select
              id="manual-service"
              ref={serviceSelectRef}
              value={serviceId}
              onChange={(event) => handleServiceChange(event.target.value)}
              disabled={submitting || activeServices.length === 0}
            >
              {activeServices.map((service) => (
                <option key={service.id} value={service.id}>
                  {service.name} ({formatDurationMinutes(service.durationMinutes)}{' '}
                  · {formatCurrency(service.priceMinor)})
                </option>
              ))}
            </select>
          </div>

          <div className={styles.field}>
            <label htmlFor="manual-barber">Barbeiro</label>
            {isBarberRole ? (
              <input
                id="manual-barber"
                readOnly
                type="text"
                value={ownBarberName}
              />
            ) : (
              <select
                id="manual-barber"
                value={barberId}
                onChange={(event) => {
                  setBarberId(event.target.value);
                  setError(null);
                }}
                disabled={submitting || eligibleBarbers.length === 0}
              >
                {eligibleBarbers.length === 0 ? (
                  <option value="">Nenhum barbeiro vinculado</option>
                ) : (
                  eligibleBarbers.map((barber) => (
                    <option key={barber.id} value={barber.id}>
                      {barber.name}
                    </option>
                  ))
                )}
              </select>
            )}
          </div>
        </div>

        <div className={styles.rowTwo}>
          <div className={styles.field}>
            <label htmlFor="manual-date">Data</label>
            <input
              id="manual-date"
              type="date"
              required
              value={date}
              onChange={(event) => {
                setDate(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="manual-time">Horário</label>
            <input
              id="manual-time"
              type="time"
              required
              value={time}
              onChange={(event) => {
                setTime(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>
        </div>

        <div className={styles.field}>
          <label htmlFor="manual-customer-name">Nome do cliente</label>
          <input
            id="manual-customer-name"
            type="text"
            maxLength={140}
            required
            placeholder="Ex.: João Pedro Silva"
            value={customerName}
            onChange={(event) => {
              setCustomerName(event.target.value);
              setError(null);
            }}
            disabled={submitting}
          />
        </div>

        <div className={styles.rowTwo}>
          <div className={styles.field}>
            <label htmlFor="manual-customer-phone">WhatsApp / telefone</label>
            <input
              id="manual-customer-phone"
              type="tel"
              inputMode="tel"
              required
              placeholder="(11) 99999-9999"
              value={customerPhone}
              onChange={(event) => {
                setCustomerPhone(formatBrazilPhone(event.target.value));
                setError(null);
              }}
              disabled={submitting}
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="manual-customer-email">E-mail do cliente</label>
            <input
              id="manual-customer-email"
              type="email"
              maxLength={320}
              autoCapitalize="none"
              spellCheck={false}
              required
              placeholder="cliente@exemplo.com"
              value={customerEmail}
              onChange={(event) => {
                setCustomerEmail(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>
        </div>

        <div className={styles.field}>
          <label htmlFor="manual-notes">Observações (opcional)</label>
          <textarea
            id="manual-notes"
            rows={2}
            maxLength={400}
            placeholder="Preferência de corte ou anotação interna."
            value={notes}
            onChange={(event) => {
              setNotes(event.target.value);
              setError(null);
            }}
            disabled={submitting}
          />
        </div>

        {error ? (
          <p className={styles.errorBanner} id={errorId} role="alert">
            {error}
          </p>
        ) : null}

        <div className={styles.dialogActions}>
          <button
            className={styles.secondaryButton}
            disabled={submitting}
            onClick={onClose}
            type="button"
          >
            Cancelar
          </button>
          <button
            className={styles.primaryButton}
            disabled={submitting || missingPrerequisites}
            type="submit"
          >
            {submitting ? 'Salvando…' : 'Confirmar encaixe'}
          </button>
        </div>
      </form>
    </dialog>
  );
}

type TimeBlockDialogProps = {
  session: Session;
  barbers: BarbershopBarberItem[];
  isBarberRole: boolean;
  ownBarberId: string | null;
  ownBarberName: string;
  defaultDate: string;
  returnFocusRef: RefObject<HTMLButtonElement | null>;
  onClose: () => void;
  onCreated: (created: TimeBlockItem) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function TimeBlockDialog({
  session,
  barbers,
  isBarberRole,
  ownBarberId,
  ownBarberName,
  defaultDate,
  returnFocusRef,
  onClose,
  onCreated,
  onBlockedError,
  onSessionExpired,
}: TimeBlockDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const reasonInputRef = useRef<HTMLInputElement>(null);

  const [scope, setScope] = useState<'shop' | 'barber'>(
    isBarberRole ? 'barber' : 'shop',
  );
  const [barberId, setBarberId] = useState(() =>
    isBarberRole ? (ownBarberId ?? '') : (barbers[0]?.id ?? ''),
  );
  const [startDate, setStartDate] = useState(defaultDate);
  const [startTime, setStartTime] = useState('12:00');
  const [endDate, setEndDate] = useState(defaultDate);
  const [endTime, setEndTime] = useState('14:00');
  const [reason, setReason] = useState('');

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const errorId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    reasonInputRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const cleanReason = reason.trim();
    if (cleanReason.length < 2 || cleanReason.length > 200) {
      setError('Informe o motivo do bloqueio (entre 2 e 200 caracteres).');
      return;
    }
    if (!startDate || !startTime || !endDate || !endTime) {
      setError('Informe data e horário de início e término do bloqueio.');
      return;
    }

    const startsAt = `${startDate}T${startTime}:00-03:00`;
    const endsAt = `${endDate}T${endTime}:00-03:00`;

    if (new Date(endsAt).getTime() <= new Date(startsAt).getTime()) {
      setError('O término do bloqueio deve ser depois do início.');
      return;
    }

    const targetBarberId = isBarberRole
      ? ownBarberId
      : scope === 'shop'
        ? null
        : barberId;

    if ((isBarberRole || scope === 'barber') && !targetBarberId) {
      setError('Selecione um barbeiro para este bloqueio.');
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      const created = await createTimeBlock(session, {
        barberId: targetBarberId ?? null,
        startsAt,
        endsAt,
        reason: cleanReason,
      });
      onCreated(created);
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        await onBlockedError();
      }
      setError(errorMessage(cause));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <dialog
      aria-labelledby="time-block-dialog-title"
      className={styles.dialog}
      onCancel={(event) => {
        if (submitting) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (!submitting) handleBackdropClick(event, onClose);
      }}
      ref={dialogRef}
    >
      <header className={styles.dialogHeader}>
        <div>
          <p>BLOQUEIO DE AGENDA</p>
          <h2 id="time-block-dialog-title">Novo bloqueio ou folga</h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.dialogClose}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </header>

      <form
        className={styles.dialogForm}
        noValidate
        onSubmit={(event) => void handleSubmit(event)}
        aria-describedby={error ? errorId : undefined}
      >
        <div className={styles.field}>
          <label htmlFor="block-scope">Alcance do bloqueio</label>
          {isBarberRole ? (
            <input
              id="block-scope"
              readOnly
              type="text"
              value={`Somente sua agenda (${ownBarberName})`}
            />
          ) : (
            <div
              aria-label="Alcance do bloqueio"
              className={styles.segmented}
              role="radiogroup"
            >
              <button
                aria-checked={scope === 'shop'}
                className={`${styles.segmentOption} ${
                  scope === 'shop' ? styles.segmentOptionSelected : ''
                }`}
                disabled={submitting}
                onClick={() => {
                  setScope('shop');
                  setError(null);
                }}
                role="radio"
                type="button"
              >
                Toda a barbearia
              </button>
              <button
                aria-checked={scope === 'barber'}
                className={`${styles.segmentOption} ${
                  scope === 'barber' ? styles.segmentOptionSelected : ''
                }`}
                disabled={submitting || barbers.length === 0}
                onClick={() => {
                  setScope('barber');
                  setError(null);
                }}
                role="radio"
                type="button"
              >
                Barbeiro específico
              </button>
            </div>
          )}
        </div>

        {!isBarberRole && scope === 'barber' ? (
          <div className={styles.field}>
            <label htmlFor="block-barber">Barbeiro</label>
            <select
              id="block-barber"
              value={barberId}
              onChange={(event) => {
                setBarberId(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            >
              {barbers.map((barber) => (
                <option key={barber.id} value={barber.id}>
                  {barber.name}
                  {!barber.active ? ' (inativo)' : ''}
                </option>
              ))}
            </select>
          </div>
        ) : null}

        <div className={styles.rowTwo}>
          <div className={styles.field}>
            <label htmlFor="block-start-date">Data inicial</label>
            <input
              id="block-start-date"
              type="date"
              required
              value={startDate}
              onChange={(event) => {
                const next = event.target.value;
                setStartDate(next);
                if (next && endDate < next) setEndDate(next);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="block-start-time">Hora inicial</label>
            <input
              id="block-start-time"
              type="time"
              required
              value={startTime}
              onChange={(event) => {
                setStartTime(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>
        </div>

        <div className={styles.rowTwo}>
          <div className={styles.field}>
            <label htmlFor="block-end-date">Data final</label>
            <input
              id="block-end-date"
              min={startDate}
              type="date"
              required
              value={endDate}
              onChange={(event) => {
                setEndDate(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="block-end-time">Hora final</label>
            <input
              id="block-end-time"
              type="time"
              required
              value={endTime}
              onChange={(event) => {
                setEndTime(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>
        </div>

        <div className={styles.field}>
          <label htmlFor="block-reason">Motivo</label>
          <input
            id="block-reason"
            ref={reasonInputRef}
            type="text"
            maxLength={200}
            required
            placeholder="Ex.: Feriado, Consulta médica ou Folga"
            value={reason}
            onChange={(event) => {
              setReason(event.target.value);
              setError(null);
            }}
            disabled={submitting}
          />
          <p className={styles.fieldHint}>
            Horários considerados no fuso de Brasília (-03:00).
          </p>
        </div>

        {error ? (
          <p className={styles.errorBanner} id={errorId} role="alert">
            {error}
          </p>
        ) : null}

        <div className={styles.dialogActions}>
          <button
            className={styles.secondaryButton}
            disabled={submitting}
            onClick={onClose}
            type="button"
          >
            Cancelar
          </button>
          <button
            className={styles.primaryButton}
            disabled={submitting}
            type="submit"
          >
            {submitting ? 'Salvando…' : 'Salvar bloqueio'}
          </button>
        </div>
      </form>
    </dialog>
  );
}

type CancelAppointmentDialogProps = {
  session: Session;
  appointment: BarbershopAppointmentItem;
  returnFocusRef: RefObject<HTMLElement | null>;
  onClose: () => void;
  onCancelled: (updated: BarbershopAppointmentItem) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function CancelAppointmentDialog({
  session,
  appointment,
  returnFocusRef,
  onClose,
  onCancelled,
  onBlockedError,
  onSessionExpired,
}: CancelAppointmentDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const reasonRef = useRef<HTMLTextAreaElement>(null);
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    reasonRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  async function handleConfirm(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    if (reason.trim().length > 300) {
      setError('O motivo deve ter no máximo 300 caracteres.');
      return;
    }

    setBusy(true);
    setError(null);
    try {
      const updated = await updateAppointmentStatus(session, appointment.id, {
        status: 'cancelled',
        reason: reason.trim() || null,
      });
      onCancelled(updated);
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        await onBlockedError();
      }
      setError(errorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <dialog
      aria-labelledby="cancel-appointment-title"
      className={styles.confirmDialog}
      onCancel={(event) => {
        if (busy) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (!busy) handleBackdropClick(event, onClose);
      }}
      ref={dialogRef}
    >
      <div className={styles.dialogHeader}>
        <div>
          <p>CANCELAMENTO DE HORÁRIO</p>
          <h2 id="cancel-appointment-title">Cancelar agendamento</h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.dialogClose}
          disabled={busy}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </div>

      <form
        className={styles.dialogForm}
        noValidate
        onSubmit={(event) => void handleConfirm(event)}
      >
        <p className={styles.dialogBody}>
          Deseja cancelar o atendimento{' '}
          <strong>{appointment.bookingCode}</strong> de{' '}
          <strong>{appointment.customerName}</strong> (
          {formatAppointmentDate(appointment.date)} às {appointment.time})? O
          horário voltará a ficar livre na agenda.
        </p>

        <div className={styles.field}>
          <label htmlFor="cancel-appointment-reason">
            Motivo do cancelamento (opcional)
          </label>
          <textarea
            id="cancel-appointment-reason"
            maxLength={300}
            placeholder="Ex.: Cliente pediu remarcação por telefone."
            ref={reasonRef}
            rows={2}
            value={reason}
            onChange={(event) => {
              setReason(event.target.value);
              setError(null);
            }}
            disabled={busy}
          />
        </div>

        {error ? (
          <p className={styles.errorBanner} role="alert">
            {error}
          </p>
        ) : null}

        <div className={styles.dialogActions}>
          <button
            className={styles.secondaryButton}
            disabled={busy}
            onClick={onClose}
            type="button"
          >
            Voltar
          </button>
          <button
            className={styles.dangerButton}
            disabled={busy}
            type="submit"
          >
            {busy ? 'Cancelando…' : 'Confirmar cancelamento'}
          </button>
        </div>
      </form>
    </dialog>
  );
}

type DeleteTimeBlockDialogProps = {
  session: Session;
  block: TimeBlockItem;
  returnFocusRef: RefObject<HTMLElement | null>;
  onClose: () => void;
  onDeleted: (blockId: string) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function DeleteTimeBlockDialog({
  session,
  block,
  returnFocusRef,
  onClose,
  onDeleted,
  onBlockedError,
  onSessionExpired,
}: DeleteTimeBlockDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const cancelButtonRef = useRef<HTMLButtonElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    cancelButtonRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  async function handleConfirm() {
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      await deleteTimeBlock(session, block.id);
      onDeleted(block.id);
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        await onBlockedError();
      }
      setError(errorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <dialog
      aria-labelledby="delete-block-title"
      className={styles.confirmDialog}
      onCancel={(event) => {
        if (busy) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (!busy) handleBackdropClick(event, onClose);
      }}
      ref={dialogRef}
    >
      <div className={styles.dialogHeader}>
        <div>
          <p>BLOQUEIO DE AGENDA</p>
          <h2 id="delete-block-title">Remover bloqueio</h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.dialogClose}
          disabled={busy}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </div>

      <div className={styles.dialogForm}>
        <p className={styles.dialogBody}>
          Deseja remover o bloqueio <strong>{block.reason}</strong> (
          {formatSaoPauloDateTime(block.startsAt)} até{' '}
          {formatSaoPauloDateTime(block.endsAt)})? Os horários voltarão a ficar
          disponíveis conforme o expediente.
        </p>

        {error ? (
          <p className={styles.errorBanner} role="alert">
            {error}
          </p>
        ) : null}

        <div className={styles.dialogActions}>
          <button
            className={styles.secondaryButton}
            disabled={busy}
            onClick={onClose}
            ref={cancelButtonRef}
            type="button"
          >
            Voltar
          </button>
          <button
            className={styles.dangerButton}
            disabled={busy}
            onClick={() => void handleConfirm()}
            type="button"
          >
            {busy ? 'Removendo…' : 'Remover bloqueio'}
          </button>
        </div>
      </div>
    </dialog>
  );
}
