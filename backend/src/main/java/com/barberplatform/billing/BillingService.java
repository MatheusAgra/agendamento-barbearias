package com.barberplatform.billing;

import com.barberplatform.billing.api.AsaasWebhookPayload;
import com.barberplatform.billing.api.BillingStatusResponse;
import com.barberplatform.billing.api.CheckoutResponse;
import com.barberplatform.platform.PlatformSettingsService;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class BillingService {

    private final BillingRepository repository;
    private final PlatformSettingsService platformSettingsService;
    private final AsaasClient asaasClient;
    private final Clock businessClock;

    public BillingService(
            BillingRepository repository,
            PlatformSettingsService platformSettingsService,
            AsaasClient asaasClient,
            Clock businessClock
    ) {
        this.repository = repository;
        this.platformSettingsService = platformSettingsService;
        this.asaasClient = asaasClient;
        this.businessClock = businessClock;
    }

    @Transactional(readOnly = true)
    public BillingStatusResponse status(UUID ownerUserId) {
        PlatformSettingsService.EffectiveBillingSettings settings = platformSettingsService.getEffectiveBillingSettings();
        LocalDate today = LocalDate.now(businessClock);
        List<BillingRepository.SubscriptionRecord> subscriptions = repository.findSubscriptionsByOwner(ownerUserId);
        List<BillingRepository.InvoiceRecord> invoices = repository.findInvoicesByOwner(ownerUserId);
        boolean hasBarbershop = repository.findBarbershopIdByOwner(ownerUserId).isPresent();
        return computeStatus(settings, today, subscriptions, invoices, hasBarbershop);
    }

    @Transactional
    public CheckoutResponse checkout(UUID ownerUserId, BillingMethod billingMethod) {
        PlatformSettingsService.EffectiveBillingSettings settings = platformSettingsService.getEffectiveBillingSettings();
        BillingRepository.OwnerBillingAccount owner = repository.lockOwnerAccount(ownerUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Conta não encontrada."));

        if (owner.documentNumber() == null || owner.documentNumber().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "DOCUMENT_REQUIRED",
                    "Informe um CPF ou CNPJ válido na conta antes de assinar."
            );
        }

        List<BillingRepository.SubscriptionRecord> subscriptions = repository.findSubscriptionsByOwner(ownerUserId);
        Optional<BillingRepository.SubscriptionRecord> activeSub = findByStatus(subscriptions, "active");
        if (activeSub.isPresent()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "SUBSCRIPTION_ALREADY_ACTIVE",
                    "Você já possui uma assinatura ativa."
            );
        }

        Optional<BillingRepository.SubscriptionRecord> pendingSub = findByStatus(subscriptions, "pending");
        if (pendingSub.isPresent()) {
            BillingRepository.SubscriptionRecord existing = pendingSub.get();
            return new CheckoutResponse(existing.id().toString(), existing.checkoutUrl(), existing.status());
        }

        String asaasCustomerId = owner.asaasCustomerId();
        if (asaasCustomerId == null || asaasCustomerId.isBlank()) {
            asaasCustomerId = asaasClient.createCustomer(new AsaasClient.CreateCustomerCommand(
                    owner.displayName(),
                    owner.email(),
                    owner.documentNumber()
            ));
            repository.updateAsaasCustomerId(ownerUserId, asaasCustomerId);
        }

        UUID barbershopId = repository.findBarbershopIdByOwner(ownerUserId).orElse(null);
        UUID subscriptionId = UUID.randomUUID();
        LocalDate today = LocalDate.now(businessClock);

        AsaasClient.CreatedSubscription created = asaasClient.createMonthlySubscription(
                new AsaasClient.CreateSubscriptionCommand(
                        asaasCustomerId,
                        billingMethod,
                        settings.planAmountMinor(),
                        today,
                        settings.planName(),
                        subscriptionId
                )
        );

        repository.insertSubscription(
                subscriptionId,
                barbershopId,
                ownerUserId,
                settings.planName(),
                "pending",
                settings.planAmountMinor(),
                created.dueDate(),
                created.asaasSubscriptionId(),
                created.checkoutUrl()
        );

        repository.insertOpenInvoice(
                UUID.randomUUID(),
                barbershopId,
                ownerUserId,
                subscriptionId,
                settings.planAmountMinor(),
                created.dueDate(),
                created.initialPaymentId(),
                created.checkoutUrl()
        );

        return new CheckoutResponse(subscriptionId.toString(), created.checkoutUrl(), "pending");
    }

    @Transactional
    public BillingStatusResponse cancelSubscription(UUID ownerUserId) {
        PlatformSettingsService.EffectiveBillingSettings settings = platformSettingsService.getEffectiveBillingSettings();
        repository.lockOwnerAccount(ownerUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Conta não encontrada."));

        List<BillingRepository.SubscriptionRecord> subscriptions = repository.findSubscriptionsByOwner(ownerUserId);
        BillingRepository.SubscriptionRecord activeSub = findByStatus(subscriptions, "active")
                .orElseThrow(() -> new ApiException(
                        HttpStatus.CONFLICT,
                        "NO_ACTIVE_SUBSCRIPTION",
                        "Não há assinatura ativa para cancelar."
                ));

        cancelSubscriptionById(activeSub.id());

        return computeStatus(
                settings,
                LocalDate.now(businessClock),
                repository.findSubscriptionsByOwner(ownerUserId),
                repository.findInvoicesByOwner(ownerUserId),
                repository.findBarbershopIdByOwner(ownerUserId).isPresent()
        );
    }

    /**
     * Cancela uma assinatura ativa por identificador, sincronizando primeiro com o Asaas
     * antes de marcar o cancelamento ao fim do período pago no banco.
     */
    @Transactional
    public BillingRepository.SubscriptionRecord cancelSubscriptionById(UUID subscriptionId) {
        BillingRepository.SubscriptionRecord subscription = repository.findSubscriptionByIdForUpdate(subscriptionId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "SUBSCRIPTION_NOT_FOUND",
                        "Assinatura não encontrada."
                ));

        if (!"active".equals(subscription.status())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "SUBSCRIPTION_NOT_ACTIVE",
                    "Apenas assinaturas ativas podem ser canceladas."
            );
        }

        if (subscription.asaasSubscriptionId() != null && !subscription.asaasSubscriptionId().isBlank()) {
            asaasClient.cancelSubscription(subscription.asaasSubscriptionId());
        }

        repository.markSubscriptionCancelledAtPeriodEnd(subscription.id(), LocalDate.now(businessClock));
        return subscription;
    }

    @Transactional
    public void processAsaasWebhook(AsaasWebhookPayload payload, String rawPayloadJson) {
        if (payload == null || payload.id() == null || payload.id().isBlank()
                || payload.event() == null || payload.event().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_PAYLOAD", "Evento de webhook inválido.");
        }

        String eventId = payload.id().trim();
        String eventType = payload.event().trim();
        if (eventId.length() > 120 || eventType.length() > 80) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_PAYLOAD", "Identificador de evento inválido.");
        }

        boolean inserted = repository.recordWebhookEventIfNew(eventId, eventType, rawPayloadJson);
        if (!inserted) {
            return;
        }

        switch (eventType) {
            case "PAYMENT_CREATED", "PAYMENT_OVERDUE" -> handleOpenOrOverduePayment(payload);
            case "PAYMENT_CONFIRMED", "PAYMENT_RECEIVED" -> handleConfirmedPayment(payload);
            case "PAYMENT_DELETED" -> handleDeletedPayment(payload);
            case "SUBSCRIPTION_DELETED" -> handleDeletedSubscription(payload);
            default -> {
                // Outros eventos informativos permanecem registrados para auditoria sem alterar estado.
            }
        }
    }

    private void handleOpenOrOverduePayment(AsaasWebhookPayload payload) {
        AsaasWebhookPayload.PaymentPayload payment = payload.payment();
        if (payment == null || isBlank(payment.id()) || isBlank(payment.subscription())) {
            return;
        }
        Optional<BillingRepository.SubscriptionRecord> subscriptionOpt =
                repository.findSubscriptionByAsaasIdForUpdate(payment.subscription().trim());
        if (subscriptionOpt.isEmpty()) {
            return;
        }
        BillingRepository.SubscriptionRecord subscription = subscriptionOpt.get();
        long amountMinor = resolveAmountMinor(payment.value(), subscription.amountMinor());
        LocalDate dueDate = payment.dueDate() != null
                ? payment.dueDate()
                : (subscription.nextDueDate() != null ? subscription.nextDueDate() : LocalDate.now(businessClock));

        repository.upsertOpenInvoiceFromWebhook(
                UUID.randomUUID(),
                subscription.barbershopId(),
                subscription.ownerUserId(),
                subscription.id(),
                amountMinor,
                dueDate,
                payment.id().trim(),
                trimToNull(payment.invoiceUrl())
        );
    }

    private void handleConfirmedPayment(AsaasWebhookPayload payload) {
        AsaasWebhookPayload.PaymentPayload payment = payload.payment();
        if (payment == null || isBlank(payment.id()) || isBlank(payment.subscription())) {
            return;
        }
        Optional<BillingRepository.SubscriptionRecord> subscriptionOpt =
                repository.findSubscriptionByAsaasIdForUpdate(payment.subscription().trim());
        if (subscriptionOpt.isEmpty()) {
            return;
        }
        BillingRepository.SubscriptionRecord subscription = subscriptionOpt.get();
        long amountMinor = resolveAmountMinor(payment.value(), subscription.amountMinor());
        OffsetDateTime paidAt = OffsetDateTime.now(businessClock);
        LocalDate dueDate = payment.dueDate() != null
                ? payment.dueDate()
                : (subscription.nextDueDate() != null ? subscription.nextDueDate() : paidAt.toLocalDate());

        repository.upsertPaidInvoiceFromWebhook(
                UUID.randomUUID(),
                subscription.barbershopId(),
                subscription.ownerUserId(),
                subscription.id(),
                amountMinor,
                dueDate,
                paidAt,
                payment.id().trim(),
                trimToNull(payment.invoiceUrl())
        );

        LocalDate nextCycleDate = dueDate.plusMonths(1);
        repository.activateOrExtendSubscription(
                subscription.id(),
                !subscription.cancelAtPeriodEnd(),
                nextCycleDate,
                nextCycleDate
        );
    }

    private void handleDeletedPayment(AsaasWebhookPayload payload) {
        AsaasWebhookPayload.PaymentPayload payment = payload.payment();
        if (payment == null || isBlank(payment.id())) {
            return;
        }
        repository.markInvoiceDeleted(payment.id().trim());
    }

    private void handleDeletedSubscription(AsaasWebhookPayload payload) {
        String asaasSubscriptionId = null;
        if (payload.subscription() != null && !isBlank(payload.subscription().id())) {
            asaasSubscriptionId = payload.subscription().id().trim();
        } else if (payload.payment() != null && !isBlank(payload.payment().subscription())) {
            asaasSubscriptionId = payload.payment().subscription().trim();
        }
        if (asaasSubscriptionId != null) {
            repository.markSubscriptionDeletedFromWebhook(asaasSubscriptionId);
        }
    }

    private BillingStatusResponse computeStatus(
            PlatformSettingsService.EffectiveBillingSettings settings,
            LocalDate today,
            List<BillingRepository.SubscriptionRecord> subscriptions,
            List<BillingRepository.InvoiceRecord> invoices,
            boolean hasBarbershop
    ) {
        int gracePeriodDays = settings.gracePeriodDays();
        boolean hasPaidInvoice = invoices.stream().anyMatch(invoice -> "paid".equals(invoice.status()));
        Optional<BillingRepository.SubscriptionRecord> activeSub = findByStatus(subscriptions, "active");
        Optional<BillingRepository.SubscriptionRecord> pendingSub = findByStatus(subscriptions, "pending");
        Optional<BillingRepository.SubscriptionRecord> latestCancelledSub = findByStatus(subscriptions, "cancelled");

        UUID evaluatedSubscriptionId = activeSub
                .or(() -> latestCancelledSub)
                .map(BillingRepository.SubscriptionRecord::id)
                .orElse(null);

        BillingRepository.InvoiceRecord oldestOverdue = evaluatedSubscriptionId == null
                ? null
                : invoices.stream()
                .filter(invoice -> evaluatedSubscriptionId.equals(invoice.subscriptionId())
                        && "open".equals(invoice.status())
                        && invoice.balanceMinor() > 0
                        && invoice.dueDate().isBefore(today))
                .findFirst()
                .orElse(null);

        long overdueDays = oldestOverdue == null
                ? 0L
                : ChronoUnit.DAYS.between(oldestOverdue.dueDate(), today);

        BillingAccessState accessState;
        int graceDaysRemaining = 0;
        LocalDate gracePeriodEndsOn = null;
        String checkoutUrl = null;
        BillingRepository.SubscriptionRecord displaySubscription = null;

        if (activeSub.isPresent()) {
            displaySubscription = activeSub.get();
            if (oldestOverdue != null) {
                gracePeriodEndsOn = oldestOverdue.dueDate().plusDays(gracePeriodDays);
                if (overdueDays > gracePeriodDays) {
                    accessState = BillingAccessState.BLOCKED;
                    graceDaysRemaining = 0;
                } else {
                    accessState = BillingAccessState.GRACE_PERIOD;
                    graceDaysRemaining = (int) (gracePeriodDays - overdueDays);
                }
                checkoutUrl = oldestOverdue.invoiceUrl();
            } else {
                accessState = BillingAccessState.ACTIVE;
            }
        } else if (latestCancelledSub.isPresent()) {
            BillingRepository.SubscriptionRecord cancelled = latestCancelledSub.get();
            boolean hasActivePaidPeriod = hasPaidInvoice
                    && cancelled.currentPeriodEnd() != null
                    && !today.isAfter(cancelled.currentPeriodEnd());

            if (hasActivePaidPeriod) {
                if (oldestOverdue != null && overdueDays > gracePeriodDays) {
                    accessState = BillingAccessState.BLOCKED;
                    graceDaysRemaining = 0;
                    gracePeriodEndsOn = oldestOverdue.dueDate().plusDays(gracePeriodDays);
                    checkoutUrl = oldestOverdue.invoiceUrl();
                } else {
                    accessState = BillingAccessState.CANCELLED_ACTIVE;
                    checkoutUrl = pendingSub.map(BillingRepository.SubscriptionRecord::checkoutUrl).orElse(null);
                }
                displaySubscription = cancelled;
            } else if (pendingSub.isPresent() && !hasPaidInvoice) {
                accessState = BillingAccessState.PENDING_PAYMENT;
                displaySubscription = pendingSub.get();
                checkoutUrl = pendingSub.get().checkoutUrl();
            } else {
                accessState = BillingAccessState.CANCELLED_EXPIRED;
                displaySubscription = cancelled;
                checkoutUrl = pendingSub.map(BillingRepository.SubscriptionRecord::checkoutUrl).orElse(null);
            }
        } else if (pendingSub.isPresent()) {
            accessState = BillingAccessState.PENDING_PAYMENT;
            displaySubscription = pendingSub.get();
            checkoutUrl = pendingSub.get().checkoutUrl();
        } else {
            accessState = BillingAccessState.NO_SUBSCRIPTION;
        }

        boolean canCreateBarbershop = !hasBarbershop
                && hasPaidInvoice
                && accessState.isOperationallyAllowed();

        BillingStatusResponse.SubscriptionSummary subscriptionSummary = displaySubscription == null
                ? null
                : new BillingStatusResponse.SubscriptionSummary(
                displaySubscription.id().toString(),
                displaySubscription.status(),
                displaySubscription.planName(),
                displaySubscription.amountMinor(),
                displaySubscription.nextDueDate(),
                displaySubscription.currentPeriodEnd(),
                displaySubscription.cancelAtPeriodEnd()
        );

        return new BillingStatusResponse(
                accessState,
                canCreateBarbershop,
                hasBarbershop,
                settings.planName(),
                settings.planAmountMinor(),
                gracePeriodDays,
                subscriptionSummary,
                overdueDays,
                graceDaysRemaining,
                gracePeriodEndsOn,
                checkoutUrl
        );
    }

    private static Optional<BillingRepository.SubscriptionRecord> findByStatus(
            List<BillingRepository.SubscriptionRecord> subscriptions,
            String status
    ) {
        return subscriptions.stream()
                .filter(subscription -> status.equals(subscription.status()))
                .findFirst();
    }

    private static long resolveAmountMinor(BigDecimal value, long fallbackAmountMinor) {
        if (value == null || value.signum() <= 0) {
            return fallbackAmountMinor;
        }
        return value.movePointRight(2).longValueExact();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
