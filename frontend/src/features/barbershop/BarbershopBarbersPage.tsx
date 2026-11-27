import {
  useEffect,
  useId,
  useRef,
  useState,
  type ChangeEvent,
  type FormEvent,
  type RefObject,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import { digitsOnly, formatBrazilPhone } from '../auth/document';
import type { Session } from '../auth/session';
import { formatCurrency } from '../platform/overview/components/overviewFormat';
import {
  createBarbershopBarber,
  deleteBarbershopBarber,
  listBarbershopBarbers,
  listBarbershopServices,
  updateBarbershopBarber,
  type BarbershopBarberItem,
  type BarbershopServiceItem,
  type BillingStatusResponse,
  type BusinessHourDay,
  type DayOfWeek,
} from './barbershopApi';
import { BusinessHoursEditor } from './BusinessHoursEditor';
import {
  createDefaultWeekHours,
  formatDurationMinutes,
  getInitials,
  normalizeWeekDays,
  validateWeekHours,
} from './catalogHelpers';
import { OwnerLockBanner } from './OwnerLockBanner';
import {
  deleteBarberAvatar,
  uploadBarberAvatar,
  validateImageFile,
} from './schedulingApi';
import styles from './BarbershopBarbersPage.module.css';

type BarbershopBarbersPageProps = {
  session: Session;
  editBlocked: boolean;
  isSuspended: boolean;
  isBillingBlocked: boolean;
  onGoToOverview: () => void;
  onRefreshBilling: () => Promise<BillingStatusResponse | null>;
  onReloadProfile: () => void;
  onSessionExpired: () => void;
};

const BIO_MAX_LENGTH = 280;

function formatBarberServicesSummary(
  barber: BarbershopBarberItem,
  servicesById: Map<string, BarbershopServiceItem>,
): string {
  if (barber.allServices) return 'Todos os serviços';
  const matched = barber.serviceIds
    .map((id) => servicesById.get(id))
    .filter((item): item is BarbershopServiceItem => Boolean(item));
  if (matched.length === 0) return 'Nenhum serviço vinculado';
  if (matched.length <= 2) {
    return matched.map((item) => item.name).join(', ');
  }
  return `${matched.length} serviços selecionados`;
}

function formatBarberHoursSummary(barber: BarbershopBarberItem): string {
  if (barber.usesBarbershopHours) return 'Expediente da barbearia';
  const openCount = barber.businessHours.filter((item) => item.isOpen).length;
  if (openCount === 0) return 'Horário próprio · sem dias abertos';
  return openCount === 1
    ? 'Horário próprio · 1 dia ativo'
    : `Horário próprio · ${openCount} dias ativos`;
}

export function BarbershopBarbersPage({
  session,
  editBlocked,
  isSuspended,
  isBillingBlocked,
  onGoToOverview,
  onRefreshBilling,
  onReloadProfile,
  onSessionExpired,
}: BarbershopBarbersPageProps) {
  const [barbers, setBarbers] = useState<BarbershopBarberItem[]>([]);
  const [services, setServices] = useState<BarbershopServiceItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  const [actionSuccess, setActionSuccess] = useState<string | null>(null);
  const [failedAvatarByBarberId, setFailedAvatarByBarberId] = useState<
    Record<string, string>
  >({});
  const [formTarget, setFormTarget] = useState<
    { mode: 'create' } | { mode: 'edit'; item: BarbershopBarberItem } | null
  >(null);
  const [deleteTarget, setDeleteTarget] =
    useState<BarbershopBarberItem | null>(null);

  const formReturnFocusRef = useRef<HTMLElement | null>(null);
  const deleteReturnFocusRef = useRef<HTMLElement | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setLoadError(null);

    Promise.all([
      listBarbershopBarbers(controller.signal),
      listBarbershopServices(controller.signal),
    ])
      .then(([barbersRes, servicesRes]) => {
        if (controller.signal.aborted) return;
        setBarbers(barbersRes.items);
        setServices(servicesRes.items);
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

  const servicesById = new Map(services.map((item) => [item.id, item]));
  const activeCount = barbers.filter((item) => item.active).length;

  return (
    <div className={styles.page}>
      <header className={styles.pageHeader}>
        <div>
          <h1>Barbeiros</h1>
          <p className={styles.subtitle}>
            {loading
              ? 'Carregando equipe da barbearia…'
              : `${barbers.length} ${barbers.length === 1 ? 'profissional cadastrado' : 'profissionais cadastrados'} · ${activeCount} ${activeCount === 1 ? 'ativo' : 'ativos'}`}
          </p>
        </div>

        <button
          className={styles.primaryButton}
          disabled={editBlocked || loading}
          onClick={(event) => {
            formReturnFocusRef.current = event.currentTarget;
            setActionSuccess(null);
            setFormTarget({ mode: 'create' });
          }}
          type="button"
        >
          <Icon name="plus" size={16} strokeWidth={1.8} />
          <span>Novo barbeiro</span>
        </button>
      </header>

      <OwnerLockBanner
        isSuspended={isSuspended}
        isBillingBlocked={isBillingBlocked}
        onGoToOverview={onGoToOverview}
      />

      {actionSuccess ? (
        <p className={styles.successBanner} role="status">
          <Icon name="check" size={16} strokeWidth={1.7} />
          <span>{actionSuccess}</span>
        </p>
      ) : null}

      {loading ? (
        <div className={styles.loadingWrap}>
          <LoadingBlock label="Carregando barbeiros da barbearia" />
        </div>
      ) : loadError ? (
        <Feedback
          title="Não foi possível carregar os barbeiros"
          description={loadError}
          onRetry={() => setRevision((value) => value + 1)}
        />
      ) : barbers.length === 0 ? (
        <section className={styles.emptyCard}>
          <div className={styles.emptyIcon} aria-hidden="true">
            <Icon name="team" size={22} strokeWidth={1.6} />
          </div>
          <h2>Nenhum barbeiro cadastrado ainda</h2>
          <p>
            Cadastre os profissionais da equipe, defina os serviços que cada um
            realiza e escolha se seguem o expediente da barbearia ou horário
            próprio.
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
            <span>Cadastrar primeiro barbeiro</span>
          </button>
        </section>
      ) : (
        <section className={styles.barberGrid} aria-label="Equipe de barbeiros">
          {barbers.map((barber) => (
            <article
              key={barber.id}
              className={`${styles.barberCard} ${
                !barber.active ? styles.barberCardInactive : ''
              }`}
            >
              <div className={styles.cardTop}>
                <div className={styles.identity}>
                  {barber.avatarUrl &&
                  failedAvatarByBarberId[barber.id] !== barber.avatarUrl ? (
                    <img
                      alt={`Foto de ${barber.name}`}
                      className={styles.avatarImage}
                      onError={() =>
                        setFailedAvatarByBarberId((current) => ({
                          ...current,
                          [barber.id]: barber.avatarUrl ?? '',
                        }))
                      }
                      src={barber.avatarUrl}
                    />
                  ) : (
                    <span className={styles.avatar} aria-hidden="true">
                      {getInitials(barber.name)}
                    </span>
                  )}
                  <div className={styles.nameBlock}>
                    <h2>{barber.name}</h2>
                    {barber.roleTitle ? (
                      <p className={styles.roleTitle}>{barber.roleTitle}</p>
                    ) : null}
                  </div>
                </div>

                <span
                  className={`${styles.statusBadge} ${
                    barber.active
                      ? styles.statusActive
                      : styles.statusInactive
                  }`}
                >
                  <span className={styles.statusDot} aria-hidden="true" />
                  <span>{barber.active ? 'Ativo' : 'Inativo'}</span>
                </span>
              </div>

              {barber.bio ? (
                <p className={styles.bio}>{barber.bio}</p>
              ) : null}

              <dl className={styles.metaList}>
                <div>
                  <dt>Serviços</dt>
                  <dd>{formatBarberServicesSummary(barber, servicesById)}</dd>
                </div>
                <div>
                  <dt>Expediente</dt>
                  <dd>{formatBarberHoursSummary(barber)}</dd>
                </div>
                {barber.phone ? (
                  <div>
                    <dt>Telefone interno</dt>
                    <dd className={styles.tabular}>
                      {formatBrazilPhone(barber.phone)}
                    </dd>
                  </div>
                ) : null}
              </dl>

              <div className={styles.cardActions}>
                <button
                  className={styles.secondaryButton}
                  disabled={editBlocked}
                  onClick={(event) => {
                    formReturnFocusRef.current = event.currentTarget;
                    setActionSuccess(null);
                    setFormTarget({ mode: 'edit', item: barber });
                  }}
                  type="button"
                >
                  <Icon name="edit" size={15} strokeWidth={1.6} />
                  <span>Editar</span>
                </button>

                <button
                  aria-label={`Excluir barbeiro ${barber.name}`}
                  className={styles.dangerOutlineButton}
                  disabled={editBlocked}
                  onClick={(event) => {
                    deleteReturnFocusRef.current = event.currentTarget;
                    setActionSuccess(null);
                    setDeleteTarget(barber);
                  }}
                  type="button"
                >
                  <Icon name="trash" size={15} strokeWidth={1.6} />
                  <span>Excluir</span>
                </button>
              </div>
            </article>
          ))}
        </section>
      )}

      {formTarget ? (
        <BarberFormDialog
          session={session}
          mode={formTarget.mode}
          initialBarber={formTarget.mode === 'edit' ? formTarget.item : null}
          services={services}
          returnFocusRef={formReturnFocusRef}
          onClose={() => setFormTarget(null)}
          onAvatarUpdated={(barberId, nextAvatarUrl) => {
            setFailedAvatarByBarberId((current) => {
              const next = { ...current };
              delete next[barberId];
              return next;
            });
            setBarbers((current) =>
              current.map((item) =>
                item.id === barberId
                  ? { ...item, avatarUrl: nextAvatarUrl }
                  : item,
              ),
            );
            setFormTarget((current) =>
              current && current.mode === 'edit' && current.item.id === barberId
                ? {
                    mode: 'edit',
                    item: { ...current.item, avatarUrl: nextAvatarUrl },
                  }
                : current,
            );
          }}
          onSaved={(saved, mode, warningNote) => {
            setFailedAvatarByBarberId((current) => {
              const next = { ...current };
              delete next[saved.id];
              return next;
            });
            setBarbers((current) =>
              mode === 'create'
                ? [...current, saved]
                : current.map((item) => (item.id === saved.id ? saved : item)),
            );
            setFormTarget(null);
            setActionSuccess(
              warningNote ||
                (mode === 'create'
                  ? `Barbeiro "${saved.name}" cadastrado.`
                  : `Dados de "${saved.name}" atualizados.`),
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
        <DeleteBarberDialog
          session={session}
          barber={deleteTarget}
          returnFocusRef={deleteReturnFocusRef}
          onClose={() => setDeleteTarget(null)}
          onDeleted={(deletedId, deletedName) => {
            setBarbers((current) =>
              current.filter((item) => item.id !== deletedId),
            );
            setDeleteTarget(null);
            setActionSuccess(`Barbeiro "${deletedName}" excluído.`);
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

type BarberFormDialogProps = {
  session: Session;
  mode: 'create' | 'edit';
  initialBarber: BarbershopBarberItem | null;
  services: BarbershopServiceItem[];
  returnFocusRef: RefObject<HTMLElement | null>;
  onClose: () => void;
  onAvatarUpdated: (barberId: string, avatarUrl: string | null) => void;
  onSaved: (
    saved: BarbershopBarberItem,
    mode: 'create' | 'edit',
    warningNote?: string,
  ) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function BarberFormDialog({
  session,
  mode,
  initialBarber,
  services,
  returnFocusRef,
  onClose,
  onAvatarUpdated,
  onSaved,
  onBlockedError,
  onSessionExpired,
}: BarberFormDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const nameInputRef = useRef<HTMLInputElement>(null);
  const avatarInputRef = useRef<HTMLInputElement>(null);

  const [name, setName] = useState(initialBarber?.name ?? '');
  const [roleTitle, setRoleTitle] = useState(initialBarber?.roleTitle ?? '');
  const [bio, setBio] = useState(initialBarber?.bio ?? '');
  const [phone, setPhone] = useState(() =>
    initialBarber?.phone ? formatBrazilPhone(initialBarber.phone) : '',
  );
  const [active, setActive] = useState(initialBarber?.active ?? true);
  const [avatarUrl, setAvatarUrl] = useState<string | null>(
    initialBarber?.avatarUrl ?? null,
  );
  const [pendingAvatarFile, setPendingAvatarFile] = useState<File | null>(null);
  const [pendingAvatarPreviewUrl, setPendingAvatarPreviewUrl] = useState<
    string | null
  >(null);
  const [avatarBusy, setAvatarBusy] = useState(false);
  const [avatarError, setAvatarError] = useState<string | null>(null);
  const [avatarSuccess, setAvatarSuccess] = useState<string | null>(null);
  const [failedPreviewUrl, setFailedPreviewUrl] = useState<string | null>(null);
  const [allServices, setAllServices] = useState(
    initialBarber?.allServices ?? true,
  );
  const [selectedServiceIds, setSelectedServiceIds] = useState<string[]>(() => {
    const validIds = new Set(services.map((item) => item.id));
    return (initialBarber?.serviceIds ?? []).filter((id) => validIds.has(id));
  });
  const [usesBarbershopHours, setUsesBarbershopHours] = useState(
    initialBarber?.usesBarbershopHours ?? true,
  );
  const [customDays, setCustomDays] = useState<BusinessHourDay[]>(() =>
    initialBarber &&
    !initialBarber.usesBarbershopHours &&
    initialBarber.businessHours.length > 0
      ? normalizeWeekDays(initialBarber.businessHours)
      : createDefaultWeekHours(),
  );
  const [dayErrors, setDayErrors] = useState<Partial<Record<DayOfWeek, string>>>(
    {},
  );

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const errorId = useId();
  const phoneHintId = useId();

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

  useEffect(() => {
    return () => {
      if (pendingAvatarPreviewUrl) {
        URL.revokeObjectURL(pendingAvatarPreviewUrl);
      }
    };
  }, [pendingAvatarPreviewUrl]);

  async function handleAvatarFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file || avatarBusy || submitting) return;

    const validationError = validateImageFile(file);
    if (validationError) {
      setAvatarError(validationError);
      setAvatarSuccess(null);
      return;
    }

    setAvatarError(null);
    setAvatarSuccess(null);

    if (mode === 'create' || !initialBarber) {
      if (pendingAvatarPreviewUrl) {
        URL.revokeObjectURL(pendingAvatarPreviewUrl);
      }
      setPendingAvatarFile(file);
      setPendingAvatarPreviewUrl(URL.createObjectURL(file));
      setFailedPreviewUrl(null);
      return;
    }

    setAvatarBusy(true);
    try {
      const uploaded = await uploadBarberAvatar(session, initialBarber.id, file);
      setAvatarUrl(uploaded.url);
      setFailedPreviewUrl(null);
      onAvatarUpdated(initialBarber.id, uploaded.url);
      setAvatarSuccess('Foto do barbeiro atualizada.');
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
      setAvatarError(errorMessage(cause));
    } finally {
      setAvatarBusy(false);
    }
  }

  async function handleRemoveAvatar() {
    if (avatarBusy || submitting) return;
    setAvatarError(null);
    setAvatarSuccess(null);

    if (mode === 'create' || !initialBarber) {
      if (pendingAvatarPreviewUrl) {
        URL.revokeObjectURL(pendingAvatarPreviewUrl);
      }
      setPendingAvatarFile(null);
      setPendingAvatarPreviewUrl(null);
      return;
    }

    if (!avatarUrl) return;
    setAvatarBusy(true);
    try {
      await deleteBarberAvatar(session, initialBarber.id);
      setAvatarUrl(null);
      setFailedPreviewUrl(null);
      onAvatarUpdated(initialBarber.id, null);
      setAvatarSuccess('Foto removida.');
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
      setAvatarError(errorMessage(cause));
    } finally {
      setAvatarBusy(false);
    }
  }

  function toggleServiceId(serviceId: string) {
    setSelectedServiceIds((current) =>
      current.includes(serviceId)
        ? current.filter((id) => id !== serviceId)
        : [...current, serviceId],
    );
    setError(null);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const cleanName = name.trim();
    const cleanRole = roleTitle.trim();
    const cleanBio = bio.trim();
    const phoneDigits = digitsOnly(phone);

    if (cleanName.length < 2) {
      setError('Informe o nome do barbeiro (mínimo de 2 caracteres).');
      return;
    }
    if (cleanName.length > 120) {
      setError('O nome deve ter no máximo 120 caracteres.');
      return;
    }
    if (cleanRole.length > 80) {
      setError('A função deve ter no máximo 80 caracteres.');
      return;
    }
    if (cleanBio.length > BIO_MAX_LENGTH) {
      setError(`A bio deve ter no máximo ${BIO_MAX_LENGTH} caracteres.`);
      return;
    }
    if (
      phoneDigits.length > 0 &&
      phoneDigits.length !== 10 &&
      phoneDigits.length !== 11
    ) {
      setError('Se informar telefone interno, use DDD + número válido.');
      return;
    }

    const validServiceIds = new Set(services.map((item) => item.id));
    const cleanServiceIds = selectedServiceIds.filter((id) =>
      validServiceIds.has(id),
    );

    if (!allServices && cleanServiceIds.length === 0) {
      setError(
        services.length === 0
          ? 'Cadastre serviços antes de selecionar itens específicos, ou marque "Realiza todos os serviços".'
          : 'Selecione pelo menos um serviço ou marque "Realiza todos os serviços".',
      );
      return;
    }

    if (!usesBarbershopHours) {
      const nextDayErrors = validateWeekHours(customDays);
      if (Object.keys(nextDayErrors).length > 0) {
        setDayErrors(nextDayErrors);
        setError('Confira os horários próprios destacados abaixo antes de salvar.');
        return;
      }
    }

    setDayErrors({});
    setSubmitting(true);
    setError(null);

    const payload = {
      name: cleanName,
      roleTitle: cleanRole || null,
      bio: cleanBio || null,
      phone: phoneDigits ? formatBrazilPhone(phoneDigits) : null,
      active,
      allServices,
      serviceIds: allServices ? [] : cleanServiceIds,
      usesBarbershopHours,
      businessHours: usesBarbershopHours ? [] : customDays,
    };

    try {
      const saved =
        mode === 'create'
          ? await createBarbershopBarber(session, payload)
          : await updateBarbershopBarber(session, initialBarber!.id, payload);

      if (mode === 'create' && pendingAvatarFile) {
        try {
          const uploaded = await uploadBarberAvatar(
            session,
            saved.id,
            pendingAvatarFile,
          );
          onSaved({ ...saved, avatarUrl: uploaded.url }, mode);
        } catch (uploadCause) {
          if (uploadCause instanceof HttpError && uploadCause.status === 401) {
            onSessionExpired();
            return;
          }
          onSaved(
            saved,
            mode,
            `Barbeiro "${saved.name}" cadastrado, mas não foi possível enviar a foto agora (${errorMessage(uploadCause)}).`,
          );
        }
        return;
      }

      onSaved(
        mode === 'edit' ? { ...saved, avatarUrl } : saved,
        mode,
      );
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
      aria-labelledby="barber-dialog-title"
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
        <h2 id="barber-dialog-title">
          {mode === 'create' ? 'Novo barbeiro' : 'Editar barbeiro'}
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
        <div className={styles.avatarUploadRow}>
          <div className={styles.dialogAvatarWrap}>
            {(pendingAvatarPreviewUrl ?? avatarUrl) &&
            failedPreviewUrl !== (pendingAvatarPreviewUrl ?? avatarUrl) ? (
              <img
                alt={`Prévia da foto de ${name || 'barbeiro'}`}
                className={styles.dialogAvatarImage}
                onError={() =>
                  setFailedPreviewUrl(pendingAvatarPreviewUrl ?? avatarUrl)
                }
                src={pendingAvatarPreviewUrl ?? avatarUrl ?? undefined}
              />
            ) : (
              <span className={styles.dialogAvatarFallback} aria-hidden="true">
                {getInitials(name || 'B')}
              </span>
            )}
          </div>

          <div className={styles.avatarUploadControls}>
            <span className={styles.avatarUploadLabel}>Foto do profissional</span>
            <div className={styles.avatarUploadButtons}>
              <input
                ref={avatarInputRef}
                accept="image/jpeg,image/png,image/webp"
                aria-label="Selecionar foto do barbeiro"
                className={styles.hiddenFileInput}
                disabled={submitting || avatarBusy}
                onChange={(event) => void handleAvatarFileChange(event)}
                type="file"
              />
              <button
                className={styles.secondaryButton}
                disabled={submitting || avatarBusy}
                onClick={() => avatarInputRef.current?.click()}
                type="button"
              >
                <Icon name="upload" size={15} strokeWidth={1.6} />
                <span>
                  {avatarBusy
                    ? 'Enviando…'
                    : pendingAvatarPreviewUrl || avatarUrl
                      ? 'Trocar foto'
                      : 'Enviar foto'}
                </span>
              </button>
              {pendingAvatarPreviewUrl || avatarUrl ? (
                <button
                  className={styles.dangerOutlineButton}
                  disabled={submitting || avatarBusy}
                  onClick={() => void handleRemoveAvatar()}
                  type="button"
                >
                  <Icon name="trash" size={15} strokeWidth={1.6} />
                  <span>Remover foto</span>
                </button>
              ) : null}
            </div>
            <p className={styles.fieldHint}>
              JPG, PNG ou WEBP de até 2 MB. Exibida na vitrine e na escolha de
              horário.
            </p>
            {avatarError ? (
              <p className={styles.avatarError} role="alert">
                {avatarError}
              </p>
            ) : null}
            {avatarSuccess ? (
              <p className={styles.avatarSuccess} role="status">
                {avatarSuccess}
              </p>
            ) : null}
          </div>
        </div>

        <div className={styles.rowTwo}>
          <div className={styles.field}>
            <label htmlFor="barber-name">Nome completo</label>
            <input
              id="barber-name"
              ref={nameInputRef}
              type="text"
              maxLength={120}
              required
              placeholder="Ex.: Rafael Mendes"
              value={name}
              onChange={(event) => {
                setName(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="barber-role">Função curta (opcional)</label>
            <input
              id="barber-role"
              type="text"
              maxLength={80}
              placeholder="Ex.: Barbeiro sênior"
              value={roleTitle}
              onChange={(event) => {
                setRoleTitle(event.target.value);
                setError(null);
              }}
              disabled={submitting}
            />
          </div>
        </div>

        <div className={styles.field}>
          <div className={styles.fieldLabelRow}>
            <label htmlFor="barber-bio">Bio curta (opcional)</label>
            <span className={styles.charCounter}>
              {bio.length}/{BIO_MAX_LENGTH}
            </span>
          </div>
          <textarea
            id="barber-bio"
            rows={2}
            maxLength={BIO_MAX_LENGTH}
            placeholder="Especialidades, anos de experiência ou estilo de atendimento."
            value={bio}
            onChange={(event) => {
              setBio(event.target.value);
              setError(null);
            }}
            disabled={submitting}
          />
        </div>

        <div className={styles.field}>
          <label htmlFor="barber-phone">Telefone interno (opcional)</label>
          <input
            id="barber-phone"
            type="tel"
            inputMode="tel"
            aria-describedby={phoneHintId}
            placeholder="(11) 99999-9999"
            value={phone}
            onChange={(event) => {
              setPhone(formatBrazilPhone(event.target.value));
              setError(null);
            }}
            disabled={submitting}
          />
          <p className={styles.fieldHint} id={phoneHintId}>
            Uso interno da barbearia. Não aparece na página pública.
          </p>
        </div>

        <label className={styles.checkboxRow} htmlFor="barber-active">
          <input
            id="barber-active"
            type="checkbox"
            checked={active}
            disabled={submitting}
            onChange={(event) => setActive(event.target.checked)}
          />
          <span>Barbeiro ativo na página pública</span>
        </label>

        <fieldset className={styles.sectionBlock}>
          <legend className={styles.sectionLegend}>
            Serviços que realiza
          </legend>

          <div
            aria-label="Cobertura de serviços do barbeiro"
            className={styles.segmented}
            role="radiogroup"
          >
            <button
              aria-checked={allServices}
              className={`${styles.segmentOption} ${
                allServices ? styles.segmentOptionSelected : ''
              }`}
              disabled={submitting}
              onClick={() => {
                setAllServices(true);
                setError(null);
              }}
              role="radio"
              type="button"
            >
              Realiza todos os serviços
            </button>
            <button
              aria-checked={!allServices}
              className={`${styles.segmentOption} ${
                !allServices ? styles.segmentOptionSelected : ''
              }`}
              disabled={submitting}
              onClick={() => {
                setAllServices(false);
                setError(null);
              }}
              role="radio"
              type="button"
            >
              Selecionar serviços específicos
            </button>
          </div>

          {!allServices ? (
            services.length === 0 ? (
              <p className={styles.helperNote}>
                Nenhum serviço cadastrado ainda. Cadastre serviços na aba{' '}
                <strong>Serviços</strong> ou mantenha a opção “Realiza todos os
                serviços”.
              </p>
            ) : (
              <div className={styles.servicesChecklist}>
                {services.map((service) => {
                  const checked = selectedServiceIds.includes(service.id);
                  return (
                    <label
                      key={service.id}
                      className={styles.serviceCheckItem}
                    >
                      <input
                        type="checkbox"
                        checked={checked}
                        disabled={submitting}
                        onChange={() => toggleServiceId(service.id)}
                      />
                      <span className={styles.serviceCheckName}>
                        {service.name}
                        {!service.active ? (
                          <span className={styles.inactiveTag}>
                            {' '}
                            (inativo)
                          </span>
                        ) : null}
                      </span>
                      <span className={styles.serviceCheckMeta}>
                        {formatDurationMinutes(service.durationMinutes)} ·{' '}
                        {formatCurrency(service.priceMinor)}
                      </span>
                    </label>
                  );
                })}
              </div>
            )
          ) : null}
        </fieldset>

        <fieldset className={styles.sectionBlock}>
          <legend className={styles.sectionLegend}>Expediente</legend>

          <div
            aria-label="Expediente do barbeiro"
            className={styles.segmented}
            role="radiogroup"
          >
            <button
              aria-checked={usesBarbershopHours}
              className={`${styles.segmentOption} ${
                usesBarbershopHours ? styles.segmentOptionSelected : ''
              }`}
              disabled={submitting}
              onClick={() => {
                setUsesBarbershopHours(true);
                setDayErrors({});
                setError(null);
              }}
              role="radio"
              type="button"
            >
              Seguir expediente da barbearia
            </button>
            <button
              aria-checked={!usesBarbershopHours}
              className={`${styles.segmentOption} ${
                !usesBarbershopHours ? styles.segmentOptionSelected : ''
              }`}
              disabled={submitting}
              onClick={() => {
                setUsesBarbershopHours(false);
                setError(null);
              }}
              role="radio"
              type="button"
            >
              Definir horário próprio
            </button>
          </div>

          {!usesBarbershopHours ? (
            <div className={styles.hoursEditorBox}>
              <BusinessHoursEditor
                compact
                days={customDays}
                disabled={submitting}
                errors={dayErrors}
                idPrefix="barber-hours"
                onChange={(nextDays) => {
                  setCustomDays(nextDays);
                  setDayErrors({});
                  setError(null);
                }}
              />
            </div>
          ) : null}
        </fieldset>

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
                ? 'Cadastrar barbeiro'
                : 'Salvar alterações'}
          </button>
        </div>
      </form>
    </dialog>
  );
}

type DeleteBarberDialogProps = {
  session: Session;
  barber: BarbershopBarberItem;
  returnFocusRef: RefObject<HTMLElement | null>;
  onClose: () => void;
  onDeleted: (deletedId: string, deletedName: string) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function DeleteBarberDialog({
  session,
  barber,
  returnFocusRef,
  onClose,
  onDeleted,
  onBlockedError,
  onSessionExpired,
}: DeleteBarberDialogProps) {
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
      await deleteBarbershopBarber(session, barber.id);
      onDeleted(barber.id, barber.name);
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
      aria-labelledby="delete-barber-title"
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
        <h2 id="delete-barber-title">Excluir barbeiro</h2>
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
        Tem certeza que deseja remover <strong>{barber.name}</strong> da equipe?
        Ele deixará de aparecer na página pública.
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
          {busy ? 'Excluindo…' : 'Excluir barbeiro'}
        </button>
      </div>
    </dialog>
  );
}
