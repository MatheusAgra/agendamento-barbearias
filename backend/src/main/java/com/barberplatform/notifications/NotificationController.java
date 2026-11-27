package com.barberplatform.notifications;

import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.notifications.api.NotificationListResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Consulta do histórico de notificações do estabelecimento para dono e gerentes.
 */
@RestController
@RequestMapping("/api/barbershop/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public NotificationListResponse list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(name = "limit", defaultValue = "50") int limit
    ) {
        return notificationService.listForBarbershop(principal, limit);
    }
}
