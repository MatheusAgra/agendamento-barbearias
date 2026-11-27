package com.barberplatform.barbershops.api;

public record BarbershopResponse(
        String id,
        String name,
        String city,
        String state,
        String phone,
        String slug,
        String status,
        String description,
        String addressLine,
        String neighborhood,
        String instagramHandle,
        String accentColor,
        String logoUrl,
        int bookingSlotIntervalMinutes,
        int minBookingNoticeMinutes,
        int maxBookingAdvanceDays,
        int cancellationDeadlineHours,
        boolean reminderEnabled,
        int reminderHoursBefore
) {
}
