package com.barberplatform.platform.api;

import java.time.LocalDate;

public record SubscriptionRow(
        String id,
        String barbershopId,
        String barbershopName,
        String planName,
        long amountMinor,
        String status,
        LocalDate nextDueDate
) {
}
