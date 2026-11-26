import { digitsOnly } from '../auth/document';
import type { BusinessHourDay, DayOfWeek } from './barbershopApi';

export const DAY_OF_WEEK_LIST: readonly {
  dayOfWeek: DayOfWeek;
  shortLabel: string;
  label: string;
}[] = [
  { dayOfWeek: 1, shortLabel: 'Seg', label: 'Segunda-feira' },
  { dayOfWeek: 2, shortLabel: 'Ter', label: 'Terça-feira' },
  { dayOfWeek: 3, shortLabel: 'Qua', label: 'Quarta-feira' },
  { dayOfWeek: 4, shortLabel: 'Qui', label: 'Quinta-feira' },
  { dayOfWeek: 5, shortLabel: 'Sex', label: 'Sexta-feira' },
  { dayOfWeek: 6, shortLabel: 'Sáb', label: 'Sábado' },
  { dayOfWeek: 7, shortLabel: 'Dom', label: 'Domingo' },
] as const;

export function formatDurationMinutes(minutes: number): string {
  if (!Number.isFinite(minutes) || minutes <= 0) return '0 min';
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return `${rest} min`;
  if (rest === 0) return `${hours}h`;
  return `${hours}h ${rest}min`;
}

export function formatMoneyInput(amountMinor: number): string {
  return new Intl.NumberFormat('pt-BR', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
    useGrouping: false,
  }).format(amountMinor / 100);
}

/**
 * Converte texto monetário em reais (pt-BR) para centavos inteiros sem arredondar
 * nem descartar dígitos silenciosamente.
 */
export function parseMoneyInputToMinor(
  raw: string,
): { minor: number } | { error: string } {
  const cleaned = raw
    .trim()
    .replace(/^R\$\s*/i, '')
    .replace(/\s+/g, '');

  if (!cleaned) {
    return { error: 'Informe o valor do serviço em reais.' };
  }

  const hasComma = cleaned.includes(',');
  const hasDot = cleaned.includes('.');

  if (hasDot && !hasComma && /^\d+\.\d{1,2}$/.test(cleaned)) {
    return {
      error: 'Use vírgula para os centavos no formato em reais (ex.: 45,00).',
    };
  }

  const validPattern = hasDot
    ? /^\d{1,3}(\.\d{3})+(,\d{1,2})?$/
    : /^\d+(,\d{1,2})?$/;

  if (!validPattern.test(cleaned)) {
    return {
      error:
        'Informe um valor válido em reais com até duas casas decimais (ex.: 45,00).',
    };
  }

  const [intPartRaw, fracPartRaw = ''] = cleaned.split(',');
  const intDigits = intPartRaw.replace(/\./g, '');
  const fracDigits = fracPartRaw.padEnd(2, '0');
  const minor = Number(intDigits) * 100 + Number(fracDigits);

  if (!Number.isSafeInteger(minor) || minor <= 0) {
    return { error: 'O preço do serviço deve ser maior que R$ 0,00.' };
  }

  if (minor > 10_000_000) {
    return { error: 'Informe um preço até R$ 100.000,00.' };
  }

  return { minor };
}

export function getInitials(name: string, fallback = 'B'): string {
  const letters = name
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part.charAt(0).toLocaleUpperCase('pt-BR'))
    .join('');
  return letters || fallback;
}

