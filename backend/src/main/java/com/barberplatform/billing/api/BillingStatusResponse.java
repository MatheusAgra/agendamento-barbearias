package com.barberplatform.billing.api;

import com.barberplatform.billing.BillingAccessState;

import java.time.LocalDate;

public record BillingStatusResponse(
        BillingAccessState accessState,
        boolean canCreateBarbershop,
        boolean hasBarbershop,
        String planName,
        long planAmountMinor,
        int gracePeriodDays,
        SubscriptionSummary subscription,
        long overdueDays,
        int graceDaysRemaining,
        LocalDate gracePeriodEndsOn,
        String checkoutUrl
) {
    public record SubscriptionSummary(
            String id,
            String status,
            String planName,
            long amountMinor,
            LocalDate nextDueDate,
            LocalDate currentPeriodEnd,
            boolean cancelAtPeriodEnd
    ) {
    }
}
