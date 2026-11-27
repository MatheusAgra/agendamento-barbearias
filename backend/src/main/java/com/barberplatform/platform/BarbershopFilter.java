package com.barberplatform.platform;

import java.util.Locale;

public enum BarbershopFilter {
    ALL,
    ACTIVE,
    OVERDUE,
    CANCELLED;

    public static BarbershopFilter parse(String value) {
        try {
            return value == null ? ALL : valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("filter must be all, active, overdue, or cancelled");
        }
    }

    public String parameterValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
