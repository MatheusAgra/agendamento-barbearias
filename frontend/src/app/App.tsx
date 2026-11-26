import { useCallback, useEffect, useState } from 'react';
import { getSession, logout, type Session } from '../features/auth/session';
import { LoginPage } from '../features/auth/LoginPage';
import { RegisterPage } from '../features/auth/RegisterPage';
import { SetPasswordPage } from '../features/auth/SetPasswordPage';
import { OwnerFlow } from '../features/barbershop/OwnerFlow';
import {
  PlatformShell,
  type PlatformPage,
} from '../features/platform/PlatformShell';
import { OverviewPage } from '../features/platform/overview/OverviewPage';
import { ReadOnlyRecords } from '../features/platform/records/ReadOnlyRecords';
import { AuditLogsPage } from '../features/platform/audit/AuditLogsPage';
import { PlatformSettingsPage } from '../features/platform/settings/PlatformSettingsPage';
import { TeamPage } from '../features/platform/team/TeamPage';
import { PublicBarbershopPage } from '../features/public/PublicBarbershopPage';
import { Feedback, LoadingBlock } from '../shared/components/Feedback';
import { useLocation } from './navigation';
import styles from './App.module.css';

const pagePaths: Record<PlatformPage, string> = {
  overview: '/platform/overview',
  barbershops: '/platform/barbershops',
  subscriptions: '/platform/subscriptions',
  billing: '/platform/billing',
  auditLogs: '/platform/audit-logs',
  team: '/platform/team',
  settings: '/platform/settings',
};

function extractPublicSlug(pathname: string): string | null {
  if (!pathname.startsWith('/b/')) return null;
  const raw = pathname.slice(3).replace(/\/+$/, '');
  if (!raw) return null;
  try {
    return decodeURIComponent(raw);
  } catch {
    return raw;
  }
}

