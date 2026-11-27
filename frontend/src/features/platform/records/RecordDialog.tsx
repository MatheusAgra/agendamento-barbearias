import { useEffect, useRef, useState } from 'react';
import { HttpError, errorMessage } from '../../../shared/api/http';
import { useQuery } from '../../../shared/api/useQuery';
import { Feedback, LoadingBlock } from '../../../shared/components/Feedback';
import { Icon } from '../../../shared/components/Icon';
import type { Session } from '../../auth/session';
import {
  AUDIT_ACTION_LABELS,
  cancelPlatformSubscription,
  formatAuditDateTime,
  formatAuditRole,
  formatAuditState,
  reactivateBarbershop,
  suspendBarbershop,
  type BarbershopDetailResponse,
} from '../platformManagementApi';
import { ReasonConfirmForm } from './ActionConfirmDialog';
import styles from './RecordDialog.module.css';

type InvoiceDetail = {
  id: string;
  barbershopName: string;
  amountMinor: number;
  balanceMinor: number;
  dueDate: string;
  status: string;
  overdue: boolean;
};

type PendingAction =
  | { type: 'suspend' }
  | { type: 'reactivate' }
  | { type: 'cancelSubscription'; subscriptionId: string; planName: string };

type RecordDialogProps = {
  kind: 'barbershop' | 'invoice';
  id: string;
  session: Session;
  onClose: () => void;
  onSessionExpired: () => void;
  onMutated?: () => void;
  onViewAuditHistory?: (barbershopId: string) => void;
};

const money = (value: number | null) =>
  value === null
    ? '—'
    : new Intl.NumberFormat('pt-BR', {
        style: 'currency',
        currency: 'BRL',
      }).format(value / 100);

const date = (value: string | null) =>
  value
    ? new Intl.DateTimeFormat('pt-BR', {
        dateStyle: 'medium',
        timeZone: 'UTC',
      }).format(new Date(`${value}T12:00:00Z`))
    : '—';

