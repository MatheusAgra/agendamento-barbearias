package com.barberplatform.scheduling.api;

/**
 * Requisição pública para criação de agendamento online sem login.
 */
public record CreatePublicAppointmentRequest(
        String serviceId,
        String barberId,
        String date,
        String time,
        String customerName,
        String customerPhone,
        String customerEmail,
        String notes
) {
}
