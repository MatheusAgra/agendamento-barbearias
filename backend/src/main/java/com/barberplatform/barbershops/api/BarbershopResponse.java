package com.barberplatform.barbershops.api;

public record BarbershopResponse(
        String id,
        String name,
        String city,
        String state,
        String phone,
        String slug,
        String status
) {
}
