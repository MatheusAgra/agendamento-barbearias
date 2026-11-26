package com.barberplatform.billing.api;

public record CheckoutResponse(
        String subscriptionId,
        String checkoutUrl,
        String status
) {
}
