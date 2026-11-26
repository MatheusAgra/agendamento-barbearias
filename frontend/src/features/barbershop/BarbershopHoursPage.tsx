import { useEffect, useState, type FormEvent } from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import type { Session } from '../auth/session';
import {
  getBarbershopHours,
  updateBarbershopHours,
  type BillingStatusResponse,
  type BusinessHourDay,
  type DayOfWeek,
} from './barbershopApi';
import { BusinessHoursEditor } from './BusinessHoursEditor';
import {
  areWeekHoursEqual,
  normalizeWeekDays,
  validateWeekHours,
} from './catalogHelpers';
import { OwnerLockBanner } from './OwnerLockBanner';
import styles from './BarbershopHoursPage.module.css';

type BarbershopHoursPageProps = {
  session: Session;
  editBlocked: boolean;
  isSuspended: boolean;
  isBillingBlocked: boolean;
  onGoToOverview: () => void;
  onRefreshBilling: () => Promise<BillingStatusResponse | null>;
  onReloadProfile: () => void;
  onSessionExpired: () => void;
};

export function BarbershopHoursPage({
  session,
  editBlocked,
  isSuspended,
  isBillingBlocked,
  onGoToOverview,
  onRefreshBilling,
  onReloadProfile,
  onSessionExpired,
}: BarbershopHoursPageProps) {
  const [configured, setConfigured] = useState(false);
  const [savedDays, setSavedDays] = useState<BusinessHourDay[]>([]);
  const [draftDays, setDraftDays] = useState<BusinessHourDay[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  const [saving, setSaving] = useState(false);
  const [dayErrors, setDayErrors] = useState<Partial<Record<DayOfWeek, string>>>(
    {},
  );
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setLoadError(null);

    getBarbershopHours(controller.signal)
      .then((response) => {
        if (controller.signal.aborted) return;
        const normalized = normalizeWeekDays(response.days);
        setConfigured(response.configured);
        setSavedDays(normalized);
        setDraftDays(normalized);
        setDayErrors({});
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        if (cause instanceof HttpError && cause.status === 401) {
          onSessionExpired();
          return;
        }
        setLoadError(errorMessage(cause));
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });

    return () => controller.abort();
  }, [revision, onSessionExpired]);

  const isDirty = !areWeekHoursEqual(draftDays, savedDays);
  const canSave = !editBlocked && !saving && (!configured || isDirty);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canSave) return;

    setSaveError(null);
    setSaveSuccess(null);

    const validationErrors = validateWeekHours(draftDays);
    if (Object.keys(validationErrors).length > 0) {
      setDayErrors(validationErrors);
      setSaveError(
        'Confira os horários destacados abaixo antes de salvar o expediente.',
      );
      return;
    }

    setDayErrors({});
    setSaving(true);

    try {
      const response = await updateBarbershopHours(session, draftDays);
      const normalized = normalizeWeekDays(response.days);
      setConfigured(response.configured);
      setSavedDays(normalized);
      setDraftDays(normalized);
      setSaveSuccess('Expediente salvo e publicado na página pública.');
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
      setSaveError(errorMessage(cause));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className={styles.page}>
      <header className={styles.pageHeader}>
        <div>
          <h1>Expediente</h1>
          <p className={styles.subtitle}>
            Horários de funcionamento semanais da barbearia exibidos na página
            pública
          </p>
        </div>
      </header>

      <OwnerLockBanner
        isSuspended={isSuspended}
        isBillingBlocked={isBillingBlocked}
        onGoToOverview={onGoToOverview}
      />

      {loading ? (
        <div className={styles.loadingWrap}>
          <LoadingBlock label="Carregando expediente da barbearia" />
        </div>
      ) : loadError ? (
        <Feedback
          title="Não foi possível carregar o expediente"
          description={loadError}
          onRetry={() => setRevision((value) => value + 1)}
        />
      ) : (
        <section className={styles.card} aria-label="Grade semanal de horários">
          {!configured ? (
            <div className={styles.draftNotice} role="status">
              <Icon name="clock" size={16} strokeWidth={1.6} />
              <p>
                Os horários abaixo são uma sugestão inicial e ainda não estão
                publicados na página pública. Ajuste conforme sua rotina e
                clique em <strong>Salvar expediente</strong>.
              </p>
            </div>
          ) : null}

          <form
            className={styles.form}
            noValidate
            onSubmit={(event) => void handleSubmit(event)}
          >
            <BusinessHoursEditor
              days={draftDays}
              disabled={editBlocked || saving}
              errors={dayErrors}
              idPrefix="shop-hours"
              onChange={(nextDays) => {
                setDraftDays(nextDays);
                setDayErrors({});
                setSaveError(null);
                setSaveSuccess(null);
              }}
            />

            {saveError ? (
              <p className={styles.errorBanner} role="alert">
                {saveError}
              </p>
            ) : null}

            {saveSuccess ? (
              <p className={styles.successBanner} role="status">
                <Icon name="check" size={16} strokeWidth={1.7} />
                <span>{saveSuccess}</span>
              </p>
            ) : null}

            <div className={styles.actions}>
              <button
                className={styles.primaryButton}
                disabled={!canSave}
                type="submit"
              >
                {saving ? 'Salvando…' : 'Salvar expediente'}
              </button>

              {isDirty && !editBlocked ? (
                <button
                  className={styles.secondaryButton}
                  disabled={saving}
                  onClick={() => {
                    setDraftDays(savedDays);
                    setDayErrors({});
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
      )}
    </div>
  );
}
