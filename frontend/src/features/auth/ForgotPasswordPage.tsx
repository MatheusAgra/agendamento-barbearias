import { useId, useState, type FormEvent, type MouseEvent } from 'react';
import { HttpError, errorMessage } from '../../shared/api/http';
import { BRAND_NAME, BRAND_TAGLINE } from '../../shared/brand';
import { Icon } from '../../shared/components/Icon';
import { requestPasswordReset, type Session } from './session';
import styles from './ForgotPasswordPage.module.css';

type ForgotPasswordPageProps = {
  session: Session;
  onNavigateLogin: () => void;
};

export function ForgotPasswordPage({
  session,
  onNavigateLogin,
}: ForgotPasswordPageProps) {
  const [email, setEmail] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [confirmationMessage, setConfirmationMessage] = useState<string | null>(
    null,
  );
  const errorId = useId();

  function handleLoginClick(event: MouseEvent<HTMLAnchorElement>) {
    if (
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
    onNavigateLogin();
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const trimmedEmail = email.trim();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setError('Informe um e-mail válido.');
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      const response = await requestPasswordReset(session, trimmedEmail);
      setConfirmationMessage(
        response?.message ||
          'Se houver uma conta ativa com este e-mail, enviaremos as instruções para redefinir sua senha.',
      );
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 403) {
        setError(
          'A página expirou. Atualize a página e tente novamente.',
        );
      } else {
        setError(errorMessage(cause));
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className={styles.page}>
      <div className={styles.brand} aria-label={`${BRAND_NAME}, recuperação`}>
        <svg
          aria-hidden="true"
          fill="currentColor"
          height="36"
          viewBox="0 0 38 38"
          width="36"
        >
          <rect
            height="30"
            rx="2.5"
            transform="rotate(40 12 2)"
            width="11"
            x="12"
            y="2"
          />
          <rect
            height="30"
            rx="2.5"
            transform="rotate(40 27 6)"
            width="11"
            x="27"
            y="6"
          />
        </svg>
        <span>
          {BRAND_NAME}
          <small>{BRAND_TAGLINE}</small>
        </span>
      </div>

      <section className={styles.panel} aria-labelledby="forgot-password-title">
        {confirmationMessage ? (
          <div className={styles.stateBox} role="status">
            <span className={styles.successIcon} aria-hidden="true">
              <Icon name="mail" size={18} strokeWidth={1.8} />
            </span>
            <span className={styles.eyebrow}>Solicitação enviada</span>
            <h1 id="forgot-password-title">Confira seu e-mail</h1>
            <p className={styles.intro}>{confirmationMessage}</p>
            <button
              className={styles.submit}
              onClick={onNavigateLogin}
              type="button"
            >
              <span>Voltar para o login</span>
              <Icon name="arrowRight" size={16} strokeWidth={1.5} />
            </button>
          </div>
        ) : (
          <>
            <span className={styles.eyebrow}>Recuperação de acesso</span>
            <h1 id="forgot-password-title">Esqueceu sua senha?</h1>
            <p className={styles.intro}>
              Informe o e-mail cadastrado na sua conta para enviarmos um link
              temporário de redefinição de senha.
            </p>

            <form
              aria-describedby={error ? errorId : undefined}
              noValidate
              onSubmit={handleSubmit}
            >
              <label htmlFor="forgot-email">E-mail</label>
              <input
                autoCapitalize="none"
                autoComplete="email"
                disabled={submitting}
                id="forgot-email"
                name="email"
                onChange={(event) => {
                  setEmail(event.target.value);
                  setError(null);
                }}
                placeholder="nome@barbearia.com.br"
                required
                spellCheck={false}
                type="email"
                value={email}
              />

              {error ? (
                <p className={styles.error} id={errorId} role="alert">
                  {error}
                </p>
              ) : null}

              <button
                className={styles.submit}
                disabled={submitting}
                type="submit"
              >
                <span>
                  {submitting
                    ? 'Enviando instruções…'
                    : 'Enviar link de redefinição'}
                </span>
                <Icon name="arrowRight" size={16} strokeWidth={1.5} />
              </button>
            </form>

            <p className={styles.loginPrompt}>
              Lembrou sua senha?{' '}
              <a href="/login" onClick={handleLoginClick}>
                Voltar para o login
              </a>
            </p>
          </>
        )}
      </section>

      <footer className={styles.footer}>
        Se você é barbeiro ou gerente convidado sem e-mail ativo, peça um novo
        link ao dono.
      </footer>
    </main>
  );
}
