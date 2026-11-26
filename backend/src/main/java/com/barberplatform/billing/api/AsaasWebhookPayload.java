package com.barberplatform.billing.api;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AsaasWebhookPayload(
        String id,
        String event,
        PaymentPayload payment,
        SubscriptionPayload subscription
) {
    public record PaymentPayload(
            String id,
            String subscription,
            String customer,
            BigDecimal value,
            LocalDate dueDate,
            String status,
            String invoiceUrl,
            LocalDate paymentDate,
            LocalDate confirmedDate
    ) {
    }

    public record SubscriptionPayload(
            String id,
            String customer,
            String status,
            LocalDate nextDueDate
    ) {
    }
}
