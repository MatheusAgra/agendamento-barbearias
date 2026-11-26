import { mutateJson } from '../../shared/api/http';
import type { Session } from '../auth/session';
import type { BarbershopRow } from './overview/overview.types';

export type AuditActionType =
  | 'BARBERSHOP_SUSPENDED'
  | 'BARBERSHOP_REACTIVATED'
  | 'SUBSCRIPTION_CANCELLED';

export type AuditLogRow = {
  id: string;
  actorUserId: string;
  actorName: string;
  actorEmail: string;
  actorRole: string;
  actionType: AuditActionType;
  targetType: 'barbershop' | 'subscription';
  targetId: string;
  barbershopId: string | null;
  barbershopName: string | null;
  reason: string;
  previousState: string;
  newState: string;
  createdAt: string;
};

export type AuditLogPage = {
  items: AuditLogRow[];
  total: number;
  page: number;
  size: number;
};

export type SubscriptionRow = {
  id: string;
  barbershopId: string;
  barbershopName: string;
  planName: string;
  amountMinor: number;
  status: 'active' | 'pending' | 'cancelled';
  nextDueDate: string | null;
};

export type InvoiceRow = {
  id: string;
  barbershopId: string;
  barbershopName: string;
  amountMinor: number;
  balanceMinor: number;
  dueDate: string;
  status: 'open' | 'paid' | 'cancelled';
  overdue: boolean;
};

export type BarbershopDetailResponse = {
  barbershop: BarbershopRow;
  subscriptions: SubscriptionRow[];
  invoices: InvoiceRow[];
  auditLogs: AuditLogRow[];
};

export const REASON_MIN_LENGTH = 5;
export const REASON_MAX_LENGTH = 500;

export const AUDIT_ACTION_LABELS: Record<AuditActionType, string> = {
  BARBERSHOP_SUSPENDED: 'Suspensão de barbearia',
  BARBERSHOP_REACTIVATED: 'Reativação de barbearia',
  SUBSCRIPTION_CANCELLED: 'Cancelamento de assinatura',
};

const ROLE_LABELS: Record<string, string> = {
  PLATFORM_OWNER: 'Dono da plataforma',
  PLATFORM_MANAGER: 'Gerente da plataforma',
  BARBERSHOP_OWNER: 'Dono da barbearia',
};

const STATE_LABELS: Record<string, string> = {
  active: 'Ativa',
  suspended: 'Suspensa',
  closed: 'Encerrada',
  pending: 'Pendente',
  cancelled: 'Cancelada',
};

const auditDateTimeFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  timeZone: 'America/Sao_Paulo',
});

export function formatAuditRole(role: string): string {
  return ROLE_LABELS[role] ?? role;
}

export function formatAuditState(state: string): string {
  return STATE_LABELS[state] ?? state;
}

export function formatAuditDateTime(value: string): string {
  if (!value) return '—';
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime())
    ? value
    : auditDateTimeFormatter.format(parsed);
}

export function validateActionReason(reason: string): string | null {
  const trimmed = reason.trim();
  if (trimmed.length < REASON_MIN_LENGTH) {
    return `Informe um motivo com pelo menos ${REASON_MIN_LENGTH} caracteres.`;
  }
  if (trimmed.length > REASON_MAX_LENGTH) {
    return `O motivo deve ter no máximo ${REASON_MAX_LENGTH} caracteres.`;
  }
  return null;
}

export function suspendBarbershop(
  session: Session,
  barbershopId: string,
  reason: string,
): Promise<BarbershopDetailResponse> {
  return mutateJson<BarbershopDetailResponse>(
    `/api/platform/barbershops/${encodeURIComponent(barbershopId)}/suspend`,
    {
      method: 'POST',
      body: { reason: reason.trim() },
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    },
  );
}

export function reactivateBarbershop(
  session: Session,
  barbershopId: string,
  reason: string,
): Promise<BarbershopDetailResponse> {
  return mutateJson<BarbershopDetailResponse>(
    `/api/platform/barbershops/${encodeURIComponent(barbershopId)}/reactivate`,
    {
      method: 'POST',
      body: { reason: reason.trim() },
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    },
  );
}

export function cancelPlatformSubscription(
  session: Session,
  subscriptionId: string,
  reason: string,
): Promise<SubscriptionRow> {
  return mutateJson<SubscriptionRow>(
    `/api/platform/subscriptions/${encodeURIComponent(subscriptionId)}/cancel`,
    {
      method: 'POST',
      body: { reason: reason.trim() },
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    },
  );
}
