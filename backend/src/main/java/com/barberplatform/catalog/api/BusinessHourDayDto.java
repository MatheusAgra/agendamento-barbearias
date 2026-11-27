package com.barberplatform.catalog.api;

import com.fasterxml.jackson.annotation.JsonProperty;

public record BusinessHourDayDto(
        Integer dayOfWeek,
        @JsonProperty("isOpen") Boolean isOpen,
        String openTime,
        String closeTime,
        String breakStartTime,
        String breakEndTime
) {
}
