package com.barberplatform.billing;

import java.time.LocalDate;
import java.util.UUID;

public interface AsaasClient {

    String createCustomer(CreateCustomerCommand command);

    CreatedSubscription createMonthlySubscription(CreateSubscriptionCommand command);

    void cancelSubscription(String asaasSubscriptionId);

    record CreateCustomerCommand(String name, String email, String documentNumber) {
    }

    record CreateSubscriptionCommand(
            String asaasCustomerId,
            BillingMethod billingMethod,
            long amountMinor,
            LocalDate nextDueDate,
            String planName,
            UUID localSubscriptionId
    ) {
    }

    record CreatedSubscription(
            String asaasSubscriptionId,
            String initialPaymentId,
            String checkoutUrl,
            LocalDate dueDate,
            String paymentStatus
    ) {
    }
}
