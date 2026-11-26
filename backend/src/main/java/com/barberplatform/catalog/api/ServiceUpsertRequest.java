package com.barberplatform.catalog.api;

public record ServiceUpsertRequest(
        String name,
        String description,
        Integer durationMinutes,
        Long priceMinor,
        Boolean active
) {
}
