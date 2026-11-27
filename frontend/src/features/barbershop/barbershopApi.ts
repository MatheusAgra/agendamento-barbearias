import { HttpError, mutateJson, requestJson } from '../../shared/api/http';
import type { Session } from '../auth/session';
import type { AccentColorKey } from './accentPalette';

export type BillingMethod = 'PIX' | 'CREDIT_CARD';

export type AccessState =
  | 'no_subscription'
  | 'pending_payment'
  | 'active'
  | 'grace_period'
  | 'blocked'
  | 'cancelled_active'
  | 'cancelled_expired'
  | string;

export type SubscriptionSummary = {
  id: string;
  status: string;
  planName?: string | null;
  billingMethod?: BillingMethod | string | null;
  amountMinor?: number | null;
  currency?: string | null;
  nextDueDate?: string | null;
  currentPeriodEnd?: string | null;
  cancelAtPeriodEnd?: boolean;
  checkoutUrl?: string | null;
  dueDate?: string | null;
};

export type BillingStatusResponse = {
  accessState: AccessState;
  canCreateBarbershop: boolean;
  hasBarbershop: boolean;
  planName: string;
  planAmountMinor: number;
  gracePeriodDays: number;
  subscription: SubscriptionSummary | null;
  overdueDays: number;
  graceDaysRemaining: number;
  gracePeriodEndsOn?: string | null;
  checkoutUrl: string | null;
};

export type CheckoutResponse = {
  subscriptionId: string;
  checkoutUrl: string;
  status: string;
};

export type BarbershopProfile = {
  id: string;
  name: string;
  city: string;
  state: string;
  phone: string;
  slug: string;
  status?: string;
  description: string | null;
  addressLine: string | null;
  neighborhood: string | null;
  instagramHandle: string | null;
  accentColor: AccentColorKey;
  logoUrl?: string | null;
  bookingSlotIntervalMinutes: number;
  minBookingNoticeMinutes: number;
  maxBookingAdvanceDays: number;
  cancellationDeadlineHours: number;
  reminderEnabled: boolean;
  reminderHoursBefore: number;
  createdAt?: string;
};

export type BarbershopPayload = {
  name: string;
  city: string;
  state: string;
  phone: string;
  slug: string;
  description?: string | null;
  addressLine?: string | null;
  neighborhood?: string | null;
  instagramHandle?: string | null;
  accentColor?: AccentColorKey;
  bookingSlotIntervalMinutes?: number;
  minBookingNoticeMinutes?: number;
  maxBookingAdvanceDays?: number;
  cancellationDeadlineHours?: number;
  reminderEnabled?: boolean;
  reminderHoursBefore?: number;
};

export type DayOfWeek = 1 | 2 | 3 | 4 | 5 | 6 | 7;

export type BusinessHourDay = {
  dayOfWeek: DayOfWeek;
  isOpen: boolean;
  openTime: string | null;
  closeTime: string | null;
  breakStartTime: string | null;
  breakEndTime: string | null;
};

export type BarbershopServiceItem = {
  id: string;
  name: string;
  description: string | null;
  durationMinutes: number;
  priceMinor: number;
  active: boolean;
  displayOrder: number;
};

export type BarbershopServicePayload = {
  name: string;
  description: string | null;
  durationMinutes: number;
  priceMinor: number;
  active: boolean;
};

export type BarbershopBarberItem = {
  id: string;
  name: string;
  roleTitle: string | null;
  bio: string | null;
  phone: string | null;
  active: boolean;
  allServices: boolean;
  serviceIds: string[];
  usesBarbershopHours: boolean;
  businessHours: BusinessHourDay[];
  displayOrder: number;
  avatarUrl?: string | null;
};

export type BarbershopBarberPayload = {
  name: string;
  roleTitle: string | null;
  bio: string | null;
  phone: string | null;
  active: boolean;
  allServices: boolean;
  serviceIds: string[];
  usesBarbershopHours: boolean;
  businessHours: BusinessHourDay[];
};

