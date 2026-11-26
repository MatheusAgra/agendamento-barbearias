import { useEffect, useId, useState, type FormEvent } from 'react';
import { errorMessage, HttpError } from '../../../shared/api/http';
import { Feedback, LoadingBlock } from '../../../shared/components/Feedback';
import { Icon } from '../../../shared/components/Icon';
import type { Session } from '../../auth/session';
import {
  getPlatformSettings,
  updatePlatformSettings,
  type PlatformSettings,
} from './platformSettingsApi';
import styles from './PlatformSettingsPage.module.css';

type PlatformSettingsPageProps = {
  session: Session;
  canEdit: boolean;
  onSessionExpired: () => void;
};

type FieldErrors = {
  planName?: string;
  planAmount?: string;
  gracePeriodDays?: string;
};

function formatAmountForInput(amountMinor: number): string {
  return new Intl.NumberFormat('pt-BR', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
    useGrouping: false,
  }).format(amountMinor / 100);
}

/**
 * Converte texto monetário em reais (pt-BR) para centavos inteiros sem arredondar
 * nem truncar dígitos silenciosamente.
 */
function parseAmountInputToMinor(
  raw: string,
): { minor: number } | { error: string } {
  const cleaned = raw
    .trim()
    .replace(/^R\$\s*/i, '')
    .replace(/\s+/g, '');

  if (!cleaned) {
    return { error: 'Informe o valor mensal do plano em reais.' };
  }

  const hasComma = cleaned.includes(',');
  const hasDot = cleaned.includes('.');

  if (hasDot && !hasComma && /^\d+\.\d{1,2}$/.test(cleaned)) {
    return {
      error:
        'Use vírgula para os centavos no formato em reais (ex.: 99,90).',
    };
  }

  const validPattern = hasDot
    ? /^\d{1,3}(\.\d{3})+(,\d{1,2})?$/
    : /^\d+(,\d{1,2})?$/;

  if (!validPattern.test(cleaned)) {
    return {
      error:
        'Informe um valor válido em reais com até duas casas decimais (ex.: 99,90).',
    };
  }

  const [intPartRaw, fracPartRaw = ''] = cleaned.split(',');
  const intDigits = intPartRaw.replace(/\./g, '');
  const fracDigits = fracPartRaw.padEnd(2, '0');
  const minor = Number(intDigits) * 100 + Number(fracDigits);

  if (!Number.isSafeInteger(minor) || minor <= 0) {
    return { error: 'O valor mensal deve ser maior que R$ 0,00.' };
  }

  if (minor > 100_000_000) {
    return { error: 'Informe um valor mensal até R$ 1.000.000,00.' };
  }

  return { minor };
}

function parseGraceDaysInput(
  raw: string,
): { days: number } | { error: string } {
  const trimmed = raw.trim();
  if (!trimmed) {
    return { error: 'Informe os dias de carência entre 0 e 30.' };
  }
  if (!/^\d+$/.test(trimmed)) {
    return { error: 'Informe um número inteiro entre 0 e 30 dias.' };
  }
  const days = Number(trimmed);
  if (!Number.isSafeInteger(days) || days < 0 || days > 30) {
    return { error: 'Os dias de carência devem estar entre 0 e 30.' };
  }
  return { days };
}

function formatUpdatedAt(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return new Intl.DateTimeFormat('pt-BR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    timeZone: 'America/Sao_Paulo',
  }).format(date);
}