export function cleanInstagramHandle(value?: string | null): string {
  if (!value) return '';
  return value
    .trim()
    .replace(/^https?:\/\/(www\.)?instagram\.com\//i, '')
    .replace(/^@+/, '')
    .replace(/\/+$/, '')
    .replace(/\s+/g, '')
    .slice(0, 30);
}

export function buildInstagramUrl(handle: string): string {
  const clean = cleanInstagramHandle(handle);
  return `https://instagram.com/${encodeURIComponent(clean)}`;
}

export function buildWhatsappUrl(
  phone: string,
  barbershopName: string,
): string {
  const digits = digitsOnly(phone);
  const fullDigits =
    digits.length === 10 || digits.length === 11 ? `55${digits}` : digits;
  const text = `Olá! Vim pela página da ${barbershopName} e gostaria de falar com a equipe.`;
  return `https://wa.me/${fullDigits}?text=${encodeURIComponent(text)}`;
}

function normalizeTimeValue(value: string | null | undefined): string | null {
  if (!value) return null;
  const trimmed = value.trim();
  const match = /^(\d{2}):(\d{2})/.exec(trimmed);
  if (!match) return null;
  return `${match[1]}:${match[2]}`;
}

export function createDefaultWeekHours(): BusinessHourDay[] {
  return DAY_OF_WEEK_LIST.map(({ dayOfWeek }) => {
    if (dayOfWeek === 7) {
      return {
        dayOfWeek,
        isOpen: false,
        openTime: null,
        closeTime: null,
        breakStartTime: null,
        breakEndTime: null,
      };
    }
    return {
      dayOfWeek,
      isOpen: true,
      openTime: '09:00',
      closeTime: dayOfWeek === 6 ? '18:00' : '19:00',
      breakStartTime: null,
      breakEndTime: null,
    };
  });
}

export function normalizeWeekDays(
  days: readonly BusinessHourDay[] | null | undefined,
): BusinessHourDay[] {
  const byDay = new Map<DayOfWeek, BusinessHourDay>();
  for (const item of days ?? []) {
    byDay.set(item.dayOfWeek, item);
  }

  const fallback = createDefaultWeekHours();
  return DAY_OF_WEEK_LIST.map(({ dayOfWeek }, index) => {
    const existing = byDay.get(dayOfWeek);
    if (!existing) {
      return days && days.length > 0
        ? {
            dayOfWeek,
            isOpen: false,
            openTime: null,
            closeTime: null,
            breakStartTime: null,
            breakEndTime: null,
          }
        : fallback[index];
    }

    if (!existing.isOpen) {
      return {
        dayOfWeek,
        isOpen: false,
        openTime: null,
        closeTime: null,
        breakStartTime: null,
        breakEndTime: null,
      };
    }

    const openTime = normalizeTimeValue(existing.openTime);
    const closeTime = normalizeTimeValue(existing.closeTime);
    const breakStartTime = normalizeTimeValue(existing.breakStartTime);
    const breakEndTime = normalizeTimeValue(existing.breakEndTime);

    return {
      dayOfWeek,
      isOpen: true,
      openTime,
      closeTime,
      breakStartTime,
      breakEndTime,
    };
  });
}

export function parseTimeToMinutes(value: string | null | undefined): number | null {
  if (!value) return null;
  const match = /^(\d{2}):(\d{2})$/.exec(value.trim());
  if (!match) return null;
  const hours = Number(match[1]);
  const minutes = Number(match[2]);
  if (
    !Number.isInteger(hours) ||
    !Number.isInteger(minutes) ||
    hours < 0 ||
    hours > 23 ||
    minutes < 0 ||
    minutes > 59
  ) {
    return null;
  }
  return hours * 60 + minutes;
}

export function validateWeekHours(
  days: readonly BusinessHourDay[],
): Partial<Record<DayOfWeek, string>> {
  const errors: Partial<Record<DayOfWeek, string>> = {};

  for (const day of days) {
    if (!day.isOpen) continue;

    const openMinutes = parseTimeToMinutes(day.openTime);
    const closeMinutes = parseTimeToMinutes(day.closeTime);

    if (openMinutes === null || closeMinutes === null) {
      errors[day.dayOfWeek] = 'Informe abertura e fechamento para este dia.';
      continue;
    }

    if (openMinutes >= closeMinutes) {
      errors[day.dayOfWeek] =
        'O horário de fechamento precisa ser depois da abertura.';
      continue;
    }

    const hasBreakStart = day.breakStartTime !== null && day.breakStartTime !== '';
    const hasBreakEnd = day.breakEndTime !== null && day.breakEndTime !== '';

    if (hasBreakStart !== hasBreakEnd) {
      errors[day.dayOfWeek] =
        'Informe início e fim do intervalo ou desative o intervalo.';
      continue;
    }

    if (hasBreakStart && hasBreakEnd) {
      const breakStart = parseTimeToMinutes(day.breakStartTime);
      const breakEnd = parseTimeToMinutes(day.breakEndTime);

      if (breakStart === null || breakEnd === null) {
        errors[day.dayOfWeek] = 'Informe horários válidos para o intervalo.';
        continue;
      }

      if (breakStart <= openMinutes || breakEnd >= closeMinutes) {
        errors[day.dayOfWeek] =
          'O intervalo precisa começar depois da abertura e terminar antes do fechamento.';
        continue;
      }

      if (breakStart >= breakEnd) {
        errors[day.dayOfWeek] =
          'O fim do intervalo precisa ser depois do início.';
      }
    }
  }

  return errors;
}

export function formatDayHoursSummary(day: BusinessHourDay): string {
  if (!day.isOpen || !day.openTime || !day.closeTime) {
    return 'Fechado';
  }
  const base = `${day.openTime} – ${day.closeTime}`;
  if (day.breakStartTime && day.breakEndTime) {
    return `${base} · intervalo ${day.breakStartTime}–${day.breakEndTime}`;
  }
  return base;
}

export function areWeekHoursEqual(
  left: readonly BusinessHourDay[],
  right: readonly BusinessHourDay[],
): boolean {
  if (left.length !== right.length) return false;
  return left.every((item, index) => {
    const other = right[index];
    return (
      item.dayOfWeek === other.dayOfWeek &&
      item.isOpen === other.isOpen &&
      (item.openTime ?? null) === (other.openTime ?? null) &&
      (item.closeTime ?? null) === (other.closeTime ?? null) &&
      (item.breakStartTime ?? null) === (other.breakStartTime ?? null) &&
      (item.breakEndTime ?? null) === (other.breakEndTime ?? null)
    );
  });
}
