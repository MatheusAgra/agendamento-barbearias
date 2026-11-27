package com.barberplatform.catalog.api;

import java.util.List;

public record BarberItemResponse(
        String id,
        String name,
        String roleTitle,
        String bio,
        String phone,
        boolean active,
        boolean allServices,
        List<String> serviceIds,
        boolean usesBarbershopHours,
        List<BusinessHourDayDto> businessHours,
        int displayOrder,
        String avatarUrl
) {
}
