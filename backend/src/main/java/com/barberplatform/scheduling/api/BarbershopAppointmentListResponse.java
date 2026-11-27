package com.barberplatform.scheduling.api;

import java.time.LocalDate;
import java.util.List;

public record BarbershopAppointmentListResponse(
        LocalDate from,
        LocalDate to,
        List<StaffAppointmentResponse> items
) {
}
