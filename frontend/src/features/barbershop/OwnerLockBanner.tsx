import { Icon } from '../../shared/components/Icon';
import styles from './OwnerLockBanner.module.css';

type OwnerLockBannerProps = {
  isSuspended: boolean;
  isBillingBlocked: boolean;
  onGoToOverview?: () => void;
};

export function OwnerLockBanner({
  isSuspended,
  isBillingBlocked,
  onGoToOverview,
}: OwnerLockBannerProps) {
  if (!isSuspended && !isBillingBlocked) return null;

  return (
    <section className={styles.banner} role="alert">
      <div className={styles.content}>
        <div className={styles.titleRow}>
          <Icon name="alert" size={18} strokeWidth={1.6} />
          <strong>
            {isSuspended
              ? 'Barbearia suspensa administrativamente'
              : 'Edição bloqueada por assinatura pendente'}
          </strong>
        </div>
        <p className={styles.copy}>
          {isSuspended
            ? 'Esta barbearia foi suspensa pela plataforma. As alterações cadastrais estão bloqueadas até a reativação pelo suporte.'
            : 'Regularize a assinatura para liberar cadastros e alterações no painel.'}
        </p>
      </div>
      {isBillingBlocked && !isSuspended && onGoToOverview ? (
        <button
          className={styles.actionButton}
          onClick={onGoToOverview}
          type="button"
        >
          <span>Ver assinatura</span>
          <Icon name="arrowRight" size={15} strokeWidth={1.6} />
        </button>
      ) : null}
    </section>
  );
}