export function App() {
  const [session, setSession] = useState<Session | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [logoutError, setLogoutError] = useState<string | null>(null);
  const { location, navigate } = useLocation();

  const url = new URL(location, window.location.origin);
  const publicSlug = extractPublicSlug(url.pathname);
  const isPublicRoute = publicSlug !== null;

  useEffect(() => {
    if (isPublicRoute) {
      setLoading(false);
      return;
    }

    const controller = new AbortController();
    setLoading(true);
    setError(null);
    getSession(controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setSession(result);
      })
      .catch(() => {
        if (!controller.signal.aborted)
          setError(
            'O servidor não está disponível. Tente novamente em instantes.',
          );
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [revision, isPublicRoute]);

  const expireSession = useCallback(() => {
    setSession(null);
    setRevision((value) => value + 1);
  }, []);

  async function signOut() {
    if (!session) return;
    setLogoutError(null);
    try {
      await logout(session);
      setSession(null);
      navigate('/login', true);
      setRevision((value) => value + 1);
    } catch (cause) {
      setLogoutError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível sair da conta.',
      );
    }
  }

  // Rota pública da barbearia (/b/:slug) deve abrir diretamente sem checar sessão.
  if (publicSlug !== null) {
    return <PublicBarbershopPage key={publicSlug} slug={publicSlug} />;
  }

  if (loading)
    return (
      <main className={styles.loadingPage}>
        <span className={styles.wordmark}>
          Plataforma <small>Administração</small>
        </span>
        <LoadingBlock label="Verificando sua sessão" />
      </main>
    );
  if (error || !session)
    return (
      <main className={styles.loadingPage}>
        <Feedback
          title="Não foi possível acessar a plataforma"
          description={error ?? 'Sua sessão não pôde ser confirmada.'}
          onRetry={() => setRevision((value) => value + 1)}
        />
      </main>
    );

  if (url.pathname === '/set-password') {
    return (
      <SetPasswordPage
        key={url.search}
        session={session}
        token={url.searchParams.get('token')}
        onNavigateLogin={() => {
          navigate('/login', true);
          setRevision((value) => value + 1);
        }}
      />
    );
  }

  if (!session.authenticated || !session.user) {
    if (url.pathname === '/register') {
      return (
        <RegisterPage
          session={session}
          onSuccess={(result) => {
            setSession(result);
            navigate('/onboarding/billing', true);
          }}
          onNavigateLogin={() => navigate('/login')}
        />
      );
    }

    return (
      <LoginPage
        session={session}
        onSuccess={(result) => {
          setSession(result);
          if (result.user?.role === 'BARBERSHOP_OWNER') {
            navigate('/barbershop', true);
          } else {
            navigate(pagePaths.overview, true);
          }
        }}
        onNavigateRegister={() => navigate('/register')}
      />
    );
  }

  if (session.user.role === 'BARBERSHOP_OWNER') {
    return (
      <OwnerFlow
        session={session}
        user={session.user}
        pathname={url.pathname}
        onNavigate={navigate}
        onLogout={() => void signOut()}
        logoutError={logoutError}
        onSessionExpired={expireSession}
      />
    );
  }

  if (!['PLATFORM_OWNER', 'PLATFORM_MANAGER'].includes(session.user.role))
    return (
      <main className={styles.loadingPage}>
        <Feedback
          title="Acesso reservado à plataforma"
          description="Sua conta não tem permissão para consultar a administração da plataforma."
          onRetry={() => void signOut()}
          actionLabel="Sair da conta"
        />
      </main>
    );

  const page = (Object.entries(pagePaths).find(
    ([, path]) => path === url.pathname,
  )?.[0] ??
    (url.pathname === '/' || url.pathname === '/login'
      ? 'overview'
      : null)) as PlatformPage | null;

  const isOwner = session.user.role === 'PLATFORM_OWNER';

  return (
    <PlatformShell
      activePage={page ?? 'overview'}
      onNavigate={(value) => navigate(pagePaths[value])}
      onSearch={(query) =>
        navigate(
          `/platform/barbershops${query ? `?q=${encodeURIComponent(query)}` : ''}`,
        )
      }
      session={session}
      isOwner={isOwner}
      user={{
        name: session.user.name,
        email: session.user.email,
        roleLabel: isOwner ? 'Dono da plataforma' : 'Gerente da plataforma',
      }}
      onSessionUpdated={setSession}
      onSessionExpired={expireSession}
      onLogout={() => void signOut()}
    >
      {logoutError ? (
        <p className={styles.logoutError} role="alert">
          {logoutError}
        </p>
      ) : null}
      {page === 'overview' || page === 'barbershops' ? (
        <OverviewPage
          key={page + url.search}
          session={session}
          listOnly={page === 'barbershops'}
          initialQuery={url.searchParams.get('q') ?? ''}
          onViewAllInvoices={() =>
            navigate('/platform/billing?overdueOnly=true')
          }
          onViewAuditHistory={(barbershopId) =>
            navigate(
              `/platform/audit-logs?barbershopId=${encodeURIComponent(barbershopId)}`,
            )
          }
          onSessionExpired={expireSession}
        />
      ) : page === 'billing' || page === 'subscriptions' ? (
        <ReadOnlyRecords
          key={page + url.search}
          kind={page}
          session={session}
          initialOverdueOnly={url.searchParams.get('overdueOnly') === 'true'}
          onSessionExpired={expireSession}
        />
      ) : page === 'auditLogs' ? (
        <AuditLogsPage
          key={page + url.search}
          initialBarbershopId={url.searchParams.get('barbershopId')}
          onClearBarbershopFilter={() => navigate(pagePaths.auditLogs)}
          onSessionExpired={expireSession}
        />
      ) : page === 'team' ? (
        isOwner ? (
          <TeamPage
            session={session}
            currentUserId={session.user.id}
            onSessionExpired={expireSession}
          />
        ) : (
          <Feedback
            title="Acesso restrito ao dono da plataforma"
            description="Somente o dono da plataforma pode consultar e gerenciar a equipe administrativa."
            onRetry={() => navigate(pagePaths.overview)}
            actionLabel="Voltar para a visão geral"
          />
        )
      ) : page === 'settings' ? (
        <PlatformSettingsPage
          session={session}
          canEdit={isOwner}
          onSessionExpired={expireSession}
        />
      ) : (
        <Feedback
          title="Página não encontrada"
          description="O endereço não corresponde a uma página da plataforma."
          onRetry={() => navigate(pagePaths.overview)}
          actionLabel="Ir para a visão geral"
        />
      )}
    </PlatformShell>
  );
}