export function RecordDialog({
  kind,
  id,
  session,
  onClose,
  onSessionExpired,
  onMutated,
  onViewAuditHistory,
}: RecordDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const actionTriggerRef = useRef<HTMLButtonElement | null>(null);
  const [revision, setRevision] = useState(0);
  const [pendingAction, setPendingAction] = useState<PendingAction | null>(
    null,
  );
  const [actionBusy, setActionBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  const result = useQuery<BarbershopDetailResponse | InvoiceDetail>(
    `/api/platform/${kind === 'barbershop' ? 'barbershops' : 'invoices'}/${encodeURIComponent(id)}`,
    revision,
  );

  useEffect(() => {
    const previous =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    const dialog = dialogRef.current;
    dialog?.showModal();
    const oldOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      dialog?.close();
      document.body.style.overflow = oldOverflow;
      previous?.focus();
    };
  }, []);

  useEffect(() => {
    if (result.error instanceof HttpError && result.error.status === 401)
      onSessionExpired();
  }, [result.error, onSessionExpired]);

  const barbershopDetail =
    kind === 'barbershop' && result.data && 'barbershop' in result.data
      ? result.data
      : null;
  const invoiceDetail =
    kind === 'invoice' && result.data && 'barbershopName' in result.data
      ? result.data
      : null;

  const activeSubscription =
    barbershopDetail?.subscriptions.find((sub) => sub.status === 'active') ??
    null;

  function openConfirmation(
    action: PendingAction,
    trigger: HTMLButtonElement | null,
  ) {
    actionTriggerRef.current = trigger;
    setActionError(null);
    setActionSuccess(null);
    setPendingAction(action);
  }

  function closeConfirmation() {
    if (actionBusy) return;
    setPendingAction(null);
    setActionError(null);
    window.requestAnimationFrame(() => actionTriggerRef.current?.focus());
  }

  async function handleConfirmAction(reason: string) {
    if (!pendingAction || !barbershopDetail || actionBusy) return;

    setActionBusy(true);
    setActionError(null);

    try {
      let successMessage = '';
      if (pendingAction.type === 'suspend') {
        await suspendBarbershop(
          session,
          barbershopDetail.barbershop.id,
          reason,
        );
        successMessage =
          'Barbearia suspensa. O painel do proprietário foi bloqueado para alterações.';
      } else if (pendingAction.type === 'reactivate') {
        await reactivateBarbershop(
          session,
          barbershopDetail.barbershop.id,
          reason,
        );
        successMessage = 'Barbearia reativada com sucesso.';
      } else {
        await cancelPlatformSubscription(
          session,
          pendingAction.subscriptionId,
          reason,
        );
        successMessage =
          'Assinatura cancelada. A renovação futura no Asaas foi encerrada.';
      }

      setPendingAction(null);
      setActionSuccess(successMessage);
      setRevision((value) => value + 1);
      onMutated?.();
    } catch (error: unknown) {
      if (error instanceof HttpError && error.status === 401) {
        onSessionExpired();
        return;
      }
      setActionError(errorMessage(error));
    } finally {
      setActionBusy(false);
    }
  }

  const barbershopRow = barbershopDetail?.barbershop ?? null;
  const canSuspend = barbershopRow?.status === 'active';
  const canReactivate = barbershopRow?.status === 'suspended';

  return (
    <dialog
      className={styles.dialog}
      ref={dialogRef}
      onCancel={(event) => {
        if (actionBusy) {
          event.preventDefault();
          return;
        }
        onClose();
      }}
      aria-labelledby="record-dialog-title"
      onClick={(event) => {
        if (actionBusy) return;
        if (event.target === event.currentTarget) {
          const rect = event.currentTarget.getBoundingClientRect();
          if (
            event.clientX < rect.left ||
            event.clientX > rect.right ||
            event.clientY < rect.top ||
            event.clientY > rect.bottom
          )
            onClose();
        }
      }}
    >
      <header className={styles.header}>
        <div>
          <p>DETALHES</p>
          <h2 id="record-dialog-title">
            {kind === 'barbershop' ? 'Barbearia' : 'Cobrança'}
          </h2>
        </div>
        <button
          type="button"
          aria-label="Fechar detalhes"
          disabled={actionBusy}
          onClick={onClose}
          autoFocus
        >
          ×
        </button>
      </header>
      {result.loading && !result.data ? (
        <LoadingBlock label="Carregando detalhes" />
      ) : null}
      {result.error ? (
        <Feedback
          title="Detalhes indisponíveis"
          description={errorMessage(result.error)}
          onRetry={() => setRevision((value) => value + 1)}
        />
      ) : null}
      {barbershopRow ? (
        <>
          <div className={styles.identity}>
            <span>
              {barbershopRow.name
                .split(/\s+/)
                .slice(0, 2)
                .map((part) => part[0])
                .join('')}
            </span>
            <h3>{barbershopRow.name}</h3>
            <p>
              {[barbershopRow.city, barbershopRow.state]
                .filter(Boolean)
                .join(', ') || 'Localização não informada'}
            </p>
          </div>
          <dl className={styles.fields}>
            <div>
              <dt>Situação da barbearia</dt>
              <dd>
                {
                  {
                    active: 'Ativa',
                    suspended: 'Suspensa',
                    closed: 'Encerrada',
                  }[barbershopRow.status]
                }
              </dd>
            </div>
            <div>
              <dt>Plano</dt>
              <dd>{barbershopRow.planName ?? '—'}</dd>
            </div>
            <div>
              <dt>Assinatura</dt>
              <dd>
                {barbershopRow.subscriptionStatus
                  ? {
                      active: 'Ativa',
                      pending: 'Aguardando pagamento',
                      cancelled: 'Cancelada',
                    }[barbershopRow.subscriptionStatus]
                  : 'Sem assinatura'}
              </dd>
            </div>
            <div>
              <dt>Mensalidade</dt>
              <dd>{money(barbershopRow.amountMinor)}</dd>
            </div>
            <div>
              <dt>Próxima cobrança</dt>
              <dd>{date(barbershopRow.nextDueDate)}</dd>
            </div>
            <div>
              <dt>Pendência financeira</dt>
              <dd>
                {barbershopRow.hasOverdueInvoice
                  ? 'Há cobrança em atraso'
                  : 'Sem cobrança em atraso'}
              </dd>
            </div>
          </dl>

          {actionSuccess ? (
            <p className={styles.successBanner} role="status">
              <Icon name="check" size={16} strokeWidth={1.6} />
              <span>{actionSuccess}</span>
            </p>
          ) : null}

          {canSuspend || canReactivate || activeSubscription ? (
            <section
              className={styles.section}
              aria-labelledby="record-actions-heading"
            >
              <div className={styles.sectionHeader}>
                <h4 id="record-actions-heading">Ações administrativas</h4>
              </div>

              {!pendingAction ? (
                <div className={styles.actionRow}>
                  {canSuspend ? (
                    <button
                      type="button"
                      className={styles.dangerActionButton}
                      onClick={(event) =>
                        openConfirmation(
                          { type: 'suspend' },
                          event.currentTarget,
                        )
                      }
                    >
                      Suspender barbearia
                    </button>
                  ) : null}
                  {canReactivate ? (
                    <button
                      type="button"
                      className={styles.primaryActionButton}
                      onClick={(event) =>
                        openConfirmation(
                          { type: 'reactivate' },
                          event.currentTarget,
                        )
                      }
                    >
                      Reativar barbearia
                    </button>
                  ) : null}
                  {activeSubscription ? (
                    <button
                      type="button"
                      className={styles.dangerActionButton}
                      onClick={(event) =>
                        openConfirmation(
                          {
                            type: 'cancelSubscription',
                            subscriptionId: activeSubscription.id,
                            planName: activeSubscription.planName,
                          },
                          event.currentTarget,
                        )
                      }
                    >
                      Cancelar assinatura
                    </button>
                  ) : null}
                </div>
              ) : (
                <div className={styles.confirmBox}>
                  <h5 className={styles.confirmTitle}>
                    {pendingAction.type === 'suspend'
                      ? `Suspender ${barbershopRow.name}`
                      : pendingAction.type === 'reactivate'
                        ? `Reativar ${barbershopRow.name}`
                        : `Cancelar assinatura (${pendingAction.planName})`}
                  </h5>
                  <p className={styles.confirmDescription}>
                    {pendingAction.type === 'suspend'
                      ? 'A barbearia passará para a situação suspensa e o proprietário ficará impedido de salvar alterações cadastrais até nova reativação.'
                      : pendingAction.type === 'reactivate'
                        ? 'A barbearia voltará para a situação ativa, liberando o painel conforme o estado da assinatura.'
                        : 'A renovação automática no Asaas será cancelada imediatamente. A assinatura mantém acesso até o fim do período já pago.'}
                  </p>
                  <ReasonConfirmForm
                    confirmLabel={
                      pendingAction.type === 'suspend'
                        ? 'Confirmar suspensão'
                        : pendingAction.type === 'reactivate'
                          ? 'Confirmar reativação'
                          : 'Confirmar cancelamento'
                    }
                    variant={
                      pendingAction.type === 'reactivate' ? 'primary' : 'danger'
                    }
                    busy={actionBusy}
                    submitError={actionError}
                    onCancel={closeConfirmation}
                    onConfirm={handleConfirmAction}
                  />
                </div>
              )}
            </section>
          ) : null}

          <section
            className={styles.section}
            aria-labelledby="record-audit-heading"
          >
            <div className={styles.sectionHeader}>
              <h4 id="record-audit-heading">Histórico recente</h4>
              {onViewAuditHistory ? (
                <button
                  type="button"
                  className={styles.sectionSubtleLink}
                  onClick={() => {
                    onClose();
                    onViewAuditHistory(barbershopRow.id);
                  }}
                >
                  Ver histórico completo
                </button>
              ) : null}
            </div>

            {barbershopDetail && barbershopDetail.auditLogs.length > 0 ? (
              <ul className={styles.auditList}>
                {barbershopDetail.auditLogs.map((log) => (
                  <li key={log.id} className={styles.auditItem}>
                    <div className={styles.auditItemTop}>
                      <strong>
                        {AUDIT_ACTION_LABELS[log.actionType] ?? log.actionType}
                      </strong>
                      <time dateTime={log.createdAt}>
                        {formatAuditDateTime(log.createdAt)}
                      </time>
                    </div>
                    <p className={styles.auditMeta}>
                      {log.actorName} ({formatAuditRole(log.actorRole)}) ·{' '}
                      {formatAuditState(log.previousState)} →{' '}
                      {formatAuditState(log.newState)}
                    </p>
                    <p className={styles.auditReason}>{log.reason}</p>
                  </li>
                ))}
              </ul>
            ) : (
              <p className={styles.emptyAudit}>
                Nenhuma ação administrativa registrada para esta barbearia.
              </p>
            )}
          </section>
        </>
      ) : null}
      {invoiceDetail ? (
        <>
          <div className={styles.invoiceIdentity}>
            <h3>{invoiceDetail.barbershopName}</h3>
            <p>
              {invoiceDetail.overdue
                ? 'Cobrança em atraso'
                : ({ open: 'Em aberto', paid: 'Paga', cancelled: 'Cancelada' }[
                    invoiceDetail.status
                  ] ?? invoiceDetail.status)}
            </p>
          </div>
          <dl className={styles.fields}>
            <div>
              <dt>Valor original</dt>
              <dd>{money(invoiceDetail.amountMinor)}</dd>
            </div>
            <div>
              <dt>Saldo em aberto</dt>
              <dd>{money(invoiceDetail.balanceMinor)}</dd>
            </div>
            <div>
              <dt>Vencimento</dt>
              <dd>{date(invoiceDetail.dueDate)}</dd>
            </div>
          </dl>
        </>
      ) : null}
      <footer className={styles.footer}>
        {kind === 'barbershop'
          ? 'Ações administrativas exigem motivo e ficam registradas no histórico.'
          : 'Consulta de dados. Nenhuma alteração será realizada.'}
        <button type="button" disabled={actionBusy} onClick={onClose}>
          Fechar
        </button>
      </footer>
    </dialog>
  );
}
