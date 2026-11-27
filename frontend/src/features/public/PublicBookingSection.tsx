import {
  useEffect,
  useId,
  useMemo,
  useRef,
  useState,
  type FormEvent,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import { digitsOnly, formatBrazilPhone } from '../auth/document';
import type { DayOfWeek } from '../barbershop/barbershopApi';
import {
  buildWhatsappUrl,
  formatDurationMinutes,
  getInitials,
  normalizeWeekDays,
} from '../barbershop/catalogHelpers';
import { formatCurrency } from '../platform/overview/components/overviewFormat';
import {
  cancelPublicAppointment,
  createPublicAppointment,
  getPublicAvailability,
  lookupPublicAppointment,
  type PublicAppointment,
  type PublicAppointmentStatus,
  type PublicAvailabilitySlot,
  type PublicBarberItem,
  type PublicBarbershopProfile,
} from './publicApi';
import styles from './PublicBookingSection.module.css';

type PublicBookingSectionProps = {
  barbershop: PublicBarbershopProfile;
  initialToken?: string | null;
  preselectedServiceId?: string | null;
  preselectedBarberId?: string | null;
  preselectVersion?: number;
  onTokenChange?: (token: string | null) => void;
};

type BookingTab = 'book' | 'manage';

type StoredBookingShortcut = {
  token: string;
  bookingCode: string;
  startsAt: string;
};

type LookupCredentials = {
  token: string | null;
  code: string | null;
  email: string | null;
};

const STORAGE_PREFIX = 'barber_booking_';

const WEEKDAY_SHORT_PT: Record<DayOfWeek, string> = {
  1: 'Seg',
  2: 'Ter',
  3: 'Qua',
  4: 'Qui',
  5: 'Sex',
  6: 'Sáb',
  7: 'Dom',
};

const STATUS_LABELS: Record<PublicAppointmentStatus, string> = {
  confirmed: 'Confirmado',
  completed: 'Concluído',
  cancelled: 'Cancelado',
  no_show: 'Ausência',
};

function storageKeyForSlug(slug: string): string {
  return `${STORAGE_PREFIX}${slug}`;
}

function readStoredShortcut(slug: string): StoredBookingShortcut | null {
  try {
    const raw = window.localStorage.getItem(storageKeyForSlug(slug));
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<StoredBookingShortcut>;
    if (
      typeof parsed.token === 'string' &&
      parsed.token.trim() &&
      typeof parsed.bookingCode === 'string' &&
      parsed.bookingCode.trim() &&
      typeof parsed.startsAt === 'string'
    ) {
      return {
        token: parsed.token.trim(),
        bookingCode: parsed.bookingCode.trim(),
        startsAt: parsed.startsAt,
      };
    }
    return null;
  } catch {
    return null;
  }
}

function saveStoredShortcut(slug: string, value: StoredBookingShortcut): void {
  try {
    window.localStorage.setItem(storageKeyForSlug(slug), JSON.stringify(value));
  } catch {
    // Ignora falha de armazenamento em navegação privada ou bloqueada.
  }
}

function clearStoredShortcut(slug: string): void {
  try {
    window.localStorage.removeItem(storageKeyForSlug(slug));
  } catch {
    // Ignora falha ao remover atalho local.
  }
}

function getBrasiliaTodayDate(): string {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Sao_Paulo',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());
  const year = parts.find((part) => part.type === 'year')?.value ?? '2026';
  const month = parts.find((part) => part.type === 'month')?.value ?? '01';
  const day = parts.find((part) => part.type === 'day')?.value ?? '01';
  return `${year}-${month}-${day}`;
}

function parseIsoDateParts(isoDate: string): {
  year: number;
  month: number;
  day: number;
} | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate.trim());
  if (!match) return null;
  return {
    year: Number(match[1]),
    month: Number(match[2]),
    day: Number(match[3]),
  };
}

