package com.barberplatform.scheduling.api;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * Representação interna de agendamento no painel operacional da barbearia.
 */
public record StaffAppointmentResponse(
        String id,
        String bookingCode,
        String status,
        String source,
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
        OffsetDateTime cancelledAt,
        String cancelledBy,
        String cancellationReason,
        OffsetDateTime createdAt
) {
}
