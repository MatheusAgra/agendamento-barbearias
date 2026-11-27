import { HttpError, mutateJson, requestJson } from '../../shared/api/http';
import type { AccountRole, PasswordLinkPurpose, Session } from '../auth/session';

export type BarbershopAppointmentStatus =
  | 'confirmed'
  | 'completed'
  | 'cancelled'
  | 'no_show';

export type BarbershopAppointmentSource = 'public_online' | 'manual_panel';

export type BarbershopAppointmentItem = {
  id: string;
  bookingCode: string;
  status: BarbershopAppointmentStatus;
  source: BarbershopAppointmentSource;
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
  cancelledAt?: string | null;
  cancelledBy?: string | null;
  cancellationReason?: string | null;
  createdAt?: string;
};

export type CreateManualAppointmentPayload = {
  serviceId: string;
  barberId: string;
  date: string;
  time: string;
  customerName: string;
  customerPhone: string;
  customerEmail: string;
  notes?: string | null;
};

export type UpdateAppointmentStatusPayload = {
  status: 'completed' | 'no_show' | 'cancelled';
  reason?: string | null;
};

export type TimeBlockItem = {
  id: string;
  barberId: string | null;
  barberName?: string | null;
  startsAt: string;
  endsAt: string;
  reason: string;
  createdAt?: string;
};

export type CreateTimeBlockPayload = {
  barberId: string | null;
  startsAt: string;
  endsAt: string;
  reason: string;
};

export type BarbershopReportsSummary = {
  totalAppointments: number;
  completedAppointments: number;
  confirmedAppointments: number;
  cancelledAppointments: number;
  noShowAppointments: number;
  realizedRevenueMinor: number;
  projectedRevenueMinor: number;
  averageTicketMinor: number;
  attendanceRatePercent: number;
};

export type BarbershopReportServiceItem = {
  serviceId: string;
  serviceName: string;
  completedCount: number;
  totalCount: number;
  revenueMinor: number;
  sharePercent: number;
};

export type BarbershopReportBarberItem = {
  barberId: string;
  barberName: string;
  completedCount: number;
  confirmedCount: number;
  cancelledCount: number;
  noShowCount: number;
  revenueMinor: number;
};

export type BarbershopReportDailyPoint = {
  date: string;
  completedCount: number;
  confirmedCount: number;
  cancelledCount: number;
  noShowCount: number;
  realizedRevenueMinor: number;
};

export type BarbershopReportsResponse = {
  from: string;
  to: string;
  summary: BarbershopReportsSummary;
  topServices: BarbershopReportServiceItem[];
  barberPerformance: BarbershopReportBarberItem[];
  dailySeries: BarbershopReportDailyPoint[];
};

export type NotificationChannel = 'EMAIL' | 'WHATSAPP';

export type NotificationDeliveryStatus = 'SENT' | 'LOGGED' | 'FAILED';

export type NotificationEventType =
  | 'BOOKING_CONFIRMED'
  | 'BOOKING_CANCELLED'
  | 'BOOKING_REMINDER'
  | 'PASSWORD_RESET'
  | 'STAFF_INVITE'
  | string;

export type NotificationDeliveryItem = {
  id: string;
  appointmentId: string | null;
  channel: NotificationChannel;
  eventType: NotificationEventType;
  recipientName: string | null;
  recipientAddress: string;
  subject: string | null;
  body: string;
  status: NotificationDeliveryStatus;
  errorMessage: string | null;
  createdAt: string;
};

export type StaffMemberStatus = 'ACTIVE' | 'PENDING_INVITE' | 'DISABLED';

export type BarbershopStaffMember = {
  userId: string;
  name: string;
  email: string;
  role: AccountRole;
  barberId: string | null;
  barberName: string | null;
  enabled: boolean;
  status: StaffMemberStatus;
  createdAt: string;
};

export type StaffActionLink = {
  path: string;
  purpose: PasswordLinkPurpose;
  expiresAt: string;
};

export type CreateBarbershopStaffResponse = {
  member: BarbershopStaffMember;
  actionLink: StaffActionLink;
};

export type MediaUploadResponse = {
  assetId: string;
  url: string;
  contentType: string;
  sizeBytes: number;
};

const ALLOWED_IMAGE_MIME_TYPES = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
]);

export const MAX_MEDIA_SIZE_BYTES = 2 * 1024 * 1024;

