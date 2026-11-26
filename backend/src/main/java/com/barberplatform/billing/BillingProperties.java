package com.barberplatform.billing;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.billing")
public class BillingProperties {

    private boolean enabled;
    private String planName = "";
    private long planAmountMinor;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getPlanName() {
        return planName;
    }

    public void setPlanName(String planName) {
        this.planName = planName;
    }

    public long getPlanAmountMinor() {
        return planAmountMinor;
    }

    public void setPlanAmountMinor(long planAmountMinor) {
        this.planAmountMinor = planAmountMinor;
    }

    @PostConstruct
    void validateOnStartupIfEnabled() {
        if (enabled) {
            requireConfiguredPlan();
        }
    }

    public ConfiguredPlan requireConfiguredPlan() {
        if (planName == null || planName.isBlank() || planName.trim().length() > 120) {
            throw new IllegalStateException("app.billing.plan-name must be configured and at most 120 characters");
        }
        if (planAmountMinor <= 0) {
            throw new IllegalStateException("app.billing.plan-amount-minor must be greater than zero");
        }
        return new ConfiguredPlan(planName.trim(), planAmountMinor);
    }

    public record ConfiguredPlan(String planName, long planAmountMinor) {
    }
}
