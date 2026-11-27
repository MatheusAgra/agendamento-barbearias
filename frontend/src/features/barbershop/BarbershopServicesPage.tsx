import {
  useEffect,
  useId,
  useRef,
  useState,
  type FormEvent,
  type RefObject,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import type { Session } from '../auth/session';
import { formatCurrency } from '../platform/overview/components/overviewFormat';
import {
  createBarbershopService,
  deleteBarbershopService,
  listBarbershopServices,
  updateBarbershopService,
  type BarbershopServiceItem,
  type BillingStatusResponse,
} from './barbershopApi';
import {
  formatDurationMinutes,
  formatMoneyInput,
  parseMoneyInputToMinor,
} from './catalogHelpers';
import { OwnerLockBanner } from './OwnerLockBanner';
import styles from './BarbershopServicesPage.module.css';

type BarbershopServicesPageProps = {
  session: Session;
  editBlocked: boolean;
  isSuspended: boolean;
  isBillingBlocked: boolean;
  onGoToOverview: () => void;
  onRefreshBilling: () => Promise<BillingStatusResponse | null>;
  onReloadProfile: () => void;
  onSessionExpired: () => void;
};

const DURATION_PRESETS = [15, 30, 45, 60] as const;
const DESCRIPTION_MAX_LENGTH = 300;

export function BarbershopServicesPage({
  session,
  editBlocked,
  isSuspended,
  isBillingBlocked,
  onGoToOverview,
  onRefreshBilling,
  onReloadProfile,
  onSessionExpired,
}: BarbershopServicesPageProps) {
  const [services, setServices] = useState<BarbershopServiceItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  const [togglingId, setTogglingId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  const [formTarget, setFormTarget] = useState<
    { mode: 'create' } | { mode: 'edit'; item: BarbershopServiceItem } | null
  >(null);
  const [deleteTarget, setDeleteTarget] =
    useState<BarbershopServiceItem | null>(null);

  const formReturnFocusRef = useRef<HTMLElement | null>(null);
  const deleteReturnFocusRef = useRef<HTMLElement | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setLoadError(null);

    listBarbershopServices(controller.signal)
      .then((response) => {
        if (!controller.signal.aborted) {
          setServices(response.items);
        }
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

  async function handleToggleActive(service: BarbershopServiceItem) {
    if (editBlocked || togglingId) return;
    setTogglingId(service.id);
    setActionError(null);
    setActionSuccess(null);

    try {
      const updated = await updateBarbershopService(session, service.id, {
        name: service.name,
        description: service.description,
        durationMinutes: service.durationMinutes,
        priceMinor: service.priceMinor,
        active: !service.active,
      });
      setServices((current) =>
        current.map((item) => (item.id === updated.id ? updated : item)),
      );
      setActionSuccess(
        updated.active
          ? `Serviço "${updated.name}" ativado na página pública.`
          : `Serviço "${updated.name}" ocultado da página pública.`,
      );
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      setActionError(errorMessage(cause));
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        onReloadProfile();
        await onRefreshBilling();
      }
    } finally {
      setTogglingId(null);
    }
  }

  const activeCount = services.filter((item) => item.active).length;

  return (
    <div className={styles.page}>
      <header className={styles.pageHeader}>
        <div>
          <h1>Serviços</h1>
          <p className={styles.subtitle}>
            {loading
              ? 'Carregando catálogo de serviços…'
              : `${services.length} ${services.length === 1 ? 'serviço cadastrado' : 'serviços cadastrados'} · ${activeCount} ${activeCount === 1 ? 'ativo' : 'ativos'}`}
          </p>
        </div>

        <button
          className={styles.primaryButton}
          disabled={editBlocked || loading}
          onClick={(event) => {
            formReturnFocusRef.current = event.currentTarget;
            setActionError(null);
            setActionSuccess(null);
            setFormTarget({ mode: 'create' });
          }}
          type="button"
        >
          <Icon name="plus" size={16} strokeWidth={1.8} />
          <span>Novo serviço</span>
        </button>
      </header>

      <OwnerLockBanner
        isSuspended={isSuspended}
        isBillingBlocked={isBillingBlocked}
        onGoToOverview={onGoToOverview}
      />

      {actionError ? (
        <p className={styles.errorBanner} role="alert">
          {actionError}
        </p>
      ) : null}

      {actionSuccess ? (
        <p className={styles.successBanner} role="status">
          <Icon name="check" size={16} strokeWidth={1.7} />
          <span>{actionSuccess}</span>
        </p>
      ) : null}

      {loading ? (
        <div className={styles.loadingWrap}>
          <LoadingBlock label="Carregando serviços da barbearia" />
        </div>
      ) : loadError ? (
        <Feedback
          title="Não foi possível carregar os serviços"
          description={loadError}
          onRetry={() => setRevision((value) => value + 1)}
        />
      ) : services.length === 0 ? (
        <section className={styles.emptyCard}>
          <div className={styles.emptyIcon} aria-hidden="true">
            <Icon name="scissors" size={22} strokeWidth={1.6} />
          </div>
          <h2>Nenhum serviço cadastrado ainda</h2>
          <p>
            Adicione cortes, barba, combos e outros atendimentos com duração e
            preço para exibi-los aos seus clientes na página pública.
          </p>
          <button
            className={styles.primaryButton}
            disabled={editBlocked}
            onClick={(event) => {
              formReturnFocusRef.current = event.currentTarget;
              setFormTarget({ mode: 'create' });
            }}
            type="button"
          >
            <Icon name="plus" size={16} strokeWidth={1.8} />
            <span>Cadastrar primeiro serviço</span>
          </button>
        </section>
      ) : (
        <section className={styles.listCard} aria-label="Catálogo de serviços">
          <ul className={styles.serviceList}>
            {services.map((service) => {
              const isToggling = togglingId === service.id;
              return (
                <li
                  key={service.id}
                  className={`${styles.serviceRow} ${
                    !service.active ? styles.serviceRowInactive : ''
                  }`}
                >
                  <div className={styles.serviceMain}>
                    <div className={styles.serviceTitleRow}>
                      <h2>{service.name}</h2>
                      <span
                        className={`${styles.statusBadge} ${
                          service.active
                            ? styles.statusActive
                            : styles.statusInactive
                        }`}
                      >
                        <span className={styles.statusDot} aria-hidden="true" />
                        <span>{service.active ? 'Ativo' : 'Inativo'}</span>
                      </span>
                    </div>
                    {service.description ? (
                      <p className={styles.serviceDescription}>
                        {service.description}
                      </p>
                    ) : null}
                  </div>

                  <div className={styles.serviceMetrics}>
                    <span className={styles.metricDuration}>
                      <Icon name="clock" size={15} strokeWidth={1.6} />
                      <span>{formatDurationMinutes(service.durationMinutes)}</span>
                    </span>
                    <strong className={styles.metricPrice}>
                      {formatCurrency(service.priceMinor)}
                    </strong>
                  </div>

                  <div className={styles.rowActions}>
                    <button
                      className={styles.secondaryButton}
                      disabled={editBlocked || Boolean(togglingId)}
                      onClick={() => void handleToggleActive(service)}
                      type="button"
                    >
                      {isToggling
                        ? 'Salvando…'
                        : service.active
                          ? 'Desativar'
                          : 'Ativar'}
                    </button>

                    <button
                      className={styles.secondaryButton}
                      disabled={editBlocked || Boolean(togglingId)}
                      onClick={(event) => {
                        formReturnFocusRef.current = event.currentTarget;
                        setActionError(null);
                        setActionSuccess(null);
                        setFormTarget({ mode: 'edit', item: service });
                      }}
                      type="button"
                    >
                      <Icon name="edit" size={15} strokeWidth={1.6} />
                      <span>Editar</span>
                    </button>

                    <button
                      aria-label={`Excluir serviço ${service.name}`}
                      className={styles.dangerOutlineButton}
                      disabled={editBlocked || Boolean(togglingId)}
                      onClick={(event) => {
                        deleteReturnFocusRef.current = event.currentTarget;
                        setActionError(null);
                        setActionSuccess(null);
                        setDeleteTarget(service);
                      }}
                      type="button"
                    >
                      <Icon name="trash" size={15} strokeWidth={1.6} />
                      <span>Excluir</span>
                    </button>
                  </div>
                </li>
              );
            })}
          </ul>
        </section>
      )}

      {formTarget ? (
        <ServiceFormDialog
          session={session}
          mode={formTarget.mode}
          initialService={formTarget.mode === 'edit' ? formTarget.item : null}
          returnFocusRef={formReturnFocusRef}
          onClose={() => setFormTarget(null)}
          onSaved={(saved, mode) => {
            setServices((current) =>
              mode === 'create'
                ? [...current, saved]
                : current.map((item) => (item.id === saved.id ? saved : item)),
            );
            setFormTarget(null);
            setActionSuccess(
              mode === 'create'
                ? `Serviço "${saved.name}" cadastrado.`
                : `Serviço "${saved.name}" atualizado.`,
            );
          }}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onSessionExpired={onSessionExpired}
        />
      ) : null}

      {deleteTarget ? (
        <DeleteServiceDialog
          session={session}
          service={deleteTarget}
          returnFocusRef={deleteReturnFocusRef}
          onClose={() => setDeleteTarget(null)}
          onDeleted={(deletedId, deletedName) => {
            setServices((current) =>
              current.filter((item) => item.id !== deletedId),
            );
            setDeleteTarget(null);
            setActionSuccess(`Serviço "${deletedName}" excluído.`);
          }}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onSessionExpired={onSessionExpired}
        />
      ) : null}
    </div>
  );
}

type ServiceFormDialogProps = {
  session: Session;
  mode: 'create' | 'edit';
  initialService: BarbershopServiceItem | null;
  returnFocusRef: RefObject<HTMLElement | null>;
  onClose: () => void;
  onSaved: (saved: BarbershopServiceItem, mode: 'create' | 'edit') => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function ServiceFormDialog({
  session,
  mode,
  initialService,
  returnFocusRef,
  onClose,
  onSaved,
  onBlockedError,
  onSessionExpired,
}: ServiceFormDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const nameInputRef = useRef<HTMLInputElement>(null);

  const [name, setName] = useState(initialService?.name ?? '');
  const [description, setDescription] = useState(
    initialService?.description ?? '',
  );
  const [durationInput, setDurationInput] = useState(
    String(initialService?.durationMinutes ?? 30),
  );
  const [priceInput, setPriceInput] = useState(
    initialService ? formatMoneyInput(initialService.priceMinor) : '',
  );
  const [active, setActive] = useState(initialService?.active ?? true);

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const errorId = useId();
  const durationHintId = useId();
  const priceHintId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    nameInputRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const cleanName = name.trim();
    const cleanDescription = description.trim();

    if (cleanName.length < 2) {
      setError('Informe o nome do serviço (mínimo de 2 caracteres).');
      return;
    }
    if (cleanName.length > 120) {
      setError('O nome do serviço deve ter no máximo 120 caracteres.');
      return;
    }
    if (cleanDescription.length > DESCRIPTION_MAX_LENGTH) {
      setError(
        `A descrição deve ter no máximo ${DESCRIPTION_MAX_LENGTH} caracteres.`,
      );
      return;
    }

    const trimmedDuration = durationInput.trim();
    if (!/^\d+$/.test(trimmedDuration)) {
      setError('Informe a duração em minutos inteiros (de 5 a 480).');
      return;
    }
    const durationMinutes = Number(trimmedDuration);
    if (
      !Number.isSafeInteger(durationMinutes) ||
      durationMinutes < 5 ||
      durationMinutes > 480
    ) {
      setError('A duração deve ficar entre 5 e 480 minutos.');
      return;
    }

    const parsedPrice = parseMoneyInputToMinor(priceInput);
    if ('error' in parsedPrice) {
      setError(parsedPrice.error);
      return;
    }

    setSubmitting(true);
    setError(null);

    const payload = {
      name: cleanName,
      description: cleanDescription || null,
      durationMinutes,
      priceMinor: parsedPrice.minor,
      active,
    };

    try {
      const saved =
        mode === 'create'
          ? await createBarbershopService(session, payload)
          : await updateBarbershopService(
              session,
              initialService!.id,
              payload,
            );
      onSaved(saved, mode);
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        await onBlockedError();
      }
      setError(errorMessage(cause));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <dialog
      aria-labelledby="service-dialog-title"
      className={styles.dialog}
      onCancel={(event) => {
        if (submitting) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (submitting || event.target !== event.currentTarget) return;
        const rect = event.currentTarget.getBoundingClientRect();
        if (
          event.clientX < rect.left ||
          event.clientX > rect.right ||
          event.clientY < rect.top ||
          event.clientY > rect.bottom
        ) {
          onClose();
        }
      }}
      ref={dialogRef}
    >
      <div className={styles.dialogHeader}>
        <h2 id="service-dialog-title">
          {mode === 'create' ? 'Novo serviço' : 'Editar serviço'}
        </h2>
        <button
          aria-label="Fechar janela"
          className={styles.dialogClose}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </div>

      <form
        className={styles.dialogForm}
        noValidate
        onSubmit={(event) => void handleSubmit(event)}
        aria-describedby={error ? errorId : undefined}
      >
        <div className={styles.field}>
          <label htmlFor="service-name">Nome do serviço</label>
          <input
            id="service-name"
            ref={nameInputRef}
            type="text"
            maxLength={120}
            required
            placeholder="Ex.: Corte masculino e acabamento"
            value={name}
            onChange={(event) => {
              setName(event.target.value);
              setError(null);
            }}
            disabled={submitting}
          />
        </div>

        <div className={styles.field}>
          <div className={styles.fieldLabelRow}>
            <label htmlFor="service-description">Descrição curta</label>
            <span className={styles.charCounter}>
              {description.length}/{DESCRIPTION_MAX_LENGTH}
            </span>
          </div>
          <textarea
            id="service-description"
            rows={2}
            maxLength={DESCRIPTION_MAX_LENGTH}
            placeholder="Opcional. Detalhes sobre o atendimento ou finalização."
            value={description}
            onChange={(event) => {
              setDescription(event.target.value);
              setError(null);
            }}
            disabled={submitting}
          />
        </div>

        <div className={styles.rowTwo}>
          <div className={styles.field}>
            <label htmlFor="service-duration">Duração (minutos)</label>
            <input
              id="service-duration"
              type="text"
              inputMode="numeric"
              required
              aria-describedby={durationHintId}
              value={durationInput}
              onChange={(event) => {
                setDurationInput(event.target.value.replace(/\D/g, ''));
                setError(null);
              }}
              disabled={submitting}
            />
            <div className={styles.presetRow}>
              {DURATION_PRESETS.map((minutes) => (
                <button
                  key={minutes}
                  className={`${styles.presetButton} ${
                    durationInput === String(minutes)
                      ? styles.presetButtonActive
                      : ''
                  }`}
                  disabled={submitting}
                  onClick={() => {
                    setDurationInput(String(minutes));
                    setError(null);
                  }}
                  type="button"
                >
                  {minutes} min
                </button>
              ))}
            </div>
            <p className={styles.fieldHint} id={durationHintId}>
              Entre 5 e 480 minutos
            </p>
          </div>

          <div className={styles.field}>
            <label htmlFor="service-price">Preço (R$)</label>
            <div className={styles.moneyInputWrap}>
              <span className={styles.currencyPrefix} aria-hidden="true">
                R$
              </span>
              <input
                id="service-price"
                type="text"
                inputMode="decimal"
                placeholder="45,00"
                required
                aria-describedby={priceHintId}
                value={priceInput}
                onChange={(event) => {
                  setPriceInput(event.target.value);
                  setError(null);
                }}
                disabled={submitting}
              />
            </div>
            <p className={styles.fieldHint} id={priceHintId}>
              Use vírgula para os centavos (ex.: 45,00)
            </p>
          </div>
        </div>

        <label className={styles.checkboxRow} htmlFor="service-active">
          <input
            id="service-active"
            type="checkbox"
            checked={active}
            disabled={submitting}
            onChange={(event) => setActive(event.target.checked)}
          />
          <span>Serviço ativo na página pública</span>
        </label>

        {error ? (
          <p className={styles.errorBanner} id={errorId} role="alert">
            {error}
          </p>
        ) : null}

        <div className={styles.dialogActions}>
          <button
            className={styles.secondaryButton}
            disabled={submitting}
            onClick={onClose}
            type="button"
          >
            Cancelar
          </button>
          <button
            className={styles.primaryButton}
            disabled={submitting}
            type="submit"
          >
            {submitting
              ? 'Salvando…'
              : mode === 'create'
                ? 'Cadastrar serviço'
                : 'Salvar alterações'}
          </button>
        </div>
      </form>
    </dialog>
  );
}

type DeleteServiceDialogProps = {
  session: Session;
  service: BarbershopServiceItem;
  returnFocusRef: RefObject<HTMLElement | null>;
  onClose: () => void;
  onDeleted: (deletedId: string, deletedName: string) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function DeleteServiceDialog({
  session,
  service,
  returnFocusRef,
  onClose,
  onDeleted,
  onBlockedError,
  onSessionExpired,
}: DeleteServiceDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const cancelButtonRef = useRef<HTMLButtonElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    cancelButtonRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
      returnFocusRef.current?.focus();
    };
  }, [returnFocusRef]);

  async function handleConfirm() {
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      await deleteBarbershopService(session, service.id);
      onDeleted(service.id, service.name);
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      if (
        cause instanceof HttpError &&
        (cause.status === 402 || cause.status === 403)
      ) {
        await onBlockedError();
      }
      setError(errorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <dialog
      aria-labelledby="delete-service-title"
      className={styles.confirmDialog}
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
        <h2 id="delete-service-title">Excluir serviço</h2>
        <button
          aria-label="Fechar janela"
          className={styles.dialogClose}
          disabled={busy}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </div>
      <p className={styles.dialogBody}>
        Tem certeza que deseja excluir <strong>{service.name}</strong>? Ele será
        removido do catálogo público e desvinculado dos barbeiros.
      </p>
      {error ? (
        <p className={styles.errorBanner} role="alert">
          {error}
        </p>
      ) : null}
      <div className={styles.dialogActions}>
        <button
          className={styles.secondaryButton}
          disabled={busy}
          onClick={onClose}
          ref={cancelButtonRef}
          type="button"
        >
          Cancelar
        </button>
        <button
          className={styles.dangerButton}
          disabled={busy}
          onClick={() => void handleConfirm()}
          type="button"
        >
          {busy ? 'Excluindo…' : 'Excluir serviço'}
        </button>
      </div>
    </dialog>
  );
}