export function validateImageFile(file: File): string | null {
  const type = file.type.trim().toLowerCase();
  const hasValidMime = type ? ALLOWED_IMAGE_MIME_TYPES.has(type) : false;
  const hasValidExtension = /\.(jpe?g|png|webp)$/i.test(file.name);

  if (!hasValidMime && !(type === '' && hasValidExtension)) {
    return 'Envie uma imagem nos formatos JPG, PNG ou WEBP.';
  }
  if (file.size <= 0) {
    return 'O arquivo selecionado está vazio.';
  }
  if (file.size > MAX_MEDIA_SIZE_BYTES) {
    return 'A imagem deve ter no máximo 2 MB.';
  }
  return null;
}

function mapOperationalWriteError(error: unknown, fallbackMessage: string): never {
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
          'Sua assinatura está bloqueada por atraso ou encerramento. Regularize o pagamento para continuar.',
      );
    }
    if (error.status === 413) {
      throw new HttpError(
        error.status,
        error.code,
        error.serverMessage || 'A imagem deve ter no máximo 2 MB.',
      );
    }
    if (error.status === 415) {
      throw new HttpError(
        error.status,
        error.code,
        error.serverMessage || 'Envie uma imagem nos formatos JPG, PNG ou WEBP.',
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
        error.serverMessage || 'Confira os campos informados e tente novamente.',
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

async function parseMultipartError(response: Response): Promise<HttpError> {
  let code: string | undefined;
  let serverMessage: string | undefined;
  const contentType = response.headers.get('content-type') ?? '';

  if (
    contentType.includes('application/json') ||
    contentType.includes('application/problem+json')
  ) {
    try {
      const body = (await response.json()) as Record<string, unknown>;
      if (typeof body.code === 'string' && body.code.trim()) {
        code = body.code.trim();
      }
      if (typeof body.message === 'string' && body.message.trim()) {
        serverMessage = body.message.trim();
      } else if (typeof body.detail === 'string' && body.detail.trim()) {
        serverMessage = body.detail.trim();
      }
    } catch {
      // Mantém a mensagem padrão quando o corpo de erro não puder ser interpretado.
    }
  }

  return new HttpError(response.status, code, serverMessage);
}

async function uploadMultipartImage(
  path: string,
  session: Session,
  file: File,
  fallbackMessage: string,
): Promise<MediaUploadResponse> {
  const formData = new FormData();
  formData.append('file', file);

  let response: Response;
  try {
    // Envia apenas Accept e CSRF para que o navegador defina o boundary de multipart/form-data.
    response = await fetch(path, {
      method: 'POST',
      credentials: 'same-origin',
      signal: AbortSignal.timeout(30000),
      headers: {
        Accept: 'application/json',
        [session.csrfHeaderName]: session.csrfToken,
      },
      body: formData,
    });
  } catch {
    throw new Error(
      'Não foi possível conectar ao servidor para enviar a imagem. Confira a conexão e tente novamente.',
    );
  }

  if (!response.ok) {
    const parsedError = await parseMultipartError(response);
    mapOperationalWriteError(parsedError, fallbackMessage);
  }

  if (!response.headers.get('content-type')?.includes('application/json')) {
    throw new Error('O servidor devolveu uma resposta inesperada ao salvar a imagem.');
  }

  return (await response.json()) as MediaUploadResponse;
}

export function listBarbershopAppointments(
  params: { from: string; to: string; barberId?: string; status?: string },
  signal?: AbortSignal,
) {
  const query = new URLSearchParams({
    from: params.from,
    to: params.to,
  });
  if (params.barberId) {
    query.set('barberId', params.barberId);
  }
  if (params.status && params.status !== 'all') {
    query.set('status', params.status);
  }

  return requestJson<{ items: BarbershopAppointmentItem[] }>(
    `/api/barbershop/appointments?${query.toString()}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}

export async function createManualAppointment(
  session: Session,
  payload: CreateManualAppointmentPayload,
): Promise<BarbershopAppointmentItem> {
  try {
    return await mutateJson<BarbershopAppointmentItem>(
      '/api/barbershop/appointments',
      {
        method: 'POST',
        body: payload,
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Este horário já está ocupado ou bloqueado para o barbeiro selecionado.',
    );
  }
}

export async function updateAppointmentStatus(
  session: Session,
  appointmentId: string,
  payload: UpdateAppointmentStatusPayload,
): Promise<BarbershopAppointmentItem> {
  try {
    return await mutateJson<BarbershopAppointmentItem>(
      `/api/barbershop/appointments/${encodeURIComponent(appointmentId)}/status`,
      {
        method: 'PATCH',
        body: payload,
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível atualizar a situação deste agendamento.',
    );
  }
}

export function listTimeBlocks(
  params: { from: string; to: string; barberId?: string },
  signal?: AbortSignal,
) {
  const query = new URLSearchParams({
    from: params.from,
    to: params.to,
  });
  if (params.barberId) {
    query.set('barberId', params.barberId);
  }

  return requestJson<{ items: TimeBlockItem[] }>(
    `/api/barbershop/time-blocks?${query.toString()}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}

export async function createTimeBlock(
  session: Session,
  payload: CreateTimeBlockPayload,
): Promise<TimeBlockItem> {
  try {
    return await mutateJson<TimeBlockItem>('/api/barbershop/time-blocks', {
      method: 'POST',
      body: payload,
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível cadastrar este bloqueio de horário.',
    );
  }
}

export async function deleteTimeBlock(
  session: Session,
  blockId: string,
): Promise<void> {
  try {
    await mutateJson<void>(
      `/api/barbershop/time-blocks/${encodeURIComponent(blockId)}`,
      {
        method: 'DELETE',
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível remover este bloqueio de horário.',
    );
  }
}

export function getBarbershopReports(
  params: { from: string; to: string },
  signal?: AbortSignal,
) {
  const query = new URLSearchParams({
    from: params.from,
    to: params.to,
  });
  return requestJson<BarbershopReportsResponse>(
    `/api/barbershop/reports?${query.toString()}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}

export function listBarbershopNotifications(limit = 50, signal?: AbortSignal) {
  const query = new URLSearchParams({ limit: String(limit) });
  return requestJson<{ items: NotificationDeliveryItem[] }>(
    `/api/barbershop/notifications?${query.toString()}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}

export function listBarbershopStaff(signal?: AbortSignal) {
  return requestJson<{ items: BarbershopStaffMember[] }>(
    '/api/barbershop/staff',
    {
      signal,
      cache: 'no-store',
    },
  );
}

export async function createBarbershopManager(
  session: Session,
  payload: { name: string; email: string },
): Promise<CreateBarbershopStaffResponse> {
  try {
    return await mutateJson<CreateBarbershopStaffResponse>(
      '/api/barbershop/staff/managers',
      {
        method: 'POST',
        body: payload,
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Já existe uma conta cadastrada com este e-mail.',
    );
  }
}

export async function enableBarberAccount(
  session: Session,
  barberId: string,
  payload: { email: string },
): Promise<CreateBarbershopStaffResponse> {
  try {
    return await mutateJson<CreateBarbershopStaffResponse>(
      `/api/barbershop/staff/barbers/${encodeURIComponent(barberId)}/account`,
      {
        method: 'POST',
        body: payload,
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Este barbeiro já possui conta ou o e-mail já está em uso.',
    );
  }
}

export async function disableBarbershopStaff(
  session: Session,
  userId: string,
): Promise<BarbershopStaffMember> {
  try {
    return await mutateJson<BarbershopStaffMember>(
      `/api/barbershop/staff/${encodeURIComponent(userId)}/disable`,
      {
        method: 'POST',
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível desativar esta conta de acesso.',
    );
  }
}

export async function enableBarbershopStaff(
  session: Session,
  userId: string,
): Promise<BarbershopStaffMember> {
  try {
    return await mutateJson<BarbershopStaffMember>(
      `/api/barbershop/staff/${encodeURIComponent(userId)}/enable`,
      {
        method: 'POST',
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível reativar esta conta de acesso.',
    );
  }
}

export async function issueBarbershopStaffResetLink(
  session: Session,
  userId: string,
): Promise<StaffActionLink> {
  try {
    return await mutateJson<StaffActionLink>(
      `/api/barbershop/staff/${encodeURIComponent(userId)}/reset-link`,
      {
        method: 'POST',
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível gerar o link temporário de senha.',
    );
  }
}

export function uploadBarbershopLogo(
  session: Session,
  file: File,
): Promise<MediaUploadResponse> {
  return uploadMultipartImage(
    '/api/barbershop/logo',
    session,
    file,
    'Não foi possível salvar o logotipo da barbearia.',
  );
}

export async function deleteBarbershopLogo(session: Session): Promise<void> {
  try {
    await mutateJson<void>('/api/barbershop/logo', {
      method: 'DELETE',
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível remover o logotipo da barbearia.',
    );
  }
}

export function uploadBarberAvatar(
  session: Session,
  barberId: string,
  file: File,
): Promise<MediaUploadResponse> {
  return uploadMultipartImage(
    `/api/barbershop/barbers/${encodeURIComponent(barberId)}/avatar`,
    session,
    file,
    'Não foi possível salvar a foto do barbeiro.',
  );
}

export async function deleteBarberAvatar(
  session: Session,
  barberId: string,
): Promise<void> {
  try {
    await mutateJson<void>(
      `/api/barbershop/barbers/${encodeURIComponent(barberId)}/avatar`,
      {
        method: 'DELETE',
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    mapOperationalWriteError(
      error,
      'Não foi possível remover a foto do barbeiro.',
    );
  }
}
