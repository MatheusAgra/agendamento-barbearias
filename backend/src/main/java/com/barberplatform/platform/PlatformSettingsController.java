package com.barberplatform.platform;

import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.platform.api.PlatformSettingsResponse;
import com.barberplatform.platform.api.UpdatePlatformSettingsRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/platform/settings")
public class PlatformSettingsController {

    private final PlatformSettingsService service;

    public PlatformSettingsController(PlatformSettingsService service) {
        this.service = service;
    }

    @GetMapping
    public PlatformSettingsResponse getSettings() {
        return service.getSettings();
    }

    @PutMapping
    public PlatformSettingsResponse updateSettings(
            @Valid @RequestBody UpdatePlatformSettingsRequest request,
            @AuthenticationPrincipal AccountPrincipal principal
    ) {
        return service.updateSettings(request, principal);
    }
}
