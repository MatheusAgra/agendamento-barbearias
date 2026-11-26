import {
  useEffect,
  useId,
  useRef,
  useState,
  type FormEvent,
  type RefObject,
} from 'react';
import { Icon } from '../../../shared/components/Icon';
import {
  REASON_MAX_LENGTH,
  REASON_MIN_LENGTH,
  validateActionReason,
} from '../platformManagementApi';
import styles from './ActionConfirmDialog.module.css';

export type ReasonConfirmFormProps = {
  confirmLabel: string;
  submittingLabel?: string;
  variant: 'danger' | 'primary';
  reasonLabel?: string;
  reasonPlaceholder?: string;
  busy?: boolean;
  submitError?: string | null;
  autoFocusField?: boolean;
  onCancel: () => void;
  onConfirm: (reason: string) => Promise<void> | void;
};

/**
 * Formulário reutilizável de confirmação com motivo obrigatório (5 a 500 caracteres).
 */
export function ReasonConfirmForm({
  confirmLabel,
  submittingLabel = 'Enviando…',
  variant,
  reasonLabel = 'Motivo da ação',
  reasonPlaceholder = 'Descreva o motivo operacional desta ação',
  busy = false,
  submitError = null,
  autoFocusField = true,
  onCancel,
  onConfirm,
}: ReasonConfirmFormProps) {
  const [reason, setReason] = useState('');
  const [validationError, setValidationError] = useState<string | null>(null);
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const textareaId = useId();
  const helperId = useId();
  const errorId = useId();

  useEffect(() => {
    if (autoFocusField) {
      textareaRef.current?.focus();
    }
  }, [autoFocusField]);

  const trimmedLength = reason.trim().length;
  const overLimit = trimmedLength > REASON_MAX_LENGTH;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;

    const nextError = validateActionReason(reason);
    if (nextError) {
      setValidationError(nextError);
      textareaRef.current?.focus();
      return;
    }

    setValidationError(null);
    await onConfirm(reason.trim());
  }

  return (
    <form className={styles.form} noValidate onSubmit={(e) => void handleSubmit(e)}>
      <div className={styles.field}>
        <div className={styles.fieldHeader}>
          <label htmlFor={textareaId}>
            {reasonLabel}{' '}
            <span className={styles.requiredHint}>(obrigatório)</span>
          </label>
          <span
            className={`${styles.counter} ${overLimit ? styles.counterError : ''}`}
          >
            {trimmedLength}/{REASON_MAX_LENGTH}
          </span>
        </div>
        <textarea
          ref={textareaRef}
          id={textareaId}
          name="reason"
          className={`${styles.textarea} ${
            validationError ? styles.textareaError : ''
          }`}
          value={reason}
          placeholder={reasonPlaceholder}
          disabled={busy}
          maxLength={REASON_MAX_LENGTH}
          required
          aria-invalid={Boolean(validationError)}
          aria-describedby={
            validationError ? `${helperId} ${errorId}` : helperId
          }
          onChange={(event) => {
            const nextValue = event.target.value;
            setReason(nextValue);
            if (validationError && !validateActionReason(nextValue)) {
              setValidationError(null);
            }
          }}
        />
        <p className={styles.helper} id={helperId}>
          Informe entre {REASON_MIN_LENGTH} e {REASON_MAX_LENGTH} caracteres. Este
          registro ficará salvo no histórico da plataforma.
        </p>
        {validationError ? (
          <p className={styles.fieldError} id={errorId} role="alert">
            {validationError}
          </p>
        ) : null}
      </div>

      {submitError ? (
        <p className={styles.submitError} role="alert">
          {submitError}
        </p>
      ) : null}

      <div className={styles.actions}>
        <button
          className={styles.cancelButton}
          type="button"
          disabled={busy}
          onClick={onCancel}
        >
          Cancelar
        </button>
        <button
          className={
            variant === 'danger' ? styles.dangerButton : styles.primaryButton
          }
          type="submit"
          disabled={busy}
        >
          {busy ? submittingLabel : confirmLabel}
        </button>
      </div>
    </form>
  );
}

type ActionConfirmDialogProps = {
  title: string;
  description: string;
  confirmLabel: string;
  submittingLabel?: string;
  variant: 'danger' | 'primary';
  reasonLabel?: string;
  reasonPlaceholder?: string;
  busy?: boolean;
  submitError?: string | null;
  returnFocusRef?: RefObject<HTMLElement | null>;
  onClose: () => void;
  onConfirm: (reason: string) => Promise<void> | void;
};

/**
 * Diálogo modal acessível para confirmar ações administrativas com motivo obrigatório.
 */
export function ActionConfirmDialog({
  title,
  description,
  confirmLabel,
  submittingLabel,
  variant,
  reasonLabel,
  reasonPlaceholder,
  busy = false,
  submitError = null,
  returnFocusRef,
  onClose,
  onConfirm,
}: ActionConfirmDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const descriptionId = useId();

  useEffect(() => {
    const previous =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    const targetReturnFocus = returnFocusRef?.current ?? previous;
    const dialog = dialogRef.current;
    dialog?.showModal();
    const oldOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = oldOverflow;
      targetReturnFocus?.focus();
    };
  }, [returnFocusRef]);

  return (
    <dialog
      ref={dialogRef}
      className={styles.dialog}
      aria-labelledby={titleId}
      aria-describedby={descriptionId}
      onCancel={(event) => {
        if (busy) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (busy) return;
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
    >
      <div className={styles.header}>
        <h2 id={titleId}>{title}</h2>
        <button
          type="button"
          className={styles.closeButton}
          aria-label="Fechar janela de confirmação"
          disabled={busy}
          onClick={onClose}
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </div>

      <p className={styles.description} id={descriptionId}>
        {description}
      </p>

      <ReasonConfirmForm
        confirmLabel={confirmLabel}
        submittingLabel={submittingLabel}
        variant={variant}
        reasonLabel={reasonLabel}
        reasonPlaceholder={reasonPlaceholder}
        busy={busy}
        submitError={submitError}
        onCancel={onClose}
        onConfirm={onConfirm}
      />
    </dialog>
  );
}
