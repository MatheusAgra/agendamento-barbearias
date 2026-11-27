package com.barberplatform.platform.api;

import java.time.LocalDate;

public record BarbershopRow(
        String id,
        String name,
        String city,
        String state,
        String status,
        String planName,
        String subscriptionStatus,
        LocalDate nextDueDate,
        Long amountMinor,
        boolean hasOverdueInvoice
) {
}
