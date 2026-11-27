import { HttpError, requestJson } from '../../shared/api/http';
import type { AccentColorKey } from '../barbershop/accentPalette';
import type { BusinessHourDay } from '../barbershop/barbershopApi';

export type PublicServiceItem = {
  id: string;
  name: string;
  description: string | null;
  durationMinutes: number;
  priceMinor: number;
};

export type PublicBarberItem = {
  id: string;
  name: string;
  roleTitle: string | null;
  bio: string | null;
  avatarUrl: string | null;
  allServices: boolean;
  serviceIds: string[];
  usesBarbershopHours: boolean;
  businessHours: BusinessHourDay[];
};

export type PublicBarbershopProfile = {
  name: string;
  slug: string;
  description: string | null;
  addressLine: string | null;
  neighborhood: string | null;
  city: string;
  state: string;
  phone: string;
  instagramHandle: string | null;
  accentColor: AccentColorKey;
  logoUrl: string | null;
  bookingSlotIntervalMinutes: number;
  minBookingNoticeMinutes: number;
  maxBookingAdvanceDays: number;
  cancellationDeadlineHours: number;
  hoursConfigured: boolean;
  businessHours: BusinessHourDay[];
  services: PublicServiceItem[];
  barbers: PublicBarberItem[];
};

export type PublicPlatformInfo = {
  planAvailable: boolean;
  planName: string | null;
  planAmountMinor: number | null;
  gracePeriodDays: number;
};

export type PublicAvailabilitySlot = {
  startsAt: string;
  endsAt: string;
  time: string;
  availableBarberIds: string[];
};

export type PublicAvailabilityResponse = {
  date: string;
  serviceId: string;
  serviceDurationMinutes: number;
  slotIntervalMinutes: number;
  minBookingNoticeMinutes: number;
  maxBookingAdvanceDays: number;
  cancellationDeadlineHours: number;
  slots: PublicAvailabilitySlot[];
};

export type PublicAppointmentStatus =
  | 'confirmed'
  | 'completed'
  | 'cancelled'
  | 'no_show';

export type PublicAppointment = {
  id: string;
  bookingCode: string;
  managementToken: string | null;
  managementPath: string;
  status: PublicAppointmentStatus;
  startsAt: string;
  endsAt: string;
  date: string;
  time: string;
  serviceId: string;
  serviceName: string;
  serviceDurationMinutes: number;
  servicePriceMinor: number;
  barberId: string;
  barberName: string;
  customerName: string;
  customerPhone: string;
  customerEmail: string;
  notes: string | null;
  canCancel: boolean;
  cancellationDeadlineAt: string;
  cancellationDeadlineHours: number;
  cancelledAt: string | null;
  cancelledBy: string | null;
  cancellationReason: string | null;
};

export type CreatePublicAppointmentPayload = {
  serviceId: string;
  barberId: string | null;
  date: string;
  time: string;
  customerName: string;
  customerPhone: string;
  customerEmail: string;
  notes?: string | null;
};

export type LookupPublicAppointmentQuery = {
  token?: string;
  code?: string;
  email?: string;
};

export type CancelPublicAppointmentPayload = {
  token?: string | null;
  code?: string | null;
  email?: string | null;
  reason?: string | null;
};

async function postPublicJson<T>(path: string, body: unknown): Promise<T> {
  try {
    return await requestJson<T>(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      cache: 'no-store',
    });
  } catch (error) {
    if (error instanceof HttpError) {
      throw error;
    }
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw error;
    }
    throw new Error(
      'Não foi possível conectar ao servidor. Confira a conexão e tente novamente.',
      { cause: error },
    );
  }
}

export function getPublicPlatformInfo(signal?: AbortSignal) {
  return requestJson<PublicPlatformInfo>('/api/public/platform-info', {
    signal,
    cache: 'no-store',
  });
}

export function getPublicBarbershop(slug: string, signal?: AbortSignal) {
  return requestJson<PublicBarbershopProfile>(
    `/api/public/barbershops/${encodeURIComponent(slug)}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}

export function getPublicAvailability(
  slug: string,
  params: { serviceId: string; date: string; barberId?: string },
  signal?: AbortSignal,
) {
  const searchParams = new URLSearchParams({
    serviceId: params.serviceId,
    date: params.date,
  });
  if (params.barberId?.trim()) {
    searchParams.set('barberId', params.barberId.trim());
  }
  return requestJson<PublicAvailabilityResponse>(
    `/api/public/barbershops/${encodeURIComponent(slug)}/availability?${searchParams.toString()}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}

export function createPublicAppointment(
  slug: string,
  payload: CreatePublicAppointmentPayload,
) {
  return postPublicJson<PublicAppointment>(
    `/api/public/barbershops/${encodeURIComponent(slug)}/appointments`,
    payload,
  );
}

export function lookupPublicAppointment(
  slug: string,
  query: LookupPublicAppointmentQuery,
  signal?: AbortSignal,
) {
  const searchParams = new URLSearchParams();
  if (query.token?.trim()) {
    searchParams.set('token', query.token.trim());
  } else {
    if (query.code?.trim()) {
      searchParams.set('code', query.code.trim().toUpperCase());
    }
    if (query.email?.trim()) {
      searchParams.set('email', query.email.trim());
    }
  }
  return requestJson<PublicAppointment>(
    `/api/public/barbershops/${encodeURIComponent(slug)}/appointments/lookup?${searchParams.toString()}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}

export function cancelPublicAppointment(
  slug: string,
  payload: CancelPublicAppointmentPayload,
) {
  return postPublicJson<PublicAppointment>(
    `/api/public/barbershops/${encodeURIComponent(slug)}/appointments/cancel`,
    payload,
  );
}
