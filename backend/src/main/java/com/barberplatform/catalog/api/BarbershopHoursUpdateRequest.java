package com.barberplatform.catalog.api;

import java.util.List;

public record BarbershopHoursUpdateRequest(List<BusinessHourDayDto> days) {
}
