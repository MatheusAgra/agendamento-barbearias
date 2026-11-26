package com.barberplatform.platform.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record OverviewResponse(
        OffsetDateTime asOf,
        LocalDate businessDate,
        String currency,
        long monthlyRecurringRevenueMinor,
        long activeBarbershops,
        long activeSubscriptions,
        long overdueAmountMinor,
        long overdueCount,
        BigDecimal revenueChangePercent,
        Long barbershopChange,
        List<MonthlyHistoryPoint> history,
        List<DailyHistoryPoint> dailyHistory,
        List<OverdueInvoiceSummary> overdueInvoices
) {
    public record MonthlyHistoryPoint(String month, Long amountMinor) {
    }

    public record DailyHistoryPoint(LocalDate date, long amountMinor) {
    }

    public record OverdueInvoiceSummary(
            String id,
            String barbershopId,
            String barbershopName,
            long amountMinor,
            LocalDate dueDate,
            long daysOverdue
    ) {
    }
}
