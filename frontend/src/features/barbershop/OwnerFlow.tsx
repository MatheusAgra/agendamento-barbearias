import { useCallback, useEffect, useState } from 'react';
import { HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import type { Session, SessionUser } from '../auth/session';
import { BarbershopDashboardPage } from './BarbershopDashboardPage';
import { BarbershopOnboardingPage } from './BarbershopOnboardingPage';
import { BillingOnboardingPage } from './BillingOnboardingPage';
import { OwnerShell } from './OwnerShell';
import {
  getBillingStatus,
  type BillingStatusResponse,
} from './barbershopApi';

type OwnerFlowProps = {
  session: Session;
  user: SessionUser;
  pathname: string;
  onNavigate: (path: string, replace?: boolean) => void;
  onLogout: () => void;
  logoutError: string | null;
  onSessionExpired: () => void;
};

function resolveCanonicalPath(status: BillingStatusResponse): string {
  if (status.hasBarbershop) return '/barbershop';
  if (status.canCreateBarbershop) return '/onboarding/barbershop';
  return '/onboarding/billing';
}

export function OwnerFlow({
  session,
  user,
  pathname,
  onNavigate,
  onLogout,
  logoutError,
  onSessionExpired,
}: OwnerFlowProps) {
  const [billingStatus, setBillingStatus] =
    useState<BillingStatusResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError(null);

    getBillingStatus(controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setBillingStatus(result);
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        if (cause instanceof HttpError && cause.status === 401) {
          onSessionExpired();
          return;
        }
        setError(
          cause instanceof Error
            ? cause.message
            : 'Não foi possível verificar o estado da sua assinatura.',
        );
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });

    return () => controller.abort();
  }, [user.id, revision, onSessionExpired]);

  const refreshStatus = useCallback(async () => {
    setRefreshing(true);
    try {
      const latest = await getBillingStatus();
      setBillingStatus(latest);
      setError(null);
      return latest;
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return null;
      }
      throw cause;
    } finally {
      setRefreshing(false);
    }
  }, [onSessionExpired]);

  const canonicalPath = billingStatus
    ? resolveCanonicalPath(billingStatus)
    : null;

  useEffect(() => {
    if (canonicalPath && pathname !== canonicalPath) {
      onNavigate(canonicalPath, true);
    }
  }, [canonicalPath, pathname, onNavigate]);

  if (loading && !billingStatus) {
    return (
      <OwnerShell
        user={user}
        contextLabel="Verificando assinatura"
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <LoadingBlock label="Verificando assinatura e cadastro" />
      </OwnerShell>
    );
  }

  if (error || !billingStatus || !canonicalPath) {
    return (
      <OwnerShell
        user={user}
        contextLabel="Conta da barbearia"
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <Feedback
          title="Não foi possível carregar sua assinatura"
          description={
            error ?? 'Não foi possível confirmar a situação da sua conta.'
          }
          onRetry={() => setRevision((value) => value + 1)}
        />
      </OwnerShell>
    );
  }

  if (canonicalPath === '/onboarding/billing') {
    return (
      <OwnerShell
        user={user}
        contextLabel="Assinatura mensal"
        step={2}
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <BillingOnboardingPage
          session={session}
          status={billingStatus}
          refreshing={refreshing}
          onRefreshStatus={refreshStatus}
          onProceedToBarbershop={() => onNavigate('/onboarding/barbershop')}
        />
      </OwnerShell>
    );
  }

  if (canonicalPath === '/onboarding/barbershop') {
    return (
      <OwnerShell
        user={user}
        contextLabel="Cadastro inicial"
        step={3}
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <BarbershopOnboardingPage
          session={session}
          onCreated={() => {
            setBillingStatus((previous) =>
              previous ? { ...previous, hasBarbershop: true } : previous,
            );
            onNavigate('/barbershop', true);
            void refreshStatus().catch(() => {});
          }}
        />
      </OwnerShell>
    );
  }

  return (
    <OwnerShell
      user={user}
      contextLabel="Painel da barbearia"
      onLogout={onLogout}
      logoutError={logoutError}
    >
      <BarbershopDashboardPage
        session={session}
        billingStatus={billingStatus}
        refreshingBilling={refreshing}
        onRefreshBilling={refreshStatus}
        onSessionExpired={onSessionExpired}
      />
    </OwnerShell>
  );
}
