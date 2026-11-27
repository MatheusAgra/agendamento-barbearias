import {
  useEffect,
  useId,
  useRef,
  useState,
  type FormEvent,
  type MouseEvent,
  type RefObject,
} from 'react';
import { errorMessage, HttpError } from '../../shared/api/http';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import type { AccountRole, Session } from '../auth/session';
import {
  listBarbershopBarbers,
  type BarbershopBarberItem,
  type BillingStatusResponse,
} from './barbershopApi';
import { getInitials } from './catalogHelpers';
import { OwnerLockBanner } from './OwnerLockBanner';
import {
  createBarbershopManager,
  disableBarbershopStaff,
  enableBarberAccount,
  enableBarbershopStaff,
  issueBarbershopStaffResetLink,
  listBarbershopStaff,
  type BarbershopStaffMember,
  type StaffActionLink,
  type StaffMemberStatus,
} from './schedulingApi';
import styles from './BarbershopTeamPage.module.css';

type BarbershopTeamPageProps = {
  session: Session;
  editBlocked: boolean;
  isSuspended: boolean;
  isBillingBlocked: boolean;
  onGoToOverview: () => void;
  onRefreshBilling: () => Promise<BillingStatusResponse | null>;
  onReloadProfile: () => void;
  onSessionExpired: () => void;
};

type IssuedStaffLinkState = {
  memberName: string;
  memberEmail: string;
  actionLink: StaffActionLink;
};

const dateFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  timeZone: 'America/Sao_Paulo',
});

const expiresFormatter = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  timeZone: 'America/Sao_Paulo',
});

function formatDate(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : dateFormatter.format(date);
}

function formatExpiration(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? 'em 24 horas'
    : expiresFormatter.format(date);
}

function roleLabel(role: AccountRole): string {
  switch (role) {
    case 'BARBERSHOP_OWNER':
      return 'Proprietário';
    case 'BARBERSHOP_MANAGER':
      return 'Gerente da barbearia';
    case 'BARBERSHOP_BARBER':
      return 'Barbeiro';
    default:
      return role;
  }
}

function statusMeta(status: StaffMemberStatus): {
  label: string;
  className: string;
} {
  switch (status) {
    case 'ACTIVE':
      return { label: 'Ativa', className: styles.statusActive };
    case 'PENDING_INVITE':
      return { label: 'Convite pendente', className: styles.statusPending };
    case 'DISABLED':
      return { label: 'Desativada', className: styles.statusDisabled };
  }
}

