package com.barberplatform.catalog.api;

import java.util.List;

public record BarbershopHoursResponse(
        boolean configured,
        List<BusinessHourDayDto> days
) {
}
