package com.barberplatform.platform.api;

import java.time.OffsetDateTime;

public record PlatformSettingsResponse(
        String planName,
        long planAmountMinor,
        int gracePeriodDays,
        boolean configured,
        OffsetDateTime updatedAt,
        String updatedByName
) {
}
