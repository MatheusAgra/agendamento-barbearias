package com.barberplatform.platform.api;

import java.time.LocalDate;

public record InvoiceRow(
        String id,
        String barbershopId,
        String barbershopName,
        long amountMinor,
        long balanceMinor,
        LocalDate dueDate,
        String status,
        boolean overdue
) {
}
