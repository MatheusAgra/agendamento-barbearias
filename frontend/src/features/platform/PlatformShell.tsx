import {
  useEffect,
  useId,
  useRef,
  useState,
  type FormEvent,
  type RefObject,
  type ReactNode,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Icon, type IconName } from '../../shared/components/Icon';
import { utf8ByteLength } from '../auth/document';
import {
  changeOwnPassword,
  validatePlatformPassword,
  type Session,
} from '../auth/session';
import styles from './PlatformShell.module.css';

export type PlatformPage =
  | 'overview'
  | 'barbershops'
  | 'subscriptions'
  | 'billing'
  | 'auditLogs'
  | 'team'
  | 'settings';

type PlatformShellProps = {
  children: ReactNode;
  activePage: PlatformPage;
  onNavigate: (page: PlatformPage) => void;
  session: Session;
  isOwner: boolean;
  user: { name: string; email: string; roleLabel: string };
  onSessionUpdated: (session: Session) => void;
  onSessionExpired: () => void;
  onLogout: () => void;
  onSearch?: (query: string) => void;
};

const pageDetails: Record<PlatformPage, { label: string; icon: IconName }> = {
  overview: { label: 'Visão geral', icon: 'overview' },
  barbershops: { label: 'Barbearias', icon: 'barbershops' },
  subscriptions: { label: 'Assinaturas', icon: 'subscriptions' },
  billing: { label: 'Cobranças', icon: 'billing' },
  auditLogs: { label: 'Histórico', icon: 'history' },
  team: { label: 'Equipe e acessos', icon: 'team' },
  settings: { label: 'Configurações', icon: 'settings' },
};

const primaryPages: PlatformPage[] = [
  'overview',
  'barbershops',
  'subscriptions',
  'billing',
];

function getInitials(name: string) {
  return name
    .trim()
    .split(/\s+/)
    .slice(0, 2)
    .map((part) => part.charAt(0))
    .join('')
    .toLocaleUpperCase('pt-BR');
}

