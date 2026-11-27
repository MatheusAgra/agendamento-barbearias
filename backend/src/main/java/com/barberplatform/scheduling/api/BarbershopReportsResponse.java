package com.barberplatform.scheduling.api;

import java.time.LocalDate;
import java.util.List;

/**
 * Indicadores operacionais e financeiros reais da barbearia para o período selecionado.
 */
public record BarbershopReportsResponse(
        LocalDate from,
        LocalDate to,
        ReportSummary summary,
        List<ServiceReportItem> topServices,
        List<BarberReportItem> barberPerformance,
        List<DailyReportPoint> dailySeries
) {
    public record ReportSummary(
            long totalAppointments,
            long completedAppointments,
            long confirmedAppointments,
            long cancelledAppointments,
            long noShowAppointments,
            long realizedRevenueMinor,
            long projectedRevenueMinor,
            long averageTicketMinor,
            double attendanceRatePercent
    ) {
    }

    public record ServiceReportItem(
            String serviceId,
            String serviceName,
            long completedCount,
            long totalCount,
            long revenueMinor,
            double sharePercent
    ) {
    }

    public record BarberReportItem(
            String barberId,
            String barberName,
            long completedCount,
            long confirmedCount,
            long cancelledCount,
            long noShowCount,
            long revenueMinor
    ) {
    }

    public record DailyReportPoint(
            LocalDate date,
            long completedCount,
            long confirmedCount,
            long cancelledCount,
            long noShowCount,
            long realizedRevenueMinor
    ) {
    }
}
