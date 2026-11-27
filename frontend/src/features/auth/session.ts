import { HttpError, mutateJson, requestJson } from '../../shared/api/http';
import { utf8ByteLength } from './document';

export type AccountRole =
  | 'PLATFORM_OWNER'
  | 'PLATFORM_MANAGER'
  | 'BARBERSHOP_OWNER'
  | 'BARBERSHOP_MANAGER'
  | 'BARBERSHOP_BARBER';

export function isBarbershopStaffRole(role: AccountRole): boolean {
  return (
    role === 'BARBERSHOP_OWNER' ||
    role === 'BARBERSHOP_MANAGER' ||
    role === 'BARBERSHOP_BARBER'
  );
}

export type PasswordLinkPurpose = 'INVITE' | 'PASSWORD_RESET';

export type PasswordLinkValidation = {
  valid: true;
  purpose: PasswordLinkPurpose;
  displayName: string;
  email: string;
  expiresAt: string;
};

export type PasswordLinkConsumeResult = {
  purpose: PasswordLinkPurpose;
  email: string;
};

export type SessionUser = {
  id: string;
  name: string;
  email: string;
  role: AccountRole;
  barberId?: string | null;
};

export type PlatformUser = SessionUser;

export type Session = {
  authenticated: boolean;
  csrfToken: string;
  csrfHeaderName: string;
  user?: SessionUser;
};

export type RegisterOwnerPayload = {
  name: string;
  email: string;
  password: string;
  documentNumber: string;
};

export function getSession(signal?: AbortSignal) {
  return requestJson<Session>('/api/session', { signal, cache: 'no-store' });
}

export async function registerOwner(
  session: Session,
  payload: RegisterOwnerPayload,
): Promise<Session> {
  try {
    await mutateJson<unknown>('/api/auth/register', {
      method: 'POST',
      body: payload,
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    });
  } catch (error) {
    if (error instanceof HttpError) {
      if (error.status === 409) {
        throw new Error(
          error.serverMessage ||
            'Já existe uma conta cadastrada com este e-mail.',
          { cause: error },
        );
      }
      if (error.status === 400) {
        throw new Error(
          error.serverMessage ||
            'Confira os dados informados: nome, e-mail, CPF/CNPJ válido e senha de 12 a 72 bytes.',
          { cause: error },
        );
      }
      if (error.status === 403) {
        throw new Error(
          'A página de cadastro expirou. Atualize a página e tente novamente.',
          { cause: error },
        );
      }
    }
    throw error;
  }

  return getSession();
}

export async function login(session: Session, email: string, password: string) {
  const response = await fetch('/api/session/login', {
    signal: AbortSignal.timeout(20000),
    method: 'POST',
    credentials: 'same-origin',
    headers: {
      Accept: 'application/json',
      'Content-Type': 'application/x-www-form-urlencoded',
      [session.csrfHeaderName]: session.csrfToken,
    },
    body: new URLSearchParams({ email, password }),
  }).catch(() => {
    throw new Error(
      'Não foi possível conectar ao servidor. Tente novamente em instantes.',
    );
  });
  if (response.status === 401)
    throw new Error(
      'E-mail ou senha inválidos. Confira os dados e tente novamente.',
    );
  if (response.status === 403)
    throw new Error(
      'A página de entrada expirou. Atualize a página e tente novamente.',
    );
  if (response.status === 429)
    throw new Error(
      'Muitas tentativas. Aguarde um momento antes de tentar novamente.',
    );
  if (!response.ok)
    throw new Error(
      'Não foi possível entrar agora. Tente novamente em instantes.',
    );
  return getSession();
}

export async function logout(session: Session) {
  const response = await fetch('/api/session/logout', {
    signal: AbortSignal.timeout(15000),
    method: 'POST',
    credentials: 'same-origin',
    headers: { [session.csrfHeaderName]: session.csrfToken },
  }).catch(() => {
    throw new Error(
      'Não foi possível conectar ao servidor para encerrar a sessão. Tente novamente.',
    );
  });
  if (!response.ok && response.status !== 401)
    throw new Error('Não foi possível encerrar a sessão. Tente novamente.');
}

/**
 * Valida regras compartilhadas de senha da plataforma (mínimo de 8 caracteres
 * e limite de 72 bytes UTF-8 exigido pelo BCrypt).
 */
export function validatePlatformPassword(
  password: string,
  confirmation?: string,
): string | null {
  if (password.length < 8) {
    return 'A senha deve ter pelo menos 8 caracteres.';
  }
  if (utf8ByteLength(password) > 72) {
    return 'A senha deve ter no máximo 72 bytes em UTF-8.';
  }
  if (confirmation !== undefined && password !== confirmation) {
    return 'A confirmação da senha não confere.';
  }
  return null;
}

export async function validatePasswordLink(
  token: string,
  signal?: AbortSignal,
): Promise<PasswordLinkValidation> {
  try {
    return await requestJson<PasswordLinkValidation>(
      `/api/auth/password-links/validate?token=${encodeURIComponent(token)}`,
      { signal, cache: 'no-store' },
    );
  } catch (error) {
    if (
      error instanceof HttpError &&
      (error.status === 400 || error.status === 404 || error.status === 410)
    ) {
      throw new Error(error.serverMessage || 'Link inválido ou expirado.', {
        cause: error,
      });
    }
    throw error;
  }
}

export async function consumePasswordLink(
  session: Session,
  payload: { token: string; password: string },
): Promise<PasswordLinkConsumeResult> {
  try {
    return await mutateJson<PasswordLinkConsumeResult>(
      '/api/auth/password-links/consume',
      {
        method: 'POST',
        body: payload,
        csrfHeaderName: session.csrfHeaderName,
        csrfToken: session.csrfToken,
      },
    );
  } catch (error) {
    if (error instanceof HttpError) {
      if (error.status === 403) {
        throw new Error(
          error.serverMessage ||
            'A página expirou. Atualize a página e tente novamente.',
          { cause: error },
        );
      }
      if (error.status === 400 || error.status === 410) {
        throw new Error(error.serverMessage || 'Link inválido ou expirado.', {
          cause: error,
        });
      }
    }
    throw error;
  }
}

export async function changeOwnPassword(
  session: Session,
  currentPassword: string,
  newPassword: string,
): Promise<Session> {
  await mutateJson<void>('/api/session/password', {
    method: 'POST',
    body: { currentPassword, newPassword },
    csrfHeaderName: session.csrfHeaderName,
    csrfToken: session.csrfToken,
  });

  // Atualiza a sessão para obter o novo token CSRF rotacionado pelo servidor.
  return getSession();
}

export async function requestPasswordReset(
  session: Session,
  email: string,
): Promise<{ message: string }> {
  return mutateJson<{ message: string }>('/api/auth/forgot-password', {
    method: 'POST',
    body: { email },
    csrfHeaderName: session.csrfHeaderName,
    csrfToken: session.csrfToken,
  });
}
