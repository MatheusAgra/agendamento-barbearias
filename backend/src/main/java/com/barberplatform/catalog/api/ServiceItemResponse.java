package com.barberplatform.catalog.api;

public record ServiceItemResponse(
        String id,
        String name,
        String description,
        int durationMinutes,
        long priceMinor,
        boolean active,
        int displayOrder
) {
}
