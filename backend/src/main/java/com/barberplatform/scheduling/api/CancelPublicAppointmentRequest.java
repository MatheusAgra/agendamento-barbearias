package com.barberplatform.scheduling.api;

/**
 * Requisição pública para cancelamento por link de gerenciamento ou código + e-mail.
 */
public record CancelPublicAppointmentRequest(
        String token,
        String code,
        String email,
        String reason
) {
}
