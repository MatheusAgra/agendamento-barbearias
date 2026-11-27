package com.barberplatform.notifications.api;

import java.time.OffsetDateTime;

/**
 * Registro de entrega ou tentativa de disparo de notificação da barbearia.
 */
public record NotificationDeliveryResponse(
        String id,
        String appointmentId,
        String channel,
        String eventType,
        String recipientName,
        String recipientAddress,
        String subject,
        String body,
        String status,
        String errorMessage,
        OffsetDateTime createdAt
) {
}
