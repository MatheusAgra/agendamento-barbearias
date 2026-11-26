package com.barberplatform.catalog.api;

import java.util.List;

public record BarberUpsertRequest(
        String name,
        String roleTitle,
        String bio,
        String phone,
        Boolean active,
        Boolean allServices,
        List<String> serviceIds,
        Boolean usesBarbershopHours,
        List<BusinessHourDayDto> businessHours
) {
}
