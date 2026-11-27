package com.barberplatform.platform;

import com.barberplatform.billing.BillingProperties;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.platform.api.PlatformSettingsResponse;
import com.barberplatform.platform.api.UpdatePlatformSettingsRequest;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

@Service
public class PlatformSettingsService {

    public static final int DEFAULT_GRACE_PERIOD_DAYS = 5;
    public static final int MAX_PLAN_NAME_LENGTH = 120;
    public static final int MAX_GRACE_PERIOD_DAYS = 30;

    private final PlatformSettingsRepository repository;
    private final BillingProperties billingProperties;
    private final Clock businessClock;

    public PlatformSettingsService(
            PlatformSettingsRepository repository,
            BillingProperties billingProperties,
            Clock businessClock
    ) {
        this.repository = repository;
        this.billingProperties = billingProperties;
        this.businessClock = businessClock;
    }

    @Transactional(readOnly = true)
    public PlatformSettingsResponse getSettings() {
        return repository.findSettings()
                .map(persisted -> new PlatformSettingsResponse(
                        persisted.planName(),
                        persisted.planAmountMinor(),
                        persisted.gracePeriodDays(),
                        true,
                        persisted.updatedAt() != null
                                ? persisted.updatedAt().atZoneSameInstant(businessClock.getZone()).toOffsetDateTime()
                                : null,
                        persisted.updatedByName()
                ))
                .orElseGet(() -> {
                    BillingProperties.ConfiguredPlan fallbackPlan = requireFallbackPlan();
                    return new PlatformSettingsResponse(
                            fallbackPlan.planName(),
                            fallbackPlan.planAmountMinor(),
                            DEFAULT_GRACE_PERIOD_DAYS,
                            false,
                            null,
                            null
                    );
                });
    }

    @Transactional(readOnly = true)
    public EffectiveBillingSettings getEffectiveBillingSettings() {
        PlatformSettingsResponse settings = getSettings();
        return new EffectiveBillingSettings(
                settings.planName(),
                settings.planAmountMinor(),
                settings.gracePeriodDays()
        );
    }

    @Transactional
    public PlatformSettingsResponse updateSettings(
            UpdatePlatformSettingsRequest request,
            AccountPrincipal principal
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Sessão inválida.");
        }
        if (request == null || request.planName() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PLAN_NAME", "Informe o nome do plano mensal.");
        }

        String trimmedPlanName = request.planName().trim();
        if (trimmedPlanName.isEmpty() || trimmedPlanName.length() > MAX_PLAN_NAME_LENGTH) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PLAN_NAME",
                    "O nome do plano deve ter entre 1 e 120 caracteres."
            );
        }

        if (request.planAmountMinor() == null || request.planAmountMinor() <= 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PLAN_AMOUNT",
                    "O valor mensal do plano deve ser maior que zero."
            );
        }

        if (request.gracePeriodDays() == null
                || request.gracePeriodDays() < 0
                || request.gracePeriodDays() > MAX_GRACE_PERIOD_DAYS) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_GRACE_PERIOD",
                    "Os dias de carência devem ficar entre 0 e 30."
            );
        }

        repository.upsertSettings(
                trimmedPlanName,
                request.planAmountMinor(),
                request.gracePeriodDays(),
                OffsetDateTime.now(businessClock),
                principal.id()
        );

        return getSettings();
    }

    private BillingProperties.ConfiguredPlan requireFallbackPlan() {
        try {
            return billingProperties.requireConfiguredPlan();
        } catch (IllegalStateException exception) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "BILLING_NOT_CONFIGURED",
                    "As configurações de cobrança ainda não estão disponíveis no servidor."
            );
        }
    }

    public record EffectiveBillingSettings(
            String planName,
            long planAmountMinor,
            int gracePeriodDays
    ) {
    }
}
