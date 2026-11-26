import { HttpError, mutateJson, requestJson } from '../../../shared/api/http';
import type { Session } from '../../auth/session';

export type PlatformSettings = {
  planName: string;
  planAmountMinor: number;
  gracePeriodDays: number;
  configured: boolean;
  updatedAt: string | null;
  updatedByName: string | null;
};

export type UpdatePlatformSettingsPayload = {
  planName: string;
  planAmountMinor: number;
  gracePeriodDays: number;
};

export function getPlatformSettings(signal?: AbortSignal) {
  return requestJson<PlatformSettings>('/api/platform/settings', {
    signal,
    cache: 'no-store',
  });
}

export async function updatePlatformSettings(
  session: Session,
  payload: UpdatePlatformSettingsPayload,
): Promise<PlatformSettings> {
  try {
    return await mutateJson<PlatformSettings>('/api/platform/settings', {
      method: 'PUT',
      body: payload,
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    if (error instanceof HttpError) {
      if (error.status === 403) {
        throw new Error(
          error.serverMessage ||
            'Apenas o dono da plataforma pode salvar alterações nas configurações.',
          { cause: error },
        );
      }
      if (error.status === 400) {
        throw new Error(
          error.serverMessage ||
            'Confira os valores informados antes de salvar as configurações.',
          { cause: error },
        );
      }
    }
    throw error;
  }
}
