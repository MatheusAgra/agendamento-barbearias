import {
  useEffect,
  useId,
  useRef,
  useState,
  type ChangeEvent,
  type CSSProperties,
  type FormEvent,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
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
import {
  ACCENT_PALETTE,
  resolveAccentColor,
  type AccentColorKey,
} from './accentPalette';
import { BarbershopPreviewCard } from './BarbershopPreviewCard';
import {
  cancelOwnerSubscription,
  isAccessBlocked,
  isCancelledWithRemainingAccess,
  startBillingCheckout,
  updateBarbershop,
  type BarbershopProfile,
  type BillingMethod,
  type BillingStatusResponse,
} from './barbershopApi';
import { cleanInstagramHandle, getInitials } from './catalogHelpers';
import {
  deleteBarbershopLogo,
  uploadBarbershopLogo,
  validateImageFile,
} from './schedulingApi';
import styles from './BarbershopDashboardPage.module.css';

type BarbershopDashboardPageProps = {
  session: Session;
  profile: BarbershopProfile;
  canManageBilling?: boolean;
  onProfileUpdated: (updated: BarbershopProfile) => void;
  onReloadProfile: () => void;
  billingStatus: BillingStatusResponse;
  refreshingBilling: boolean;
  onRefreshBilling: () => Promise<BillingStatusResponse | null>;
  onSessionExpired: () => void;
};

const DESCRIPTION_MAX_LENGTH = 500;
const SLOT_INTERVAL_OPTIONS = [15, 20, 30, 60] as const;

function buildProfileFormKey(profile: BarbershopProfile): string {
  return [
    profile.id,
    profile.name,
    profile.city,
    profile.state,
    profile.phone,
    profile.slug,
    profile.description ?? '',
    profile.addressLine ?? '',
    profile.neighborhood ?? '',
    profile.instagramHandle ?? '',
    profile.accentColor,
    profile.bookingSlotIntervalMinutes,
    profile.minBookingNoticeMinutes,
    profile.maxBookingAdvanceDays,
    profile.cancellationDeadlineHours,
    profile.reminderEnabled,
    profile.reminderHoursBefore,
  ].join('\u0000');
}

function parseBoundedInteger(
  raw: string,
  min: number,
  max: number,
): number | null {
  const trimmed = raw.trim();
  if (!/^\d+$/.test(trimmed)) return null;
  const parsed = Number(trimmed);
  if (!Number.isSafeInteger(parsed) || parsed < min || parsed > max) {
    return null;
  }
  return parsed;
}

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
  profile,
  canManageBilling = true,
  onProfileUpdated,
  onReloadProfile,
  billingStatus,
  refreshingBilling,
  onRefreshBilling,
  onSessionExpired,
}: BarbershopDashboardPageProps) {
  const [name, setName] = useState(profile.name);
  const [city, setCity] = useState(profile.city);
  const [stateCode, setStateCode] = useState(profile.state);
  const [phone, setPhone] = useState(() => formatBrazilPhone(profile.phone));
  const [slug, setSlug] = useState(profile.slug);
  const [description, setDescription] = useState(profile.description ?? '');
  const [addressLine, setAddressLine] = useState(profile.addressLine ?? '');
  const [neighborhood, setNeighborhood] = useState(profile.neighborhood ?? '');
  const [instagramHandle, setInstagramHandle] = useState(() =>
    cleanInstagramHandle(profile.instagramHandle),
  );
  const [accentColor, setAccentColor] = useState<AccentColorKey>(
    () => resolveAccentColor(profile.accentColor).key,
  );
  const [slotIntervalMinutes, setSlotIntervalMinutes] = useState<number>(
    profile.bookingSlotIntervalMinutes ?? 15,
  );
  const [minNoticeInput, setMinNoticeInput] = useState(
    String(profile.minBookingNoticeMinutes ?? 30),
  );
  const [maxAdvanceDaysInput, setMaxAdvanceDaysInput] = useState(
    String(profile.maxBookingAdvanceDays ?? 30),
  );
  const [cancellationHoursInput, setCancellationHoursInput] = useState(
    String(profile.cancellationDeadlineHours ?? 2),
  );
  const [reminderEnabled, setReminderEnabled] = useState(
    profile.reminderEnabled ?? true,
  );
  const [reminderHoursInput, setReminderHoursInput] = useState(
    String(profile.reminderHoursBefore ?? 2),
  );

  const [logoBusy, setLogoBusy] = useState(false);
  const [logoError, setLogoError] = useState<string | null>(null);
  const [logoSuccess, setLogoSuccess] = useState<string | null>(null);
  const [failedLogoUrl, setFailedLogoUrl] = useState<string | null>(null);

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
  const logoInputRef = useRef<HTMLInputElement>(null);

  const formErrorId = useId();
  const slugHintId = useId();
  const descriptionHintId = useId();
  const instagramHintId = useId();
  const noticeHintId = useId();
  const advanceHintId = useId();
  const cancelHintId = useId();

  // Sincroniza o formulário quando o cadastro ou regras mudam no servidor,
  // sem apagar edições em andamento ao enviar ou remover apenas o logotipo.
  const lastSyncedProfileKeyRef = useRef(buildProfileFormKey(profile));

  useEffect(() => {
    const nextKey = buildProfileFormKey(profile);
    if (lastSyncedProfileKeyRef.current === nextKey) return;
    lastSyncedProfileKeyRef.current = nextKey;

    setName(profile.name);
    setCity(profile.city);
    setStateCode(profile.state);
    setPhone(formatBrazilPhone(profile.phone));
    setSlug(profile.slug);
    setDescription(profile.description ?? '');
    setAddressLine(profile.addressLine ?? '');
    setNeighborhood(profile.neighborhood ?? '');
    setInstagramHandle(cleanInstagramHandle(profile.instagramHandle));
    setAccentColor(resolveAccentColor(profile.accentColor).key);
    setSlotIntervalMinutes(profile.bookingSlotIntervalMinutes ?? 15);
    setMinNoticeInput(String(profile.minBookingNoticeMinutes ?? 30));
    setMaxAdvanceDaysInput(String(profile.maxBookingAdvanceDays ?? 30));
    setCancellationHoursInput(String(profile.cancellationDeadlineHours ?? 2));
    setReminderEnabled(profile.reminderEnabled ?? true);
    setReminderHoursInput(String(profile.reminderHoursBefore ?? 2));
  }, [profile]);

  const blocked = isAccessBlocked(billingStatus);
  const isSuspended = profile.status === 'suspended';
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
    name.trim() !== profile.name ||
    city.trim() !== profile.city ||
    stateCode !== profile.state ||
    digitsOnly(phone) !== digitsOnly(profile.phone) ||
    slug.trim() !== profile.slug ||
    description.trim() !== (profile.description ?? '') ||
    addressLine.trim() !== (profile.addressLine ?? '') ||
    neighborhood.trim() !== (profile.neighborhood ?? '') ||
    cleanInstagramHandle(instagramHandle) !==
      cleanInstagramHandle(profile.instagramHandle) ||
    accentColor !== resolveAccentColor(profile.accentColor).key ||
    slotIntervalMinutes !== (profile.bookingSlotIntervalMinutes ?? 15) ||
    minNoticeInput.trim() !== String(profile.minBookingNoticeMinutes ?? 30) ||
    maxAdvanceDaysInput.trim() !== String(profile.maxBookingAdvanceDays ?? 30) ||
    cancellationHoursInput.trim() !==
      String(profile.cancellationDeadlineHours ?? 2) ||
    reminderEnabled !== (profile.reminderEnabled ?? true) ||
    reminderHoursInput.trim() !== String(profile.reminderHoursBefore ?? 2);

  function resetFormFields() {
    setName(profile.name);
    setCity(profile.city);
    setStateCode(profile.state);
    setPhone(formatBrazilPhone(profile.phone));
    setSlug(profile.slug);
    setDescription(profile.description ?? '');
    setAddressLine(profile.addressLine ?? '');
    setNeighborhood(profile.neighborhood ?? '');
    setInstagramHandle(cleanInstagramHandle(profile.instagramHandle));
    setAccentColor(resolveAccentColor(profile.accentColor).key);
    setSlotIntervalMinutes(profile.bookingSlotIntervalMinutes ?? 15);
    setMinNoticeInput(String(profile.minBookingNoticeMinutes ?? 30));
    setMaxAdvanceDaysInput(String(profile.maxBookingAdvanceDays ?? 30));
    setCancellationHoursInput(String(profile.cancellationDeadlineHours ?? 2));
    setReminderEnabled(profile.reminderEnabled ?? true);
    setReminderHoursInput(String(profile.reminderHoursBefore ?? 2));
    setSaveError(null);
    setSaveSuccess(null);
  }

  async function handleLogoFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file || logoBusy || editBlocked) return;

    const validationError = validateImageFile(file);
    if (validationError) {
      setLogoError(validationError);
      setLogoSuccess(null);
      return;
    }

    setLogoBusy(true);
    setLogoError(null);
    setLogoSuccess(null);

    try {
      const uploaded = await uploadBarbershopLogo(session, file);
      setFailedLogoUrl(null);
      onProfileUpdated({ ...profile, logoUrl: uploaded.url });
      setLogoSuccess('Logotipo atualizado na vitrine pública.');
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        onReloadProfile();
        await onRefreshBilling();
      }
      setLogoError(errorMessage(cause));
    } finally {
      setLogoBusy(false);
    }
  }

  async function handleRemoveLogo() {
    if (logoBusy || editBlocked || !profile.logoUrl) return;
    setLogoBusy(true);
    setLogoError(null);
    setLogoSuccess(null);

    try {
      await deleteBarbershopLogo(session);
      setFailedLogoUrl(null);
      onProfileUpdated({ ...profile, logoUrl: null });
      setLogoSuccess('Logotipo removido da página pública.');
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        onReloadProfile();
        await onRefreshBilling();
      }
      setLogoError(errorMessage(cause));
    } finally {
      setLogoBusy(false);
    }
  }

  async function handleSaveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving || editBlocked) return;

    const cleanName = name.trim();
    const cleanCity = city.trim();
    const cleanSlug = slug.trim().replace(/-+$/g, '');
    const phoneDigits = digitsOnly(phone);
    const cleanDescription = description.trim();
    const cleanAddressLine = addressLine.trim();
    const cleanNeighborhood = neighborhood.trim();
    const cleanInstagram = cleanInstagramHandle(instagramHandle);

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
    if (cleanDescription.length > DESCRIPTION_MAX_LENGTH) {
      setSaveError(
        `A descrição deve ter no máximo ${DESCRIPTION_MAX_LENGTH} caracteres.`,
      );
      return;
    }
    if (cleanAddressLine.length > 200) {
      setSaveError('O endereço deve ter no máximo 200 caracteres.');
      return;
    }
    if (cleanNeighborhood.length > 100) {
      setSaveError('O bairro deve ter no máximo 100 caracteres.');
      return;
    }
    if (cleanInstagram && !/^[a-zA-Z0-9._]{1,30}$/.test(cleanInstagram)) {
      setSaveError(
        'Informe um usuário do Instagram válido (até 30 caracteres: letras, números, ponto e sublinhado).',
      );
      return;
    }

    if (
      !SLOT_INTERVAL_OPTIONS.includes(
        slotIntervalMinutes as (typeof SLOT_INTERVAL_OPTIONS)[number],
      )
    ) {
      setSaveError(
        'Escolha um intervalo de horários válido (15, 20, 30 ou 60 minutos).',
      );
      return;
    }
    const parsedMinNotice = parseBoundedInteger(minNoticeInput, 0, 1440);
    if (parsedMinNotice === null) {
      setSaveError(
        'A antecedência mínima online deve ficar entre 0 e 1.440 minutos.',
      );
      return;
    }
    const parsedMaxAdvanceDays = parseBoundedInteger(
      maxAdvanceDaysInput,
      1,
      90,
    );
    if (parsedMaxAdvanceDays === null) {
      setSaveError('A janela máxima futura deve ficar entre 1 e 90 dias.');
      return;
    }
    const parsedCancelHours = parseBoundedInteger(
      cancellationHoursInput,
      0,
      72,
    );
    if (parsedCancelHours === null) {
      setSaveError(
        'O prazo limite para cancelamento deve ficar entre 0 e 72 horas.',
      );
      return;
    }
    const parsedReminderHours = parseBoundedInteger(reminderHoursInput, 1, 24);
    if (parsedReminderHours === null) {
      setSaveError(
        'A antecedência do lembrete automático deve ficar entre 1 e 24 horas.',
      );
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
        description: cleanDescription || null,
        addressLine: cleanAddressLine || null,
        neighborhood: cleanNeighborhood || null,
        instagramHandle: cleanInstagram || null,
        accentColor,
        bookingSlotIntervalMinutes: slotIntervalMinutes,
        minBookingNoticeMinutes: parsedMinNotice,
        maxBookingAdvanceDays: parsedMaxAdvanceDays,
        cancellationDeadlineHours: parsedCancelHours,
        reminderEnabled,
        reminderHoursBefore: parsedReminderHours,
      });
      onProfileUpdated(updated);
      setSaveSuccess('Dados da barbearia e regras de agenda atualizados.');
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
      onReloadProfile();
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
            Visão e vitrine · endereço público{' '}
            <span className={styles.monoInline}>/b/{profile.slug}</span>
          </p>
        </div>
        <div className={styles.headerMeta}>
          <span className={styles.statusBadge}>
            <span
              className={`${styles.dot} ${
                badge.tone === 'success'
                  ? styles.dotSuccess
                  : badge.tone === 'warning'
                    ? styles.dotWarning
                    : styles.dotDanger
              }`}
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
              onClick={() => {
                onReloadProfile();
                void onRefreshBilling();
              }}
              type="button"
            >
              <Icon name="refresh" size={16} strokeWidth={1.5} />
              <span>
                {refreshingBilling ? 'Atualizando…' : 'Atualizar status'}
              </span>
            </button>
            {canManageBilling &&
            !blocked &&
            !cancelledActive &&
            billingStatus.subscription ? (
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
              {!canManageBilling ? (
                <span className={styles.noticeCopy}>
                  A regularização da assinatura é realizada apenas pela conta do
                  proprietário da barbearia.
                </span>
              ) : activePaymentUrl ? (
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

            {!canManageBilling ? (
              <div className={styles.inlinePaymentActions}>
                <span className={styles.noticeCopy}>
                  Solicite ao proprietário da barbearia a regularização ou
                  reativação da assinatura.
                </span>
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
            ) : billingStatus.accessState === 'cancelled_expired' ? (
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
              {canManageBilling
                ? ' Para continuar depois dessa data, gere uma nova cobrança no Asaas.'
                : ' A reativação da assinatura pode ser feita pela conta do proprietário.'}
            </p>
            {canManageBilling ? (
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
            ) : null}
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
            <h2 id="profile-heading">Dados e página pública</h2>
            <p>
              {isSuspended
                ? 'Alterações cadastrais bloqueadas enquanto a barbearia estiver suspensa'
                : blocked
                  ? 'Edição suspensa enquanto a assinatura estiver bloqueada'
                  : 'Atualize os dados da barbearia e personalize como sua vitrine aparece em /b/' +
                    profile.slug}
            </p>
          </div>

          <form
            className={styles.form}
            noValidate
            onSubmit={handleSaveProfile}
            aria-describedby={saveError ? formErrorId : undefined}
          >
            <fieldset className={styles.fieldGroup}>
              <legend className={styles.groupLegend}>
                Identidade e contato
              </legend>

              <div className={styles.mediaRow}>
                <div className={styles.mediaThumbWrap}>
                  {profile.logoUrl && failedLogoUrl !== profile.logoUrl ? (
                    <img
                      alt={`Logotipo atual de ${name || profile.name}`}
                      className={styles.mediaThumbImage}
                      onError={() => setFailedLogoUrl(profile.logoUrl ?? null)}
                      src={profile.logoUrl}
                    />
                  ) : (
                    <span className={styles.mediaThumbFallback} aria-hidden="true">
                      {getInitials(name || profile.name)}
                    </span>
                  )}
                </div>

                <div className={styles.mediaControls}>
                  <span className={styles.groupFieldLabel}>
                    Logotipo da barbearia
                  </span>
                  <div className={styles.mediaButtons}>
                    <input
                      ref={logoInputRef}
                      accept="image/jpeg,image/png,image/webp"
                      aria-label="Selecionar logotipo da barbearia"
                      className={styles.hiddenFileInput}
                      disabled={saving || editBlocked || logoBusy}
                      onChange={(event) => void handleLogoFileChange(event)}
                      type="file"
                    />
                    <button
                      className={styles.secondaryButton}
                      disabled={saving || editBlocked || logoBusy}
                      onClick={() => logoInputRef.current?.click()}
                      type="button"
                    >
                      <Icon name="upload" size={15} strokeWidth={1.6} />
                      <span>
                        {logoBusy
                          ? 'Enviando…'
                          : profile.logoUrl
                            ? 'Trocar logotipo'
                            : 'Enviar logotipo'}
                      </span>
                    </button>
                    {profile.logoUrl ? (
                      <button
                        className={styles.dangerOutlineButton}
                        disabled={saving || editBlocked || logoBusy}
                        onClick={() => void handleRemoveLogo()}
                        type="button"
                      >
                        <Icon name="trash" size={15} strokeWidth={1.6} />
                        <span>Remover</span>
                      </button>
                    ) : null}
                  </div>
                  <p className={styles.fieldHint}>
                    JPG, PNG ou WEBP de até 2 MB. Exibido na vitrine pública.
                  </p>
                  {logoError ? (
                    <p className={styles.mediaError} role="alert">
                      {logoError}
                    </p>
                  ) : null}
                  {logoSuccess ? (
                    <p className={styles.mediaSuccess} role="status">
                      {logoSuccess}
                    </p>
                  ) : null}
                </div>
              </div>

              <div className={styles.field}>
                <label htmlFor="edit-name">Nome da barbearia</label>
                <input
                  id="edit-name"
                  name="name"
                  type="text"
                  maxLength={160}
                  required
                  value={name}
                  onChange={(event) => {
                    setName(event.target.value);
                    setSaveSuccess(null);
                  }}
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
                    maxLength={100}
                    required
                    value={city}
                    onChange={(event) => {
                      setCity(event.target.value);
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                </div>

                <div className={styles.field}>
                  <label htmlFor="edit-state">UF</label>
                  <select
                    id="edit-state"
                    name="state"
                    value={stateCode}
                    onChange={(event) => {
                      setStateCode(event.target.value);
                      setSaveSuccess(null);
                    }}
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
                  onChange={(event) => {
                    setPhone(formatBrazilPhone(event.target.value));
                    setSaveSuccess(null);
                  }}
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
                    onChange={(event) => {
                      setSlug(normalizeSlugInput(event.target.value));
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                </div>
                <p className={styles.fieldHint} id={slugHintId}>
                  Apenas letras minúsculas, números e hífens
                </p>
              </div>
            </fieldset>

            <hr className={styles.groupDivider} />

            <fieldset className={styles.fieldGroup}>
              <legend className={styles.groupLegend}>
                Página pública e localização
              </legend>

              <div className={styles.field}>
                <div className={styles.fieldLabelRow}>
                  <label htmlFor="edit-description">Descrição curta</label>
                  <span className={styles.charCounter}>
                    {description.length}/{DESCRIPTION_MAX_LENGTH}
                  </span>
                </div>
                <textarea
                  id="edit-description"
                  name="description"
                  rows={3}
                  maxLength={DESCRIPTION_MAX_LENGTH}
                  aria-describedby={descriptionHintId}
                  placeholder="Ex.: Barbearia clássica no centro com atendimento com hora marcada, corte, barba e acabamento."
                  value={description}
                  onChange={(event) => {
                    setDescription(event.target.value);
                    setSaveSuccess(null);
                  }}
                  disabled={saving || editBlocked}
                />
                <p className={styles.fieldHint} id={descriptionHintId}>
                  Opcional. Aparece no topo da sua página pública.
                </p>
              </div>

              <div className={styles.rowAddress}>
                <div className={styles.field}>
                  <label htmlFor="edit-address-line">
                    Endereço (rua e número)
                  </label>
                  <input
                    id="edit-address-line"
                    name="addressLine"
                    type="text"
                    maxLength={200}
                    placeholder="Rua das Flores, 128"
                    value={addressLine}
                    onChange={(event) => {
                      setAddressLine(event.target.value);
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                </div>

                <div className={styles.field}>
                  <label htmlFor="edit-neighborhood">Bairro</label>
                  <input
                    id="edit-neighborhood"
                    name="neighborhood"
                    type="text"
                    maxLength={100}
                    placeholder="Centro"
                    value={neighborhood}
                    onChange={(event) => {
                      setNeighborhood(event.target.value);
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                </div>
              </div>

              <div className={styles.field}>
                <label htmlFor="edit-instagram">Instagram (opcional)</label>
                <div
                  className={`${styles.slugInputWrap} ${
                    editBlocked ? styles.slugInputDisabled : ''
                  }`}
                >
                  <span className={styles.slugPrefix} aria-hidden="true">
                    @
                  </span>
                  <input
                    id="edit-instagram"
                    name="instagramHandle"
                    type="text"
                    autoCapitalize="none"
                    spellCheck={false}
                    maxLength={120}
                    aria-describedby={instagramHintId}
                    placeholder="suabarbearia"
                    value={instagramHandle}
                    onChange={(event) => {
                      setInstagramHandle(
                        cleanInstagramHandle(event.target.value),
                      );
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                </div>
                <p className={styles.fieldHint} id={instagramHintId}>
                  Informe apenas o usuário sem o endereço completo.
                </p>
              </div>

              <div className={styles.field}>
                <span className={styles.groupFieldLabel} id="accent-color-label">
                  Cor de destaque da página pública
                </span>
                <div
                  aria-labelledby="accent-color-label"
                  className={styles.paletteGrid}
                  role="radiogroup"
                >
                  {ACCENT_PALETTE.map((option) => {
                    const selected = accentColor === option.key;
                    const swatchStyle = {
                      '--swatch-color': option.hex,
                    } as CSSProperties;

                    return (
                      <button
                        key={option.key}
                        aria-checked={selected}
                        className={`${styles.paletteOption} ${
                          selected ? styles.paletteOptionSelected : ''
                        }`}
                        disabled={saving || editBlocked}
                        onClick={() => {
                          setAccentColor(option.key);
                          setSaveSuccess(null);
                        }}
                        role="radio"
                        style={swatchStyle}
                        type="button"
                      >
                        <span
                          className={styles.paletteSwatch}
                          aria-hidden="true"
                        />
                        <span className={styles.paletteLabel}>
                          {option.label}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </fieldset>

            <hr className={styles.groupDivider} />

            <fieldset className={styles.fieldGroup}>
              <legend className={styles.groupLegend}>
                Regras de agendamento e lembretes
              </legend>

              <div className={styles.rowTwo}>
                <div className={styles.field}>
                  <label htmlFor="edit-slot-interval">
                    Intervalo entre horários
                  </label>
                  <select
                    id="edit-slot-interval"
                    name="bookingSlotIntervalMinutes"
                    value={slotIntervalMinutes}
                    onChange={(event) => {
                      setSlotIntervalMinutes(Number(event.target.value));
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  >
                    {SLOT_INTERVAL_OPTIONS.map((minutes) => (
                      <option key={minutes} value={minutes}>
                        A cada {minutes} minutos
                      </option>
                    ))}
                  </select>
                </div>

                <div className={styles.field}>
                  <label htmlFor="edit-min-notice">
                    Antecedência mínima online (min)
                  </label>
                  <input
                    id="edit-min-notice"
                    name="minBookingNoticeMinutes"
                    type="text"
                    inputMode="numeric"
                    aria-describedby={noticeHintId}
                    value={minNoticeInput}
                    onChange={(event) => {
                      setMinNoticeInput(event.target.value.replace(/\D/g, ''));
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                  <p className={styles.fieldHint} id={noticeHintId}>
                    De 0 a 1.440 min (ex.: 30)
                  </p>
                </div>
              </div>

              <div className={styles.rowTwo}>
                <div className={styles.field}>
                  <label htmlFor="edit-max-advance">
                    Janela máxima futura (dias)
                  </label>
                  <input
                    id="edit-max-advance"
                    name="maxBookingAdvanceDays"
                    type="text"
                    inputMode="numeric"
                    aria-describedby={advanceHintId}
                    value={maxAdvanceDaysInput}
                    onChange={(event) => {
                      setMaxAdvanceDaysInput(
                        event.target.value.replace(/\D/g, ''),
                      );
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                  <p className={styles.fieldHint} id={advanceHintId}>
                    De 1 a 90 dias à frente
                  </p>
                </div>

                <div className={styles.field}>
                  <label htmlFor="edit-cancel-deadline">
                    Prazo limite para cliente cancelar (horas)
                  </label>
                  <input
                    id="edit-cancel-deadline"
                    name="cancellationDeadlineHours"
                    type="text"
                    inputMode="numeric"
                    aria-describedby={cancelHintId}
                    value={cancellationHoursInput}
                    onChange={(event) => {
                      setCancellationHoursInput(
                        event.target.value.replace(/\D/g, ''),
                      );
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked}
                  />
                  <p className={styles.fieldHint} id={cancelHintId}>
                    De 0 a 72 horas antes do horário
                  </p>
                </div>
              </div>

              <div className={styles.reminderBox}>
                <label className={styles.checkboxRow} htmlFor="edit-reminder-on">
                  <input
                    id="edit-reminder-on"
                    type="checkbox"
                    checked={reminderEnabled}
                    disabled={saving || editBlocked}
                    onChange={(event) => {
                      setReminderEnabled(event.target.checked);
                      setSaveSuccess(null);
                    }}
                  />
                  <span>Enviar lembretes automáticos antes do atendimento</span>
                </label>

                <div className={styles.reminderHoursField}>
                  <label htmlFor="edit-reminder-hours">
                    Antecedência do lembrete (horas)
                  </label>
                  <input
                    id="edit-reminder-hours"
                    name="reminderHoursBefore"
                    type="text"
                    inputMode="numeric"
                    value={reminderHoursInput}
                    onChange={(event) => {
                      setReminderHoursInput(
                        event.target.value.replace(/\D/g, ''),
                      );
                      setSaveSuccess(null);
                    }}
                    disabled={saving || editBlocked || !reminderEnabled}
                  />
                  <p className={styles.fieldHint}>De 1 a 24 horas antes.</p>
                </div>
              </div>
            </fieldset>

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
                  onClick={resetFormFields}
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
            description={description}
            addressLine={addressLine}
            neighborhood={neighborhood}
            instagramHandle={instagramHandle}
            accentColor={accentColor}
            logoUrl={profile.logoUrl}
            savedSlug={profile.slug}
            showPublicActions
            caption="Prévia da página pública"
          />
        </div>
      </div>

      {canManageBilling && cancelDialogOpen ? (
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
