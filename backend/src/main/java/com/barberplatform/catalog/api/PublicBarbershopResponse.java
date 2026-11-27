package com.barberplatform.catalog.api;

import java.util.List;

public record PublicBarbershopResponse(
        String name,
        String slug,
        String description,
        String addressLine,
        String neighborhood,
        String city,
        String state,
        String phone,
        String instagramHandle,
        String accentColor,
        String logoUrl,
        int bookingSlotIntervalMinutes,
        int minBookingNoticeMinutes,
        int maxBookingAdvanceDays,
        int cancellationDeadlineHours,
        boolean hoursConfigured,
        List<BusinessHourDayDto> businessHours,
        List<PublicServiceItem> services,
        List<PublicBarberItem> barbers
) {
    public record PublicServiceItem(
            String id,
            String name,
            String description,
            int durationMinutes,
            long priceMinor
    ) {
    }

    public record PublicBarberItem(
            String id,
            String name,
            String roleTitle,
            String bio,
            String avatarUrl,
            boolean allServices,
            List<String> serviceIds,
            boolean usesBarbershopHours,
            List<BusinessHourDayDto> businessHours
    ) {
    }
}