export function PlatformShell({
  children,
  activePage,
  onNavigate,
  session,
  isOwner,
  user,
  onSessionUpdated,
  onSessionExpired,
  onLogout,
  onSearch,
}: PlatformShellProps) {
  const [mobileNavOpen, setMobileNavOpen] = useState(false);
  const [accountMenuOpen, setAccountMenuOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [search, setSearch] = useState('');
  const navigationRef = useRef<HTMLElement>(null);
  const menuTriggerRef = useRef<HTMLButtonElement>(null);
  const mainRef = useRef<HTMLElement>(null);
  const accountAreaRef = useRef<HTMLDivElement>(null);
  const accountTriggerRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    const desktop = window.matchMedia('(min-width: 1101px)');
    const closeOnDesktop = () => {
      if (desktop.matches) setMobileNavOpen(false);
    };
    desktop.addEventListener('change', closeOnDesktop);
    return () => desktop.removeEventListener('change', closeOnDesktop);
  }, []);

  useEffect(() => {
    if (!mobileNavOpen) return;

    const navigation = navigationRef.current;
    const closeButton = navigation?.querySelector<HTMLButtonElement>(
      `.${styles.mobileClose}`,
    );
    closeButton?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault();
        setMobileNavOpen(false);
        window.requestAnimationFrame(() => menuTriggerRef.current?.focus());
        return;
      }

      if (event.key !== 'Tab' || !navigation) return;
      const focusable = Array.from(
        navigation.querySelectorAll<HTMLElement>(
          'button:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])',
        ),
      ).filter((element) => element.offsetParent !== null);
      if (focusable.length === 0) return;

      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    }

    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      document.body.style.overflow = previousOverflow;
    };
  }, [mobileNavOpen]);

  useEffect(() => {
    if (!accountMenuOpen) return;

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault();
        setAccountMenuOpen(false);
        accountTriggerRef.current?.focus();
      }
    }

    function handlePointerDown(event: PointerEvent) {
      const target = event.target;
      if (target instanceof Node && !accountAreaRef.current?.contains(target)) {
        setAccountMenuOpen(false);
      }
    }

    document.addEventListener('keydown', handleKeyDown);
    document.addEventListener('pointerdown', handlePointerDown);
    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      document.removeEventListener('pointerdown', handlePointerDown);
    };
  }, [accountMenuOpen]);

  function selectPage(page: PlatformPage) {
    onNavigate(page);
    if (mobileNavOpen) {
      setMobileNavOpen(false);
      window.requestAnimationFrame(() => mainRef.current?.focus());
    }
  }

  const managementPages: PlatformPage[] = isOwner
    ? ['auditLogs', 'team', 'settings']
    : ['auditLogs', 'settings'];
  const currentLabel = pageDetails[activePage].label;
  const initials = getInitials(user.name) || 'U';

  return (
    <div className={styles.shell}>
      {mobileNavOpen ? (
        <button
          aria-label="Fechar menu lateral"
          className={styles.backdrop}
          onClick={() => {
            setMobileNavOpen(false);
            window.requestAnimationFrame(() => menuTriggerRef.current?.focus());
          }}
          tabIndex={-1}
          type="button"
        />
      ) : null}

      <aside
        aria-label="Navegação da plataforma"
        aria-modal={mobileNavOpen || undefined}
        className={`${styles.sidebar} ${mobileNavOpen ? styles.sidebarOpen : ''}`}
        ref={navigationRef}
        role={mobileNavOpen ? 'dialog' : undefined}
      >
        <div className={styles.sidebarHeader}>
          <div className={styles.brand}>
            <span className={styles.brandMark} aria-hidden="true">
              <span />
              <span />
            </span>
            <span className={styles.brandText}>
              <strong>Plataforma</strong>
              <small>Administração</small>
            </span>
          </div>
          <button
            aria-label="Fechar navegação"
            className={`${styles.iconButton} ${styles.mobileClose}`}
            onClick={() => {
              setMobileNavOpen(false);
              window.requestAnimationFrame(() =>
                menuTriggerRef.current?.focus(),
              );
            }}
            type="button"
          >
            <Icon name="close" size={20} />
          </button>
        </div>

        <div className={styles.workspaceSelector}>
          <span>Gestão da plataforma</span>
        </div>

        <nav className={styles.navigation} aria-label="Páginas">
          <ul className={styles.navList}>
            {primaryPages.map((page) => {
              const details = pageDetails[page];
              const selected = activePage === page;
              return (
                <li key={page}>
                  <button
                    aria-current={selected ? 'page' : undefined}
                    className={`${styles.navItem} ${selected ? styles.navItemActive : ''}`}
                    onClick={() => selectPage(page)}
                    type="button"
                  >
                    <Icon name={details.icon} size={20} />
                    <span>{details.label}</span>
                  </button>
                </li>
              );
            })}
          </ul>

          <p className={styles.navGroupLabel}>Gestão</p>
          <ul className={styles.navList}>
            {managementPages.map((page) => {
              const details = pageDetails[page];
              const selected = activePage === page;
              return (
                <li key={page}>
                  <button
                    aria-current={selected ? 'page' : undefined}
                    className={`${styles.navItem} ${selected ? styles.navItemActive : ''}`}
                    onClick={() => selectPage(page)}
                    type="button"
                  >
                    <Icon name={details.icon} size={20} />
                    <span>{details.label}</span>
                  </button>
                </li>
              );
            })}
          </ul>
        </nav>

        <div className={styles.sidebarFooter}>
          <div className={styles.accountArea} ref={accountAreaRef}>
            <button
              aria-controls={
                accountMenuOpen ? 'platform-account-menu' : undefined
              }
              aria-expanded={accountMenuOpen}
              className={styles.userSummary}
              onClick={() => setAccountMenuOpen((open) => !open)}
              ref={accountTriggerRef}
              type="button"
            >
              <span className={styles.avatar} aria-hidden="true">
                {initials}
              </span>
              <span className={styles.userText}>
                <strong>{user.name}</strong>
                <small>{user.roleLabel}</small>
              </span>
              <Icon name="chevronDown" size={16} />
            </button>
            {accountMenuOpen ? (
              <div
                className={styles.accountMenu}
                id="platform-account-menu"
                aria-label="Opções da conta"
                role="group"
              >
                <button
                  className={styles.accountMenuButton}
                  onClick={() => {
                    setAccountMenuOpen(false);
                    setProfileOpen(true);
                  }}
                  type="button"
                >
                  Ver perfil
                </button>
                <button
                  className={styles.accountMenuButton}
                  onClick={() => {
                    setAccountMenuOpen(false);
                    if (mobileNavOpen) {
                      setMobileNavOpen(false);
                      window.requestAnimationFrame(() => mainRef.current?.focus());
                    }
                    onLogout();
                  }}
                  type="button"
                >
                  <Icon name="logOut" size={18} />
                  <span>Sair da conta</span>
                </button>
              </div>
            ) : null}
          </div>
        </div>
      </aside>

      <div className={styles.workspace} inert={mobileNavOpen || undefined}>
        <header className={styles.topbar}>
          <div className={styles.breadcrumb}>
            <button
              aria-label="Abrir navegação"
              aria-expanded={mobileNavOpen}
              className={`${styles.iconButton} ${styles.menuTrigger}`}
              onClick={() => setMobileNavOpen(true)}
              ref={menuTriggerRef}
              type="button"
            >
              <Icon name="menu" size={21} />
            </button>
            <span>Administração</span>
            <span aria-hidden="true" className={styles.breadcrumbDivider}>
              /
            </span>
            <span aria-current="page" className={styles.currentBreadcrumb}>
              {currentLabel}
            </span>
          </div>

          <div className={styles.topbarActions}>
            {onSearch ? (
              <form
                className={styles.globalSearch}
                role="search"
                onSubmit={(event) => {
                  event.preventDefault();
                  onSearch(search.trim());
                  setSearch('');
                }}
              >
                <svg
                  aria-hidden="true"
                  width="18"
                  height="18"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="1.5"
                >
                  <circle cx="10.5" cy="10.5" r="6.5" />
                  <path d="m16 16 4.5 4.5" />
                </svg>
                <label className={styles.srOnly} htmlFor="platform-search">
                  Buscar barbearias na plataforma
                </label>
                <input
                  id="platform-search"
                  type="search"
                  placeholder="Buscar barbearia na plataforma"
                  value={search}
                  onChange={(event) => setSearch(event.target.value)}
                />
                <button type="submit" aria-label="Buscar barbearias">
                  ↵
                </button>
              </form>
            ) : null}
          </div>
        </header>

        <main className={styles.main} ref={mainRef} tabIndex={-1}>
          {children}
        </main>
      </div>
      {profileOpen ? (
        <AccountProfileDialog
          session={session}
          user={user}
          returnFocusRef={accountTriggerRef}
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

type AccountProfileDialogProps = {
  session: Session;
  user: { name: string; email: string; roleLabel: string };
  returnFocusRef: RefObject<HTMLButtonElement | null>;
  onSessionUpdated: (session: Session) => void;
  onSessionExpired: () => void;
  onClose: () => void;
};

function AccountProfileDialog({
  session,
  user,
  returnFocusRef,
  onSessionUpdated,
  onSessionExpired,
  onClose,
}: AccountProfileDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showCurrentPassword, setShowCurrentPassword] = useState(false);
  const [showNewPassword, setShowNewPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const errorId = useId();
  const passwordHintId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    return () => {
      dialog?.close();
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  const newPasswordBytes = utf8ByteLength(newPassword);
  const newPasswordValid = newPassword.length >= 8 && newPasswordBytes <= 72;

  async function handlePasswordSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    setError(null);
    setSuccess(null);

    if (!currentPassword) {
      setError('Informe sua senha atual.');
      return;
    }

    const validationError = validatePlatformPassword(
      newPassword,
      confirmPassword,
    );
    if (validationError) {
      setError(validationError);
      return;
    }

    setSubmitting(true);
    try {
      const updatedSession = await changeOwnPassword(
        session,
        currentPassword,
        newPassword,
      );
      onSessionUpdated(updatedSession);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      setSuccess('Senha alterada com sucesso.');
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      setError(errorMessage(cause));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <dialog
      aria-labelledby="platform-profile-title"
      className={styles.profileDialog}
      onCancel={(event) => {
        if (submitting) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      ref={dialogRef}
    >
      <header className={styles.profileDialogHeader}>
        <div>
          <p>CONTA DA PLATAFORMA</p>
          <h2 id="platform-profile-title">Meu perfil</h2>
        </div>
        <button
          aria-label="Fechar perfil"
          autoFocus
          className={styles.profileCloseButton}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          ×
        </button>
      </header>
      <dl className={styles.profileFields}>
        <div>
          <dt>Nome</dt>
          <dd>{user.name}</dd>
        </div>
        <div>
          <dt>E-mail</dt>
          <dd>{user.email}</dd>
        </div>
        <div>
          <dt>Papel na plataforma</dt>
          <dd>{user.roleLabel}</dd>
        </div>
      </dl>

      <section
        aria-labelledby="profile-password-title"
        className={styles.passwordSection}
      >
        <h3 id="profile-password-title">Alterar senha</h3>
        <form
          className={styles.passwordForm}
          noValidate
          onSubmit={handlePasswordSubmit}
          aria-describedby={error ? errorId : undefined}
        >
          <div className={styles.passwordField}>
            <label htmlFor="profile-current-password">Senha atual</label>
            <div className={styles.passwordInputWrap}>
              <input
                id="profile-current-password"
                name="currentPassword"
                type={showCurrentPassword ? 'text' : 'password'}
                autoComplete="current-password"
                autoCapitalize="none"
                spellCheck={false}
                required
                value={currentPassword}
                onChange={(event) => {
                  setCurrentPassword(event.target.value);
                  setError(null);
                  setSuccess(null);
                }}
                placeholder="Sua senha atual"
                disabled={submitting}
              />
              <button
                type="button"
                className={styles.togglePasswordButton}
                onClick={() => setShowCurrentPassword((value) => !value)}
                aria-label={
                  showCurrentPassword
                    ? 'Ocultar senha atual'
                    : 'Mostrar senha atual'
                }
                aria-pressed={showCurrentPassword}
                disabled={submitting}
              >
                {showCurrentPassword ? 'Ocultar' : 'Mostrar'}
              </button>
            </div>
          </div>

          <div className={styles.passwordField}>
            <div className={styles.passwordLabelRow}>
              <label htmlFor="profile-new-password">Nova senha</label>
              <span
                className={`${styles.byteCounter} ${
                  newPassword.length > 0 && !newPasswordValid
                    ? styles.byteCounterWarn
                    : ''
                }`}
              >
                {newPasswordBytes} / 72 bytes
              </span>
            </div>
            <div className={styles.passwordInputWrap}>
              <input
                id="profile-new-password"
                name="newPassword"
                type={showNewPassword ? 'text' : 'password'}
                autoComplete="new-password"
                autoCapitalize="none"
                spellCheck={false}
                required
                aria-describedby={passwordHintId}
                value={newPassword}
                onChange={(event) => {
                  setNewPassword(event.target.value);
                  setError(null);
                  setSuccess(null);
                }}
                placeholder="Mínimo de 8 caracteres"
                disabled={submitting}
              />
              <button
                type="button"
                className={styles.togglePasswordButton}
                onClick={() => setShowNewPassword((value) => !value)}
                aria-label={
                  showNewPassword ? 'Ocultar nova senha' : 'Mostrar nova senha'
                }
                aria-pressed={showNewPassword}
                disabled={submitting}
              >
                {showNewPassword ? 'Ocultar' : 'Mostrar'}
              </button>
            </div>
            <p className={styles.passwordHint} id={passwordHintId}>
              Use pelo menos 8 caracteres e no máximo 72 bytes em UTF-8.
            </p>
          </div>

          <div className={styles.passwordField}>
            <label htmlFor="profile-confirm-password">
              Confirmar nova senha
            </label>
            <div className={styles.passwordInputWrap}>
              <input
                id="profile-confirm-password"
                name="confirmPassword"
                type={showConfirmPassword ? 'text' : 'password'}
                autoComplete="new-password"
                autoCapitalize="none"
                spellCheck={false}
                required
                value={confirmPassword}
                onChange={(event) => {
                  setConfirmPassword(event.target.value);
                  setError(null);
                  setSuccess(null);
                }}
                placeholder="Repita a nova senha"
                disabled={submitting}
              />
              <button
                type="button"
                className={styles.togglePasswordButton}
                onClick={() => setShowConfirmPassword((value) => !value)}
                aria-label={
                  showConfirmPassword
                    ? 'Ocultar confirmação da nova senha'
                    : 'Mostrar confirmação da nova senha'
                }
                aria-pressed={showConfirmPassword}
                disabled={submitting}
              >
                {showConfirmPassword ? 'Ocultar' : 'Mostrar'}
              </button>
            </div>
          </div>

          {error ? (
            <p className={styles.passwordError} id={errorId} role="alert">
              {error}
            </p>
          ) : null}

          {success ? (
            <p className={styles.passwordSuccess} role="status">
              <Icon name="check" size={16} strokeWidth={1.8} />
              <span>{success}</span>
            </p>
          ) : null}

          <div className={styles.passwordActions}>
            <button
              className={styles.passwordSubmitButton}
              disabled={submitting}
              type="submit"
            >
              {submitting ? 'Salvando…' : 'Alterar senha'}
            </button>
          </div>
        </form>
      </section>

      <footer className={styles.profileDialogFooter}>
        <button
          className={styles.profileFooterClose}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          Fechar
        </button>
      </footer>
    </dialog>
  );
}
