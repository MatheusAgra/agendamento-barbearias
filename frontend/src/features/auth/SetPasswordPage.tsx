import { useEffect, useId, useState, type FormEvent } from 'react';
import { Icon } from '../../shared/components/Icon';
import { LoadingBlock } from '../../shared/components/Feedback';
import { utf8ByteLength } from './document';
import {
  consumePasswordLink,
  validatePasswordLink,
  validatePlatformPassword,
  type PasswordLinkValidation,
  type Session,
} from './session';
import styles from './SetPasswordPage.module.css';

type SetPasswordPageProps = {
  session: Session;
  token: string | null;
  onNavigateLogin: () => void;
};

export function SetPasswordPage({
  session,
  token,
  onNavigateLogin,
}: SetPasswordPageProps) {
  const trimmedToken = token?.trim() ?? '';
  const [validating, setValidating] = useState(Boolean(trimmedToken));
  const [linkInfo, setLinkInfo] = useState<PasswordLinkValidation | null>(null);
  const [linkError, setLinkError] = useState<string | null>(
    trimmedToken ? null : 'Link inválido ou expirado.',
  );

  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [completed, setCompleted] = useState(false);

  const errorId = useId();
  const passwordHintId = useId();

  useEffect(() => {
    if (!trimmedToken) {
      setValidating(false);
      setLinkInfo(null);
      setLinkError('Link inválido ou expirado.');
      return;
    }

    const controller = new AbortController();
    setValidating(true);
    setLinkError(null);

    validatePasswordLink(trimmedToken, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) {
          setLinkInfo(result);
        }
      })
      .catch((cause: unknown) => {
        if (!controller.signal.aborted) {
          setLinkInfo(null);
          setLinkError(
            cause instanceof Error && cause.message
              ? cause.message
              : 'Link inválido ou expirado.',
          );
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setValidating(false);
        }
      });

    return () => controller.abort();
  }, [trimmedToken]);

  const passwordBytes = utf8ByteLength(password);
  const passwordValid = password.length >= 8 && passwordBytes <= 72;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting || !linkInfo) return;

    const validationError = validatePlatformPassword(password, confirmPassword);
    if (validationError) {
      setSubmitError(validationError);
      return;
    }

    setSubmitting(true);
    setSubmitError(null);
    try {
      await consumePasswordLink(session, {
        token: trimmedToken,
        password,
      });
      setPassword('');
      setConfirmPassword('');
      setCompleted(true);
    } catch (cause) {
      setSubmitError(
        cause instanceof Error && cause.message
          ? cause.message
          : 'Não foi possível definir a senha. Tente novamente.',
      );
    } finally {
      setSubmitting(false);
    }
  }

  const isInvite = linkInfo?.purpose === 'INVITE';

  return (
    <main className={styles.page}>
      <div className={styles.brand} aria-label="Plataforma, administração">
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
          Plataforma<small>Administração</small>
        </span>
      </div>

      <section className={styles.panel} aria-labelledby="set-password-title">
        {validating ? (
          <>
            <span className={styles.eyebrow}>Acesso à plataforma</span>
            <h1 id="set-password-title">Validando link de acesso</h1>
            <p className={styles.intro}>
              Aguarde enquanto conferimos a validade do seu convite ou link de
              redefinição.
            </p>
            <LoadingBlock label="Validando link de definição de senha" />
          </>
        ) : completed ? (
          <div className={styles.stateBox} role="status">
            <span className={styles.successIcon} aria-hidden="true">
              <Icon name="check" size={18} strokeWidth={2} />
            </span>
            <span className={styles.eyebrow}>Tudo pronto</span>
            <h1 id="set-password-title">Senha definida</h1>
            <p className={styles.intro}>
              Senha definida com sucesso. Você já pode entrar com seu e-mail e
              nova senha.
            </p>
            <button
              className={styles.submit}
              onClick={onNavigateLogin}
              type="button"
            >
              <span>Ir para o login</span>
              <Icon name="arrowRight" size={16} strokeWidth={1.5} />
            </button>
          </div>
        ) : linkError || !linkInfo ? (
          <div className={styles.stateBox} role="alert">
            <span className={styles.errorIcon} aria-hidden="true">
              <Icon name="alert" size={18} strokeWidth={1.8} />
            </span>
            <span className={styles.eyebrow}>Acesso à conta</span>
            <h1 id="set-password-title">{linkError ?? 'Link inválido ou expirado.'}</h1>
            <p className={styles.intro}>
              Solicite um novo link ao dono da plataforma ou volte para a tela
              de entrada.
            </p>
            <button
              className={styles.submit}
              onClick={onNavigateLogin}
              type="button"
            >
              <span>Ir para o login</span>
              <Icon name="arrowRight" size={16} strokeWidth={1.5} />
            </button>
          </div>
        ) : (
          <>
            <span className={styles.eyebrow}>
              {isInvite ? 'Convite de acesso' : 'Recuperação de acesso'}
            </span>
            <h1 id="set-password-title">
              {isInvite ? 'Ativar conta' : 'Redefinir senha'}
            </h1>
            <p className={styles.intro}>
              {isInvite
                ? 'Defina sua senha para ativar seu acesso ao painel da plataforma.'
                : 'Escolha uma nova senha para voltar a acessar sua conta.'}
            </p>

            <dl className={styles.accountSummary}>
              <div>
                <dt>Nome</dt>
                <dd>{linkInfo.displayName}</dd>
              </div>
              <div>
                <dt>E-mail</dt>
                <dd>{linkInfo.email}</dd>
              </div>
            </dl>

            <form
              noValidate
              onSubmit={handleSubmit}
              aria-describedby={submitError ? errorId : undefined}
            >
              <div className={styles.field}>
                <div className={styles.labelRow}>
                  <label htmlFor="set-password-new">Nova senha</label>
                  <span
                    className={`${styles.byteCounter} ${
                      password.length > 0 && !passwordValid
                        ? styles.byteCounterWarn
                        : ''
                    }`}
                  >
                    {passwordBytes} / 72 bytes
                  </span>
                </div>
                <div className={styles.passwordInput}>
                  <input
                    id="set-password-new"
                    name="password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    autoCapitalize="none"
                    spellCheck={false}
                    required
                    aria-describedby={passwordHintId}
                    value={password}
                    onChange={(event) => {
                      setPassword(event.target.value);
                      setSubmitError(null);
                    }}
                    placeholder="Mínimo de 8 caracteres"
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
                <p className={styles.fieldHint} id={passwordHintId}>
                  Use pelo menos 8 caracteres e no máximo 72 bytes em UTF-8.
                </p>
              </div>

              <div className={styles.field}>
                <label htmlFor="set-password-confirm">Confirmar senha</label>
                <div className={styles.passwordInput}>
                  <input
                    id="set-password-confirm"
                    name="confirmPassword"
                    type={showConfirmPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    autoCapitalize="none"
                    spellCheck={false}
                    required
                    value={confirmPassword}
                    onChange={(event) => {
                      setConfirmPassword(event.target.value);
                      setSubmitError(null);
                    }}
                    placeholder="Repita a nova senha"
                    disabled={submitting}
                  />
                  <button
                    type="button"
                    onClick={() => setShowConfirmPassword((value) => !value)}
                    aria-label={
                      showConfirmPassword
                        ? 'Ocultar confirmação de senha'
                        : 'Mostrar confirmação de senha'
                    }
                    aria-pressed={showConfirmPassword}
                    disabled={submitting}
                  >
                    {showConfirmPassword ? 'Ocultar' : 'Mostrar'}
                  </button>
                </div>
              </div>

              {submitError ? (
                <p className={styles.error} id={errorId} role="alert">
                  {submitError}
                </p>
              ) : null}

              <button
                className={styles.submit}
                type="submit"
                disabled={submitting}
              >
                <span>
                  {submitting
                    ? 'Salvando senha…'
                    : isInvite
                      ? 'Ativar conta'
                      : 'Salvar nova senha'}
                </span>
                <Icon name="arrowRight" size={16} strokeWidth={1.5} />
              </button>
            </form>
          </>
        )}
      </section>

      <footer className={styles.footer}>
        Acesso exclusivo para contas administrativas da plataforma
      </footer>
    </main>
  );
}
