import { useId, useState, type FormEvent, type MouseEvent } from 'react';
import { BRAND_NAME } from '../../shared/brand';
import { Icon } from '../../shared/components/Icon';
import { login, type Session } from './session';
import styles from './LoginPage.module.css';

type LoginPageProps = {
  session: Session;
  onSuccess: (session: Session) => void;
  onNavigateRegister: () => void;
  onNavigateForgotPassword?: () => void;
  onNavigateHome?: () => void;
};

function handleSpaClick(
  event: MouseEvent<HTMLAnchorElement>,
  callback?: () => void,
) {
  if (
    !callback ||
    event.defaultPrevented ||
    event.button !== 0 ||
    event.metaKey ||
    event.ctrlKey ||
    event.shiftKey ||
    event.altKey
  ) {
    return;
  }
  event.preventDefault();
  callback();
}

export function LoginPage({
  session,
  onSuccess,
  onNavigateRegister,
  onNavigateForgotPassword,
  onNavigateHome,
}: LoginPageProps) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const errorId = useId();

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;
    setSubmitting(true);
    setError(null);
    try {
      const result = await login(session, email.trim(), password);
      if (!result.authenticated || !result.user)
        throw new Error(
          'Não foi possível confirmar sua entrada. Tente novamente.',
        );
      setPassword('');
      onSuccess(result);
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível conectar ao servidor. Tente novamente.',
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className={styles.page}>
      <header className={styles.topbar}>
        <a
          aria-label={`${BRAND_NAME}, barbearias e gestão`}
          className={styles.brand}
          href="/"
          onClick={(event) => handleSpaClick(event, onNavigateHome)}
        >
          <svg
            aria-hidden="true"
            width="36"
            height="36"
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
          <span>
            {BRAND_NAME}
            <small>Barbearias e gestão</small>
          </span>
        </a>

        <a
          className={styles.homeLink}
          href="/"
          onClick={(event) => handleSpaClick(event, onNavigateHome)}
        >
          Voltar para o início
        </a>
      </header>

      <section className={styles.panel} aria-labelledby="login-title">
        <span className={styles.eyebrow}>Acesso à conta</span>
        <h1 id="login-title">
          Entre para gerenciar
          <br />
          sua barbearia
        </h1>
        <p className={styles.intro}>
          Use seu e-mail e senha para acompanhar assinatura, agenda, equipe e
          operação
        </p>
        <form onSubmit={submit} aria-describedby={error ? errorId : undefined}>
          <label htmlFor="email">E-mail</label>
          <input
            id="email"
            name="email"
            type="email"
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            placeholder="nome@barbearia.com.br"
            disabled={submitting}
          />
          <div className={styles.passwordLabelRow}>
            <label htmlFor="password" className={styles.passwordLabel}>
              Senha
            </label>
            <a
              className={styles.forgotLink}
              href="/forgot-password"
              onClick={(event) =>
                handleSpaClick(event, onNavigateForgotPassword)
              }
            >
              Esqueci minha senha
            </a>
          </div>
          <div className={styles.passwordInput}>
            <input
              id="password"
              name="password"
              type={showPassword ? 'text' : 'password'}
              autoComplete="current-password"
              autoCapitalize="none"
              spellCheck={false}
              required
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              placeholder="Sua senha"
              disabled={submitting}
            />
            <button
              type="button"
              onClick={() => setShowPassword((value) => !value)}
              aria-label={showPassword ? 'Ocultar senha' : 'Mostrar senha'}
              aria-pressed={showPassword}
              disabled={submitting}
            >
              {showPassword ? 'Ocultar' : 'Mostrar'}
            </button>
          </div>
          {error ? (
            <p className={styles.error} id={errorId} role="alert">
              {error}
            </p>
          ) : null}
          <button className={styles.submit} type="submit" disabled={submitting}>
            <span>{submitting ? 'Entrando…' : 'Entrar'}</span>
            <Icon name="arrowRight" size={16} strokeWidth={1.5} />
          </button>
        </form>
        <p className={styles.registerPrompt}>
          Ainda não tem cadastro de barbearia?{' '}
          <a
            href="/register"
            onClick={(event) => handleSpaClick(event, onNavigateRegister)}
          >
            Criar conta
          </a>
        </p>
      </section>
      <footer className={styles.footer}>
        <span>
          Acesso para donos, gerentes, barbeiros e equipe da plataforma
        </span>
        <span aria-hidden="true">·</span>
        <a
          className={styles.footerLink}
          href="/"
          onClick={(event) => handleSpaClick(event, onNavigateHome)}
        >
          Voltar para o início
        </a>
      </footer>
    </main>
  );
}
