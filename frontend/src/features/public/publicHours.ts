import type { BusinessHourDay, DayOfWeek } from '../barbershop/barbershopApi';
import {
  normalizeWeekDays,
  parseTimeToMinutes,
} from '../barbershop/catalogHelpers';

export type BrasiliaOpenStatus = {
  state: 'open' | 'break' | 'closed';
  label: string;
  todayDayOfWeek: DayOfWeek;
};

const WEEKDAY_MAP: Record<string, DayOfWeek> = {
  Mon: 1,
  Tue: 2,
  Wed: 3,
  Thu: 4,
  Fri: 5,
  Sat: 6,
  Sun: 7,
};

export function getBrasiliaTimeInfo(now = new Date()): {
  dayOfWeek: DayOfWeek;
  minutesSinceMidnight: number;
} {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Sao_Paulo',
    weekday: 'short',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(now);

  const weekdayPart =
    parts.find((part) => part.type === 'weekday')?.value ?? 'Mon';
  const hourRaw = Number(
    parts.find((part) => part.type === 'hour')?.value ?? '0',
  );
  const minuteRaw = Number(
    parts.find((part) => part.type === 'minute')?.value ?? '0',
  );

  const dayOfWeek = WEEKDAY_MAP[weekdayPart] ?? 1;
  const hour = hourRaw === 24 ? 0 : hourRaw;
  const minutesSinceMidnight = hour * 60 + minuteRaw;

  return { dayOfWeek, minutesSinceMidnight };
}

export function computeBrasiliaOpenStatus(
  businessHours: readonly BusinessHourDay[],
  now = new Date(),
): BrasiliaOpenStatus {
  const { dayOfWeek, minutesSinceMidnight } = getBrasiliaTimeInfo(now);
  const normalizedDays = normalizeWeekDays(businessHours);
  const today = normalizedDays.find((item) => item.dayOfWeek === dayOfWeek);

  if (!today || !today.isOpen || !today.openTime || !today.closeTime) {
    return {
      state: 'closed',
      label: 'Fechada agora',
      todayDayOfWeek: dayOfWeek,
    };
  }

  const openMinutes = parseTimeToMinutes(today.openTime);
  const closeMinutes = parseTimeToMinutes(today.closeTime);

  if (
    openMinutes === null ||
    closeMinutes === null ||
    minutesSinceMidnight < openMinutes ||
    minutesSinceMidnight >= closeMinutes
  ) {
    return {
      state: 'closed',
      label: 'Fechada agora',
      todayDayOfWeek: dayOfWeek,
    };
  }

  const breakStartMinutes = parseTimeToMinutes(today.breakStartTime);
  const breakEndMinutes = parseTimeToMinutes(today.breakEndTime);

  if (
    breakStartMinutes !== null &&
    breakEndMinutes !== null &&
    today.breakEndTime &&
    minutesSinceMidnight >= breakStartMinutes &&
    minutesSinceMidnight < breakEndMinutes
  ) {
    return {
      state: 'break',
      label: `Em intervalo · retorna às ${today.breakEndTime}`,
      todayDayOfWeek: dayOfWeek,
    };
  }

  return {
    state: 'open',
    label: `Aberta agora · fecha às ${today.closeTime}`,
    todayDayOfWeek: dayOfWeek,
  };
}
