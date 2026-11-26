package com.barberplatform.billing.api;

import com.barberplatform.billing.BillingMethod;
import jakarta.validation.constraints.NotNull;

public record CheckoutRequest(
        @NotNull(message = "Escolha a forma de pagamento (PIX ou CREDIT_CARD).")
        BillingMethod billingMethod
) {
}
