import { useEffect, useState, type CSSProperties } from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import { digitsOnly, formatBrazilPhone } from '../auth/document';
import {
  ACCENT_ON_COLOR,
  resolveAccentColor,
} from '../barbershop/accentPalette';
import {
  buildInstagramUrl,
  buildWhatsappUrl,
  cleanInstagramHandle,
  DAY_OF_WEEK_LIST,
  formatDayHoursSummary,
  formatDurationMinutes,
  getInitials,
  normalizeWeekDays,
} from '../barbershop/catalogHelpers';
import { formatCurrency } from '../platform/overview/components/overviewFormat';
import {
  getPublicBarbershop,
  type PublicBarberItem,
  type PublicBarbershopProfile,
  type PublicServiceItem,
} from './publicApi';
import { PublicBookingSection } from './PublicBookingSection';
import {
  computeBrasiliaOpenStatus,
  getBrasiliaTimeInfo,
} from './publicHours';
import styles from './PublicBarbershopPage.module.css';

type PublicBarbershopPageProps = {
  slug: string;
  initialBookingToken?: string | null;
  onBookingTokenChange?: (token: string | null) => void;
};

type PublicErrorKind = 'not_found' | 'unavailable' | 'other';

function classifyPublicError(error: unknown): {
  kind: PublicErrorKind;
  message: string;
} {
  if (error instanceof HttpError) {
    if (error.status === 404) {
      return {
        kind: 'not_found',
        message: 'Barbearia não encontrada.',
      };
    }
    if (
      error.status === 503 ||
      error.code === 'BARBERSHOP_UNAVAILABLE'
    ) {
      return {
        kind: 'unavailable',
        message: 'Página temporariamente indisponível.',
      };
    }
  }
  return {
    kind: 'other',
    message: errorMessage(error),
  };
}

function formatPublicBarberServices(
  barber: PublicBarberItem,
  servicesById: Map<string, PublicServiceItem>,
): string {
  if (barber.allServices) return 'Realiza todos os serviços';
  const names = barber.serviceIds
    .map((id) => servicesById.get(id)?.name)
    .filter((item): item is string => Boolean(item));
  if (names.length === 0) return 'Serviços sob consulta';
  if (names.length <= 3) return names.join(' · ');
  return `${names.slice(0, 2).join(' · ')} e +${names.length - 2}`;
}

