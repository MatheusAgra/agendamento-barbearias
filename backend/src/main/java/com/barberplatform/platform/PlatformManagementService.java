package com.barberplatform.platform;

import com.barberplatform.billing.BillingRepository;
import com.barberplatform.billing.BillingService;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.platform.api.AuditLogRow;
import com.barberplatform.platform.api.BarbershopDetailResponse;
import com.barberplatform.platform.api.PageResponse;
import com.barberplatform.platform.api.PlatformActionRequest;
import com.barberplatform.platform.api.SubscriptionRow;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

@Service
public class PlatformManagementService {

    static final String ACTION_BARBERSHOP_SUSPENDED = "BARBERSHOP_SUSPENDED";
    static final String ACTION_BARBERSHOP_REACTIVATED = "BARBERSHOP_REACTIVATED";
    static final String ACTION_SUBSCRIPTION_CANCELLED = "SUBSCRIPTION_CANCELLED";

    private static final int MIN_REASON_LENGTH = 5;
    private static final int MAX_REASON_LENGTH = 500;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> VALID_ACTION_TYPES = Set.of(
            ACTION_BARBERSHOP_SUSPENDED,
            ACTION_BARBERSHOP_REACTIVATED,
            ACTION_SUBSCRIPTION_CANCELLED
    );

    private final PlatformManagementRepository managementRepository;
    private final PlatformReadService platformReadService;
    private final BillingService billingService;
    private final Clock businessClock;

    public PlatformManagementService(
            PlatformManagementRepository managementRepository,
            PlatformReadService platformReadService,
            BillingService billingService,
            Clock businessClock
    ) {
        this.managementRepository = managementRepository;
        this.platformReadService = platformReadService;
        this.billingService = billingService;
        this.businessClock = businessClock;
    }

    /**
     * Suspende uma barbearia ativa e registra o evento de auditoria na mesma transação.
     */
    @Transactional
    public BarbershopDetailResponse suspendBarbershop(
            UUID id,
            PlatformActionRequest request,
            AccountPrincipal actor
    ) {
        return transitionBarbershopStatus(
                id,
                request,
                actor,
                "active",
                "suspended",
                ACTION_BARBERSHOP_SUSPENDED,
                "Apenas barbearias ativas podem ser suspensas."
        );
    }

    /**
     * Reativa uma barbearia suspensa e registra o evento de auditoria na mesma transação.
     */
    @Transactional
    public BarbershopDetailResponse reactivateBarbershop(
            UUID id,
            PlatformActionRequest request,
            AccountPrincipal actor
    ) {
        return transitionBarbershopStatus(
                id,
                request,
                actor,
                "suspended",
                "active",
                ACTION_BARBERSHOP_REACTIVATED,
                "Apenas barbearias suspensas podem ser reativadas."
        );
    }

    /**
     * Cancela uma assinatura ativa via Asaas e registra auditoria somente após confirmação.
     */
    @Transactional
    public SubscriptionRow cancelSubscription(
            UUID id,
            PlatformActionRequest request,
            AccountPrincipal actor
    ) {
        String reason = validateReason(request);
        AccountPrincipal validActor = requireActor(actor);

        BillingRepository.SubscriptionRecord previous = billingService.cancelSubscriptionById(id);

        managementRepository.insertAuditLog(
                UUID.randomUUID(),
                validActor.id(),
                validActor.displayName(),
                validActor.email(),
                validActor.role().name(),
                ACTION_SUBSCRIPTION_CANCELLED,
                "subscription",
                id,
                previous.barbershopId(),
                reason,
                "active",
                "cancelled",
                OffsetDateTime.now(businessClock)
        );

        return managementRepository.findSubscriptionRow(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "SUBSCRIPTION_NOT_FOUND",
                        "Assinatura não encontrada."
                ));
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogRow> auditLogs(
            UUID barbershopId,
            String actionType,
            int page,
            int size
    ) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAGINATION",
                    "Parâmetros de paginação inválidos."
            );
        }

        String normalizedActionType = null;
        if (actionType != null && !actionType.isBlank()) {
            normalizedActionType = actionType.trim();
            if (!VALID_ACTION_TYPES.contains(normalizedActionType)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_ACTION_TYPE",
                        "Tipo de ação inválido para filtro de auditoria."
                );
            }
        }

        long offset = Math.multiplyExact((long) page, size);
        return managementRepository.auditLogs(barbershopId, normalizedActionType, page, size, offset);
    }

    private BarbershopDetailResponse transitionBarbershopStatus(
            UUID id,
            PlatformActionRequest request,
            AccountPrincipal actor,
            String expectedStatus,
            String targetStatus,
            String actionType,
            String conflictMessage
    ) {
        String reason = validateReason(request);
        AccountPrincipal validActor = requireActor(actor);

        PlatformManagementRepository.BarbershopState barbershop = managementRepository.findBarbershopStatusForUpdate(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Barbearia não encontrada."
                ));

        if (!expectedStatus.equals(barbershop.status())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_BARBERSHOP_TRANSITION",
                    conflictMessage
            );
        }

        managementRepository.updateBarbershopStatus(id, targetStatus);
        managementRepository.insertAuditLog(
                UUID.randomUUID(),
                validActor.id(),
                validActor.displayName(),
                validActor.email(),
                validActor.role().name(),
                actionType,
                "barbershop",
                id,
                id,
                reason,
                expectedStatus,
                targetStatus,
                OffsetDateTime.now(businessClock)
        );

        return platformReadService.barbershop(id);
    }

    private static String validateReason(PlatformActionRequest request) {
        String normalized = request == null || request.reason() == null ? "" : request.reason().trim();
        if (normalized.length() < MIN_REASON_LENGTH || normalized.length() > MAX_REASON_LENGTH) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REASON",
                    "O motivo deve ter entre 5 e 500 caracteres."
            );
        }
        return normalized;
    }

    private static AccountPrincipal requireActor(AccountPrincipal actor) {
        if (actor == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Sessão inválida.");
        }
        return actor;
    }
}
