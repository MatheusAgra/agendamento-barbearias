import { useEffect, useId, useRef, useState, type FormEvent } from 'react';
import { HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import {
  BRAZILIAN_STATES,
  digitsOnly,
  formatBrazilPhone,
  normalizeSlugInput,
  validateSlug,
} from '../auth/document';
import type { Session } from '../auth/session';
import {
  formatCurrency,
  formatDate,
} from '../platform/overview/components/overviewFormat';
import { BarbershopPreviewCard } from './BarbershopPreviewCard';
import {
  cancelOwnerSubscription,
  getBarbershop,
  isAccessBlocked,
  isCancelledWithRemainingAccess,
  startBillingCheckout,
  updateBarbershop,
  type BarbershopProfile,
  type BillingMethod,
  type BillingStatusResponse,
} from './barbershopApi';
import styles from './BarbershopDashboardPage.module.css';

type BarbershopDashboardPageProps = {
  session: Session;
  billingStatus: BillingStatusResponse;
  refreshingBilling: boolean;
  onRefreshBilling: () => Promise<BillingStatusResponse | null>;
  onSessionExpired: () => void;
};

function formatDaysLabel(days: number): string {
  return days === 1 ? '1 dia' : `${days} dias`;
}

function statusBadgeMeta(status: BillingStatusResponse) {
  if (isAccessBlocked(status)) {
    return {
      tone: 'danger' as const,
      label:
        status.accessState === 'cancelled_expired'
          ? 'Assinatura encerrada'
          : 'Acesso bloqueado',
    };
  }
  if (status.accessState === 'grace_period') {
    return {
      tone: 'warning' as const,
      label: 'Em carência',
    };
  }
  if (isCancelledWithRemainingAccess(status)) {
    return {
      tone: 'warning' as const,
      label: 'Cancelamento agendado',
    };
  }
  return {
    tone: 'success' as const,
    label: 'Assinatura ativa',
  };
}

function remainingGraceCopy(overdueDays: number, graceDaysRemaining: number) {
  const daysLeft = Math.max(0, graceDaysRemaining);
  const overdueLabel = formatDaysLabel(overdueDays);
  if (daysLeft === 0) {
    return `Fatura com ${overdueLabel} de atraso. Hoje é o último dia de carência antes do bloqueio automático`;
  }
  if (daysLeft === 1) {
    return `Fatura com ${overdueLabel} de atraso. Resta 1 dia de carência antes do bloqueio automático`;
  }
  return `Fatura com ${overdueLabel} de atraso. Restam ${daysLeft} dias de carência antes do bloqueio automático`;
}

export function BarbershopDashboardPage({
  session,
  billingStatus,
  refreshingBilling,
  onRefreshBilling,
  onSessionExpired,
}: BarbershopDashboardPageProps) {
  const [profile, setProfile] = useState<BarbershopProfile | null>(null);
  const [loadingProfile, setLoadingProfile] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [profileRevision, setProfileRevision] = useState(0);

  const [name, setName] = useState('');
  const [city, setCity] = useState('');
  const [stateCode, setStateCode] = useState('SP');
  const [phone, setPhone] = useState('');
  const [slug, setSlug] = useState('');

  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState<string | null>(null);

  const [billingMethod, setBillingMethod] = useState<BillingMethod>('PIX');
  const [billingActionUrl, setBillingActionUrl] = useState<string | null>(null);
  const [billingBusy, setBillingBusy] = useState(false);
  const [billingFeedback, setBillingFeedback] = useState<string | null>(null);
  const [billingError, setBillingError] = useState<string | null>(null);

  const [cancelDialogOpen, setCancelDialogOpen] = useState(false);
  const cancelButtonRef = useRef<HTMLButtonElement>(null);

  const formErrorId = useId();
  const slugHintId = useId();

  useEffect(() => {
    const controller = new AbortController();
    setLoadingProfile(true);
    setLoadError(null);

    getBarbershop(controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return;
        setProfile(data);
        setName(data.name);
        setCity(data.city);
        setStateCode(data.state);
        setPhone(formatBrazilPhone(data.phone));
        setSlug(data.slug);
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof HttpError && error.status === 401) {
          onSessionExpired();
          return;
        }
        setLoadError(
          error instanceof Error
            ? error.message
            : 'Não foi possível carregar os dados da barbearia.',
        );
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoadingProfile(false);
      });

    return () => controller.abort();
  }, [profileRevision, onSessionExpired]);

  const blocked = isAccessBlocked(billingStatus);
  const isSuspended = profile?.status === 'suspended';
  const editBlocked = blocked || isSuspended;
  const inGracePeriod = billingStatus.accessState === 'grace_period';
  const cancelledActive = isCancelledWithRemainingAccess(billingStatus);
  const badge = isSuspended
    ? { tone: 'danger' as const, label: 'Barbearia suspensa' }
    : statusBadgeMeta(billingStatus);
  const activePaymentUrl =
    billingActionUrl ??
    billingStatus.checkoutUrl ??
    billingStatus.subscription?.checkoutUrl ??
    null;

  const isDirty =
    profile !== null &&
    (name.trim() !== profile.name ||
      city.trim() !== profile.city ||
      stateCode !== profile.state ||
      digitsOnly(phone) !== digitsOnly(profile.phone) ||
      slug.trim() !== profile.slug);

  async function handleSaveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving || editBlocked) return;

    const cleanName = name.trim();
    const cleanCity = city.trim();
    const cleanSlug = slug.trim().replace(/-+$/g, '');
    const phoneDigits = digitsOnly(phone);

    setSaveSuccess(null);
    if (cleanName.length < 2) {
      setSaveError('Informe o nome da barbearia.');
      return;
    }
    if (cleanCity.length < 2) {
      setSaveError('Informe a cidade da barbearia.');
      return;
    }
    if (phoneDigits.length < 10 || phoneDigits.length > 11) {
      setSaveError('Informe um telefone ou WhatsApp com DDD válido.');
      return;
    }
    const slugError = validateSlug(cleanSlug);
    if (slugError) {
      setSaveError(slugError);
      return;
    }

    setSaving(true);
    setSaveError(null);

    try {
      const updated = await updateBarbershop(session, {
        name: cleanName,
        city: cleanCity,
        state: stateCode,
        phone: formatBrazilPhone(phoneDigits),
        slug: cleanSlug,
      });
      setProfile(updated);
      setName(updated.name);
      setCity(updated.city);
      setStateCode(updated.state);
      setPhone(formatBrazilPhone(updated.phone));
      setSlug(updated.slug);
      setSaveSuccess('Dados da barbearia atualizados.');
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      setSaveError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível salvar os dados da barbearia.',
      );
      await onRefreshBilling();
    } finally {
      setSaving(false);
    }
  }

  async function handleGeneratePayment() {
    if (billingBusy) return;
    setBillingBusy(true);
    setBillingError(null);
    setBillingFeedback(null);
    try {
      const response = await startBillingCheckout(session, billingMethod);
      setBillingActionUrl(response.checkoutUrl);
      setBillingFeedback(
        'Cobrança pronta no Asaas. Conclua o pagamento no link abaixo e atualize o status.',
      );
      await onRefreshBilling();
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      setBillingError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível gerar uma cobrança no Asaas.',
      );
    } finally {
      setBillingBusy(false);
    }
  }

  async function handleConfirmCancel() {
    if (billingBusy) return;
    setBillingBusy(true);
    setBillingError(null);
    setBillingFeedback(null);
    try {
      await cancelOwnerSubscription(session);
      setCancelDialogOpen(false);
      setBillingFeedback(
        'Renovação futura cancelada. Seu acesso continua até o fim do período pago.',
      );
      await onRefreshBilling();
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      setBillingError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível cancelar a assinatura agora.',
      );
      setCancelDialogOpen(false);
    } finally {
      setBillingBusy(false);
    }
  }

  if (loadingProfile) {
    return (
      <div className={styles.loadingWrap}>
        <LoadingBlock label="Carregando dados da barbearia" />
      </div>
    );
  }

  if (loadError || !profile) {
    return (
      <Feedback
        title="Não foi possível carregar a barbearia"
        description={loadError ?? 'Os dados da barbearia não estão disponíveis.'}
        onRetry={() => setProfileRevision((value) => value + 1)}
      />
    );
  }

  const graceTotalDays = Math.max(0, billingStatus.gracePeriodDays ?? 5);
  const safeGraceTotal = Math.max(1, graceTotalDays);
  const filledGraceSteps = Math.min(
    safeGraceTotal,
    Math.max(1, billingStatus.overdueDays),
  );
  const graceSteps = Array.from(
    { length: safeGraceTotal },
    (_, index) => index + 1,
  );
  const subscriptionPlanName =
    billingStatus.subscription?.planName ?? billingStatus.planName;
  const subscriptionAmountMinor =
    billingStatus.subscription?.amountMinor ?? billingStatus.planAmountMinor;
  const periodEndText = billingStatus.subscription?.currentPeriodEnd
    ? formatDate(billingStatus.subscription.currentPeriodEnd)
    : null;

  return (
    <div className={styles.page}>
      <header className={styles.pageHeader}>
        <div>
          <h1>{profile.name}</h1>
          <p className={styles.subtitle}>
            Painel da barbearia · endereço público{' '}
            <span className={styles.monoInline}>/b/{profile.slug}</span>
          </p>
        </div>
        <div className={styles.headerMeta}>
          <span className={styles.statusBadge}>
            <span
              className={`${styles.dot} ${styles[`dot_${badge.tone}`]}`}
              aria-hidden="true"
            />
            <span>{badge.label}</span>
          </span>
        </div>
      </header>

      {isSuspended ? (
        <section
          className={styles.suspendedBanner}
          role="alert"
          aria-labelledby="suspended-banner-title"
        >
          <div className={styles.suspendedBannerTitle}>
            <Icon name="alert" size={18} strokeWidth={1.6} />
            <strong id="suspended-banner-title">
              Barbearia suspensa administrativamente
            </strong>
          </div>
          <p className={styles.noticeCopy}>
            Esta barbearia foi suspensa pela plataforma. As alterações
            cadastrais estão bloqueadas até a reativação pelo suporte.
          </p>
        </section>
      ) : null}

      <section
        className={`${styles.billingPanel} ${
          blocked
            ? styles.billingPanelDanger
            : inGracePeriod
              ? styles.billingPanelWarning
              : ''
        }`}
        aria-label="Assinatura e estado de acesso"
      >
        <div className={styles.billingSummary}>
          <div className={styles.billingMetric}>
            <span className={styles.metricLabel}>Assinatura</span>
            <strong className={styles.metricValue}>
              {subscriptionPlanName}
            </strong>
          </div>
          <div className={styles.billingMetric}>
            <span className={styles.metricLabel}>Valor mensal</span>
            <strong className={`${styles.metricValue} ${styles.tabular}`}>
              {formatCurrency(subscriptionAmountMinor)}
            </strong>
          </div>
          <div className={styles.billingMetric}>
            <span className={styles.metricLabel}>
              {cancelledActive || billingStatus.accessState === 'cancelled_expired'
                ? 'Acesso até'
                : 'Fim do ciclo atual'}
            </span>
            <strong className={`${styles.metricValue} ${styles.tabular}`}>
              {periodEndText ?? 'Em apuração'}
            </strong>
          </div>

          <div className={styles.billingControls}>
            <button
              className={styles.secondaryButton}
              disabled={refreshingBilling}
              onClick={() => void onRefreshBilling()}
              type="button"
            >
              <Icon name="refresh" size={16} strokeWidth={1.5} />
              <span>
                {refreshingBilling ? 'Atualizando…' : 'Atualizar status'}
              </span>
            </button>
            {!blocked && !cancelledActive && billingStatus.subscription ? (
              <button
                className={styles.dangerOutlineButton}
                disabled={billingBusy}
                onClick={() => setCancelDialogOpen(true)}
                ref={cancelButtonRef}
                type="button"
              >
                Cancelar assinatura
              </button>
            ) : null}
          </div>
        </div>

        {inGracePeriod ? (
          <div className={styles.graceBox} role="status">
            <div className={styles.graceHeader}>
              <div className={styles.graceTitle}>
                <Icon name="alert" size={16} strokeWidth={1.5} />
                <span>Carência por atraso de pagamento</span>
              </div>
              <span className={styles.graceCount}>
                Dia {filledGraceSteps} de {safeGraceTotal}
              </span>
            </div>

            <div
              className={`${styles.graceRuler} ${
                safeGraceTotal > 15 ? styles.graceRulerCompact : ''
              }`}
              aria-hidden="true"
            >
              {graceSteps.map((day) => (
                <span
                  key={day}
                  className={`${styles.graceStep} ${
                    day <= filledGraceSteps ? styles.graceStepFilled : ''
                  }`}
                />
              ))}
            </div>

            <p className={styles.noticeCopy}>
              {remainingGraceCopy(
                billingStatus.overdueDays,
                billingStatus.graceDaysRemaining,
              )}
              .{' '}
              {safeGraceTotal === 1
                ? 'A operação segue liberada durante o prazo de 1 dia corrido.'
                : `A operação segue liberada durante os ${safeGraceTotal} dias corridos.`}
            </p>

            <div className={styles.inlinePaymentActions}>
              {activePaymentUrl ? (
                <a
                  className={styles.primaryLink}
                  href={activePaymentUrl}
                  rel="noopener noreferrer"
                  target="_blank"
                >
                  <span>Pagar fatura em aberto no Asaas</span>
                  <Icon name="externalLink" size={16} strokeWidth={1.5} />
                </a>
              ) : (
                <span className={styles.noticeCopy}>
                  Regularize a fatura vencida diretamente no Asaas e atualize o
                  status acima para encerrar a carência.
                </span>
              )}
              <button
                className={styles.secondaryButton}
                disabled={refreshingBilling}
                onClick={() => void onRefreshBilling()}
                type="button"
              >
                <Icon name="refresh" size={16} strokeWidth={1.5} />
                <span>
                  {refreshingBilling ? 'Atualizando…' : 'Atualizar status'}
                </span>
              </button>
            </div>
          </div>
        ) : null}

        {blocked ? (
          <div className={styles.blockedBox} role="alert">
            <div className={styles.graceTitle}>
              <Icon name="alert" size={16} strokeWidth={1.5} />
              <span>
                {billingStatus.accessState === 'cancelled_expired'
                  ? 'Assinatura encerrada'
                  : graceTotalDays === 0
                    ? 'Painel bloqueado por fatura em atraso'
                    : `Painel bloqueado por atraso superior a ${formatDaysLabel(graceTotalDays)}`}
              </span>
            </div>
            <p className={styles.noticeCopy}>
              {billingStatus.accessState === 'cancelled_expired'
                ? 'O período pago da assinatura cancelada chegou ao fim. Gere uma nova cobrança no Asaas para reativar a barbearia.'
                : graceTotalDays === 0
                  ? 'A assinatura não possui período de carência após o vencimento. As alterações cadastrais e novos agendamentos permanecem bloqueados até a confirmação do pagamento da fatura em aberto.'
                  : `O prazo de carência de ${
                      graceTotalDays === 1
                        ? '1 dia corrido'
                        : `${graceTotalDays} dias corridos`
                    } expirou. As alterações cadastrais e novos agendamentos permanecem bloqueados até a confirmação do pagamento da fatura em aberto.`}
            </p>

            {billingStatus.accessState === 'cancelled_expired' ? (
              <div className={styles.reactivateBar}>
                <div
                  className={styles.methodToggle}
                  role="radiogroup"
                  aria-label="Forma de pagamento para reativação"
                >
                  <button
                    aria-checked={billingMethod === 'PIX'}
                    className={`${styles.toggleItem} ${
                      billingMethod === 'PIX' ? styles.toggleItemSelected : ''
                    }`}
                    onClick={() => setBillingMethod('PIX')}
                    role="radio"
                    type="button"
                  >
                    Pix
                  </button>
                  <button
                    aria-checked={billingMethod === 'CREDIT_CARD'}
                    className={`${styles.toggleItem} ${
                      billingMethod === 'CREDIT_CARD'
                        ? styles.toggleItemSelected
                        : ''
                    }`}
                    onClick={() => setBillingMethod('CREDIT_CARD')}
                    role="radio"
                    type="button"
                  >
                    Cartão de crédito
                  </button>
                </div>

                <button
                  className={styles.primaryButtonInline}
                  disabled={billingBusy}
                  onClick={() => void handleGeneratePayment()}
                  type="button"
                >
                  <span>
                    {billingBusy
                      ? 'Preparando cobrança…'
                      : 'Reativar assinatura no Asaas'}
                  </span>
                  <Icon name="arrowRight" size={16} strokeWidth={1.5} />
                </button>

                {activePaymentUrl ? (
                  <a
                    className={styles.secondaryLink}
                    href={activePaymentUrl}
                    rel="noopener noreferrer"
                    target="_blank"
                  >
                    <span>Abrir cobrança no Asaas</span>
                    <Icon name="externalLink" size={16} strokeWidth={1.5} />
                  </a>
                ) : null}
              </div>
            ) : (
              <div className={styles.inlinePaymentActions}>
                {activePaymentUrl ? (
                  <a
                    className={styles.primaryLink}
                    href={activePaymentUrl}
                    rel="noopener noreferrer"
                    target="_blank"
                  >
                    <span>Pagar fatura em aberto no Asaas</span>
                    <Icon name="externalLink" size={16} strokeWidth={1.5} />
                  </a>
                ) : (
                  <span className={styles.noticeCopy}>
                    Regularize a fatura pendente diretamente no Asaas e clique em
                    atualizar status para liberar o acesso.
                  </span>
                )}
                <button
                  className={styles.secondaryButton}
                  disabled={refreshingBilling}
                  onClick={() => void onRefreshBilling()}
                  type="button"
                >
                  <Icon name="refresh" size={16} strokeWidth={1.5} />
                  <span>
                    {refreshingBilling ? 'Atualizando…' : 'Atualizar status'}
                  </span>
                </button>
              </div>
            )}
          </div>
        ) : null}

        {cancelledActive ? (
          <div className={styles.cancelledBox} role="status">
            <div className={styles.graceTitle}>
              <Icon name="calendar" size={16} strokeWidth={1.5} />
              <span>Cancelamento confirmado para o fim do ciclo</span>
            </div>
            <p className={styles.noticeCopy}>
              A renovação automática foi encerrada. Você mantém acesso completo
              {periodEndText ? ` até ${periodEndText}` : ' até o fim do ciclo pago'}.
              Para continuar depois dessa data, gere uma nova cobrança no Asaas.
            </p>
            <div className={styles.reactivateBar}>
              <div
                className={styles.methodToggle}
                role="radiogroup"
                aria-label="Forma de pagamento para reativação"
              >
                <button
                  aria-checked={billingMethod === 'PIX'}
                  className={`${styles.toggleItem} ${
                    billingMethod === 'PIX' ? styles.toggleItemSelected : ''
                  }`}
                  onClick={() => setBillingMethod('PIX')}
                  role="radio"
                  type="button"
                >
                  Pix
                </button>
                <button
                  aria-checked={billingMethod === 'CREDIT_CARD'}
                  className={`${styles.toggleItem} ${
                    billingMethod === 'CREDIT_CARD'
                      ? styles.toggleItemSelected
                      : ''
                  }`}
                  onClick={() => setBillingMethod('CREDIT_CARD')}
                  role="radio"
                  type="button"
                >
                  Cartão de crédito
                </button>
              </div>

              <button
                className={styles.secondaryButton}
                disabled={billingBusy}
                onClick={() => void handleGeneratePayment()}
                type="button"
              >
                <span>
                  {billingBusy ? 'Gerando cobrança…' : 'Reativar assinatura'}
                </span>
              </button>

              {activePaymentUrl ? (
                <a
                  className={styles.primaryLink}
                  href={activePaymentUrl}
                  rel="noopener noreferrer"
                  target="_blank"
                >
                  <span>Abrir pagamento no Asaas</span>
                  <Icon name="externalLink" size={16} strokeWidth={1.5} />
                </a>
              ) : null}
            </div>
          </div>
        ) : null}

        {billingFeedback ? (
          <p className={styles.billingInfo} role="status">
            {billingFeedback}
          </p>
        ) : null}

        {billingError ? (
          <p className={styles.error} role="alert">
            {billingError}
          </p>
        ) : null}
      </section>

      <div className={styles.workspaceGrid}>
        <section className={styles.profileCard} aria-labelledby="profile-heading">
          <div className={styles.sectionHeader}>
            <h2 id="profile-heading">Dados da barbearia</h2>
            <p>
              {isSuspended
                ? 'Alterações cadastrais bloqueadas enquanto a barbearia estiver suspensa'
                : blocked
                  ? 'Edição suspensa enquanto a assinatura estiver bloqueada'
                  : 'Mantenha as informações do estabelecimento atualizadas'}
            </p>
          </div>

          <form
            className={styles.form}
            noValidate
            onSubmit={handleSaveProfile}
            aria-describedby={saveError ? formErrorId : undefined}
          >
            <div className={styles.field}>
              <label htmlFor="edit-name">Nome da barbearia</label>
              <input
                id="edit-name"
                name="name"
                type="text"
                required
                value={name}
                onChange={(event) => setName(event.target.value)}
                disabled={saving || editBlocked}
              />
            </div>

            <div className={styles.rowTwo}>
              <div className={styles.field}>
                <label htmlFor="edit-city">Cidade</label>
                <input
                  id="edit-city"
                  name="city"
                  type="text"
                  required
                  value={city}
                  onChange={(event) => setCity(event.target.value)}
                  disabled={saving || editBlocked}
                />
              </div>

              <div className={styles.field}>
                <label htmlFor="edit-state">UF</label>
                <select
                  id="edit-state"
                  name="state"
                  value={stateCode}
                  onChange={(event) => setStateCode(event.target.value)}
                  disabled={saving || editBlocked}
                >
                  {BRAZILIAN_STATES.map((item) => (
                    <option key={item.code} value={item.code}>
                      {item.code} — {item.name}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className={styles.field}>
              <label htmlFor="edit-phone">Telefone ou WhatsApp</label>
              <input
                id="edit-phone"
                name="phone"
                type="tel"
                inputMode="tel"
                required
                value={phone}
                onChange={(event) =>
                  setPhone(formatBrazilPhone(event.target.value))
                }
                disabled={saving || editBlocked}
              />
            </div>

            <div className={styles.field}>
              <label htmlFor="edit-slug">Endereço curto</label>
              <div
                className={`${styles.slugInputWrap} ${
                  editBlocked ? styles.slugInputDisabled : ''
                }`}
              >
                <span className={styles.slugPrefix} aria-hidden="true">
                  /b/
                </span>
                <input
                  id="edit-slug"
                  name="slug"
                  type="text"
                  autoCapitalize="none"
                  spellCheck={false}
                  required
                  aria-describedby={slugHintId}
                  value={slug}
                  onChange={(event) =>
                    setSlug(normalizeSlugInput(event.target.value))
                  }
                  disabled={saving || editBlocked}
                />
              </div>
              <p className={styles.fieldHint} id={slugHintId}>
                Apenas letras minúsculas, números e hífens
              </p>
            </div>

            {saveError ? (
              <p className={styles.error} id={formErrorId} role="alert">
                {saveError}
              </p>
            ) : null}

            {saveSuccess ? (
              <p className={styles.successNote} role="status">
                <Icon name="check" size={16} strokeWidth={1.5} />
                <span>{saveSuccess}</span>
              </p>
            ) : null}

            <div className={styles.formActions}>
              <button
                className={styles.submit}
                disabled={saving || editBlocked || !isDirty}
                type="submit"
              >
                <span>{saving ? 'Salvando…' : 'Salvar alterações'}</span>
              </button>
              {isDirty && !editBlocked ? (
                <button
                  className={styles.secondaryButton}
                  disabled={saving}
                  onClick={() => {
                    setName(profile.name);
                    setCity(profile.city);
                    setStateCode(profile.state);
                    setPhone(formatBrazilPhone(profile.phone));
                    setSlug(profile.slug);
                    setSaveError(null);
                    setSaveSuccess(null);
                  }}
                  type="button"
                >
                  Descartar
                </button>
              ) : null}
            </div>
          </form>
        </section>

        <div className={styles.previewColumn}>
          <BarbershopPreviewCard
            name={name}
            city={city}
            state={stateCode}
            phone={phone}
            slug={slug}
            caption="Cartão do endereço público"
          />
        </div>
      </div>

      {cancelDialogOpen ? (
        <CancelSubscriptionDialog
          periodEndText={periodEndText}
          busy={billingBusy}
          returnFocusRef={cancelButtonRef}
          onClose={() => setCancelDialogOpen(false)}
          onConfirm={() => void handleConfirmCancel()}
        />
      ) : null}
    </div>
  );
}

type CancelSubscriptionDialogProps = {
  periodEndText: string | null;
  busy: boolean;
  returnFocusRef: React.RefObject<HTMLButtonElement | null>;
  onClose: () => void;
  onConfirm: () => void;
};

function CancelSubscriptionDialog({
  periodEndText,
  busy,
  returnFocusRef,
  onClose,
  onConfirm,
}: CancelSubscriptionDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    return () => {
      dialog?.close();
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  return (
    <dialog
      aria-labelledby="cancel-subscription-title"
      className={styles.dialog}
      onCancel={(event) => {
        if (busy) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      ref={dialogRef}
    >
      <div className={styles.dialogHeader}>
        <h2 id="cancel-subscription-title">Cancelar assinatura mensal</h2>
        <button
          aria-label="Fechar janela"
          className={styles.dialogClose}
          disabled={busy}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.5} />
        </button>
      </div>
      <p className={styles.dialogBody}>
        A renovação futura no Asaas será encerrada. Sua barbearia mantém
        acesso normal
        {periodEndText
          ? ` até ${periodEndText}`
          : ' até o fim do período já pago'}
        . Quando quiser voltar, basta gerar uma nova cobrança neste painel.
      </p>
      <div className={styles.dialogActions}>
        <button
          className={styles.secondaryButton}
          disabled={busy}
          onClick={onClose}
          type="button"
        >
          Manter assinatura
        </button>
        <button
          className={styles.dangerButton}
          disabled={busy}
          onClick={onConfirm}
          type="button"
        >
          {busy ? 'Cancelando…' : 'Confirmar cancelamento'}
        </button>
      </div>
    </dialog>
  );
}
