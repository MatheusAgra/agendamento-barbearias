import type { ReactNode } from 'react';
import { Icon, type IconName } from '../../shared/components/Icon';
import type { SessionUser } from '../auth/session';
import styles from './OwnerShell.module.css';

export type OwnerSection = 'dashboard' | 'services' | 'barbers' | 'hours';

const SECTION_ITEMS: readonly {
  section: OwnerSection;
  label: string;
  icon: IconName;
}[] = [
  { section: 'dashboard', label: 'Visão e vitrine', icon: 'barbershops' },
  { section: 'services', label: 'Serviços', icon: 'scissors' },
  { section: 'barbers', label: 'Barbeiros', icon: 'team' },
  { section: 'hours', label: 'Expediente', icon: 'clock' },
];

type OwnerShellProps = {
  user: SessionUser;
  contextLabel: string;
  step?: 2 | 3;
  activeSection?: OwnerSection;
  onNavigateSection?: (section: OwnerSection) => void;
  onLogout: () => void;
  logoutError?: string | null;
  children: ReactNode;
};

export function OwnerShell({
  user,
  contextLabel,
  step,
  activeSection,
  onNavigateSection,
  onLogout,
  logoutError,
  children,
}: OwnerShellProps) {
  const showNavigation = Boolean(!step && activeSection && onNavigateSection);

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
              <span className={styles.brandTitle}>Plataforma</span>
              <span className={styles.brandContext}>{contextLabel}</span>
            </div>
          </div>

          <div className={styles.accountActions}>
            <div className={styles.ownerMeta}>
              <span className={styles.ownerName}>{user.name}</span>
              <span className={styles.ownerEmail}>{user.email}</span>
            </div>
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
              {SECTION_ITEMS.map((item) => {
                const isSelected = activeSection === item.section;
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
                      <span>{item.label}</span>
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
              className={
                step === 2 ? styles.stepActive : styles.stepDone
              }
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
    </div>
  );
}
