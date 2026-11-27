import {
  useEffect,
  useId,
  useRef,
  useState,
  type FormEvent,
  type MouseEvent,
  type RefObject,
} from 'react';
import { errorMessage, HttpError } from '../../../shared/api/http';
import { Feedback, LoadingBlock } from '../../../shared/components/Feedback';
import { Icon } from '../../../shared/components/Icon';
import type { Session } from '../../auth/session';
import {
  createPlatformManager,
  createResetLink,
  disablePlatformMember,
  enablePlatformMember,
  listPlatformTeam,
  type ActionLink,
  type TeamMember,
  type TeamMemberRole,
  type TeamMemberStatus,
} from './teamApi';
import styles from './TeamPage.module.css';

type TeamPageProps = {
  session: Session;
  currentUserId: string;
  onSessionExpired: () => void;
};

type IssuedActionLinkState = {
  memberName: string;
  memberEmail: string;
  actionLink: ActionLink;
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
  return Number.isNaN(date.getTime()) ? 'em 24 horas' : expiresFormatter.format(date);
}

function roleLabel(role: TeamMemberRole): string {
  return role === 'PLATFORM_OWNER'
    ? 'Dono da plataforma'
    : 'Gerente da plataforma';
}

function statusMeta(status: TeamMemberStatus): {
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

function getInitials(name: string): string {
  return (
    name
      .trim()
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part.charAt(0).toLocaleUpperCase('pt-BR'))
      .join('') || 'U'
  );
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

export function TeamPage({
  session,
  currentUserId,
  onSessionExpired,
}: TeamPageProps) {
  const [members, setMembers] = useState<TeamMember[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  const [busyMemberId, setBusyMemberId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionNotice, setActionNotice] = useState<string | null>(null);

  const [createOpen, setCreateOpen] = useState(false);
  const [issuedLink, setIssuedLink] = useState<IssuedActionLinkState | null>(
    null,
  );

  const addButtonRef = useRef<HTMLButtonElement>(null);
  const linkReturnFocusRef = useRef<HTMLElement | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setLoadError(null);

    listPlatformTeam(controller.signal)
      .then((response) => {
        if (controller.signal.aborted) return;
        setMembers(response.items);
        setLoaded(true);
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

  async function handleToggleEnabled(member: TeamMember) {
    if (busyMemberId) return;
    setBusyMemberId(member.id);
    setActionError(null);
    setActionNotice(null);

    try {
      const updated =
        member.status === 'DISABLED'
          ? await enablePlatformMember(session, member.id)
          : await disablePlatformMember(session, member.id);

      setMembers((current) =>
        current.map((item) => (item.id === updated.id ? updated : item)),
      );
      setActionNotice(
        updated.status === 'DISABLED'
          ? `A conta de ${updated.name} foi desativada e suas sessões ativas foram encerradas.`
          : `A conta de ${updated.name} foi reativada.`,
      );
    } catch (error) {
      if (error instanceof HttpError && error.status === 401) {
        onSessionExpired();
        return;
      }
      setActionError(errorMessage(error));
    } finally {
      setBusyMemberId(null);
    }
  }

  async function handleGenerateResetLink(
    member: TeamMember,
    trigger: HTMLButtonElement,
  ) {
    if (busyMemberId) return;
    setBusyMemberId(member.id);
    setActionError(null);
    setActionNotice(null);
    linkReturnFocusRef.current = trigger;

    try {
      const actionLink = await createResetLink(session, member.id);
      setIssuedLink({
        memberName: member.name,
        memberEmail: member.email,
        actionLink,
      });
    } catch (error) {
      if (error instanceof HttpError && error.status === 401) {
        onSessionExpired();
        return;
      }
      setActionError(errorMessage(error));
    } finally {
      setBusyMemberId(null);
    }
  }

  const totalLabel = `${members.length} ${members.length === 1 ? 'conta cadastrada' : 'contas cadastradas'}`;

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div>
          <p className={styles.eyebrow}>GESTÃO DA PLATAFORMA</p>
          <h1>Equipe e acessos</h1>
          <p className={styles.subtitle}>
            Gerencie as contas administrativas da plataforma e emita links
            temporários de acesso.
          </p>
        </div>
        <button
          className={styles.primaryButton}
          onClick={() => {
            setActionError(null);
            setActionNotice(null);
            setCreateOpen(true);
          }}
          ref={addButtonRef}
          type="button"
        >
          Adicionar gerente
        </button>
      </header>

      {actionError ? (
        <p className={styles.errorBanner} role="alert">
          {actionError}
        </p>
      ) : null}

      {actionNotice ? (
        <p className={styles.successBanner} role="status">
          <Icon name="check" size={16} strokeWidth={1.8} />
          <span>{actionNotice}</span>
        </p>
      ) : null}

      <section className={styles.panel} aria-labelledby="team-table-title">
        <div className={styles.panelHeading}>
          <div>
            <h2 id="team-table-title">Contas administrativas</h2>
            <p aria-live="polite">
              {loading && !loaded
                ? 'Carregando contas da plataforma…'
                : totalLabel}
            </p>
          </div>
        </div>

        {loading && !loaded ? (
          <div className={styles.statePad}>
            <LoadingBlock label="Carregando equipe da plataforma" />
          </div>
        ) : loadError && !loaded ? (
          <div className={styles.statePad}>
            <Feedback
              title="Não foi possível carregar a equipe"
              description={loadError}
              onRetry={() => setRevision((value) => value + 1)}
            />
          </div>
        ) : members.length === 0 ? (
          <div className={styles.emptyState} role="status">
            <strong>Nenhuma conta encontrada.</strong>
            <span>
              Adicione um gerente para emitir um link temporário de ativação.
            </span>
          </div>
        ) : (
          <div
            aria-label="Lista de contas da equipe da plataforma"
            className={styles.tableScroller}
            role="region"
            tabIndex={0}
          >
            <table className={styles.table}>
              <caption className={styles.visuallyHidden}>
                Contas administrativas cadastradas na plataforma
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
                  const isSelf = member.id === currentUserId;
                  const meta = statusMeta(member.status);
                  const isBusy = busyMemberId === member.id;
                  const linkActionLabel =
                    member.status === 'PENDING_INVITE'
                      ? 'Novo link de convite'
                      : 'Gerar link de redefinição';

                  return (
                    <tr key={member.id}>
                      <th
                        className={styles.identityCell}
                        data-label="Pessoa"
                        scope="row"
                      >
                        <span className={styles.avatar} aria-hidden="true">
                          {getInitials(member.name)}
                        </span>
                        <span className={styles.identityName}>
                          <strong>{member.name}</strong>
                          {isSelf ? (
                            <span className={styles.selfBadge}>(Você)</span>
                          ) : null}
                        </span>
                      </th>
                      <td className={styles.emailCell} data-label="E-mail">
                        {member.email}
                      </td>
                      <td data-label="Papel">{roleLabel(member.role)}</td>
                      <td data-label="Situação">
                        <span className={`${styles.status} ${meta.className}`}>
                          <span className={styles.statusDot} aria-hidden="true" />
                          {meta.label}
                        </span>
                      </td>
                      <td className={styles.dateCell} data-label="Criada em">
                        {formatDate(member.createdAt)}
                      </td>
                      <td className={styles.actionsCell} data-label="Ações">
                        {isSelf ? (
                          <span className={styles.selfNote}>
                            Conta atual
                          </span>
                        ) : (
                          <div className={styles.rowActions}>
                            {member.status !== 'DISABLED' ? (
                              <button
                                className={styles.secondaryButton}
                                disabled={Boolean(busyMemberId)}
                                onClick={(event) =>
                                  void handleGenerateResetLink(
                                    member,
                                    event.currentTarget,
                                  )
                                }
                                type="button"
                              >
                                <Icon name="link" size={14} strokeWidth={1.7} />
                                <span>
                                  {isBusy ? 'Gerando…' : linkActionLabel}
                                </span>
                              </button>
                            ) : null}

                            {member.status === 'DISABLED' ? (
                              <button
                                className={styles.secondaryButton}
                                disabled={Boolean(busyMemberId)}
                                onClick={() => void handleToggleEnabled(member)}
                                type="button"
                              >
                                {isBusy ? 'Reativando…' : 'Reativar'}
                              </button>
                            ) : (
                              <button
                                className={styles.dangerButton}
                                disabled={Boolean(busyMemberId)}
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

      {createOpen ? (
        <CreateManagerDialog
          returnFocusRef={addButtonRef}
          session={session}
          onClose={() => setCreateOpen(false)}
          onCreated={(result) => {
            setMembers((current) => [...current, result.member]);
            setCreateOpen(false);
            linkReturnFocusRef.current = addButtonRef.current;
            setIssuedLink({
              memberName: result.member.name,
              memberEmail: result.member.email,
              actionLink: result.actionLink,
            });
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
  onCreated: (result: { member: TeamMember; actionLink: ActionLink }) => void;
  onSessionExpired: () => void;
};

function CreateManagerDialog({
  session,
  returnFocusRef,
  onClose,
  onCreated,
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

    if (!trimmedName) {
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
      const result = await createPlatformManager(session, {
        name: trimmedName,
        email: trimmedEmail,
      });
      onCreated(result);
    } catch (cause) {
      if (cause instanceof HttpError && cause.status === 401) {
        onSessionExpired();
        return;
      }
      setError(errorMessage(cause));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <dialog
      aria-labelledby="create-manager-title"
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
          <h2 id="create-manager-title">Adicionar gerente</h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.closeButton}
          disabled={submitting}
          onClick={onClose}
          type="button"
        >
          ×
        </button>
      </header>

      <form
        className={styles.dialogForm}
        noValidate
        onSubmit={handleSubmit}
        aria-describedby={error ? errorId : undefined}
      >
        <p className={styles.dialogLead}>
          A conta será criada com acesso de gerente da plataforma após o
          convidado definir sua própria senha pelo link temporário.
        </p>

        <div className={styles.field}>
          <label htmlFor="team-manager-name">Nome completo</label>
          <input
            id="team-manager-name"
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
            placeholder="Ex.: Mariana Souza"
            disabled={submitting}
          />
        </div>

        <div className={styles.field}>
          <label htmlFor="team-manager-email">E-mail</label>
          <input
            id="team-manager-email"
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
            placeholder="mariana@plataforma.com.br"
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

type OneTimeLinkDialogProps = {
  issuedLink: IssuedActionLinkState;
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
      aria-labelledby="one-time-link-title"
      className={styles.dialog}
      onCancel={onClose}
      onClick={(event) => handleBackdropClick(event, onClose)}
      ref={dialogRef}
    >
      <header className={styles.dialogHeader}>
        <div>
          <p>{isInvite ? 'CONVITE DE ATIVAÇÃO' : 'REDEFINIÇÃO DE SENHA'}</p>
          <h2 id="one-time-link-title">
            {isInvite ? 'Link de ativação criado' : 'Link de redefinição criado'}
          </h2>
        </div>
        <button
          aria-label="Fechar janela"
          className={styles.closeButton}
          onClick={onClose}
          type="button"
        >
          ×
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
          <label htmlFor="one-time-link-url">Link temporário de uso único</label>
          <input
            id="one-time-link-url"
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
            {copied ? 'Link copiado' : 'Copiar link'}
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
