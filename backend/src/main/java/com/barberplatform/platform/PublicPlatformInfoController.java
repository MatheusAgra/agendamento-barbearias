package com.barberplatform.platform;

import com.barberplatform.shared.api.ApiException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Informações públicas da plataforma (plano e carência dinâmicos) usadas na página inicial.
 */
@RestController
@RequestMapping("/api/public/platform-info")
public class PublicPlatformInfoController {

    private final PlatformSettingsService platformSettingsService;

    public PublicPlatformInfoController(PlatformSettingsService platformSettingsService) {
        this.platformSettingsService = platformSettingsService;
    }

    @GetMapping
    public PublicPlatformInfoResponse getPlatformInfo() {
        try {
            PlatformSettingsService.EffectiveBillingSettings settings =
                    platformSettingsService.getEffectiveBillingSettings();
            return new PublicPlatformInfoResponse(
                    true,
                    settings.planName(),
                    settings.planAmountMinor(),
                    settings.gracePeriodDays()
            );
        } catch (ApiException exception) {
            return new PublicPlatformInfoResponse(
                    false,
                    null,
                    null,
                    PlatformSettingsService.DEFAULT_GRACE_PERIOD_DAYS
            );
        }
    }

    public record PublicPlatformInfoResponse(
            boolean planAvailable,
            String planName,
            Long planAmountMinor,
            int gracePeriodDays
    ) {
    }
}
