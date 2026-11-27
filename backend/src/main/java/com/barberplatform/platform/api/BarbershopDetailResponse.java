package com.barberplatform.platform.api;

import java.util.List;

public record BarbershopDetailResponse(
        BarbershopRow barbershop,
        List<SubscriptionRow> subscriptions,
        List<InvoiceRow> invoices,
        List<AuditLogRow> auditLogs
) {
}
