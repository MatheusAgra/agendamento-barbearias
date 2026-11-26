import styles from './Feedback.module.css';

type FeedbackProps = {
  title: string;
  description?: string;
  onRetry?: () => void;
  actionLabel?: string;
};

export function Feedback({
  title,
  description,
  onRetry,
  actionLabel = 'Tentar novamente',
}: FeedbackProps) {
  return (
    <div className={styles.feedback} role="status">
      <span className={styles.mark} aria-hidden="true">
        !
      </span>
      <h2>{title}</h2>
      {description ? <p>{description}</p> : null}
      {onRetry ? (
        <button className={styles.button} onClick={onRetry} type="button">
          {actionLabel}
        </button>
      ) : null}
    </div>
  );
}

export function LoadingBlock({
  label = 'Carregando dados',
}: {
  label?: string;
}) {
  return (
    <div
      aria-label={label}
      aria-busy="true"
      className={styles.loading}
      role="status"
    >
      <span className={styles.srOnly}>{label}</span>
      <span />
      <span />
      <span />
    </div>
  );
}
