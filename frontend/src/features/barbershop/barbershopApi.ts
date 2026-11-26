import { HttpError, mutateJson, requestJson } from '../../shared/api/http';
import type { Session } from '../auth/session';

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
  createdAt?: string;
};

export type BarbershopPayload = {
  name: string;
  city: string;
  state: string;
  phone: string;
  slug: string;
};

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
    if (error instanceof HttpError) {
      if (
        error.status === 402 ||
        (error.status === 403 && error.code === 'SUBSCRIPTION_BLOCKED')
      ) {
        throw new Error(
          error.serverMessage ||
            'Sua assinatura está bloqueada por atraso ou encerramento. Regularize o pagamento para editar os dados.',
          { cause: error },
        );
      }
      if (error.status === 409) {
        throw new Error(
          error.serverMessage ||
            'Esse endereço curto já está sendo utilizado por outra barbearia.',
          { cause: error },
        );
      }
      if (error.status === 400) {
        throw new Error(
          error.serverMessage ||
            'Confira os campos informados antes de salvar.',
          { cause: error },
        );
      }
    }
    throw error;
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