function addDaysToIsoDate(isoDate: string, offsetDays: number): string {
  const parts = parseIsoDateParts(isoDate);
  if (!parts) return isoDate;
  const date = new Date(
    Date.UTC(parts.year, parts.month - 1, parts.day + offsetDays),
  );
  const year = date.getUTCFullYear();
  const month = String(date.getUTCMonth() + 1).padStart(2, '0');
  const day = String(date.getUTCDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function getIsoDayOfWeek(isoDate: string): DayOfWeek {
  const parts = parseIsoDateParts(isoDate);
  if (!parts) return 1;
  const utcDay = new Date(
    Date.UTC(parts.year, parts.month - 1, parts.day),
  ).getUTCDay();
  return (utcDay === 0 ? 7 : utcDay) as DayOfWeek;
}

function formatDayMonthNumeric(isoDate: string): string {
  const parts = parseIsoDateParts(isoDate);
  if (!parts) return isoDate;
  return `${String(parts.day).padStart(2, '0')}/${String(parts.month).padStart(2, '0')}`;
}

function formatFullDateBrasilia(isoInstant: string): string {
  const parsed = new Date(isoInstant);
  if (Number.isNaN(parsed.getTime())) return isoInstant;
  return new Intl.DateTimeFormat('pt-BR', {
    timeZone: 'America/Sao_Paulo',
    weekday: 'long',
    day: '2-digit',
    month: 'long',
    year: 'numeric',
  }).format(parsed);
}

function formatTimeBrasilia(isoInstant: string): string {
  const parsed = new Date(isoInstant);
  if (Number.isNaN(parsed.getTime())) return '';
  return new Intl.DateTimeFormat('pt-BR', {
    timeZone: 'America/Sao_Paulo',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).format(parsed);
}

function formatDateTimeBrasilia(isoInstant: string): string {
  const parsed = new Date(isoInstant);
  if (Number.isNaN(parsed.getTime())) return isoInstant;
  return new Intl.DateTimeFormat('pt-BR', {
    timeZone: 'America/Sao_Paulo',
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).format(parsed);
}

function formatIcsUtc(date: Date): string {
  const year = date.getUTCFullYear();
  const month = String(date.getUTCMonth() + 1).padStart(2, '0');
  const day = String(date.getUTCDate()).padStart(2, '0');
  const hours = String(date.getUTCHours()).padStart(2, '0');
  const minutes = String(date.getUTCMinutes()).padStart(2, '0');
  const seconds = String(date.getUTCSeconds()).padStart(2, '0');
  return `${year}${month}${day}T${hours}${minutes}${seconds}Z`;
}

function escapeIcsText(value: string): string {
  return value
    .replace(/\\/g, '\\\\')
    .replace(/\r?\n/g, '\\n')
    .replace(/;/g, '\\;')
    .replace(/,/g, '\\,');
}

function downloadAppointmentIcs(
  appointment: PublicAppointment,
  barbershop: PublicBarbershopProfile,
): void {
  const startDate = new Date(appointment.startsAt);
  const endDate = new Date(appointment.endsAt);
  if (Number.isNaN(startDate.getTime()) || Number.isNaN(endDate.getTime())) {
    return;
  }

  const locationParts = [
    barbershop.name,
    barbershop.addressLine?.trim(),
    barbershop.neighborhood?.trim(),
    `${barbershop.city} - ${barbershop.state}`,
  ].filter(Boolean);

  const descriptionLines = [
    `Serviço: ${appointment.serviceName} (${formatDurationMinutes(appointment.serviceDurationMinutes)})`,
    `Profissional: ${appointment.barberName}`,
    `Código: ${appointment.bookingCode}`,
    appointment.notes ? `Observação: ${appointment.notes}` : null,
  ].filter(Boolean);

  const lines = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//Plataforma Barbearia//Agendamento//PT-BR',
    'CALSCALE:GREGORIAN',
    'METHOD:PUBLISH',
    'BEGIN:VEVENT',
    `UID:${appointment.id}@barber-platform`,
    `DTSTAMP:${formatIcsUtc(new Date())}`,
    `DTSTART:${formatIcsUtc(startDate)}`,
    `DTEND:${formatIcsUtc(endDate)}`,
    `SUMMARY:${escapeIcsText(`${appointment.serviceName} · ${barbershop.name}`)}`,
    `LOCATION:${escapeIcsText(locationParts.join(', '))}`,
    `DESCRIPTION:${escapeIcsText(descriptionLines.join('\n'))}`,
    'END:VEVENT',
    'END:VCALENDAR',
  ];

  const blob = new Blob([`${lines.join('\r\n')}\r\n`], {
    type: 'text/calendar;charset=utf-8',
  });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = `agendamento-${appointment.bookingCode}.ics`;
  document.body.append(anchor);
  anchor.click();
  anchor.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function isBarberWorkingDay(
  barbershop: PublicBarbershopProfile,
  barber: PublicBarberItem | null,
  isoDate: string,
): boolean {
  if (!barbershop.hoursConfigured) return false;
  const dayOfWeek = getIsoDayOfWeek(isoDate);
  const hours =
    barber && !barber.usesBarbershopHours
      ? normalizeWeekDays(barber.businessHours)
      : normalizeWeekDays(barbershop.businessHours);
  return hours.some((day) => day.dayOfWeek === dayOfWeek && day.isOpen);
}

function pickInitialDate(
  barbershop: PublicBarbershopProfile,
  todayDate: string,
): string {
  const totalDays = Math.min(Math.max(barbershop.maxBookingAdvanceDays, 1), 7);
  for (let offset = 0; offset < totalDays; offset += 1) {
    const candidate = addDaysToIsoDate(todayDate, offset);
    if (isBarberWorkingDay(barbershop, null, candidate)) {
      return candidate;
    }
  }
  return todayDate;
}

export function PublicBookingSection({
  barbershop,
  initialToken,
  preselectedServiceId,
  preselectedBarberId,
  preselectVersion,
  onTokenChange,
}: PublicBookingSectionProps) {
  const canBookOnline =
    barbershop.hoursConfigured &&
    barbershop.services.length > 0 &&
    barbershop.barbers.length > 0;

  const trimmedInitialToken = initialToken?.trim() ?? '';
  const todayDate = useMemo(() => getBrasiliaTodayDate(), []);
  const maxBookingDate = useMemo(
    () =>
      addDaysToIsoDate(
        todayDate,
        Math.max(barbershop.maxBookingAdvanceDays, 1),
      ),
    [todayDate, barbershop.maxBookingAdvanceDays],
  );

  const [activeTab, setActiveTab] = useState<BookingTab>(() =>
    trimmedInitialToken || !canBookOnline ? 'manage' : 'book',
  );

  // Estado do fluxo de novo agendamento sem login
  const [selectedServiceId, setSelectedServiceId] = useState<string>(() => {
    if (
      preselectedServiceId &&
      barbershop.services.some((item) => item.id === preselectedServiceId)
    ) {
      return preselectedServiceId;
    }
    return barbershop.services[0]?.id ?? '';
  });
  const [selectedBarberId, setSelectedBarberId] = useState<string | null>(() => {
    if (!preselectedBarberId) return null;
    const match = barbershop.barbers.find(
      (item) => item.id === preselectedBarberId,
    );
    return match ? match.id : null;
  });
  const [selectedDate, setSelectedDate] = useState<string>(() =>
    pickInitialDate(barbershop, todayDate),
  );
  const [availabilitySlots, setAvailabilitySlots] = useState<
    PublicAvailabilitySlot[]
  >([]);
  const [availabilityLoading, setAvailabilityLoading] = useState(false);
  const [availabilityError, setAvailabilityError] = useState<string | null>(
    null,
  );
  const [availabilityRevision, setAvailabilityRevision] = useState(0);
  const [selectedTime, setSelectedTime] = useState<string | null>(null);

  const [customerName, setCustomerName] = useState('');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState('');
  const [notes, setNotes] = useState('');
  const [bookingSubmitting, setBookingSubmitting] = useState(false);
  const [bookingError, setBookingError] = useState<string | null>(null);

  // Estado da consulta, confirmação e cancelamento no mesmo bloco
  const [savedShortcut, setSavedShortcut] =
    useState<StoredBookingShortcut | null>(() =>
      readStoredShortcut(barbershop.slug),
    );
  const [activeAppointment, setActiveAppointment] =
    useState<PublicAppointment | null>(null);
  const [lookupCredentials, setLookupCredentials] =
    useState<LookupCredentials>({
      token: trimmedInitialToken || null,
      code: null,
      email: null,
    });
  const [justBooked, setJustBooked] = useState(false);
  const [lookupLoading, setLookupLoading] = useState(Boolean(trimmedInitialToken));
  const [lookupError, setLookupError] = useState<string | null>(null);
  const [lookupCode, setLookupCode] = useState('');
  const [lookupEmail, setLookupEmail] = useState('');
  const [copiedFeedback, setCopiedFeedback] = useState<string | null>(null);

  const [cancelConfirmOpen, setCancelConfirmOpen] = useState(false);
  const [cancelReason, setCancelReason] = useState('');
  const [cancelling, setCancelling] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);

  const [failedBarberAvatars, setFailedBarberAvatars] = useState<Set<string>>(
    () => new Set(),
  );

  const bookingErrorId = useId();
  const lookupErrorId = useId();
  const cancelErrorId = useId();
  const manageStatusRef = useRef<HTMLDivElement>(null);
  const loadedTokenRef = useRef<string | null>(null);

  const selectedService = useMemo(
    () =>
      barbershop.services.find((item) => item.id === selectedServiceId) ?? null,
    [barbershop.services, selectedServiceId],
  );

  const eligibleBarbers = useMemo(() => {
    if (!selectedService) return [];
    return barbershop.barbers.filter(
      (barber) =>
        barber.allServices || barber.serviceIds.includes(selectedService.id),
    );
  }, [barbershop.barbers, selectedService]);

  const selectedBarber = useMemo(
    () =>
      selectedBarberId
        ? (eligibleBarbers.find((item) => item.id === selectedBarberId) ?? null)
        : null,
    [eligibleBarbers, selectedBarberId],
  );

  // Mantém seleção coerente caso o serviço mude ou o usuário clique em "Agendar" na lista de serviços.
  useEffect(() => {
    if (!preselectedServiceId) return;
    const service = barbershop.services.find(
      (item) => item.id === preselectedServiceId,
    );
    if (!service) return;

    setSelectedServiceId(service.id);
    setSelectedTime(null);
    setBookingError(null);
    setActiveTab('book');

    if (preselectedBarberId) {
      const barber = barbershop.barbers.find(
        (item) =>
          item.id === preselectedBarberId &&
          (item.allServices || item.serviceIds.includes(service.id)),
      );
      setSelectedBarberId(barber ? barber.id : null);
    } else {
      setSelectedBarberId((currentBarberId) => {
        if (!currentBarberId) return null;
        const stillEligible = barbershop.barbers.some(
          (item) =>
            item.id === currentBarberId &&
            (item.allServices || item.serviceIds.includes(service.id)),
        );
        return stillEligible ? currentBarberId : null;
      });
    }
  }, [
    barbershop.barbers,
    barbershop.services,
    preselectedBarberId,
    preselectedServiceId,
    preselectVersion,
  ]);

  // Carrega automaticamente quando há ?agendamento=<token> na URL.
  useEffect(() => {
    if (!trimmedInitialToken) {
      loadedTokenRef.current = null;
      return;
    }
    if (loadedTokenRef.current === trimmedInitialToken) return;

    const controller = new AbortController();
    setActiveTab('manage');
    setLookupLoading(true);
    setLookupError(null);
    setCancelConfirmOpen(false);
    setCancelError(null);
    setJustBooked(false);

    lookupPublicAppointment(
      barbershop.slug,
      { token: trimmedInitialToken },
      controller.signal,
    )
      .then((appointment) => {
        if (controller.signal.aborted) return;
        loadedTokenRef.current = trimmedInitialToken;
        setActiveAppointment(appointment);
        setLookupCredentials({
          token: trimmedInitialToken,
          code: null,
          email: null,
        });
        if (appointment.managementToken) {
          const shortcut: StoredBookingShortcut = {
            token: appointment.managementToken,
            bookingCode: appointment.bookingCode,
            startsAt: appointment.startsAt,
          };
          saveStoredShortcut(barbershop.slug, shortcut);
          setSavedShortcut(shortcut);
        }
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        setActiveAppointment(null);
        setLookupError(
          cause instanceof HttpError && cause.status === 404
            ? 'Não encontramos nenhum agendamento para este link. Use o código e o e-mail abaixo para consultar.'
            : errorMessage(cause),
        );
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLookupLoading(false);
        }
      });

    return () => controller.abort();
  }, [barbershop.slug, trimmedInitialToken]);

  // Carrega horários disponíveis quando serviço, barbeiro ou data mudam.
  useEffect(() => {
    if (
      !canBookOnline ||
      !selectedService ||
      eligibleBarbers.length === 0 ||
      !selectedDate
    ) {
      setAvailabilitySlots([]);
      setAvailabilityError(null);
      setAvailabilityLoading(false);
      return;
    }

    const controller = new AbortController();
    setAvailabilityLoading(true);
    setAvailabilityError(null);

    getPublicAvailability(
      barbershop.slug,
      {
        serviceId: selectedService.id,
        date: selectedDate,
        barberId: selectedBarber?.id,
      },
      controller.signal,
    )
      .then((response) => {
        if (controller.signal.aborted) return;
        setAvailabilitySlots(response.slots);
        setSelectedTime((current) =>
          current && response.slots.some((slot) => slot.time === current)
            ? current
            : null,
        );
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        setAvailabilitySlots([]);
        setSelectedTime(null);
        setAvailabilityError(errorMessage(cause));
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setAvailabilityLoading(false);
        }
      });

    return () => controller.abort();
  }, [
    availabilityRevision,
    barbershop.slug,
    canBookOnline,
    eligibleBarbers.length,
    selectedBarber?.id,
    selectedDate,
    selectedService,
  ]);

  const quickDates = useMemo(() => {
    const count = Math.min(Math.max(barbershop.maxBookingAdvanceDays + 1, 1), 7);
    const items: {
      isoDate: string;
      weekdayLabel: string;
      dayMonthLabel: string;
      isToday: boolean;
      isOpenDay: boolean;
    }[] = [];

    for (let offset = 0; offset < count; offset += 1) {
      const isoDate = addDaysToIsoDate(todayDate, offset);
      const dayOfWeek = getIsoDayOfWeek(isoDate);
      items.push({
        isoDate,
        weekdayLabel: offset === 0 ? 'Hoje' : WEEKDAY_SHORT_PT[dayOfWeek],
        dayMonthLabel: formatDayMonthNumeric(isoDate),
        isToday: offset === 0,
        isOpenDay: isBarberWorkingDay(barbershop, selectedBarber, isoDate),
      });
    }
    return items;
  }, [barbershop, selectedBarber, todayDate]);

  function handleSelectService(serviceId: string) {
    setSelectedServiceId(serviceId);
    setSelectedTime(null);
    setBookingError(null);

    if (selectedBarberId) {
      const stillEligible = barbershop.barbers.some(
        (barber) =>
          barber.id === selectedBarberId &&
          (barber.allServices || barber.serviceIds.includes(serviceId)),
      );
      if (!stillEligible) {
        setSelectedBarberId(null);
      }
    }
  }

  function handleSelectBarber(barberId: string | null) {
    setSelectedBarberId(barberId);
    setSelectedTime(null);
    setBookingError(null);
  }

  function handleSelectDate(nextDate: string) {
    if (!nextDate) return;
    setSelectedDate(nextDate);
    setSelectedTime(null);
    setBookingError(null);
  }

  async function handleSubmitBooking(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (bookingSubmitting || !selectedService || !selectedTime) return;

    const trimmedName = customerName.trim();
    const phoneDigits = digitsOnly(customerPhone);
    const trimmedEmail = customerEmail.trim();
    const trimmedNotes = notes.trim();

    if (trimmedName.length < 2 || trimmedName.length > 140) {
      setBookingError('Informe seu nome completo (mínimo de 2 caracteres).');
      return;
    }
    if (phoneDigits.length < 10 || phoneDigits.length > 15) {
      setBookingError(
        'Informe um telefone ou WhatsApp válido com DDD (10 a 15 dígitos).',
      );
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setBookingError('Informe um e-mail válido para receber a confirmação.');
      return;
    }
    if (trimmedNotes.length > 400) {
      setBookingError('A observação pode ter no máximo 400 caracteres.');
      return;
    }

    setBookingSubmitting(true);
    setBookingError(null);

    try {
      const created = await createPublicAppointment(barbershop.slug, {
        serviceId: selectedService.id,
        barberId: selectedBarber?.id ?? null,
        date: selectedDate,
        time: selectedTime,
        customerName: trimmedName,
        customerPhone: customerPhone.trim(),
        customerEmail: trimmedEmail,
        notes: trimmedNotes || null,
      });

      if (created.managementToken) {
        const shortcut: StoredBookingShortcut = {
          token: created.managementToken,
          bookingCode: created.bookingCode,
          startsAt: created.startsAt,
        };
        saveStoredShortcut(barbershop.slug, shortcut);
        setSavedShortcut(shortcut);
      }

      loadedTokenRef.current = created.managementToken ?? null;
      setActiveAppointment(created);
      setLookupCredentials({
        token: created.managementToken,
        code: created.bookingCode,
        email: created.customerEmail,
      });
      setLookupError(null);
      setCancelConfirmOpen(false);
      setCancelReason('');
      setCancelError(null);
      setCopiedFeedback(null);
      setJustBooked(true);
      setNotes('');
      setSelectedTime(null);
      setAvailabilityRevision((value) => value + 1);
      setActiveTab('manage');
      onTokenChange?.(created.managementToken);

      window.requestAnimationFrame(() => {
        manageStatusRef.current?.focus();
      });
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 409) {
        setSelectedTime(null);
        setAvailabilityRevision((value) => value + 1);
      }
      setBookingError(errorMessage(cause));
    } finally {
      setBookingSubmitting(false);
    }
  }

  async function loadByToken(token: string) {
    setLookupLoading(true);
    setLookupError(null);
    setJustBooked(false);
    setCancelConfirmOpen(false);
    setCancelError(null);

    try {
      const appointment = await lookupPublicAppointment(barbershop.slug, {
        token,
      });
      const resolvedToken = appointment.managementToken ?? token;
      loadedTokenRef.current = resolvedToken;
      setActiveAppointment(appointment);
      setLookupCredentials({
        token,
        code: null,
        email: null,
      });
      if (appointment.managementToken) {
        const shortcut: StoredBookingShortcut = {
          token: appointment.managementToken,
          bookingCode: appointment.bookingCode,
          startsAt: appointment.startsAt,
        };
        saveStoredShortcut(barbershop.slug, shortcut);
        setSavedShortcut(shortcut);
      }
      onTokenChange?.(resolvedToken);
    } catch (cause) {
      setActiveAppointment(null);
      setLookupError(
        cause instanceof HttpError && cause.status === 404
          ? 'Não encontramos esse agendamento. Verifique o código e o e-mail usados na reserva.'
          : errorMessage(cause),
      );
    } finally {
      setLookupLoading(false);
    }
  }

  async function handleLookupSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (lookupLoading) return;

    const cleanCode = lookupCode.trim().toUpperCase();
    const cleanEmail = lookupEmail.trim();

    if (!cleanCode) {
      setLookupError('Informe o código do agendamento (ex.: AG-XXXXXX).');
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(cleanEmail)) {
      setLookupError('Informe o e-mail usado na reserva.');
      return;
    }

    setLookupLoading(true);
    setLookupError(null);
    setJustBooked(false);
    setCancelConfirmOpen(false);
    setCancelError(null);

    try {
      const appointment = await lookupPublicAppointment(barbershop.slug, {
        code: cleanCode,
        email: cleanEmail,
      });
      loadedTokenRef.current = appointment.managementToken ?? null;
      setActiveAppointment(appointment);
      setLookupCredentials({
        token: appointment.managementToken,
        code: cleanCode,
        email: cleanEmail,
      });
      setCopiedFeedback(null);
      onTokenChange?.(appointment.managementToken);
    } catch (cause) {
      setActiveAppointment(null);
      setLookupError(
        cause instanceof HttpError && cause.status === 404
          ? 'Nenhum agendamento encontrado com esse código e e-mail.'
          : errorMessage(cause),
      );
    } finally {
      setLookupLoading(false);
    }
  }

  async function handleConfirmCancel() {
    if (!activeAppointment || cancelling) return;

    const trimmedReason = cancelReason.trim();
    if (trimmedReason.length > 300) {
      setCancelError(
        'O motivo do cancelamento pode ter no máximo 300 caracteres.',
      );
      return;
    }

    const tokenToSend =
      activeAppointment.managementToken ?? lookupCredentials.token;

    setCancelling(true);
    setCancelError(null);

    try {
      const updated = await cancelPublicAppointment(barbershop.slug, {
        token: tokenToSend ?? null,
        code: tokenToSend
          ? null
          : (lookupCredentials.code ?? activeAppointment.bookingCode),
        email: tokenToSend
          ? null
          : (lookupCredentials.email ?? activeAppointment.customerEmail),
        reason: trimmedReason || null,
      });

      setActiveAppointment(updated);
      setCancelConfirmOpen(false);
      setCancelReason('');
      setJustBooked(false);
      setAvailabilityRevision((value) => value + 1);
    } catch (cause) {
      setCancelError(errorMessage(cause));
    } finally {
      setCancelling(false);
    }
  }

  async function handleCopyLinkOrCode() {
    if (!activeAppointment) return;

    const hasToken = Boolean(activeAppointment.managementToken);
    const valueToCopy = hasToken
      ? `${window.location.origin}/b/${encodeURIComponent(barbershop.slug)}?agendamento=${encodeURIComponent(activeAppointment.managementToken ?? '')}`
      : activeAppointment.bookingCode;

    try {
      await navigator.clipboard.writeText(valueToCopy);
      setCopiedFeedback(
        hasToken
          ? 'Link do agendamento copiado!'
          : 'Código do agendamento copiado!',
      );
      window.setTimeout(() => setCopiedFeedback(null), 3000);
    } catch {
      setCopiedFeedback('Não foi possível copiar automaticamente.');
      window.setTimeout(() => setCopiedFeedback(null), 3000);
    }
  }

  function handleResetLookupView() {
    loadedTokenRef.current = null;
    setActiveAppointment(null);
    setLookupError(null);
    setCancelConfirmOpen(false);
    setCancelError(null);
    setJustBooked(false);
    setCopiedFeedback(null);
    setLookupCredentials({ token: null, code: null, email: null });
    onTokenChange?.(null);
  }

  const noticeText =
    barbershop.minBookingNoticeMinutes > 0
      ? `Antecedência mínima de ${formatDurationMinutes(barbershop.minBookingNoticeMinutes)}.`
      : 'Agendamento disponível até o início do horário livre.';

  return (
    <section
      aria-labelledby="public-booking-heading"
      className={styles.bookingSection}
      id="public-booking"
    >
      <div className={styles.sectionHeader}>
        <div>
          <h2 id="public-booking-heading">Agendamento online</h2>
          <p className={styles.sectionSub}>
            Reserve seu horário sem criar conta ou acompanhe um agendamento já
            marcado.
          </p>
        </div>

        <div
          aria-label="Modo de atendimento online"
          className={styles.modeSwitch}
          role="tablist"
        >
          <button
            aria-selected={activeTab === 'book'}
            className={`${styles.modeTab} ${
              activeTab === 'book' ? styles.modeTabActive : ''
            }`}
            disabled={!canBookOnline}
            id="booking-tab-book"
            onClick={() => setActiveTab('book')}
            role="tab"
            type="button"
          >
            Agendar horário
          </button>
          <button
            aria-selected={activeTab === 'manage'}
            className={`${styles.modeTab} ${
              activeTab === 'manage' ? styles.modeTabActive : ''
            }`}
            id="booking-tab-manage"
            onClick={() => setActiveTab('manage')}
            role="tab"
            type="button"
          >
            Meu agendamento / Cancelar
          </button>
        </div>
      </div>

      {activeTab === 'book' ? (
        !canBookOnline ? (
          <div className={styles.unavailableBox}>
            <p>
              O agendamento online ainda não está disponível para esta barbearia.
            </p>
            <a
              className={styles.secondaryButton}
              href={buildWhatsappUrl(barbershop.phone, barbershop.name)}
              rel="noopener noreferrer"
              target="_blank"
            >
              <Icon name="phone" size={16} strokeWidth={1.6} />
              <span>Falar no WhatsApp</span>
            </a>
          </div>
        ) : (
          <div
            aria-labelledby="booking-tab-book"
            className={styles.bookingFlow}
            role="tabpanel"
          >
            {/* Passo 1: Serviço */}
            <div className={styles.stepBlock}>
              <div className={styles.stepTitleRow}>
                <span className={styles.stepBadge}>1</span>
                <div>
                  <h3>Escolha o serviço</h3>
                  <p>Selecione o atendimento desejado para ver horários livres.</p>
                </div>
              </div>

              <div
                aria-label="Serviços disponíveis para agendamento"
                className={styles.serviceChoiceGrid}
                role="radiogroup"
              >
                {barbershop.services.map((service) => {
                  const isSelected = selectedServiceId === service.id;
                  return (
                    <button
                      key={service.id}
                      aria-checked={isSelected}
                      className={`${styles.choiceCard} ${
                        isSelected ? styles.choiceCardActive : ''
                      }`}
                      onClick={() => handleSelectService(service.id)}
                      role="radio"
                      type="button"
                    >
                      <div className={styles.choiceTop}>
                        <span className={styles.choiceTitle}>
                          {service.name}
                        </span>
                        <strong className={styles.choicePrice}>
                          {formatCurrency(service.priceMinor)}
                        </strong>
                      </div>
                      <span className={styles.choiceMeta}>
                        <Icon name="clock" size={13} strokeWidth={1.6} />
                        <span>
                          {formatDurationMinutes(service.durationMinutes)}
                        </span>
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Passo 2: Profissional */}
            <div className={styles.stepBlock}>
              <div className={styles.stepTitleRow}>
                <span className={styles.stepBadge}>2</span>
                <div>
                  <h3>Escolha o profissional</h3>
                  <p>
                    Você pode optar por qualquer barbeiro livre no horário
                    escolhido.
                  </p>
                </div>
              </div>

              {eligibleBarbers.length === 0 ? (
                <p className={styles.emptyBox}>
                  Nenhum profissional realiza este serviço no momento. Escolha
                  outro serviço ou fale com a barbearia.
                </p>
              ) : (
                <div
                  aria-label="Profissionais disponíveis"
                  className={styles.barberChoiceGrid}
                  role="radiogroup"
                >
                  <button
                    aria-checked={selectedBarberId === null}
                    className={`${styles.barberChoice} ${
                      selectedBarberId === null ? styles.barberChoiceActive : ''
                    }`}
                    onClick={() => handleSelectBarber(null)}
                    role="radio"
                    type="button"
                  >
                    <span className={styles.anyAvatar} aria-hidden="true">
                      <Icon name="team" size={18} strokeWidth={1.6} />
                    </span>
                    <span className={styles.barberChoiceText}>
                      <strong>Qualquer profissional disponível</strong>
                      <small>Maior variedade de horários</small>
                    </span>
                  </button>

                  {eligibleBarbers.map((barber) => {
                    const isSelected = selectedBarberId === barber.id;
                    const showAvatar =
                      Boolean(barber.avatarUrl) &&
                      !failedBarberAvatars.has(barber.id);
                    return (
                      <button
                        key={barber.id}
                        aria-checked={isSelected}
                        className={`${styles.barberChoice} ${
                          isSelected ? styles.barberChoiceActive : ''
                        }`}
                        onClick={() => handleSelectBarber(barber.id)}
                        role="radio"
                        type="button"
                      >
                        {showAvatar ? (
                          <img
                            alt=""
                            className={styles.barberChoiceAvatarImg}
                            onError={() =>
                              setFailedBarberAvatars((prev) =>
                                new Set(prev).add(barber.id),
                              )
                            }
                            src={barber.avatarUrl ?? undefined}
                          />
                        ) : (
                          <span
                            className={styles.barberChoiceInitials}
                            aria-hidden="true"
                          >
                            {getInitials(barber.name)}
                          </span>
                        )}
                        <span className={styles.barberChoiceText}>
                          <strong>{barber.name}</strong>
                          <small>
                            {barber.roleTitle ?? 'Profissional da equipe'}
                          </small>
                        </span>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>

            {/* Passo 3: Data e Horário */}
            <div className={styles.stepBlock}>
              <div className={styles.stepTitleRow}>
                <span className={styles.stepBadge}>3</span>
                <div>
                  <h3>Escolha a data e o horário</h3>
                  <p>
                    {noticeText} Horário de Brasília.
                  </p>
                </div>
              </div>

              <div className={styles.dateControls}>
                <div
                  aria-label="Próximos dias"
                  className={styles.dateStrip}
                  role="group"
                >
                  {quickDates.map((item) => {
                    const isSelected = selectedDate === item.isoDate;
                    return (
                      <button
                        key={item.isoDate}
                        aria-pressed={isSelected}
                        className={`${styles.dateButton} ${
                          isSelected ? styles.dateButtonActive : ''
                        } ${!item.isOpenDay ? styles.dateButtonClosed : ''}`}
                        onClick={() => handleSelectDate(item.isoDate)}
                        type="button"
                      >
                        <span className={styles.dateWeekday}>
                          {item.weekdayLabel}
                        </span>
                        <span className={styles.dateNumber}>
                          {item.dayMonthLabel}
                        </span>
                        {!item.isOpenDay ? (
                          <span className={styles.dateClosedNote}>Fechado</span>
                        ) : null}
                      </button>
                    );
                  })}
                </div>

                <div className={styles.dateInputWrap}>
                  <label htmlFor="public-booking-date">Outra data</label>
                  <input
                    id="public-booking-date"
                    max={maxBookingDate}
                    min={todayDate}
                    onChange={(event) => handleSelectDate(event.target.value)}
                    type="date"
                    value={selectedDate}
                  />
                </div>
              </div>

              {eligibleBarbers.length > 0 ? (
                availabilityLoading ? (
                  <LoadingBlock label="Buscando horários disponíveis" />
                ) : availabilityError ? (
                  <Feedback
                    description={availabilityError}
                    onRetry={() =>
                      setAvailabilityRevision((value) => value + 1)
                    }
                    title="Não foi possível carregar os horários"
                  />
                ) : availabilitySlots.length === 0 ? (
                  <div className={styles.emptyBox}>
                    <p>
                      Não há horários livres para{' '}
                      <strong>{formatDayMonthNumeric(selectedDate)}</strong> com
                      essa seleção. Experimente escolher outro dia ou outro
                      profissional.
                    </p>
                  </div>
                ) : (
                  <div
                    aria-label="Horários disponíveis"
                    className={styles.slotsGrid}
                    role="radiogroup"
                  >
                    {availabilitySlots.map((slot) => {
                      const isSelected = selectedTime === slot.time;
                      return (
                        <button
                          key={slot.time}
                          aria-checked={isSelected}
                          className={`${styles.slotButton} ${
                            isSelected ? styles.slotButtonActive : ''
                          }`}
                          onClick={() => {
                            setSelectedTime(slot.time);
                            setBookingError(null);
                          }}
                          role="radio"
                          type="button"
                        >
                          {slot.time}
                        </button>
                      );
                    })}
                  </div>
                )
              ) : null}
            </div>

            {/* Passo 4: Dados do cliente (sem login) */}
            <div className={styles.stepBlock}>
              <div className={styles.stepTitleRow}>
                <span className={styles.stepBadge}>4</span>
                <div>
                  <h3>Seus dados para confirmar</h3>
                  <p>
                    Não é necessário criar conta. Enviamos o código e o link do
                    agendamento para o seu e-mail.
                  </p>
                </div>
              </div>

              {!selectedTime || !selectedService ? (
                <p className={styles.pendingHint}>
                  Selecione um horário disponível acima para preencher seus dados
                  e concluir a reserva.
                </p>
              ) : (
                <form
                  aria-describedby={bookingError ? bookingErrorId : undefined}
                  className={styles.customerForm}
                  noValidate
                  onSubmit={handleSubmitBooking}
                >
                  <div className={styles.selectionSummary}>
                    <div>
                      <span>Resumo da reserva</span>
                      <strong>
                        {selectedService.name} ·{' '}
                        {formatDayMonthNumeric(selectedDate)} às {selectedTime}
                      </strong>
                    </div>
                    <div>
                      <span>
                        {selectedBarber
                          ? `Com ${selectedBarber.name}`
                          : 'Qualquer profissional disponível'}
                      </span>
                      <strong>
                        {formatCurrency(selectedService.priceMinor)} ·{' '}
                        {formatDurationMinutes(selectedService.durationMinutes)}
                      </strong>
                    </div>
                  </div>

                  <div className={styles.formGrid}>
                    <div className={styles.field}>
                      <label htmlFor="booking-customer-name">
                        Nome completo
                      </label>
                      <input
                        autoComplete="name"
                        disabled={bookingSubmitting}
                        id="booking-customer-name"
                        maxLength={140}
                        name="customerName"
                        onChange={(event) => {
                          setCustomerName(event.target.value);
                          setBookingError(null);
                        }}
                        placeholder="Como devemos te chamar"
                        required
                        type="text"
                        value={customerName}
                      />
                    </div>

                    <div className={styles.field}>
                      <label htmlFor="booking-customer-phone">
                        Telefone / WhatsApp
                      </label>
                      <input
                        autoComplete="tel"
                        disabled={bookingSubmitting}
                        id="booking-customer-phone"
                        inputMode="tel"
                        maxLength={32}
                        name="customerPhone"
                        onChange={(event) => {
                          setCustomerPhone(
                            formatBrazilPhone(event.target.value),
                          );
                          setBookingError(null);
                        }}
                        placeholder="(11) 99999-9999"
                        required
                        type="tel"
                        value={customerPhone}
                      />
                    </div>

                    <div className={`${styles.field} ${styles.fieldFull}`}>
                      <label htmlFor="booking-customer-email">E-mail</label>
                      <input
                        autoCapitalize="none"
                        autoComplete="email"
                        disabled={bookingSubmitting}
                        id="booking-customer-email"
                        maxLength={320}
                        name="customerEmail"
                        onChange={(event) => {
                          setCustomerEmail(event.target.value);
                          setBookingError(null);
                        }}
                        placeholder="seuemail@exemplo.com"
                        required
                        spellCheck={false}
                        type="email"
                        value={customerEmail}
                      />
                    </div>

                    <div className={`${styles.field} ${styles.fieldFull}`}>
                      <label htmlFor="booking-customer-notes">
                        Observação (opcional)
                      </label>
                      <textarea
                        disabled={bookingSubmitting}
                        id="booking-customer-notes"
                        maxLength={400}
                        name="notes"
                        onChange={(event) => {
                          setNotes(event.target.value);
                          setBookingError(null);
                        }}
                        placeholder="Preferência de corte ou aviso importante"
                        rows={2}
                        value={notes}
                      />
                    </div>
                  </div>

                  {bookingError ? (
                    <p
                      className={styles.errorBanner}
                      id={bookingErrorId}
                      role="alert"
                    >
                      {bookingError}
                    </p>
                  ) : null}

                  <div className={styles.formFooter}>
                    <p className={styles.policyNote}>
                      {barbershop.cancellationDeadlineHours > 0
                        ? `Cancelamento gratuito disponível até ${barbershop.cancellationDeadlineHours}h antes do início.`
                        : 'Cancelamento online disponível antes do início.'}
                    </p>
                    <button
                      className={styles.submitButton}
                      disabled={bookingSubmitting}
                      type="submit"
                    >
                      <Icon name="check" size={16} strokeWidth={1.9} />
                      <span>
                        {bookingSubmitting
                          ? 'Confirmando agendamento…'
                          : 'Confirmar agendamento'}
                      </span>
                    </button>
                  </div>
                </form>
              )}
            </div>
          </div>
        )
      ) : (
        <div
          aria-labelledby="booking-tab-manage"
          className={styles.managePanel}
          role="tabpanel"
        >
          {lookupLoading ? (
            <LoadingBlock label="Carregando seu agendamento" />
          ) : activeAppointment ? (
            <div className={styles.appointmentCard}>
              <div
                className={styles.appointmentCardHeader}
                ref={manageStatusRef}
                tabIndex={-1}
              >
                <div className={styles.statusGroup}>
                  <span
                    className={`${styles.statusBadge} ${
                      activeAppointment.status === 'confirmed'
                        ? styles.statusConfirmed
                        : activeAppointment.status === 'completed'
                          ? styles.statusCompleted
                          : activeAppointment.status === 'cancelled'
                            ? styles.statusCancelled
                            : styles.statusNoShow
                    }`}
                  >
                    {STATUS_LABELS[activeAppointment.status]}
                  </span>
                  <span className={styles.bookingCode}>
                    Código: <strong>{activeAppointment.bookingCode}</strong>
                  </span>
                </div>

                {justBooked ? (
                  <p className={styles.confirmedBanner} role="status">
                    <Icon name="check" size={16} strokeWidth={1.9} />
                    <span>
                      Agendamento confirmado! Guarde o código ou copie o link
                      para gerenciar ou cancelar depois.
                    </span>
                  </p>
                ) : null}
              </div>

              <dl className={styles.appointmentDetails}>
                <div>
                  <dt>Serviço</dt>
                  <dd>
                    {activeAppointment.serviceName} ·{' '}
                    {formatDurationMinutes(
                      activeAppointment.serviceDurationMinutes,
                    )}{' '}
                    · {formatCurrency(activeAppointment.servicePriceMinor)}
                  </dd>
                </div>
                <div>
                  <dt>Profissional</dt>
                  <dd>{activeAppointment.barberName}</dd>
                </div>
                <div>
                  <dt>Data e horário</dt>
                  <dd className={styles.tabularValue}>
                    {formatFullDateBrasilia(activeAppointment.startsAt)} ·{' '}
                    {activeAppointment.time} às{' '}
                    {formatTimeBrasilia(activeAppointment.endsAt)}
                  </dd>
                </div>
                <div>
                  <dt>Cliente</dt>
                  <dd>
                    {activeAppointment.customerName} ·{' '}
                    {formatBrazilPhone(activeAppointment.customerPhone) ||
                      activeAppointment.customerPhone}{' '}
                    · {activeAppointment.customerEmail}
                  </dd>
                </div>
                {activeAppointment.notes ? (
                  <div>
                    <dt>Observação</dt>
                    <dd>{activeAppointment.notes}</dd>
                  </div>
                ) : null}
                {activeAppointment.status === 'cancelled' &&
                activeAppointment.cancelledAt ? (
                  <div>
                    <dt>Cancelamento</dt>
                    <dd>
                      Cancelado em{' '}
                      {formatDateTimeBrasilia(activeAppointment.cancelledAt)}
                      {activeAppointment.cancellationReason
                        ? ` · Motivo: ${activeAppointment.cancellationReason}`
                        : ''}
                    </dd>
                  </div>
                ) : null}
              </dl>

              <div className={styles.cardActions}>
                <button
                  className={styles.secondaryButton}
                  onClick={handleCopyLinkOrCode}
                  type="button"
                >
                  <Icon name="copy" size={16} strokeWidth={1.6} />
                  <span>
                    {activeAppointment.managementToken
                      ? 'Copiar link do agendamento'
                      : 'Copiar código'}
                  </span>
                </button>

                {activeAppointment.status === 'confirmed' ? (
                  <button
                    className={styles.secondaryButton}
                    onClick={() =>
                      downloadAppointmentIcs(activeAppointment, barbershop)
                    }
                    type="button"
                  >
                    <Icon name="calendar" size={16} strokeWidth={1.6} />
                    <span>Adicionar ao calendário (.ics)</span>
                  </button>
                ) : null}

                <a
                  className={styles.secondaryButton}
                  href={buildWhatsappUrl(barbershop.phone, barbershop.name)}
                  rel="noopener noreferrer"
                  target="_blank"
                >
                  <Icon name="phone" size={16} strokeWidth={1.6} />
                  <span>Falar no WhatsApp da barbearia</span>
                </a>
              </div>

              {copiedFeedback ? (
                <p className={styles.copyNote} role="status">
                  {copiedFeedback}
                </p>
              ) : null}

              {activeAppointment.status === 'confirmed' ? (
                <div className={styles.cancelBlock}>
                  {activeAppointment.canCancel ? (
                    !cancelConfirmOpen ? (
                      <div className={styles.cancelRow}>
                        <p className={styles.deadlineNote}>
                          {activeAppointment.cancellationDeadlineHours > 0
                            ? `Cancelamento gratuito até ${activeAppointment.cancellationDeadlineHours}h antes do horário (${formatDateTimeBrasilia(activeAppointment.cancellationDeadlineAt)}).`
                            : 'Você pode cancelar este agendamento gratuitamente antes do horário marcado.'}
                        </p>
                        <button
                          className={styles.dangerButton}
                          onClick={() => {
                            setCancelConfirmOpen(true);
                            setCancelError(null);
                          }}
                          type="button"
                        >
                          Cancelar agendamento
                        </button>
                      </div>
                    ) : (
                      <div className={styles.cancelConfirmBox}>
                        <h4>Confirmar cancelamento</h4>
                        <p>
                          O horário{' '}
                          <strong>
                            {activeAppointment.time} (
                            {formatDayMonthNumeric(activeAppointment.date)})
                          </strong>{' '}
                          será liberado novamente na agenda da barbearia.
                        </p>
                        <div className={styles.field}>
                          <label htmlFor="cancel-booking-reason">
                            Motivo do cancelamento (opcional)
                          </label>
                          <input
                            disabled={cancelling}
                            id="cancel-booking-reason"
                            maxLength={300}
                            onChange={(event) => {
                              setCancelReason(event.target.value);
                              setCancelError(null);
                            }}
                            placeholder="Ex.: Surgiu um imprevisto"
                            type="text"
                            value={cancelReason}
                          />
                        </div>
                        {cancelError ? (
                          <p
                            className={styles.errorBanner}
                            id={cancelErrorId}
                            role="alert"
                          >
                            {cancelError}
                          </p>
                        ) : null}
                        <div className={styles.cancelConfirmActions}>
                          <button
                            className={styles.secondaryButton}
                            disabled={cancelling}
                            onClick={() => {
                              setCancelConfirmOpen(false);
                              setCancelError(null);
                            }}
                            type="button"
                          >
                            Manter agendamento
                          </button>
                          <button
                            aria-describedby={
                              cancelError ? cancelErrorId : undefined
                            }
                            className={styles.dangerButton}
                            disabled={cancelling}
                            onClick={() => void handleConfirmCancel()}
                            type="button"
                          >
                            {cancelling
                              ? 'Cancelando…'
                              : 'Confirmar cancelamento'}
                          </button>
                        </div>
                      </div>
                    )
                  ) : (
                    <div className={styles.deadlineClosedBox}>
                      <p>
                        O prazo limite para cancelamento online (
                        {activeAppointment.cancellationDeadlineHours}h antes do
                        horário) já foi encerrado. Para alterar ou cancelar, fale
                        diretamente com a barbearia pelo WhatsApp.
                      </p>
                      <a
                        className={styles.secondaryButton}
                        href={buildWhatsappUrl(
                          barbershop.phone,
                          barbershop.name,
                        )}
                        rel="noopener noreferrer"
                        target="_blank"
                      >
                        <Icon name="phone" size={16} strokeWidth={1.6} />
                        <span>Falar no WhatsApp</span>
                      </a>
                    </div>
                  )}
                </div>
              ) : null}

              <div className={styles.cardFooter}>
                {canBookOnline ? (
                  <button
                    className={styles.subtleButton}
                    onClick={() => setActiveTab('book')}
                    type="button"
                  >
                    Fazer novo agendamento
                  </button>
                ) : null}
                <button
                  className={styles.subtleButton}
                  onClick={handleResetLookupView}
                  type="button"
                >
                  Consultar outro agendamento
                </button>
              </div>
            </div>
          ) : (
            <div className={styles.lookupContainer}>
              {savedShortcut ? (
                <div className={styles.shortcutBanner}>
                  <div>
                    <span className={styles.shortcutEyebrow}>
                      Salvo neste aparelho
                    </span>
                    <p>
                      Agendamento <strong>{savedShortcut.bookingCode}</strong>{' '}
                      para{' '}
                      <span className={styles.tabularValue}>
                        {formatDateTimeBrasilia(savedShortcut.startsAt)}
                      </span>
                    </p>
                  </div>
                  <div className={styles.shortcutActions}>
                    <button
                      className={styles.primaryInlineButton}
                      onClick={() => void loadByToken(savedShortcut.token)}
                      type="button"
                    >
                      Ver ou cancelar
                    </button>
                    <button
                      className={styles.subtleButton}
                      onClick={() => {
                        clearStoredShortcut(barbershop.slug);
                        setSavedShortcut(null);
                      }}
                      type="button"
                    >
                      Remover atalho
                    </button>
                  </div>
                </div>
              ) : null}

              <form
                aria-describedby={lookupError ? lookupErrorId : undefined}
                className={styles.lookupForm}
                noValidate
                onSubmit={handleLookupSubmit}
              >
                <div className={styles.lookupIntro}>
                  <h3>Consultar por código e e-mail</h3>
                  <p>
                    Informe o código recebido na confirmação (ex.:{' '}
                    <span className={styles.monoInline}>AG-XXXXXX</span>) e o
                    mesmo e-mail usado na reserva.
                  </p>
                </div>

                <div className={styles.lookupFields}>
                  <div className={styles.field}>
                    <label htmlFor="lookup-booking-code">
                      Código do agendamento
                    </label>
                    <input
                      autoCapitalize="characters"
                      autoComplete="off"
                      disabled={lookupLoading}
                      id="lookup-booking-code"
                      maxLength={16}
                      name="code"
                      onChange={(event) => {
                        setLookupCode(event.target.value.toUpperCase());
                        setLookupError(null);
                      }}
                      placeholder="AG-XXXXXX"
                      required
                      spellCheck={false}
                      type="text"
                      value={lookupCode}
                    />
                  </div>

                  <div className={styles.field}>
                    <label htmlFor="lookup-booking-email">
                      E-mail usado na reserva
                    </label>
                    <input
                      autoCapitalize="none"
                      autoComplete="email"
                      disabled={lookupLoading}
                      id="lookup-booking-email"
                      maxLength={320}
                      name="email"
                      onChange={(event) => {
                        setLookupEmail(event.target.value);
                        setLookupError(null);
                      }}
                      placeholder="seuemail@exemplo.com"
                      required
                      spellCheck={false}
                      type="email"
                      value={lookupEmail}
                    />
                  </div>
                </div>

                {lookupError ? (
                  <p
                    className={styles.errorBanner}
                    id={lookupErrorId}
                    role="alert"
                  >
                    {lookupError}
                  </p>
                ) : null}

                <div className={styles.lookupSubmitRow}>
                  <button
                    className={styles.submitButton}
                    disabled={lookupLoading}
                    type="submit"
                  >
                    <Icon name="search" size={16} strokeWidth={1.7} />
                    <span>
                      {lookupLoading
                        ? 'Consultando…'
                        : 'Buscar agendamento'}
                    </span>
                  </button>
                </div>
              </form>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