export type BarbershopHoursResponse = {
  configured: boolean;
  days: BusinessHourDay[];
};

function mapOwnerWriteError(error: unknown, fallbackMessage: string): never {
  if (error instanceof HttpError) {
    if (error.status === 401) {
      throw error;
    }
    if (error.status === 403 && error.code === 'BARBERSHOP_SUSPENDED') {
      throw new HttpError(
        error.status,
        error.code,
        error.serverMessage ||
          'Esta barbearia está suspensa pela plataforma. As alterações estão bloqueadas no momento.',
      );
    }
    if (
      error.status === 402 ||
      (error.status === 403 && error.code === 'SUBSCRIPTION_BLOCKED')
    ) {
      throw new HttpError(
        error.status,
        error.code,
        error.serverMessage ||
          'Sua assinatura está bloqueada por atraso ou encerramento. Regularize o pagamento para editar os dados.',
      );
    }
    if (error.status === 409) {
      throw new HttpError(
        error.status,
        error.code,
        error.serverMessage || fallbackMessage,
      );
    }
    if (error.status === 400) {
      throw new HttpError(
        error.status,
        error.code,
        error.serverMessage || 'Confira os campos informados antes de salvar.',
      );
    }
    if (error.status === 404) {
      throw new HttpError(
        error.status,
        error.code,
        error.serverMessage || 'Esse registro não foi encontrado.',
      );
    }
  }
  throw error;
}

export function getBillingStatus(signal?: AbortSignal) {
  return requestJson<BillingStatusResponse>('/api/billing/status', {
    signal,
    cache: 'no-store',
  });
}