export function PublicBarbershopPage({
  slug,
  initialBookingToken,
  onBookingTokenChange,
}: PublicBarbershopPageProps) {
  const [data, setData] = useState<PublicBarbershopProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorState, setErrorState] = useState<{
    kind: PublicErrorKind;
    message: string;
  } | null>(null);
  const [revision, setRevision] = useState(0);
  const [selectedBarberId, setSelectedBarberId] = useState<string | null>(null);
  const [bookingServiceId, setBookingServiceId] = useState<string | null>(null);
  const [bookingBarberId, setBookingBarberId] = useState<string | null>(null);
  const [preselectVersion, setPreselectVersion] = useState(0);
  const [logoLoadFailed, setLogoLoadFailed] = useState(false);
  const [failedBarberAvatars, setFailedBarberAvatars] = useState<Set<string>>(
    () => new Set(),
  );
  const [clockTick, setClockTick] = useState(() => Date.now());

  const cleanSlug = slug.trim();
  const hasInvalidPath = !cleanSlug || cleanSlug.includes('/');
  const hasInitialToken = Boolean(initialBookingToken?.trim());

  useEffect(() => {
    if (hasInvalidPath) {
      setLoading(false);
      setData(null);
      setErrorState({
        kind: 'not_found',
        message: 'Barbearia não encontrada.',
      });
      return;
    }

    const controller = new AbortController();
    setLoading(true);
    setErrorState(null);
    setSelectedBarberId(null);
    setLogoLoadFailed(false);
    setFailedBarberAvatars(new Set());

    getPublicBarbershop(cleanSlug, controller.signal)
      .then((profile) => {
        if (!controller.signal.aborted) {
          setData(profile);
        }
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        setData(null);
        setErrorState(classifyPublicError(cause));
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      });

    return () => controller.abort();
  }, [cleanSlug, hasInvalidPath, revision]);

  useEffect(() => {
    const intervalId = window.setInterval(() => {
      setClockTick(Date.now());
    }, 60_000);
    return () => window.clearInterval(intervalId);
  }, []);

  useEffect(() => {
    const previousTitle = document.title;
    if (data) {
      document.title = `${data.name} · ${data.city} - ${data.state}`;
    } else if (errorState?.kind === 'not_found') {
      document.title = 'Barbearia não encontrada';
    } else if (errorState?.kind === 'unavailable') {
      document.title = 'Página temporariamente indisponível';
    }
    return () => {
      document.title = previousTitle;
    };
  }, [data, errorState]);

  useEffect(() => {
    if (!data || !hasInitialToken) return;
    const element = document.getElementById('public-booking');
    if (element) {
      element.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }, [data, hasInitialToken]);

  if (loading) {
    return (
      <main className={styles.statePage}>
        <div className={styles.stateContainer}>
          <LoadingBlock label="Carregando página da barbearia" />
        </div>
      </main>
    );
  }

  if (errorState?.kind === 'not_found') {
    return (
      <main className={styles.statePage}>
        <section className={styles.statusCard} aria-labelledby="public-404-title">
          <div className={styles.statusIcon} aria-hidden="true">
            <Icon name="mapPin" size={22} strokeWidth={1.6} />
          </div>
          <h1 id="public-404-title">Barbearia não encontrada</h1>
          <p>
            Não encontramos nenhuma barbearia no endereço{' '}
            <span className={styles.monoInline}>/b/{cleanSlug}</span>. Confira se
            o link está completo ou peça o endereço atualizado diretamente ao
            estabelecimento.
          </p>
        </section>
      </main>
    );
  }

  if (errorState?.kind === 'unavailable') {
    return (
      <main className={styles.statePage}>
        <section
          className={styles.statusCard}
          aria-labelledby="public-503-title"
        >
          <div className={styles.statusIcon} aria-hidden="true">
            <Icon name="clock" size={22} strokeWidth={1.6} />
          </div>
          <h1 id="public-503-title">Página temporariamente indisponível</h1>
          <p>
            Esta página não está disponível para visualização no momento. Tente
            novamente em instantes.
          </p>
          <button
            className={styles.retryButton}
            onClick={() => setRevision((value) => value + 1)}
            type="button"
          >
            <Icon name="refresh" size={16} strokeWidth={1.6} />
            <span>Tentar novamente</span>
          </button>
        </section>
      </main>
    );
  }

  if (errorState || !data) {
    return (
      <main className={styles.statePage}>
        <div className={styles.stateContainer}>
          <Feedback
            title="Não foi possível abrir esta página"
            description={
              errorState?.message ??
              'Não foi possível carregar as informações da barbearia.'
            }
            onRetry={() => setRevision((value) => value + 1)}
          />
        </div>
      </main>
    );
  }

  const accent = resolveAccentColor(data.accentColor);
  const pageStyle = {
    '--shop-accent': accent.hex,
    '--shop-accent-hover': accent.hover,
    '--shop-on-accent': ACCENT_ON_COLOR,
  } as CSSProperties;

  const now = new Date(clockTick);
  const { dayOfWeek: todayBrasilia } = getBrasiliaTimeInfo(now);
  const liveStatus = data.hoursConfigured
    ? computeBrasiliaOpenStatus(data.businessHours, now)
    : null;

  const cleanInstagram = cleanInstagramHandle(data.instagramHandle);
  const cityState = `${data.city} - ${data.state}`;
  const locationHeadline = data.neighborhood
    ? `${data.neighborhood} · ${cityState}`
    : cityState;

  const servicesById = new Map(data.services.map((item) => [item.id, item]));
  const selectedBarber =
    selectedBarberId !== null
      ? (data.barbers.find((item) => item.id === selectedBarberId) ?? null)
      : null;

  const visibleServices = selectedBarber
    ? selectedBarber.allServices
      ? data.services
      : data.services.filter((service) =>
          selectedBarber.serviceIds.includes(service.id),
        )
    : data.services;

  const normalizedShopHours = normalizeWeekDays(data.businessHours);
  const formattedPhone = formatBrazilPhone(data.phone) || data.phone;
  const phoneDigits = digitsOnly(data.phone);
  const telHref =
    phoneDigits.length >= 10 && phoneDigits.length <= 11
      ? `tel:+55${phoneDigits}`
      : `tel:${phoneDigits}`;

  const fullAddressLines = [
    data.addressLine?.trim() || null,
    [data.neighborhood?.trim(), cityState].filter(Boolean).join(' · '),
  ].filter((line): line is string => Boolean(line));

  const canBookOnline =
    data.hoursConfigured && data.services.length > 0 && data.barbers.length > 0;
  const showBookingSection = canBookOnline || hasInitialToken;
  const showLogoImage = Boolean(data.logoUrl) && !logoLoadFailed;

  function scrollToBookingSection() {
    const element = document.getElementById('public-booking');
    if (element) {
      element.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }

  function handleSelectBarberFilter(barberId: string | null) {
    setSelectedBarberId(barberId);
  }

  function handleQuickBookService(serviceId: string) {
    setBookingServiceId(serviceId);
    setBookingBarberId(selectedBarberId);
    setPreselectVersion((value) => value + 1);
    window.requestAnimationFrame(scrollToBookingSection);
  }

  const bookingBlock = showBookingSection ? (
    <PublicBookingSection
      barbershop={data}
      initialToken={initialBookingToken}
      onTokenChange={onBookingTokenChange}
      preselectedBarberId={bookingBarberId}
      preselectedServiceId={bookingServiceId}
      preselectVersion={preselectVersion}
    />
  ) : null;

  return (
    <div className={styles.page} style={pageStyle}>
      <div className={styles.container}>
        <header className={styles.heroCard}>
          <div className={styles.heroTop}>
            <div className={styles.heroIdentity}>
              {showLogoImage ? (
                <img
                  alt={`Logotipo da barbearia ${data.name}`}
                  className={styles.logoImage}
                  onError={() => setLogoLoadFailed(true)}
                  src={data.logoUrl ?? undefined}
                />
              ) : (
                <div className={styles.monogram} aria-hidden="true">
                  {getInitials(data.name)}
                </div>
              )}

              <div className={styles.titleBlock}>
                <p className={styles.locationLine}>
                  <Icon name="mapPin" size={14} strokeWidth={1.7} />
                  <span>{locationHeadline}</span>
                </p>
                <h1>{data.name}</h1>
              </div>
            </div>

            {liveStatus ? (
              <div
                className={`${styles.livePill} ${
                  liveStatus.state === 'open'
                    ? styles.livePillOpen
                    : liveStatus.state === 'break'
                      ? styles.livePillBreak
                      : styles.livePillClosed
                }`}
                role="status"
              >
                <span className={styles.liveDot} aria-hidden="true" />
                <span>{liveStatus.label}</span>
              </div>
            ) : null}
          </div>

          {data.description ? (
            <p className={styles.description}>{data.description}</p>
          ) : null}

          <div className={styles.heroActions}>
            {canBookOnline ? (
              <a
                className={styles.bookingButton}
                href="#public-booking"
                onClick={(event) => {
                  event.preventDefault();
                  scrollToBookingSection();
                }}
              >
                <Icon name="calendar" size={16} strokeWidth={1.7} />
                <span>Agendar horário</span>
              </a>
            ) : null}

            <a
              className={
                canBookOnline
                  ? styles.secondaryHeroButton
                  : styles.whatsappButton
              }
              href={buildWhatsappUrl(data.phone, data.name)}
              rel="noopener noreferrer"
              target="_blank"
            >
              <Icon name="phone" size={16} strokeWidth={1.7} />
              <span>Falar no WhatsApp</span>
            </a>

            {cleanInstagram ? (
              <a
                className={styles.instagramButton}
                href={buildInstagramUrl(cleanInstagram)}
                rel="noopener noreferrer"
                target="_blank"
              >
                <Icon name="instagram" size={16} strokeWidth={1.6} />
                <span>Instagram</span>
                <span className={styles.instagramHandle}>
                  @{cleanInstagram}
                </span>
              </a>
            ) : null}
          </div>
        </header>

        {hasInitialToken ? bookingBlock : null}

        <section
          aria-labelledby="public-services-heading"
          className={styles.sectionCard}
          id="public-services"
        >
          <div className={styles.sectionHeader}>
            <div>
              <h2 id="public-services-heading">Serviços</h2>
              <p className={styles.sectionSub}>
                {selectedBarber
                  ? `Atendimentos realizados por ${selectedBarber.name}`
                  : 'Valores e duração média de cada atendimento'}
              </p>
            </div>
            <span className={styles.countLabel}>
              {visibleServices.length}{' '}
              {visibleServices.length === 1 ? 'serviço' : 'serviços'}
            </span>
          </div>

          {data.barbers.length > 0 && data.services.length > 0 ? (
            <div
              aria-label="Filtrar serviços por profissional"
              className={styles.filterBar}
              role="group"
            >
              <button
                aria-pressed={selectedBarberId === null}
                className={`${styles.filterPill} ${
                  selectedBarberId === null ? styles.filterPillActive : ''
                }`}
                onClick={() => handleSelectBarberFilter(null)}
                type="button"
              >
                Todos
              </button>
              {data.barbers.map((barber) => {
                const isSelected = selectedBarberId === barber.id;
                return (
                  <button
                    key={barber.id}
                    aria-pressed={isSelected}
                    className={`${styles.filterPill} ${
                      isSelected ? styles.filterPillActive : ''
                    }`}
                    onClick={() => handleSelectBarberFilter(barber.id)}
                    type="button"
                  >
                    {barber.name}
                  </button>
                );
              })}
            </div>
          ) : null}

          {data.services.length === 0 ? (
            <p className={styles.emptyNote}>
              Nenhum serviço cadastrado ainda.
            </p>
          ) : visibleServices.length === 0 ? (
            <div className={styles.emptyFiltered}>
              <p>
                {selectedBarber?.name} ainda não possui serviços específicos
                vinculados.
              </p>
              <button
                className={styles.clearFilterButton}
                onClick={() => handleSelectBarberFilter(null)}
                type="button"
              >
                Mostrar todos os serviços
              </button>
            </div>
          ) : (
            <ul className={styles.servicesList}>
              {visibleServices.map((service) => (
                <li key={service.id} className={styles.serviceRow}>
                  <div className={styles.serviceInfo}>
                    <h3>{service.name}</h3>
                    {service.description ? (
                      <p>{service.description}</p>
                    ) : null}
                  </div>

                  <div className={styles.serviceMeta}>
                    <span className={styles.serviceDuration}>
                      <Icon name="clock" size={14} strokeWidth={1.6} />
                      <span>
                        {formatDurationMinutes(service.durationMinutes)}
                      </span>
                    </span>
                    <strong className={styles.servicePrice}>
                      {formatCurrency(service.priceMinor)}
                    </strong>
                    {canBookOnline ? (
                      <button
                        className={styles.serviceBookButton}
                        onClick={() => handleQuickBookService(service.id)}
                        type="button"
                      >
                        Agendar
                      </button>
                    ) : null}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </section>

        {!hasInitialToken ? bookingBlock : null}

        <section
          aria-labelledby="public-team-heading"
          className={styles.sectionPlain}
        >
          <div className={styles.sectionHeader}>
            <div>
              <h2 id="public-team-heading">Equipe</h2>
              <p className={styles.sectionSub}>
                Profissionais disponíveis para atendimento
              </p>
            </div>
          </div>

          {data.barbers.length === 0 ? (
            <div className={styles.sectionCard}>
              <p className={styles.emptyNote}>
                Equipe ainda não informada nesta página.
              </p>
            </div>
          ) : (
            <div className={styles.barbersGrid}>
              {data.barbers.map((barber) => {
                const customDays = barber.usesBarbershopHours
                  ? []
                  : normalizeWeekDays(barber.businessHours).filter(
                      (day) => day.isOpen,
                    );
                const showAvatar =
                  Boolean(barber.avatarUrl) &&
                  !failedBarberAvatars.has(barber.id);

                return (
                  <article key={barber.id} className={styles.barberCard}>
                    <div className={styles.barberTop}>
                      {showAvatar ? (
                        <img
                          alt={barber.name}
                          className={styles.barberAvatarImage}
                          onError={() =>
                            setFailedBarberAvatars((prev) =>
                              new Set(prev).add(barber.id),
                            )
                          }
                          src={barber.avatarUrl ?? undefined}
                        />
                      ) : (
                        <span className={styles.barberAvatar} aria-hidden="true">
                          {getInitials(barber.name)}
                        </span>
                      )}
                      <div className={styles.barberHeading}>
                        <h3>{barber.name}</h3>
                        {barber.roleTitle ? (
                          <p className={styles.barberRole}>
                            {barber.roleTitle}
                          </p>
                        ) : null}
                      </div>
                    </div>

                    {barber.bio ? (
                      <p className={styles.barberBio}>{barber.bio}</p>
                    ) : null}

                    <dl className={styles.barberMeta}>
                      <div>
                        <dt>Serviços</dt>
                        <dd>
                          {formatPublicBarberServices(barber, servicesById)}
                        </dd>
                      </div>
                      <div>
                        <dt>Horários</dt>
                        <dd>
                          {barber.usesBarbershopHours
                            ? 'Segue o expediente da barbearia'
                            : customDays.length === 0
                              ? 'Horário próprio sob consulta'
                              : `Horário próprio · ${customDays
                                  .map((day) => {
                                    const meta = DAY_OF_WEEK_LIST.find(
                                      (entry) =>
                                        entry.dayOfWeek === day.dayOfWeek,
                                    );
                                    return `${meta?.shortLabel ?? ''} ${day.openTime}–${day.closeTime}`;
                                  })
                                  .join(', ')}`}
                        </dd>
                      </div>
                    </dl>
                  </article>
                );
              })}
            </div>
          )}
        </section>

        <section
          aria-label="Horários e localização"
          className={styles.infoGrid}
        >
          <article className={styles.sectionCard}>
            <div className={styles.infoHeading}>
              <Icon name="clock" size={18} strokeWidth={1.6} />
              <h2>Horários de funcionamento</h2>
            </div>

            {!data.hoursConfigured ? (
              <p className={styles.emptyNote}>Horários ainda não informados.</p>
            ) : (
              <ul className={styles.hoursList}>
                {DAY_OF_WEEK_LIST.map(({ dayOfWeek, label }) => {
                  const day = normalizedShopHours.find(
                    (item) => item.dayOfWeek === dayOfWeek,
                  ) ?? {
                    dayOfWeek,
                    isOpen: false,
                    openTime: null,
                    closeTime: null,
                    breakStartTime: null,
                    breakEndTime: null,
                  };
                  const isToday = dayOfWeek === todayBrasilia;

                  return (
                    <li
                      key={dayOfWeek}
                      className={`${styles.hoursRow} ${
                        isToday ? styles.hoursRowToday : ''
                      }`}
                    >
                      <span className={styles.hoursDay}>
                        <span>{label}</span>
                        {isToday ? (
                          <span className={styles.todayTag}>Hoje</span>
                        ) : null}
                      </span>
                      <span
                        className={`${styles.hoursValue} ${
                          !day.isOpen ? styles.hoursValueClosed : ''
                        }`}
                      >
                        {formatDayHoursSummary(day)}
                      </span>
                    </li>
                  );
                })}
              </ul>
            )}
          </article>

          <article className={styles.sectionCard}>
            <div className={styles.infoHeading}>
              <Icon name="mapPin" size={18} strokeWidth={1.6} />
              <h2>Localização e contato</h2>
            </div>

            <dl className={styles.contactList}>
              <div className={styles.contactItem}>
                <dt>Endereço</dt>
                <dd>
                  {fullAddressLines.map((line) => (
                    <span key={line} className={styles.addressLine}>
                      {line}
                    </span>
                  ))}
                </dd>
              </div>

              <div className={styles.contactItem}>
                <dt>Telefone e WhatsApp</dt>
                <dd className={styles.contactLinks}>
                  <a className={styles.inlineLink} href={telHref}>
                    {formattedPhone}
                  </a>
                  <a
                    className={styles.inlineAccentLink}
                    href={buildWhatsappUrl(data.phone, data.name)}
                    rel="noopener noreferrer"
                    target="_blank"
                  >
                    <span>Abrir conversa no WhatsApp</span>
                    <Icon name="externalLink" size={14} strokeWidth={1.6} />
                  </a>
                </dd>
              </div>

              {cleanInstagram ? (
                <div className={styles.contactItem}>
                  <dt>Instagram</dt>
                  <dd>
                    <a
                      className={styles.inlineLink}
                      href={buildInstagramUrl(cleanInstagram)}
                      rel="noopener noreferrer"
                      target="_blank"
                    >
                      @{cleanInstagram}
                    </a>
                  </dd>
                </div>
              ) : null}
            </dl>
          </article>
        </section>

        <footer className={styles.footer}>
          <span>{data.name}</span>
          <span aria-hidden="true">·</span>
          <span>{cityState}</span>
        </footer>
      </div>
    </div>
  );
}
