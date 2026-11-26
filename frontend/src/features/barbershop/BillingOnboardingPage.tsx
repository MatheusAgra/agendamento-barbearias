import { useState } from 'react';
import { Icon } from '../../shared/components/Icon';
import type { Session } from '../auth/session';
import { formatCurrency } from '../platform/overview/components/overviewFormat';
import {
  startBillingCheckout,
  type BillingMethod,
  type BillingStatusResponse,
} from './barbershopApi';
import styles from './BillingOnboardingPage.module.css';

type BillingOnboardingPageProps = {
  session: Session;
  status: BillingStatusResponse;
  refreshing: boolean;
  onRefreshStatus: () => Promise<BillingStatusResponse | null>;
  onProceedToBarbershop: () => void;
};

export function BillingOnboardingPage({
  session,
  status,
  refreshing,
  onRefreshStatus,
  onProceedToBarbershop,
}: BillingOnboardingPageProps) {
  const initialMethod: BillingMethod =
    status.subscription?.billingMethod === 'CREDIT_CARD'
      ? 'CREDIT_CARD'
      : 'PIX';
  const [billingMethod, setBillingMethod] =
    useState<BillingMethod>(initialMethod);
  const [generatedUrl, setGeneratedUrl] = useState<string | null>(
    status.checkoutUrl ?? status.subscription?.checkoutUrl ?? null,
  );
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [refreshMessage, setRefreshMessage] = useState<string | null>(null);

  const activeCheckoutUrl =
    generatedUrl ?? status.checkoutUrl ?? status.subscription?.checkoutUrl;
  const isPending = Boolean(activeCheckoutUrl);
  const gracePeriodDays = Math.max(0, status.gracePeriodDays ?? 5);
  const graceSummaryCopy =
    gracePeriodDays === 0
      ? 'Sem carência após o vencimento; atraso bloqueia o painel no dia seguinte'
      : gracePeriodDays === 1
        ? '1 dia corrido com aviso antes do bloqueio'
        : `${gracePeriodDays} dias corridos com aviso antes do bloqueio`;

  async function handleStartCheckout() {
    if (submitting) return;
    setSubmitting(true);
    setError(null);
    setRefreshMessage(null);
    try {
      const result = await startBillingCheckout(session, billingMethod);
      setGeneratedUrl(result.checkoutUrl);
      await onRefreshStatus();
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível iniciar o pagamento no Asaas.',
      );
    } finally {
      setSubmitting(false);
    }
  }

  async function handleManualRefresh() {
    if (refreshing) return;
    setError(null);
    setRefreshMessage(null);
    try {
      const latest = await onRefreshStatus();
      if (latest && !latest.canCreateBarbershop) {
        setRefreshMessage(
          'Pagamento ainda aguardando confirmação do servidor. Se você acabou de pagar, aguarde alguns instantes e atualize novamente.',
        );
      }
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível consultar o status da assinatura.',
      );
    }
  }

  return (
    <div className={styles.layout}>
      <section className={styles.summaryColumn} aria-labelledby="billing-title">
        <h1 id="billing-title">Assinatura mensal da barbearia</h1>
        <p className={styles.lead}>
          Escolha a forma de pagamento para gerar sua cobrança no ambiente
          hospedado do Asaas. O cadastro da barbearia é liberado assim que o
          servidor confirmar o recebimento
        </p>

        <div className={styles.planCard}>
          <div className={styles.planRow}>
            <div>
              <span className={styles.planLabel}>Plano contratado</span>
              <strong className={styles.planName}>{status.planName}</strong>
            </div>
            <div className={styles.planAmount}>
              <span className={styles.priceValue}>
                {formatCurrency(status.planAmountMinor)}
              </span>
              <span className={styles.priceCycle}>por mês</span>
            </div>
          </div>

          <dl className={styles.planFacts}>
            <div>
              <dt>Cobrança</dt>
              <dd>Mensal e recorrente pelo Asaas</dd>
            </div>
            <div>
              <dt>Carência em atraso</dt>
              <dd>{graceSummaryCopy}</dd>
            </div>
            <div>
              <dt>Cancelamento</dt>
              <dd>Acesso preservado até o fim do período já pago</dd>
            </div>
          </dl>
        </div>
      </section>

      <section
        className={styles.actionCard}
        aria-label="Forma de pagamento e liberação"
      >
        {status.canCreateBarbershop ? (
          <div className={styles.confirmedBox} role="status">
            <div className={styles.statusRow}>
              <span className={styles.statusDotSuccess} aria-hidden="true" />
              <span>Pagamento confirmado</span>
            </div>
            <h2>Assinatura ativa</h2>
            <p>
              Sua assinatura mensal já foi confirmada pelo servidor. Siga para
              registrar os dados da sua barbearia.
            </p>
            <button
              className={styles.primaryButton}
              onClick={onProceedToBarbershop}
              type="button"
            >
              <span>Cadastrar barbearia</span>
              <Icon name="arrowRight" size={16} strokeWidth={1.5} />
            </button>
          </div>
        ) : (
          <div className={styles.checkoutStack}>
            <div className={styles.methodHeader}>
              <h2>Forma de pagamento</h2>
              <p>Selecione como deseja pagar a assinatura mensal no Asaas</p>
            </div>

            <div
              className={styles.methodGroup}
              role="radiogroup"
              aria-label="Meio de pagamento"
            >
              <button
                aria-checked={billingMethod === 'PIX'}
                className={`${styles.methodOption} ${
                  billingMethod === 'PIX' ? styles.methodOptionSelected : ''
                }`}
                disabled={submitting}
                onClick={() => setBillingMethod('PIX')}
                role="radio"
                type="button"
              >
                <span className={styles.methodIcon}>
                  <Icon name="qrCode" size={16} strokeWidth={1.5} />
                </span>
                <span className={styles.methodText}>
                  <strong>Pix</strong>
                  <small>Confirmação rápida por código ou QR</small>
                </span>
              </button>

              <button
                aria-checked={billingMethod === 'CREDIT_CARD'}
                className={`${styles.methodOption} ${
                  billingMethod === 'CREDIT_CARD'
                    ? styles.methodOptionSelected
                    : ''
                }`}
                disabled={submitting}
                onClick={() => setBillingMethod('CREDIT_CARD')}
                role="radio"
                type="button"
              >
                <span className={styles.methodIcon}>
                  <Icon name="creditCard" size={16} strokeWidth={1.5} />
                </span>
                <span className={styles.methodText}>
                  <strong>Cartão de crédito</strong>
                  <small>Preenchido apenas na tela segura do Asaas</small>
                </span>
              </button>
            </div>

            <button
              className={styles.primaryButton}
              disabled={submitting}
              onClick={() => void handleStartCheckout()}
              type="button"
            >
              <span>
                {submitting
                  ? 'Gerando cobrança…'
                  : isPending
                    ? 'Gerar ou atualizar cobrança no Asaas'
                    : 'Gerar pagamento no Asaas'}
              </span>
              <Icon name="arrowRight" size={16} strokeWidth={1.5} />
            </button>

            {activeCheckoutUrl ? (
              <div className={styles.pendingPanel} role="status">
                <div className={styles.statusRow}>
                  <span
                    className={styles.statusDotWarning}
                    aria-hidden="true"
                  />
                  <span>Aguardando confirmação do pagamento</span>
                </div>
                <p className={styles.pendingDescription}>
                  Abra a tela de pagamento do Asaas para concluir com Pix ou
                  cartão. Depois de pagar, atualize o status abaixo.
                </p>
                <div className={styles.pendingActions}>
                  <a
                    className={styles.checkoutLink}
                    href={activeCheckoutUrl}
                    rel="noopener noreferrer"
                    target="_blank"
                  >
                    <span>Abrir pagamento no Asaas</span>
                    <Icon name="externalLink" size={16} strokeWidth={1.5} />
                  </a>
                  <button
                    className={styles.secondaryButton}
                    disabled={refreshing}
                    onClick={() => void handleManualRefresh()}
                    type="button"
                  >
                    <Icon name="refresh" size={16} strokeWidth={1.5} />
                    <span>
                      {refreshing
                        ? 'Consultando status…'
                        : 'Atualizar status do pagamento'}
                    </span>
                  </button>
                </div>
              </div>
            ) : (
              <div className={styles.refreshRow}>
                <span>Já concluiu o pagamento em outra janela?</span>
                <button
                  className={styles.inlineButton}
                  disabled={refreshing}
                  onClick={() => void handleManualRefresh()}
                  type="button"
                >
                  {refreshing ? 'Atualizando…' : 'Atualizar status'}
                </button>
              </div>
            )}

            {refreshMessage ? (
              <p className={styles.infoNote} role="status">
                {refreshMessage}
              </p>
            ) : null}

            {error ? (
              <p className={styles.error} role="alert">
                {error}
              </p>
            ) : null}
          </div>
        )}
      </section>
    </div>
  );
}