export async function startBillingCheckout(
  session: Session,
  billingMethod: BillingMethod,
): Promise<CheckoutResponse> {
  try {
    return await mutateJson<CheckoutResponse>('/api/billing/checkout', {
      method: 'POST',
      body: { billingMethod },
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    if (error instanceof HttpError && error.status === 409) {
      throw new Error(
        error.serverMessage ||
          'Sua assinatura já está ativa no momento. Atualize o status para continuar.',
        { cause: error },
      );
    }
    throw error;
  }
}

export async function cancelOwnerSubscription(session: Session): Promise<void> {
  await mutateJson<unknown>('/api/billing/subscription/cancel', {
    method: 'POST',
    csrfHeaderName: session.csrfHeaderName,
    csrfToken: session.csrfToken,
  });
}

export function getBarbershop(signal?: AbortSignal) {
  return requestJson<BarbershopProfile>('/api/barbershop', {
    signal,
    cache: 'no-store',
  });
}

export async function createBarbershop(
  session: Session,
  payload: BarbershopPayload,
): Promise<BarbershopProfile> {
  try {
    return await mutateJson<BarbershopProfile>('/api/barbershop', {
      method: 'POST',
      body: payload,
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    if (error instanceof HttpError) {
      if (error.status === 403) {
        throw new Error(
          error.serverMessage ||
            'O cadastro da barbearia só é liberado após a confirmação do pagamento no servidor.',
          { cause: error },
        );
      }
      if (error.status === 409) {
        throw new Error(
          error.serverMessage ||
            'Esse endereço curto (/b/slug) já está em uso ou sua conta já possui uma barbearia.',
          { cause: error },
        );
      }
      if (error.status === 400) {
        throw new Error(
          error.serverMessage ||
            'Confira os dados informados da barbearia e tente novamente.',
          { cause: error },
        );
      }
    }
    throw error;
  }
}

export async function updateBarbershop(
  session: Session,
  payload: BarbershopPayload,
): Promise<BarbershopProfile> {
  try {
    return await mutateJson<BarbershopProfile>('/api/barbershop', {
      method: 'PUT',
      body: payload,
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    mapOwnerWriteError(
      error,
      'Esse endereço curto já está sendo utilizado por outra barbearia.',
    );
  }
}

export function listBarbershopServices(signal?: AbortSignal) {
  return requestJson<{ items: BarbershopServiceItem[] }>(
    '/api/barbershop/services',
    {
      signal,
      cache: 'no-store',
    },
  );
}

export async function createBarbershopService(
  session: Session,
  payload: BarbershopServicePayload,
): Promise<BarbershopServiceItem> {
  try {
    return await mutateJson<BarbershopServiceItem>('/api/barbershop/services', {
      method: 'POST',
      body: payload,
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    mapOwnerWriteError(error, 'Não foi possível cadastrar este serviço.');
  }
}

export async function updateBarbershopService(
  session: Session,
  serviceId: string,
  payload: BarbershopServicePayload,
): Promise<BarbershopServiceItem> {
  try {
    return await mutateJson<BarbershopServiceItem>(
      `/api/barbershop/services/${encodeURIComponent(serviceId)}`,
      {
        method: 'PUT',
        body: payload,
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOwnerWriteError(error, 'Não foi possível atualizar este serviço.');
  }
}

export async function deleteBarbershopService(
  session: Session,
  serviceId: string,
): Promise<void> {
  try {
    await mutateJson<void>(
      `/api/barbershop/services/${encodeURIComponent(serviceId)}`,
      {
        method: 'DELETE',
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOwnerWriteError(error, 'Não foi possível excluir este serviço.');
  }
}

export function listBarbershopBarbers(signal?: AbortSignal) {
  return requestJson<{ items: BarbershopBarberItem[] }>(
    '/api/barbershop/barbers',
    {
      signal,
      cache: 'no-store',
    },
  );
}

export async function createBarbershopBarber(
  session: Session,
  payload: BarbershopBarberPayload,
): Promise<BarbershopBarberItem> {
  try {
    return await mutateJson<BarbershopBarberItem>('/api/barbershop/barbers', {
      method: 'POST',
      body: payload,
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    mapOwnerWriteError(error, 'Não foi possível cadastrar este barbeiro.');
  }
}

export async function updateBarbershopBarber(
  session: Session,
  barberId: string,
  payload: BarbershopBarberPayload,
): Promise<BarbershopBarberItem> {
  try {
    return await mutateJson<BarbershopBarberItem>(
      `/api/barbershop/barbers/${encodeURIComponent(barberId)}`,
      {
        method: 'PUT',
        body: payload,
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOwnerWriteError(error, 'Não foi possível atualizar este barbeiro.');
  }
}

export async function deleteBarbershopBarber(
  session: Session,
  barberId: string,
): Promise<void> {
  try {
    await mutateJson<void>(
      `/api/barbershop/barbers/${encodeURIComponent(barberId)}`,
      {
        method: 'DELETE',
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOwnerWriteError(error, 'Não foi possível excluir este barbeiro.');
  }
}

export function getBarbershopHours(signal?: AbortSignal) {
  return requestJson<BarbershopHoursResponse>('/api/barbershop/hours', {
    signal,
    cache: 'no-store',
  });
}

export async function updateBarbershopHours(
  session: Session,
  days: BusinessHourDay[],
): Promise<BarbershopHoursResponse> {
  try {
    return await mutateJson<BarbershopHoursResponse>('/api/barbershop/hours', {
      method: 'PUT',
      body: { days },
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    mapOwnerWriteError(error, 'Não foi possível salvar o expediente.');
  }
}

export function isAccessBlocked(status: BillingStatusResponse): boolean {
  return (
    status.accessState === 'blocked' ||
    status.accessState === 'cancelled_expired'
  );
}

export function isCancelledWithRemainingAccess(
  status: BillingStatusResponse,
): boolean {
  if (isAccessBlocked(status)) return false;
  return (
    Boolean(status.subscription?.cancelAtPeriodEnd) ||
    status.accessState === 'cancelled_active' ||
    status.accessState === 'cancelled_grace'
  );
}
