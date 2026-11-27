import { useCallback, useEffect, useState } from 'react';
import { HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import type { Session, SessionUser } from '../auth/session';
import { BarbershopAppointmentsPage } from './BarbershopAppointmentsPage';
import { BarbershopBarbersPage } from './BarbershopBarbersPage';
import { BarbershopDashboardPage } from './BarbershopDashboardPage';
import { BarbershopHoursPage } from './BarbershopHoursPage';
import { BarbershopOnboardingPage } from './BarbershopOnboardingPage';
import { BarbershopReportsPage } from './BarbershopReportsPage';
import { BarbershopServicesPage } from './BarbershopServicesPage';
import { BarbershopTeamPage } from './BarbershopTeamPage';
import { BillingOnboardingPage } from './BillingOnboardingPage';
import { OwnerShell, type OwnerSection } from './OwnerShell';
import {
  getBarbershop,
  getBillingStatus,
  isAccessBlocked,
  type BarbershopProfile,
  type BillingStatusResponse,
} from './barbershopApi';

type OwnerFlowProps = {
  session: Session;
  user: SessionUser;
  pathname: string;
  onNavigate: (path: string, replace?: boolean) => void;
  onSessionUpdated: (session: Session) => void;
  onLogout: () => void;
  logoutError: string | null;
  onSessionExpired: () => void;
};

const SECTION_PATHS: Record<OwnerSection, string> = {
  appointments: '/barbershop/appointments',
  dashboard: '/barbershop',
  services: '/barbershop/services',
  barbers: '/barbershop/barbers',
  hours: '/barbershop/hours',
  reports: '/barbershop/reports',
  team: '/barbershop/team',
};

function resolveOnboardingPath(status: BillingStatusResponse): string {
  if (status.canCreateBarbershop) return '/onboarding/barbershop';
  return '/onboarding/billing';
}

function resolveAllowedSection(
  pathname: string,
  role: SessionUser['role'],
): OwnerSection | null {
  const normalized = pathname.replace(/\/+$/, '') || '/';
  const match = (
    Object.entries(SECTION_PATHS) as [OwnerSection, string][]
  ).find(([, path]) => path === normalized);
  if (!match) return null;

  const section = match[0];
  if (role === 'BARBERSHOP_BARBER') {
    return section === 'appointments' ? 'appointments' : null;
  }
  if (role === 'BARBERSHOP_MANAGER' && section === 'team') {
    return null;
  }
  return section;
}

export function OwnerFlow({
  session,
  user,
  pathname,
  onNavigate,
  onSessionUpdated,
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

  const [profile, setProfile] = useState<BarbershopProfile | null>(null);
  const [loadingProfile, setLoadingProfile] = useState(false);
  const [profileError, setProfileError] = useState<string | null>(null);
  const [profileRevision, setProfileRevision] = useState(0);

  const isOwner = user.role === 'BARBERSHOP_OWNER';
  const isBarber = user.role === 'BARBERSHOP_BARBER';
  const defaultSection: OwnerSection = isBarber ? 'appointments' : 'dashboard';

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

  const hasBarbershop = Boolean(billingStatus?.hasBarbershop) || !isOwner;

  useEffect(() => {
    if (!billingStatus || !hasBarbershop) {
      setProfile(null);
      setProfileError(null);
      setLoadingProfile(false);
      return;
    }

    const controller = new AbortController();
    setLoadingProfile(true);
    setProfileError(null);

    getBarbershop(controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) setProfile(data);
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        if (cause instanceof HttpError && cause.status === 401) {
          onSessionExpired();
          return;
        }
        setProfileError(
          cause instanceof Error
            ? cause.message
            : 'Não foi possível carregar os dados da barbearia.',
        );
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoadingProfile(false);
      });

    return () => controller.abort();
  }, [billingStatus, hasBarbershop, user.id, profileRevision, onSessionExpired]);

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

  const reloadProfile = useCallback(() => {
    setProfileRevision((value) => value + 1);
  }, []);

  const activeSection = hasBarbershop
    ? resolveAllowedSection(pathname, user.role)
    : null;
  const targetPath = billingStatus
    ? hasBarbershop
      ? activeSection
        ? SECTION_PATHS[activeSection]
        : SECTION_PATHS[defaultSection]
      : resolveOnboardingPath(billingStatus)
    : null;

  useEffect(() => {
    const normalizedPathname = pathname.replace(/\/+$/, '') || '/';
    if (targetPath && normalizedPathname !== targetPath) {
      onNavigate(targetPath, true);
    }
  }, [targetPath, pathname, onNavigate]);

  if (loading && !billingStatus) {
    return (
      <OwnerShell
        session={session}
        user={user}
        contextLabel="Verificando conta"
        onSessionUpdated={onSessionUpdated}
        onSessionExpired={onSessionExpired}
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <LoadingBlock label="Verificando assinatura e cadastro" />
      </OwnerShell>
    );
  }

  if (error || !billingStatus || !targetPath) {
    return (
      <OwnerShell
        session={session}
        user={user}
        contextLabel="Conta da barbearia"
        onSessionUpdated={onSessionUpdated}
        onSessionExpired={onSessionExpired}
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <Feedback
          title="Não foi possível carregar sua conta"
          description={
            error ?? 'Não foi possível confirmar a situação da sua conta.'
          }
          onRetry={() => setRevision((value) => value + 1)}
        />
      </OwnerShell>
    );
  }

  if (isOwner && !billingStatus.hasBarbershop) {
    if (targetPath === '/onboarding/billing') {
      return (
        <OwnerShell
          session={session}
          user={user}
          contextLabel="Assinatura mensal"
          step={2}
          onSessionUpdated={onSessionUpdated}
          onSessionExpired={onSessionExpired}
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

    return (
      <OwnerShell
        session={session}
        user={user}
        contextLabel="Cadastro inicial"
        step={3}
        onSessionUpdated={onSessionUpdated}
        onSessionExpired={onSessionExpired}
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <BarbershopOnboardingPage
          session={session}
          onCreated={(createdProfile) => {
            setProfile(createdProfile);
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

  const currentSection = activeSection ?? defaultSection;
  const contextLabel = profile?.name ?? 'Painel da barbearia';

  if (loadingProfile && !profile) {
    return (
      <OwnerShell
        session={session}
        user={user}
        contextLabel={contextLabel}
        activeSection={currentSection}
        onNavigateSection={(section) => onNavigate(SECTION_PATHS[section])}
        onSessionUpdated={onSessionUpdated}
        onSessionExpired={onSessionExpired}
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <LoadingBlock label="Carregando dados da barbearia" />
      </OwnerShell>
    );
  }

  if (profileError || !profile) {
    return (
      <OwnerShell
        session={session}
        user={user}
        contextLabel="Painel da barbearia"
        activeSection={currentSection}
        onNavigateSection={(section) => onNavigate(SECTION_PATHS[section])}
        onSessionUpdated={onSessionUpdated}
        onSessionExpired={onSessionExpired}
        onLogout={onLogout}
        logoutError={logoutError}
      >
        <Feedback
          title="Não foi possível carregar a barbearia"
          description={
            profileError ?? 'Os dados da barbearia não estão disponíveis.'
          }
          onRetry={reloadProfile}
        />
      </OwnerShell>
    );
  }

  const isBillingBlocked = isAccessBlocked(billingStatus);
  const isSuspended = profile.status === 'suspended';
  const editBlocked = isBillingBlocked || isSuspended;

  return (
    <OwnerShell
      session={session}
      user={user}
      contextLabel={profile.name}
      activeSection={currentSection}
      onNavigateSection={(section) => onNavigate(SECTION_PATHS[section])}
      onSessionUpdated={onSessionUpdated}
      onSessionExpired={onSessionExpired}
      onLogout={onLogout}
      logoutError={logoutError}
    >
      {currentSection === 'appointments' ? (
        <BarbershopAppointmentsPage
          session={session}
          role={user.role}
          ownBarberId={user.barberId ?? null}
          editBlocked={editBlocked}
          isSuspended={isSuspended}
          isBillingBlocked={isBillingBlocked}
          onGoToOverview={
            isBarber ? undefined : () => onNavigate(SECTION_PATHS.dashboard)
          }
          onRefreshBilling={refreshStatus}
          onReloadProfile={reloadProfile}
          onSessionExpired={onSessionExpired}
        />
      ) : currentSection === 'services' ? (
        <BarbershopServicesPage
          session={session}
          editBlocked={editBlocked}
          isSuspended={isSuspended}
          isBillingBlocked={isBillingBlocked}
          onGoToOverview={() => onNavigate(SECTION_PATHS.dashboard)}
          onRefreshBilling={refreshStatus}
          onReloadProfile={reloadProfile}
          onSessionExpired={onSessionExpired}
        />
      ) : currentSection === 'barbers' ? (
        <BarbershopBarbersPage
          session={session}
          editBlocked={editBlocked}
          isSuspended={isSuspended}
          isBillingBlocked={isBillingBlocked}
          onGoToOverview={() => onNavigate(SECTION_PATHS.dashboard)}
          onRefreshBilling={refreshStatus}
          onReloadProfile={reloadProfile}
          onSessionExpired={onSessionExpired}
        />
      ) : currentSection === 'hours' ? (
        <BarbershopHoursPage
          session={session}
          editBlocked={editBlocked}
          isSuspended={isSuspended}
          isBillingBlocked={isBillingBlocked}
          onGoToOverview={() => onNavigate(SECTION_PATHS.dashboard)}
          onRefreshBilling={refreshStatus}
          onReloadProfile={reloadProfile}
          onSessionExpired={onSessionExpired}
        />
      ) : currentSection === 'reports' ? (
        <BarbershopReportsPage
          session={session}
          onSessionExpired={onSessionExpired}
        />
      ) : currentSection === 'team' && isOwner ? (
        <BarbershopTeamPage
          session={session}
          editBlocked={editBlocked}
          isSuspended={isSuspended}
          isBillingBlocked={isBillingBlocked}
          onGoToOverview={() => onNavigate(SECTION_PATHS.dashboard)}
          onRefreshBilling={refreshStatus}
          onReloadProfile={reloadProfile}
          onSessionExpired={onSessionExpired}
        />
      ) : (
        <BarbershopDashboardPage
          session={session}
          profile={profile}
          canManageBilling={isOwner}
          onProfileUpdated={setProfile}
          onReloadProfile={reloadProfile}
          billingStatus={billingStatus}
          refreshingBilling={refreshing}
          onRefreshBilling={refreshStatus}
          onSessionExpired={onSessionExpired}
        />
      )}
    </OwnerShell>
  );
}
