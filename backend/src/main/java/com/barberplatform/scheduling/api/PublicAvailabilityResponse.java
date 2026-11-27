package com.barberplatform.scheduling.api;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Disponibilidade pública de horários para um serviço e data específicos.
 */
public record PublicAvailabilityResponse(
        LocalDate date,
        String serviceId,
        int serviceDurationMinutes,
        int slotIntervalMinutes,
        int minBookingNoticeMinutes,
        int maxBookingAdvanceDays,
        int cancellationDeadlineHours,
        List<AvailabilitySlot> slots
) {
    public record AvailabilitySlot(
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            String time,
            List<String> availableBarberIds
    ) {
    }
}
