import { useCallback, useEffect, useState } from 'react';

export function useLocation() {
  const [location, setLocation] = useState(
    () => window.location.pathname + window.location.search,
  );

  useEffect(() => {
    const update = () =>
      setLocation(window.location.pathname + window.location.search);
    window.addEventListener('popstate', update);
    return () => window.removeEventListener('popstate', update);
  }, []);

  const navigate = useCallback((path: string, replace = false) => {
    if (replace) window.history.replaceState(null, '', path);
    else if (path !== window.location.pathname + window.location.search)
      window.history.pushState(null, '', path);
    setLocation(path);
  }, []);

  return { location, navigate };
}
