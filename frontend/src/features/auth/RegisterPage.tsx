import { useId, useState, type FormEvent, type MouseEvent } from 'react';
import { Icon } from '../../shared/components/Icon';
import {
  digitsOnly,
  formatCpfCnpj,
  utf8ByteLength,
  validateCpfCnpj,
} from './document';
import { login, registerOwner, type Session } from './session';
import styles from './RegisterPage.module.css';

type RegisterPageProps = {
  session: Session;
  onSuccess: (session: Session) => void;
  onNavigateLogin: () => void;
};

export function RegisterPage({
  session,
  onSuccess,
  onNavigateLogin,
}: RegisterPageProps) {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [documentNumber, setDocumentNumber] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [createdNeedsLogin, setCreatedNeedsLogin] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const errorId = useId();
  const passwordHintId = useId();

  const passwordBytes = utf8ByteLength(password);
  const passwordValid = passwordBytes >= 12 && passwordBytes <= 72;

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

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const trimmedName = name.trim();
    const trimmedEmail = email.trim();
    const documentError = validateCpfCnpj(documentNumber);

    if (trimmedName.length < 2) {
      setError('Informe seu nome completo.');
      return;
    }
    if (!trimmedEmail) {
      setError('Informe um e-mail válido.');
      return;
    }
    if (documentError) {
      setError(documentError);
      return;
    }
    if (passwordBytes < 12 || passwordBytes > 72) {
      setError('A senha deve ter entre 12 e 72 bytes.');
      return;
    }

    setSubmitting(true);
    setError(null);
    setCreatedNeedsLogin(false);

    try {
      const updatedSession = await registerOwner(session, {
        name: trimmedName,
        email: trimmedEmail,
        password,
        documentNumber: digitsOnly(documentNumber),
      });

      if (updatedSession.authenticated && updatedSession.user) {
        setPassword('');
        onSuccess(updatedSession);
        return;
      }

      try {
        const loggedSession = await login(
          updatedSession,
          trimmedEmail,
          password,
        );
        if (!loggedSession.authenticated || !loggedSession.user) {
          setCreatedNeedsLogin(true);
          return;
        }
        setPassword('');
        onSuccess(loggedSession);
      } catch {
        setPassword('');
        setCreatedNeedsLogin(true);
      }
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível criar sua conta agora. Tente novamente.',
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className={styles.page}>
      <header className={styles.topbar}>
        <div className={styles.brand} aria-label="Plataforma, barbearias">
          <svg
            aria-hidden="true"
            width="32"
            height="32"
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
            Plataforma<small>Cadastro do dono</small>
          </span>
        </div>
        <a
          className={styles.topLink}
          href="/login"
          onClick={handleLoginClick}
        >
          Já tenho conta
        </a>
      </header>

      <div className={styles.layout}>
        <section className={styles.context} aria-labelledby="register-title">
          <ol className={styles.stepTrack} aria-label="Etapas do início">
            <li className={styles.stepActive}>
              <span className={styles.stepRule} aria-hidden="true" />
              <span className={styles.stepLabel}>1. Conta</span>
            </li>
            <li>
              <span className={styles.stepRule} aria-hidden="true" />
              <span className={styles.stepLabel}>2. Assinatura</span>
            </li>
            <li>
              <span className={styles.stepRule} aria-hidden="true" />
              <span className={styles.stepLabel}>3. Barbearia</span>
            </li>
          </ol>

          <h1 id="register-title">Abra a conta da sua barbearia</h1>
          <p className={styles.lead}>
            Crie seu acesso pessoal como responsável pelo estabelecimento. Em
            seguida, você escolhe o pagamento mensal e registra os dados da
            barbearia
          </p>

          <dl className={styles.facts}>
            <div>
              <dt>Titularidade</dt>
              <dd>Uma conta de dono vinculada a uma barbearia</dd>
            </div>
            <div>
              <dt>Documento fiscal</dt>
              <dd>CPF ou CNPJ usado para emitir cobranças no Asaas</dd>
            </div>
            <div>
              <dt>Liberação segura</dt>
              <dd>O cadastro da barbearia abre após confirmação do servidor</dd>
            </div>
          </dl>
        </section>

        <section className={styles.card} aria-label="Dados da nova conta">
          {createdNeedsLogin ? (
            <div className={styles.createdNotice} role="status">
              <h2>Conta criada</h2>
              <p>
                Seu cadastro foi concluído. Entre com seu e-mail e senha para
                seguir para a assinatura.
              </p>
              <button
                className={styles.submit}
                onClick={onNavigateLogin}
                type="button"
              >
                <span>Ir para a entrada</span>
                <Icon name="arrowRight" size={16} strokeWidth={1.5} />
              </button>
            </div>
          ) : (
            <form
              className={styles.form}
              noValidate
              onSubmit={submit}
              aria-describedby={error ? errorId : undefined}
            >
              <div className={styles.field}>
                <label htmlFor="register-name">Nome completo</label>
                <input
                  id="register-name"
                  name="name"
                  type="text"
                  autoComplete="name"
                  required
                  value={name}
                  onChange={(event) => setName(event.target.value)}
                  placeholder="Mateus Almeida"
                  disabled={submitting}
                />
              </div>

              <div className={styles.field}>
                <label htmlFor="register-email">E-mail</label>
                <input
                  id="register-email"
                  name="email"
                  type="email"
                  autoComplete="email"
                  autoCapitalize="none"
                  spellCheck={false}
                  required
                  value={email}
                  onChange={(event) => setEmail(event.target.value)}
                  placeholder="contato@barbeariacentral.com.br"
                  disabled={submitting}
                />
              </div>

              <div className={styles.field}>
                <label htmlFor="register-document">CPF ou CNPJ</label>
                <input
                  id="register-document"
                  name="documentNumber"
                  type="text"
                  inputMode="numeric"
                  autoComplete="off"
                  required
                  value={documentNumber}
                  onChange={(event) =>
                    setDocumentNumber(formatCpfCnpj(event.target.value))
                  }
                  placeholder="000.000.000-00 ou 00.000.000/0000-00"
                  disabled={submitting}
                />
              </div>

              <div className={styles.field}>
                <div className={styles.labelRow}>
                  <label htmlFor="register-password">Senha</label>
                  <span
                    className={`${styles.byteCounter} ${
                      password.length > 0 && !passwordValid
                        ? styles.byteCounterWarn
                        : ''
                    }`}
                    id={passwordHintId}
                  >
                    {passwordBytes} / 72 bytes
                  </span>
                </div>
                <div className={styles.passwordInput}>
                  <input
                    id="register-password"
                    name="password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    autoCapitalize="none"
                    spellCheck={false}
                    required
                    aria-describedby={passwordHintId}
                    value={password}
                    onChange={(event) => setPassword(event.target.value)}
                    placeholder="Mínimo de 12 bytes"
                    disabled={submitting}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((value) => !value)}
                    aria-label={
                      showPassword ? 'Ocultar senha' : 'Mostrar senha'
                    }
                    aria-pressed={showPassword}
                    disabled={submitting}
                  >
                    {showPassword ? 'Ocultar' : 'Mostrar'}
                  </button>
                </div>
                <p className={styles.fieldHint}>
                  Use entre 12 e 72 bytes em UTF-8
                </p>
              </div>

              {error ? (
                <p className={styles.error} id={errorId} role="alert">
                  {error}
                </p>
              ) : null}

              <button
                className={styles.submit}
                type="submit"
                disabled={submitting}
              >
                <span>
                  {submitting
                    ? 'Criando conta…'
                    : 'Criar conta e seguir para assinatura'}
                </span>
                <Icon name="arrowRight" size={16} strokeWidth={1.5} />
              </button>

              <p className={styles.loginPrompt}>
                Já possui uma conta?{' '}
                <a href="/login" onClick={handleLoginClick}>
                  Entrar
                </a>
              </p>
            </form>
          )}
        </section>
      </div>
    </main>
  );
}
