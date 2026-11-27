export class HttpError extends Error {
  readonly status: number;
  readonly code?: string;
  readonly serverMessage?: string;

  constructor(status: number, code?: string, serverMessage?: string) {
    const messages: Record<number, string> = {
      400: 'Não foi possível concluir a solicitação. Confira os dados e tente novamente.',
      401: 'Sua sessão foi encerrada. Entre novamente para continuar.',
      402: 'Assinatura pendente de regularização para liberar esta ação.',
      403: 'Sua conta não tem permissão para acessar esses dados.',
      404: 'Esse registro não está disponível.',
      409: 'Já existe um registro com esses dados. Confira as informações e tente novamente.',
      429: 'Muitas tentativas em pouco tempo. Aguarde um momento e tente novamente.',
    };
    super(
      serverMessage ||
        messages[status] ||
        'Não foi possível carregar os dados. Tente novamente.',
    );
    this.name = 'HttpError';
    this.status = status;
    this.code = code;
    this.serverMessage = serverMessage;
  }
}

async function parseErrorResponse(response: Response): Promise<HttpError> {
  let code: string | undefined;
  let serverMessage: string | undefined;
  const contentType = response.headers.get('content-type') ?? '';

  if (contentType.includes('application/json') || contentType.includes('application/problem+json')) {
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
      // Ignora corpo malformado para manter a mensagem padrão por código HTTP.
    }
  }

  return new HttpError(response.status, code, serverMessage);
}

export async function requestJson<T>(
  path: string,
  options: RequestInit = {},
): Promise<T> {
  const response = await fetch(path, {
    ...options,
    signal: options.signal
      ? AbortSignal.any([options.signal, AbortSignal.timeout(15000)])
      : AbortSignal.timeout(15000),
    credentials: 'same-origin',
    headers: { Accept: 'application/json', ...options.headers },
  });

  if (!response.ok) throw await parseErrorResponse(response);
  if (!response.headers.get('content-type')?.includes('application/json')) {
    throw new Error(
      'O servidor devolveu uma resposta inesperada. Tente novamente.',
    );
  }
  return response.json() as Promise<T>;
}

type MutateJsonOptions = {
  method: 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  body?: unknown;
  csrfHeaderName: string;
  csrfToken: string;
  signal?: AbortSignal;
};

export async function mutateJson<T>(
  path: string,
  options: MutateJsonOptions,
): Promise<T> {
  const response = await fetch(path, {
    method: options.method,
    signal: options.signal
      ? AbortSignal.any([options.signal, AbortSignal.timeout(20000)])
      : AbortSignal.timeout(20000),
    credentials: 'same-origin',
    headers: {
      Accept: 'application/json',
      ...(options.body !== undefined ? { 'Content-Type': 'application/json' } : {}),
      [options.csrfHeaderName]: options.csrfToken,
    },
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  }).catch(() => {
    throw new Error(
      'Não foi possível conectar ao servidor. Confira a conexão e tente novamente.',
    );
  });

  if (!response.ok) throw await parseErrorResponse(response);
  if (response.status === 204) return undefined as T;

  const text = await response.text();
  if (!text) return undefined as T;

  if (response.headers.get('content-type')?.includes('application/json')) {
    return JSON.parse(text) as T;
  }
  return undefined as T;
}

export function errorMessage(error: unknown): string {
  if (error instanceof HttpError) return error.message;
  if (error instanceof Error && error.message) return error.message;
  return 'Não foi possível carregar os dados agora. Confira a conexão e tente novamente.';
}
