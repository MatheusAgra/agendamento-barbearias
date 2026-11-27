import { useRef, useState, type ReactNode } from 'react';
import { BRAND_NAME } from '../../shared/brand';
import { Icon, type IconName } from '../../shared/components/Icon';
import { AccountProfileDialog } from '../auth/AccountProfileDialog';
import type { AccountRole, Session, SessionUser } from '../auth/session';
import styles from './OwnerShell.module.css';

export type OwnerSection =
  | 'appointments'
  | 'dashboard'
  | 'services'
  | 'barbers'
  | 'hours'
  | 'reports'
  | 'team';

const SECTION_ITEMS: readonly {
  section: OwnerSection;
  label: string;
  barberLabel?: string;
  icon: IconName;
  roles: readonly AccountRole[];
}[] = [
  {
    section: 'appointments',
    label: 'Agenda',
    barberLabel: 'Minha agenda',
    icon: 'calendar',
    roles: ['BARBERSHOP_OWNER', 'BARBERSHOP_MANAGER', 'BARBERSHOP_BARBER'],
  },
  {
    section: 'dashboard',
    label: 'Visão e vitrine',
    icon: 'barbershops',
    roles: ['BARBERSHOP_OWNER', 'BARBERSHOP_MANAGER'],
  },
  {
    section: 'services',
    label: 'Serviços',
    icon: 'scissors',
    roles: ['BARBERSHOP_OWNER', 'BARBERSHOP_MANAGER'],
  },
  {
    section: 'barbers',
    label: 'Barbeiros',
    icon: 'team',
    roles: ['BARBERSHOP_OWNER', 'BARBERSHOP_MANAGER'],
  },
  {
    section: 'hours',
    label: 'Expediente',
    icon: 'clock',
    roles: ['BARBERSHOP_OWNER', 'BARBERSHOP_MANAGER'],
  },
  {
    section: 'reports',
    label: 'Relatórios',
    icon: 'barChart',
    roles: ['BARBERSHOP_OWNER', 'BARBERSHOP_MANAGER'],
  },
  {
    section: 'team',
    label: 'Acessos',
    icon: 'key',
    roles: ['BARBERSHOP_OWNER'],
  },
];

function formatRoleLabel(role: AccountRole): string {
  if (role === 'BARBERSHOP_MANAGER') return 'Gerente da barbearia';
  if (role === 'BARBERSHOP_BARBER') return 'Barbeiro';
  return 'Dono da barbearia';
}

type OwnerShellProps = {
  session: Session;
  user: SessionUser;
  contextLabel: string;
  step?: 2 | 3;
  activeSection?: OwnerSection;
  onNavigateSection?: (section: OwnerSection) => void;
  onSessionUpdated: (session: Session) => void;
  onSessionExpired: () => void;
  onLogout: () => void;
  logoutError?: string | null;
  children: ReactNode;
};

export function OwnerShell({
  session,
  user,
  contextLabel,
  step,
  activeSection,
  onNavigateSection,
  onSessionUpdated,
  onSessionExpired,
  onLogout,
  logoutError,
  children,
}: OwnerShellProps) {
  const [profileOpen, setProfileOpen] = useState(false);
  const profileButtonRef = useRef<HTMLButtonElement>(null);

  const visibleItems = SECTION_ITEMS.filter((item) =>
    item.roles.includes(user.role),
  );
  const showNavigation = Boolean(
    !step && activeSection && onNavigateSection && visibleItems.length > 0,
  );
  const roleLabel = formatRoleLabel(user.role);

  return (
    <div className={styles.shell}>
      <header className={styles.topbar}>
        <div className={styles.topbarInner}>
          <div className={styles.brand}>
            <svg
              aria-hidden="true"
              width="28"
              height="28"
              viewBox="0 0 38 38"
              fill="currentColor"
            >
              <rect
                x="12"
                y="2"
                width="11"
                height="30"
                rx="2.5"
                transform="rotate(40 12 2)"
              />
              <rect
                x="27"
                y="6"
                width="11"
                height="30"
                rx="2.5"
                transform="rotate(40 27 6)"
              />
            </svg>
            <div className={styles.brandText}>
              <span className={styles.brandTitle}>{BRAND_NAME}</span>
              <span className={styles.brandContext}>{contextLabel}</span>
            </div>
          </div>

          <div className={styles.accountActions}>
            <div className={styles.ownerMeta}>
              <span className={styles.ownerName}>{user.name}</span>
              <span className={styles.ownerEmail}>{roleLabel}</span>
            </div>
            <button
              className={styles.profileButton}
              onClick={() => setProfileOpen(true)}
              ref={profileButtonRef}
              type="button"
            >
              <Icon name="user" size={16} strokeWidth={1.5} />
              <span>Meu perfil</span>
            </button>
            <button
              className={styles.logoutButton}
              onClick={onLogout}
              type="button"
            >
              <Icon name="logOut" size={16} strokeWidth={1.5} />
              <span>Sair</span>
            </button>
          </div>
        </div>

        {showNavigation && onNavigateSection ? (
          <nav
            aria-label="Seções do painel da barbearia"
            className={styles.sectionNavWrap}
          >
            <ul className={styles.sectionNavList}>
              {visibleItems.map((item) => {
                const isSelected = activeSection === item.section;
                const label =
                  user.role === 'BARBERSHOP_BARBER' && item.barberLabel
                    ? item.barberLabel
                    : item.label;
                return (
                  <li key={item.section}>
                    <button
                      aria-current={isSelected ? 'page' : undefined}
                      className={`${styles.sectionNavButton} ${
                        isSelected ? styles.sectionNavButtonActive : ''
                      }`}
                      onClick={() => onNavigateSection(item.section)}
                      type="button"
                    >
                      <Icon name={item.icon} size={17} strokeWidth={1.6} />
                      <span>{label}</span>
                    </button>
                  </li>
                );
              })}
            </ul>
          </nav>
        ) : null}
      </header>

      <main className={styles.main}>
        {step ? (
          <ol className={styles.stepTrack} aria-label="Etapas do início">
            <li className={styles.stepDone}>
              <span className={styles.stepRule} aria-hidden="true" />
              <span className={styles.stepLabel}>1. Conta criada</span>
            </li>
            <li
              className={step === 2 ? styles.stepActive : styles.stepDone}
            >
              <span className={styles.stepRule} aria-hidden="true" />
              <span className={styles.stepLabel}>2. Assinatura mensal</span>
            </li>
            <li className={step === 3 ? styles.stepActive : undefined}>
              <span className={styles.stepRule} aria-hidden="true" />
              <span className={styles.stepLabel}>3. Dados da barbearia</span>
            </li>
          </ol>
        ) : null}

        {logoutError ? (
          <p className={styles.logoutError} role="alert">
            {logoutError}
          </p>
        ) : null}

        {children}
      </main>

      {profileOpen ? (
        <AccountProfileDialog
          session={session}
          user={{
            name: user.name,
            email: user.email,
            roleLabel,
          }}
          contextEyebrow="CONTA DA BARBEARIA"
          returnFocusRef={profileButtonRef}
          onSessionUpdated={onSessionUpdated}
          onSessionExpired={() => {
            setProfileOpen(false);
            onSessionExpired();
          }}
          onClose={() => setProfileOpen(false)}
        />
      ) : null}
    </div>
  );
}