function handleBackdropClick(
  event: MouseEvent<HTMLDialogElement>,
  onClose: () => void,
) {
  if (event.target !== event.currentTarget) return;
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

export function BarbershopTeamPage({
  session,
  editBlocked,
  isSuspended,
  isBillingBlocked,
  onGoToOverview,
  onRefreshBilling,
  onReloadProfile,
  onSessionExpired,
}: BarbershopTeamPageProps) {
  const [members, setMembers] = useState<BarbershopStaffMember[]>([]);
  const [barbers, setBarbers] = useState<BarbershopBarberItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  const [busyUserId, setBusyUserId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionNotice, setActionNotice] = useState<string | null>(null);

  const [managerDialogOpen, setManagerDialogOpen] = useState(false);
  const [barberDialogOpen, setBarberDialogOpen] = useState(false);
  const [issuedLink, setIssuedLink] = useState<IssuedStaffLinkState | null>(
    null,
  );

  const addManagerButtonRef = useRef<HTMLButtonElement>(null);
  const addBarberButtonRef = useRef<HTMLButtonElement>(null);
  const linkReturnFocusRef = useRef<HTMLElement | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setLoadError(null);

    Promise.all([
      listBarbershopStaff(controller.signal),
      listBarbershopBarbers(controller.signal),
    ])
      .then(([staffRes, barbersRes]) => {
        if (controller.signal.aborted) return;
        setMembers(staffRes.items);
        setBarbers(barbersRes.items);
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

  async function handleBlockedOrError(cause: unknown) {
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
    setActionError(errorMessage(cause));
  }

  async function handleToggleEnabled(member: BarbershopStaffMember) {
    if (busyUserId || editBlocked) return;
    setBusyUserId(member.userId);
    setActionError(null);
    setActionNotice(null);

    try {
      const updated =
        member.status === 'DISABLED'
          ? await enableBarbershopStaff(session, member.userId)
          : await disableBarbershopStaff(session, member.userId);

      setMembers((current) =>
        current.map((item) =>
          item.userId === updated.userId ? updated : item,
        ),
      );
      setActionNotice(
        updated.status === 'DISABLED'
          ? `O acesso de ${updated.name} foi desativado e suas sessões ativas foram encerradas.`
          : `O acesso de ${updated.name} foi reativado.`,
      );
    } catch (cause) {
      await handleBlockedOrError(cause);
    } finally {
      setBusyUserId(null);
    }
  }

  async function handleGenerateResetLink(
    member: BarbershopStaffMember,
    trigger: HTMLButtonElement,
  ) {
    if (busyUserId || editBlocked) return;
    setBusyUserId(member.userId);
    setActionError(null);
    setActionNotice(null);
    linkReturnFocusRef.current = trigger;

    try {
      const actionLink = await issueBarbershopStaffResetLink(
        session,
        member.userId,
      );
      setIssuedLink({
        memberName: member.name,
        memberEmail: member.email,
        actionLink,
      });
    } catch (cause) {
      await handleBlockedOrError(cause);
    } finally {
      setBusyUserId(null);
    }
  }

  const linkedBarberIds = new Set(
    members
      .map((item) => item.barberId)
      .filter((id): id is string => Boolean(id)),
  );
  const eligibleBarbers = barbers.filter(
    (barber) => !linkedBarberIds.has(barber.id),
  );
  const currentUserId = session.user?.id;
  const totalLabel = `${members.length} ${members.length === 1 ? 'conta vinculada' : 'contas vinculadas'}`;

  return (
    <div className={styles.page}>
      <header className={styles.pageHeader}>
        <div>
          <h1>Equipe e acessos</h1>
          <p className={styles.subtitle}>
            Gerencie contas de gerentes da barbearia e acessos individuais dos
            barbeiros à própria agenda.
          </p>
        </div>

        <div className={styles.headerActions}>
          <button
            className={styles.secondaryButtonHeader}
            disabled={editBlocked || loading}
            onClick={() => {
              setActionError(null);
              setActionNotice(null);
              setBarberDialogOpen(true);
            }}
            ref={addBarberButtonRef}
            type="button"
          >
            <Icon name="user" size={16} strokeWidth={1.7} />
            <span>Habilitar acesso para barbeiro</span>
          </button>

          <button
            className={styles.primaryButton}
            disabled={editBlocked || loading}
            onClick={() => {
              setActionError(null);
              setActionNotice(null);
              setManagerDialogOpen(true);
            }}
            ref={addManagerButtonRef}
            type="button"
          >
            <Icon name="plus" size={16} strokeWidth={1.8} />
            <span>Novo gerente</span>
          </button>
        </div>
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

      {actionNotice ? (
        <p className={styles.successBanner} role="status">
          <Icon name="check" size={16} strokeWidth={1.7} />
          <span>{actionNotice}</span>
        </p>
      ) : null}

      <section className={styles.panel} aria-labelledby="staff-table-title">
        <div className={styles.panelHeading}>
          <div>
            <h2 id="staff-table-title">Contas da equipe</h2>
            <p aria-live="polite">
              {loading ? 'Carregando acessos da equipe…' : totalLabel}
            </p>
          </div>
        </div>

        {loading ? (
          <div className={styles.statePad}>
            <LoadingBlock label="Carregando equipe e acessos da barbearia" />
          </div>
        ) : loadError ? (
          <div className={styles.statePad}>
            <Feedback
              title="Não foi possível carregar os acessos da equipe"
              description={loadError}
              onRetry={() => setRevision((value) => value + 1)}
            />
          </div>
        ) : members.length === 0 ? (
          <div className={styles.emptyState} role="status">
            <div className={styles.emptyIcon} aria-hidden="true">
              <Icon name="shield" size={22} strokeWidth={1.6} />
            </div>
            <strong>Nenhum gerente ou barbeiro com acesso ainda</strong>
            <span>
              Crie uma conta de gerente para delegar a operação diária ou
              habilite acesso individual para um barbeiro ver apenas a própria
              agenda.
            </span>
          </div>
        ) : (
          <div
            aria-label="Lista de contas da equipe da barbearia"
            className={styles.tableScroller}
            role="region"
            tabIndex={0}
          >
            <table className={styles.table}>
              <caption className={styles.visuallyHidden}>
                Contas de gerentes e barbeiros da barbearia
              </caption>
              <thead>
                <tr>
                  <th scope="col">Pessoa</th>
                  <th scope="col">E-mail</th>
                  <th scope="col">Papel</th>
                  <th scope="col">Situação</th>
                  <th scope="col">Criada em</th>
                  <th className={styles.actionsHeader} scope="col">
                    Ações
                  </th>
                </tr>
              </thead>
              <tbody>
                {members.map((member) => {
                  const isSelf = member.userId === currentUserId;
                  const isOwner = member.role === 'BARBERSHOP_OWNER';
                  const meta = statusMeta(member.status);
                  const isBusy = busyUserId === member.userId;

                  return (
                    <tr key={member.userId}>
                      <th
                        className={styles.identityCell}
                        data-label="Pessoa"
                        scope="row"
                      >
                        <span className={styles.avatar} aria-hidden="true">
                          {getInitials(member.name)}
                        </span>
                        <span className={styles.identityMeta}>
                          <span className={styles.identityName}>
                            <strong>{member.name}</strong>
                            {isSelf ? (
                              <span className={styles.selfBadge}>(Você)</span>
                            ) : null}
                          </span>
                          {member.role === 'BARBERSHOP_BARBER' &&
                          member.barberName ? (
                            <span className={styles.barberLinkNote}>
                              Perfil: {member.barberName}
                            </span>
                          ) : null}
                        </span>
                      </th>

                      <td className={styles.emailCell} data-label="E-mail">
                        {member.email}
                      </td>

                      <td data-label="Papel">
                        <span className={styles.rolePill}>
                          {roleLabel(member.role)}
                        </span>
                      </td>

                      <td data-label="Situação">
                        <span className={`${styles.status} ${meta.className}`}>
                          <span className={styles.statusDot} aria-hidden="true" />
                          <span>{meta.label}</span>
                        </span>
                      </td>

                      <td className={styles.dateCell} data-label="Criada em">
                        {formatDate(member.createdAt)}
                      </td>

                      <td className={styles.actionsCell} data-label="Ações">
                        {isSelf || isOwner ? (
                          <span className={styles.selfNote}>
                            Conta proprietária
                          </span>
                        ) : (
                          <div className={styles.rowActions}>
                            {member.status !== 'DISABLED' ? (
                              <button
                                className={styles.secondaryButton}
                                disabled={editBlocked || Boolean(busyUserId)}
                                onClick={(event) =>
                                  void handleGenerateResetLink(
                                    member,
                                    event.currentTarget,
                                  )
                                }
                                type="button"
                              >
                                <Icon name="key" size={14} strokeWidth={1.7} />
                                <span>
                                  {isBusy ? 'Gerando…' : 'Gerar link de senha'}
                                </span>
                              </button>
                            ) : null}

                            {member.status === 'DISABLED' ? (
                              <button
                                className={styles.secondaryButton}
                                disabled={editBlocked || Boolean(busyUserId)}
                                onClick={() => void handleToggleEnabled(member)}
                                type="button"
                              >
                                {isBusy ? 'Reativando…' : 'Reativar'}
                              </button>
                            ) : (
                              <button
                                className={styles.dangerButton}
                                disabled={editBlocked || Boolean(busyUserId)}
                                onClick={() => void handleToggleEnabled(member)}
                                type="button"
                              >
                                {isBusy ? 'Desativando…' : 'Desativar'}
                              </button>
                            )}
                          </div>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {managerDialogOpen ? (
        <CreateManagerDialog
          returnFocusRef={addManagerButtonRef}
          session={session}
          onClose={() => setManagerDialogOpen(false)}
          onCreated={(result) => {
            setMembers((current) => [...current, result.member]);
            setManagerDialogOpen(false);
            linkReturnFocusRef.current = addManagerButtonRef.current;
            setIssuedLink({
              memberName: result.member.name,
              memberEmail: result.member.email,
              actionLink: result.actionLink,
            });
          }}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onSessionExpired={onSessionExpired}
        />
      ) : null}

      {barberDialogOpen ? (
        <EnableBarberAccountDialog
          barbers={barbers}
          eligibleBarbers={eligibleBarbers}
          returnFocusRef={addBarberButtonRef}
          session={session}
          onClose={() => setBarberDialogOpen(false)}
          onCreated={(result) => {
            setMembers((current) => [...current, result.member]);
            setBarberDialogOpen(false);
            linkReturnFocusRef.current = addBarberButtonRef.current;
            setIssuedLink({
              memberName: result.member.name,
              memberEmail: result.member.email,
              actionLink: result.actionLink,
            });
          }}
          onBlockedError={async () => {
            onReloadProfile();
            await onRefreshBilling();
          }}
          onSessionExpired={onSessionExpired}
        />
      ) : null}

      {issuedLink ? (
        <OneTimeLinkDialog
          issuedLink={issuedLink}
          onClose={() => {
            const target = linkReturnFocusRef.current;
            setIssuedLink(null);
            window.requestAnimationFrame(() => target?.focus());
          }}
        />
      ) : null}
    </div>
  );
}

type CreateManagerDialogProps = {
  session: Session;
  returnFocusRef: RefObject<HTMLButtonElement | null>;
  onClose: () => void;
  onCreated: (result: {
    member: BarbershopStaffMember;
    actionLink: StaffActionLink;
  }) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function CreateManagerDialog({
  session,
  returnFocusRef,
  onClose,
  onCreated,
  onBlockedError,
  onSessionExpired,
}: CreateManagerDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const nameInputRef = useRef<HTMLInputElement>(null);
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const errorId = useId();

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

    const trimmedName = name.trim();
    const trimmedEmail = email.trim();

    if (trimmedName.length < 2) {
      setError('Informe o nome completo do gerente.');
      return;
    }
    if (trimmedName.length > 160) {
      setError('O nome deve ter no máximo 160 caracteres.');
      return;
    }
    if (!trimmedEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setError('Informe um e-mail válido.');
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      const result = await createBarbershopManager(session, {
        name: trimmedName,
        email: trimmedEmail,
      });
      onCreated(result);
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
      aria-labelledby="create-shop-manager-title"
      className={styles.dialog}
      onCancel={(event) => {
        if (submitting) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (!submitting) {
          handleBackdropClick(event, onClose);
        }
      }}
      ref={dialogRef}
    >
      <header className={styles.dialogHeader}>
        <div>
          <p>NOVA CONTA DE GERENTE</p>
          <h2 id="create-shop-manager-title">Novo gerente da barbearia</h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.closeButton}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </header>

      <form
        className={styles.dialogForm}
        noValidate
        onSubmit={(event) => void handleSubmit(event)}
        aria-describedby={error ? errorId : undefined}
      >
        <p className={styles.dialogLead}>
          O gerente poderá administrar agenda, serviços, barbeiros, expediente e
          relatórios da barbearia, sem alterar assinatura ou equipe.
        </p>

        <div className={styles.field}>
          <label htmlFor="shop-manager-name">Nome completo</label>
          <input
            id="shop-manager-name"
            name="name"
            type="text"
            maxLength={160}
            required
            ref={nameInputRef}
            value={name}
            onChange={(event) => {
              setName(event.target.value);
              setError(null);
            }}
            placeholder="Ex.: Lucas Ferreira"
            disabled={submitting}
          />
        </div>

        <div className={styles.field}>
          <label htmlFor="shop-manager-email">E-mail</label>
          <input
            id="shop-manager-email"
            name="email"
            type="email"
            maxLength={320}
            autoCapitalize="none"
            spellCheck={false}
            required
            value={email}
            onChange={(event) => {
              setEmail(event.target.value);
              setError(null);
            }}
            placeholder="lucas@barbearia.com.br"
            disabled={submitting}
          />
        </div>

        {error ? (
          <p className={styles.errorBanner} id={errorId} role="alert">
            {error}
          </p>
        ) : null}

        <footer className={styles.dialogFooter}>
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
            {submitting ? 'Criando…' : 'Criar gerente e gerar link'}
          </button>
        </footer>
      </form>
    </dialog>
  );
}

type EnableBarberAccountDialogProps = {
  session: Session;
  barbers: BarbershopBarberItem[];
  eligibleBarbers: BarbershopBarberItem[];
  returnFocusRef: RefObject<HTMLButtonElement | null>;
  onClose: () => void;
  onCreated: (result: {
    member: BarbershopStaffMember;
    actionLink: StaffActionLink;
  }) => void;
  onBlockedError: () => Promise<void>;
  onSessionExpired: () => void;
};

function EnableBarberAccountDialog({
  session,
  barbers,
  eligibleBarbers,
  returnFocusRef,
  onClose,
  onCreated,
  onBlockedError,
  onSessionExpired,
}: EnableBarberAccountDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const selectRef = useRef<HTMLSelectElement>(null);
  const [selectedBarberId, setSelectedBarberId] = useState(
    eligibleBarbers[0]?.id ?? '',
  );
  const [email, setEmail] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const errorId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    selectRef.current?.focus();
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

    if (!selectedBarberId) {
      setError('Selecione um barbeiro cadastrado para vincular a conta.');
      return;
    }
    const trimmedEmail = email.trim();
    if (!trimmedEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setError('Informe um e-mail válido.');
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      const result = await enableBarberAccount(session, selectedBarberId, {
        email: trimmedEmail,
      });
      onCreated(result);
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
      aria-labelledby="enable-barber-account-title"
      className={styles.dialog}
      onCancel={(event) => {
        if (submitting) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      onClick={(event) => {
        if (!submitting) {
          handleBackdropClick(event, onClose);
        }
      }}
      ref={dialogRef}
    >
      <header className={styles.dialogHeader}>
        <div>
          <p>ACESSO INDIVIDUAL DE BARBEIRO</p>
          <h2 id="enable-barber-account-title">
            Habilitar acesso para barbeiro
          </h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.closeButton}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </header>

      <form
        className={styles.dialogForm}
        noValidate
        onSubmit={(event) => void handleSubmit(event)}
        aria-describedby={error ? errorId : undefined}
      >
        <p className={styles.dialogLead}>
          O barbeiro acessará apenas a própria agenda, poderá concluir ou
          cancelar os próprios atendimentos e registrar seus bloqueios e folgas.
        </p>

        {eligibleBarbers.length === 0 ? (
          <div className={styles.warningBox} role="status">
            <Icon name="alert" size={16} strokeWidth={1.7} />
            <p>
              {barbers.length === 0
                ? 'Nenhum barbeiro foi cadastrado ainda. Cadastre o profissional na aba Barbeiros antes de habilitar o acesso.'
                : 'Todos os barbeiros cadastrados já possuem conta vinculada na lista acima.'}
            </p>
          </div>
        ) : (
          <>
            <div className={styles.field}>
              <label htmlFor="barber-account-select">Barbeiro cadastrado</label>
              <select
                id="barber-account-select"
                ref={selectRef}
                value={selectedBarberId}
                onChange={(event) => {
                  setSelectedBarberId(event.target.value);
                  setError(null);
                }}
                disabled={submitting}
              >
                {eligibleBarbers.map((barber) => (
                  <option key={barber.id} value={barber.id}>
                    {barber.name}
                    {barber.roleTitle ? ` · ${barber.roleTitle}` : ''}
                    {!barber.active ? ' (inativo)' : ''}
                  </option>
                ))}
              </select>
            </div>

            <div className={styles.field}>
              <label htmlFor="barber-account-email">E-mail de acesso</label>
              <input
                id="barber-account-email"
                name="email"
                type="email"
                maxLength={320}
                autoCapitalize="none"
                spellCheck={false}
                required
                value={email}
                onChange={(event) => {
                  setEmail(event.target.value);
                  setError(null);
                }}
                placeholder="rafael@barbearia.com.br"
                disabled={submitting}
              />
            </div>
          </>
        )}

        {error ? (
          <p className={styles.errorBanner} id={errorId} role="alert">
            {error}
          </p>
        ) : null}

        <footer className={styles.dialogFooter}>
          <button
            className={styles.secondaryButton}
            disabled={submitting}
            onClick={onClose}
            type="button"
          >
            {eligibleBarbers.length === 0 ? 'Fechar' : 'Cancelar'}
          </button>
          {eligibleBarbers.length > 0 ? (
            <button
              className={styles.primaryButton}
              disabled={submitting}
              type="submit"
            >
              {submitting ? 'Habilitando…' : 'Criar acesso e gerar link'}
            </button>
          ) : null}
        </footer>
      </form>
    </dialog>
  );
}

type OneTimeLinkDialogProps = {
  issuedLink: IssuedStaffLinkState;
  onClose: () => void;
};

function OneTimeLinkDialog({ issuedLink, onClose }: OneTimeLinkDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const copyButtonRef = useRef<HTMLButtonElement>(null);
  const [copied, setCopied] = useState(false);
  const [copyError, setCopyError] = useState<string | null>(null);

  const fullUrl = `${window.location.origin}${issuedLink.actionLink.path}`;
  const isInvite = issuedLink.actionLink.purpose === 'INVITE';

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    copyButtonRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
    };
  }, []);

  async function handleCopy() {
    setCopyError(null);
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(fullUrl);
        setCopied(true);
        return;
      }
    } catch {
      // Fallback para seleção manual quando a área de transferência estiver bloqueada.
    }

    const input = inputRef.current;
    if (input) {
      input.focus();
      input.select();
      input.setSelectionRange(0, fullUrl.length);
      try {
        if (document.execCommand('copy')) {
          setCopied(true);
          return;
        }
      } catch {
        // Deixa o texto selecionado para cópia manual.
      }
    }

    setCopyError(
      'Não foi possível copiar automaticamente. Selecione o link acima e copie manualmente.',
    );
  }

  return (
    <dialog
      aria-labelledby="staff-one-time-link-title"
      className={styles.dialog}
      onCancel={onClose}
      onClick={(event) => handleBackdropClick(event, onClose)}
      ref={dialogRef}
    >
      <header className={styles.dialogHeader}>
        <div>
          <p>{isInvite ? 'CONVITE DE ATIVAÇÃO' : 'REDEFINIÇÃO DE SENHA'}</p>
          <h2 id="staff-one-time-link-title">
            {isInvite ? 'Link de ativação criado' : 'Link de senha criado'}
          </h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.closeButton}
          onClick={onClose}
          type="button"
        >
          <Icon name="close" size={16} strokeWidth={1.6} />
        </button>
      </header>

      <div className={styles.dialogBody}>
        <p className={styles.recipientLine}>
          Destinatário: <strong>{issuedLink.memberName}</strong> (
          {issuedLink.memberEmail})
        </p>

        <div className={styles.warningBox} role="note">
          <Icon name="alert" size={16} strokeWidth={1.7} />
          <p>
            Este link é exibido apenas uma vez. Envie por canal privado; expira
            em 24 horas e funciona uma única vez.
          </p>
        </div>

        <div className={styles.field}>
          <label htmlFor="staff-one-time-link-url">
            Link temporário de uso único
          </label>
          <input
            id="staff-one-time-link-url"
            className={styles.readonlyUrl}
            onFocus={(event) => event.currentTarget.select()}
            readOnly
            ref={inputRef}
            type="text"
            value={fullUrl}
          />
          <p className={styles.fieldHint}>
            Validade até {formatExpiration(issuedLink.actionLink.expiresAt)}.
          </p>
        </div>

        {copied ? (
          <p className={styles.successBanner} role="status">
            <Icon name="check" size={16} strokeWidth={1.8} />
            <span>Link copiado</span>
          </p>
        ) : null}

        {copyError ? (
          <p className={styles.errorBanner} role="alert">
            {copyError}
          </p>
        ) : null}

        <footer className={styles.dialogFooter}>
          <button
            className={styles.primaryButton}
            onClick={() => void handleCopy()}
            ref={copyButtonRef}
            type="button"
          >
            <Icon name={copied ? 'check' : 'copy'} size={15} strokeWidth={1.7} />
            <span>{copied ? 'Link copiado' : 'Copiar link'}</span>
          </button>
          <button
            className={styles.secondaryButton}
            onClick={onClose}
            type="button"
          >
            Fechar
          </button>
        </footer>
      </div>
    </dialog>
  );
}
