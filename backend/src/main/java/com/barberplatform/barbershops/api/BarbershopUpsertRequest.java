package com.barberplatform.barbershops.api;

import jakarta.validation.constraints.NotBlank;

public record BarbershopUpsertRequest(
        @NotBlank(message = "Informe o nome da barbearia.") String name,
        @NotBlank(message = "Informe a cidade da barbearia.") String city,
        @NotBlank(message = "Informe a UF da barbearia.") String state,
        @NotBlank(message = "Informe o telefone ou WhatsApp da barbearia.") String phone,
        @NotBlank(message = "Informe o endereço público (slug) da barbearia.") String slug,
        String description,
        String addressLine,
        String neighborhood,
        String instagramHandle,
        String accentColor,
        Integer bookingSlotIntervalMinutes,
        Integer minBookingNoticeMinutes,
        Integer maxBookingAdvanceDays,
        Integer cancellationDeadlineHours,
        Boolean reminderEnabled,
        Integer reminderHoursBefore
) {
    public BarbershopUpsertRequest(String name, String city, String state, String phone, String slug) {
        this(name, city, state, phone, slug, null, null, null, null, null, null, null, null, null, null, null);
    }

    public BarbershopUpsertRequest(
            String name,
            String city,
            String state,
            String phone,
            String slug,
            String description,
            String addressLine,
            String neighborhood,
            String instagramHandle,
            String accentColor
    ) {
        this(
                name, city, state, phone, slug,
                description, addressLine, neighborhood, instagramHandle, accentColor,
                null, null, null, null, null, null
        );
    }
}
