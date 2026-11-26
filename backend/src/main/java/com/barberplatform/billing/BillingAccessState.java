package com.barberplatform.billing;

import com.fasterxml.jackson.annotation.JsonValue;

public enum BillingAccessState {
    NO_SUBSCRIPTION("no_subscription"),
    PENDING_PAYMENT("pending_payment"),
    ACTIVE("active"),
    GRACE_PERIOD("grace_period"),
    BLOCKED("blocked"),
    CANCELLED_ACTIVE("cancelled_active"),
    CANCELLED_EXPIRED("cancelled_expired");

    private final String apiValue;

    BillingAccessState(String apiValue) {
        this.apiValue = apiValue;
    }

    @JsonValue
    public String apiValue() {
        return apiValue;
    }

    public boolean isOperationallyAllowed() {
        return this == ACTIVE || this == GRACE_PERIOD || this == CANCELLED_ACTIVE;
    }
}
