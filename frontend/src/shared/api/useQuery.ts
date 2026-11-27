import { useEffect, useRef, useState } from 'react';
import { HttpError, requestJson } from './http';

type QueryState<T> = {
  key: string;
  data: T | null;
  error: unknown;
  loading: boolean;
};

export function useQuery<T>(path: string | null, revision = 0) {
  const [state, setState] = useState<QueryState<T>>({
    key: '',
    data: null,
    error: null,
    loading: false,
  });
  const generation = useRef(0);

  useEffect(() => {
    if (!path) return;
    const controller = new AbortController();
    const current = ++generation.current;
    setState((previous) => ({
      key: path,
      data: previous.key === path ? previous.data : null,
      error: null,
      loading: true,
    }));

    requestJson<T>(path, { signal: controller.signal })
      .then((data) => {
        if (!controller.signal.aborted && generation.current === current) {
          setState({ key: path, data, error: null, loading: false });
        }
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted && generation.current === current) {
          setState((previous) => ({
            ...previous,
            data:
              error instanceof HttpError && [401, 403].includes(error.status)
                ? null
                : previous.data,
            error,
            loading: false,
          }));
        }
      });

    return () => controller.abort();
  }, [path, revision]);

  // Uma resposta anterior nunca ocupa o lugar de um filtro ou de uma sessão diferente.
  const matches = path !== null && state.key === path;
  return {
    data: matches ? state.data : null,
    error: matches ? state.error : null,
    loading: path !== null && (!matches || state.loading),
  };
}
