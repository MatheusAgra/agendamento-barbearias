package com.barberplatform.scheduling.api;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * Resposta pública com detalhes do agendamento e permissões de cancelamento.
 */
public record PublicAppointmentResponse(
        String id,
        String bookingCode,
        String managementToken,
        String managementPath,
        String status,
        OffsetDateTime startsAt,
        OffsetDateTime endsAt,
        LocalDate date,
        String time,
        String serviceId,
        String serviceName,
        int serviceDurationMinutes,
        long servicePriceMinor,
        String barberId,
        String barberName,
        String customerName,
        String customerPhone,
        String customerEmail,
        String notes,
        boolean canCancel,
        OffsetDateTime cancellationDeadlineAt,
        int cancellationDeadlineHours,
        OffsetDateTime cancelledAt,
        String cancelledBy,
        String cancellationReason
) {
}
