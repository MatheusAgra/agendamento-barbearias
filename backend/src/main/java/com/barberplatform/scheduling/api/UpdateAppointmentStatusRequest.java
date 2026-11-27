package com.barberplatform.scheduling.api;

/**
 * Requisição para atualização de status de atendimento pela equipe da barbearia.
 */
public record UpdateAppointmentStatusRequest(
        String status,
        String reason
) {
}
