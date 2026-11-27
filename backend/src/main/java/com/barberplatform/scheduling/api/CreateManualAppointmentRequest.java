package com.barberplatform.scheduling.api;

/**
 * Requisição interna de criação manual ou encaixe de agendamento pela equipe.
 */
public record CreateManualAppointmentRequest(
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
