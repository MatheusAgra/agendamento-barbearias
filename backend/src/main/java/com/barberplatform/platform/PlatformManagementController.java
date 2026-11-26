package com.barberplatform.platform;

import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.platform.api.AuditLogRow;
import com.barberplatform.platform.api.BarbershopDetailResponse;
import com.barberplatform.platform.api.PageResponse;
import com.barberplatform.platform.api.PlatformActionRequest;
import com.barberplatform.platform.api.SubscriptionRow;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/platform")
public class PlatformManagementController {

    private final PlatformManagementService service;

    public PlatformManagementController(PlatformManagementService service) {
        this.service = service;
    }

    @PostMapping("/barbershops/{id}/suspend")
    public BarbershopDetailResponse suspendBarbershop(
            @PathVariable UUID id,
            @RequestBody(required = false) PlatformActionRequest request,
            @AuthenticationPrincipal AccountPrincipal principal
    ) {
        return service.suspendBarbershop(id, request, principal);
    }

    @PostMapping("/barbershops/{id}/reactivate")
    public BarbershopDetailResponse reactivateBarbershop(
            @PathVariable UUID id,
            @RequestBody(required = false) PlatformActionRequest request,
            @AuthenticationPrincipal AccountPrincipal principal
    ) {
        return service.reactivateBarbershop(id, request, principal);
    }

    @PostMapping("/subscriptions/{id}/cancel")
    public SubscriptionRow cancelSubscription(
            @PathVariable UUID id,
            @RequestBody(required = false) PlatformActionRequest request,
            @AuthenticationPrincipal AccountPrincipal principal
    ) {
        return service.cancelSubscription(id, request, principal);
    }

    @GetMapping("/audit-logs")
    public PageResponse<AuditLogRow> auditLogs(
            @RequestParam(required = false) UUID barbershopId,
            @RequestParam(required = false) String actionType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.auditLogs(barbershopId, actionType, page, size);
    }
}
