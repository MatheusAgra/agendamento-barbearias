import {
  useEffect,
  useId,
  useRef,
  useState,
  type FormEvent,
  type RefObject,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Icon } from '../../shared/components/Icon';
import { utf8ByteLength } from './document';
import {
  changeOwnPassword,
  validatePlatformPassword,
  type Session,
} from './session';
import styles from './AccountProfileDialog.module.css';

type AccountProfileDialogProps = {
  session: Session;
  user: { name: string; email: string; roleLabel: string };
  contextEyebrow?: string;
  returnFocusRef: RefObject<HTMLElement | null>;
  onSessionUpdated: (session: Session) => void;
  onSessionExpired: () => void;
  onClose: () => void;
};

export function AccountProfileDialog({
  session,
  user,
  contextEyebrow = 'MINHA CONTA',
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
  const titleId = useId();
  const passwordSectionTitleId = useId();
  const currentPasswordId = useId();
  const newPasswordId = useId();
  const confirmPasswordId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) {
      dialog.showModal();
    }
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      if (dialog?.open) {
        dialog.close();
      }
      document.body.style.overflow = previousOverflow;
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
      aria-labelledby={titleId}
      className={styles.dialog}
      onCancel={(event) => {
        if (submitting) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (submitting) return;
        if (event.target === event.currentTarget) {
          const rect = event.currentTarget.getBoundingClientRect();
          if (
            event.clientX < rect.left ||
            event.clientX > rect.right ||
            event.clientY < rect.top ||
            event.clientY > rect.bottom
          ) {
            onClose();
          }
        }
      }}
      ref={dialogRef}
    >
      <header className={styles.header}>
        <div>
          <p>{contextEyebrow}</p>
          <h2 id={titleId}>Meu perfil</h2>
        </div>
        <button
          aria-label="Fechar perfil"
          autoFocus
          className={styles.closeButton}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          ×
        </button>
      </header>

      <dl className={styles.fields}>
        <div>
          <dt>Nome</dt>
          <dd>{user.name}</dd>
        </div>
        <div>
          <dt>E-mail</dt>
          <dd>{user.email}</dd>
        </div>
        <div>
          <dt>Perfil de acesso</dt>
          <dd>{user.roleLabel}</dd>
        </div>
      </dl>

      <section
        aria-labelledby={passwordSectionTitleId}
        className={styles.passwordSection}
      >
        <h3 id={passwordSectionTitleId}>Alterar senha</h3>
        <form
          aria-describedby={error ? errorId : undefined}
          className={styles.passwordForm}
          noValidate
          onSubmit={handlePasswordSubmit}
        >
          <div className={styles.passwordField}>
            <label htmlFor={currentPasswordId}>Senha atual</label>
            <div className={styles.passwordInputWrap}>
              <input
                autoCapitalize="none"
                autoComplete="current-password"
                disabled={submitting}
                id={currentPasswordId}
                name="currentPassword"
                onChange={(event) => {
                  setCurrentPassword(event.target.value);
                  setError(null);
                  setSuccess(null);
                }}
                placeholder="Sua senha atual"
                required
                spellCheck={false}
                type={showCurrentPassword ? 'text' : 'password'}
                value={currentPassword}
              />
              <button
                aria-label={
                  showCurrentPassword
                    ? 'Ocultar senha atual'
                    : 'Mostrar senha atual'
                }
                aria-pressed={showCurrentPassword}
                className={styles.togglePasswordButton}
                disabled={submitting}
                onClick={() => setShowCurrentPassword((value) => !value)}
                type="button"
              >
                {showCurrentPassword ? 'Ocultar' : 'Mostrar'}
              </button>
            </div>
          </div>

          <div className={styles.passwordField}>
            <div className={styles.passwordLabelRow}>
              <label htmlFor={newPasswordId}>Nova senha</label>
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
                aria-describedby={passwordHintId}
                autoCapitalize="none"
                autoComplete="new-password"
                disabled={submitting}
                id={newPasswordId}
                name="newPassword"
                onChange={(event) => {
                  setNewPassword(event.target.value);
                  setError(null);
                  setSuccess(null);
                }}
                placeholder="Mínimo de 8 caracteres"
                required
                spellCheck={false}
                type={showNewPassword ? 'text' : 'password'}
                value={newPassword}
              />
              <button
                aria-label={
                  showNewPassword ? 'Ocultar nova senha' : 'Mostrar nova senha'
                }
                aria-pressed={showNewPassword}
                className={styles.togglePasswordButton}
                disabled={submitting}
                onClick={() => setShowNewPassword((value) => !value)}
                type="button"
              >
                {showNewPassword ? 'Ocultar' : 'Mostrar'}
              </button>
            </div>
            <p className={styles.passwordHint} id={passwordHintId}>
              Use pelo menos 8 caracteres e no máximo 72 bytes em UTF-8.
            </p>
          </div>

          <div className={styles.passwordField}>
            <label htmlFor={confirmPasswordId}>Confirmar nova senha</label>
            <div className={styles.passwordInputWrap}>
              <input
                autoCapitalize="none"
                autoComplete="new-password"
                disabled={submitting}
                id={confirmPasswordId}
                name="confirmPassword"
                onChange={(event) => {
                  setConfirmPassword(event.target.value);
                  setError(null);
                  setSuccess(null);
                }}
                placeholder="Repita a nova senha"
                required
                spellCheck={false}
                type={showConfirmPassword ? 'text' : 'password'}
                value={confirmPassword}
              />
              <button
                aria-label={
                  showConfirmPassword
                    ? 'Ocultar confirmação da nova senha'
                    : 'Mostrar confirmação da nova senha'
                }
                aria-pressed={showConfirmPassword}
                className={styles.togglePasswordButton}
                disabled={submitting}
                onClick={() => setShowConfirmPassword((value) => !value)}
                type="button"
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

      <footer className={styles.footer}>
        <button
          className={styles.footerClose}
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