export function PlatformSettingsPage({
  session,
  canEdit,
  onSessionExpired,
}: PlatformSettingsPageProps) {
  const [settings, setSettings] = useState<PlatformSettings | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  const [planName, setPlanName] = useState('');
  const [planAmount, setPlanAmount] = useState('');
  const [gracePeriodDays, setGracePeriodDays] = useState('');

  const [saving, setSaving] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState<string | null>(null);

  const planNameHintId = useId();
  const planNameErrorId = useId();
  const planAmountHintId = useId();
  const planAmountErrorId = useId();
  const graceHintId = useId();
  const graceErrorId = useId();

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setLoadError(null);

    getPlatformSettings(controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return;
        setSettings(data);
        setPlanName(data.planName);
        setPlanAmount(formatAmountForInput(data.planAmountMinor));
        setGracePeriodDays(String(data.gracePeriodDays));
        setFieldErrors({});
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof HttpError && error.status === 401) {
          onSessionExpired();
          return;
        }
        setLoadError(errorMessage(error));
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });

    return () => controller.abort();
  }, [revision, onSessionExpired]);

  function applySettingsValues(data: PlatformSettings) {
    setSettings(data);
    setPlanName(data.planName);
    setPlanAmount(formatAmountForInput(data.planAmountMinor));
    setGracePeriodDays(String(data.gracePeriodDays));
    setFieldErrors({});
  }

  const isDirty =
    settings !== null &&
    (planName !== settings.planName ||
      planAmount !== formatAmountForInput(settings.planAmountMinor) ||
      gracePeriodDays !== String(settings.gracePeriodDays));

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canEdit || saving || !settings) return;

    setSaveError(null);
    setSaveSuccess(null);

    const nextErrors: FieldErrors = {};
    const trimmedPlanName = planName.trim();
    if (trimmedPlanName.length === 0) {
      nextErrors.planName = 'Informe o nome do plano mensal.';
    } else if (trimmedPlanName.length > 120) {
      nextErrors.planName =
        'O nome do plano deve ter no máximo 120 caracteres.';
    }

    const parsedAmount = parseAmountInputToMinor(planAmount);
    if ('error' in parsedAmount) {
      nextErrors.planAmount = parsedAmount.error;
    }

    const parsedGrace = parseGraceDaysInput(gracePeriodDays);
    if ('error' in parsedGrace) {
      nextErrors.gracePeriodDays = parsedGrace.error;
    }

    if (
      nextErrors.planName ||
      nextErrors.planAmount ||
      nextErrors.gracePeriodDays ||
      'error' in parsedAmount ||
      'error' in parsedGrace
    ) {
      setFieldErrors(nextErrors);
      return;
    }

    setFieldErrors({});
    setSaving(true);

    try {
      const updated = await updatePlatformSettings(session, {
        planName: trimmedPlanName,
        planAmountMinor: parsedAmount.minor,
        gracePeriodDays: parsedGrace.days,
      });
      applySettingsValues(updated);
      setSaveSuccess('Configurações da plataforma atualizadas.');
    } catch (error: unknown) {
      if (error instanceof HttpError && error.status === 401) {
        onSessionExpired();
        return;
      }
      setSaveError(errorMessage(error));
    } finally {
      setSaving(false);
    }
  }

  function handleDiscard() {
    if (!settings || saving) return;
    applySettingsValues(settings);
    setSaveError(null);
    setSaveSuccess(null);
  }

  if (loading && !settings) {
    return (
      <div className={styles.page}>
        <header className={styles.header}>
          <p className={styles.eyebrow}>GESTÃO DA PLATAFORMA</p>
          <h1>Configurações</h1>
          <p className={styles.subtitle}>
            Defina o plano mensal padrão para novas assinaturas e o prazo de
            carência após o vencimento.
          </p>
        </header>
        <div className={styles.loadingWrap}>
          <LoadingBlock label="Carregando configurações da plataforma" />
        </div>
      </div>
    );
  }

  if (loadError || !settings) {
    return (
      <div className={styles.page}>
        <header className={styles.header}>
          <p className={styles.eyebrow}>GESTÃO DA PLATAFORMA</p>
          <h1>Configurações</h1>
          <p className={styles.subtitle}>
            Defina o plano mensal padrão para novas assinaturas e o prazo de
            carência após o vencimento.
          </p>
        </header>
        <Feedback
          title="Não foi possível carregar as configurações"
          description={
            loadError ??
            'As configurações da plataforma não estão disponíveis no momento.'
          }
          onRetry={() => setRevision((value) => value + 1)}
        />
      </div>
    );
  }

  const parsedGracePreview = parseGraceDaysInput(gracePeriodDays);
  const zeroGraceSelected =
    'days' in parsedGracePreview && parsedGracePreview.days === 0;

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <p className={styles.eyebrow}>GESTÃO DA PLATAFORMA</p>
        <h1>Configurações</h1>
        <p className={styles.subtitle}>
          Defina o plano mensal padrão para novas assinaturas e o prazo de
          carência após o vencimento.
        </p>
      </header>

      {!canEdit ? (
        <div className={styles.readOnlyBanner} role="status">
          <Icon name="alert" size={16} strokeWidth={1.6} />
          <p>
            Você tem acesso somente leitura às configurações da plataforma.
            Apenas o dono da plataforma pode salvar alterações.
          </p>
        </div>
      ) : null}

      <section className={styles.panel} aria-labelledby="settings-form-title">
        <form className={styles.form} noValidate onSubmit={handleSubmit}>
          <div className={styles.section}>
            <div className={styles.sectionHeader}>
              <h2 id="settings-form-title">Plano mensal padrão</h2>
              <p>
                Valores comerciais aplicados às novas assinaturas contratadas a
                partir da gravação.
              </p>
            </div>

            <div className={styles.fieldsGrid}>
              <div className={styles.field}>
                <label htmlFor="platform-plan-name">
                  Nome do plano mensal <span className={styles.required}>(obrigatório)</span>
                </label>
                <input
                  id="platform-plan-name"
                  name="planName"
                  type="text"
                  maxLength={120}
                  required
                  value={planName}
                  disabled={!canEdit || saving}
                  aria-invalid={Boolean(fieldErrors.planName)}
                  aria-describedby={
                    fieldErrors.planName
                      ? `${planNameHintId} ${planNameErrorId}`
                      : planNameHintId
                  }
                  onChange={(event) => {
                    setPlanName(event.target.value);
                    setFieldErrors((prev) => ({ ...prev, planName: undefined }));
                    setSaveSuccess(null);
                  }}
                />
                <p className={styles.fieldHint} id={planNameHintId}>
                  Alterações de nome e valor se aplicam apenas a novas
                  assinaturas. Assinaturas existentes mantêm o plano
                  contratado.
                </p>
                {fieldErrors.planName ? (
                  <p
                    className={styles.fieldError}
                    id={planNameErrorId}
                    role="alert"
                  >
                    {fieldErrors.planName}
                  </p>
                ) : null}
              </div>

              <div className={styles.field}>
                <label htmlFor="platform-plan-amount">
                  Valor mensal (R$) <span className={styles.required}>(obrigatório)</span>
                </label>
                <div
                  className={`${styles.moneyInputWrap} ${
                    !canEdit || saving ? styles.moneyInputDisabled : ''
                  } ${fieldErrors.planAmount ? styles.inputWrapError : ''}`}
                >
                  <span className={styles.currencyPrefix} aria-hidden="true">
                    R$
                  </span>
                  <input
                    id="platform-plan-amount"
                    name="planAmount"
                    type="text"
                    inputMode="decimal"
                    placeholder="99,90"
                    required
                    value={planAmount}
                    disabled={!canEdit || saving}
                    aria-invalid={Boolean(fieldErrors.planAmount)}
                    aria-describedby={
                      fieldErrors.planAmount
                        ? `${planAmountHintId} ${planAmountErrorId}`
                        : planAmountHintId
                    }
                    onChange={(event) => {
                      setPlanAmount(event.target.value);
                      setFieldErrors((prev) => ({
                        ...prev,
                        planAmount: undefined,
                      }));
                      setSaveSuccess(null);
                    }}
                  />
                </div>
                <p className={styles.fieldHint} id={planAmountHintId}>
                  Informe em reais com vírgula para centavos (ex.: 99,90).
                  Alterações não modificam assinaturas já ativas.
                </p>
                {fieldErrors.planAmount ? (
                  <p
                    className={styles.fieldError}
                    id={planAmountErrorId}
                    role="alert"
                  >
                    {fieldErrors.planAmount}
                  </p>
                ) : null}
              </div>
            </div>
          </div>

          <hr className={styles.divider} />

          <div className={styles.section}>
            <div className={styles.sectionHeader}>
              <h2>Carência por atraso</h2>
              <p>
                Controla por quantos dias corridos o painel da barbearia segue
                liberado após o vencimento de uma fatura.
              </p>
            </div>

            <div className={styles.graceFieldWrap}>
              <div className={styles.field}>
                <label htmlFor="platform-grace-days">
                  Dias de carência após vencimento{' '}
                  <span className={styles.required}>(obrigatório)</span>
                </label>
                <input
                  id="platform-grace-days"
                  name="gracePeriodDays"
                  type="text"
                  inputMode="numeric"
                  placeholder="5"
                  required
                  className={
                    fieldErrors.gracePeriodDays ? styles.inputError : undefined
                  }
                  value={gracePeriodDays}
                  disabled={!canEdit || saving}
                  aria-invalid={Boolean(fieldErrors.gracePeriodDays)}
                  aria-describedby={
                    fieldErrors.gracePeriodDays
                      ? `${graceHintId} ${graceErrorId}`
                      : graceHintId
                  }
                  onChange={(event) => {
                    setGracePeriodDays(event.target.value);
                    setFieldErrors((prev) => ({
                      ...prev,
                      gracePeriodDays: undefined,
                    }));
                    setSaveSuccess(null);
                  }}
                />
                <p className={styles.fieldHint} id={graceHintId}>
                  Número inteiro de 0 a 30 dias. Informar 0 bloqueia o painel no
                  dia seguinte ao vencimento, sem período de carência.
                </p>
                {fieldErrors.gracePeriodDays ? (
                  <p
                    className={styles.fieldError}
                    id={graceErrorId}
                    role="alert"
                  >
                    {fieldErrors.gracePeriodDays}
                  </p>
                ) : null}
              </div>

              <div className={styles.immediateNotice}>
                <Icon name="alert" size={16} strokeWidth={1.6} />
                <p>
                  <strong>Efeito imediato:</strong> a nova carência passa a
                  valer na próxima avaliação de acesso. Reduzir esse prazo pode
                  bloquear imediatamente barbearias em atraso que já tenham
                  ultrapassado o limite.
                  {zeroGraceSelected
                    ? ' Com 0 dias, qualquer fatura vencida bloqueia o painel no dia seguinte ao vencimento.'
                    : ''}
                </p>
              </div>
            </div>
          </div>

          <div className={styles.metadataBar}>
            {settings.configured && settings.updatedAt ? (
              <span>
                Última atualização em {formatUpdatedAt(settings.updatedAt)}
                {settings.updatedByName
                  ? ` por ${settings.updatedByName}`
                  : ''}
                .
              </span>
            ) : (
              <span>
                Usando os valores iniciais do servidor. Nenhuma alteração foi
                salva manualmente ainda.
              </span>
            )}
          </div>

          {saveError ? (
            <p className={styles.errorBanner} role="alert">
              {saveError}
            </p>
          ) : null}

          {saveSuccess ? (
            <p className={styles.successBanner} role="status">
              <Icon name="check" size={16} strokeWidth={1.6} />
              <span>{saveSuccess}</span>
            </p>
          ) : null}

          {canEdit ? (
            <div className={styles.formActions}>
              <button
                className={styles.primaryButton}
                disabled={saving || !isDirty}
                type="submit"
              >
                {saving ? 'Salvando…' : 'Salvar alterações'}
              </button>
              {isDirty ? (
                <button
                  className={styles.secondaryButton}
                  disabled={saving}
                  onClick={handleDiscard}
                  type="button"
                >
                  Descartar
                </button>
              ) : null}
            </div>
          ) : null}
        </form>
      </section>
    </div>
  );
}
