package com.barberplatform.barbershops.api;

import jakarta.validation.constraints.NotBlank;

public record BarbershopUpsertRequest(
        @NotBlank(message = "Informe o nome da barbearia.") String name,
        @NotBlank(message = "Informe a cidade da barbearia.") String city,
        @NotBlank(message = "Informe a UF da barbearia.") String state,
        @NotBlank(message = "Informe o telefone ou WhatsApp da barbearia.") String phone,
        @NotBlank(message = "Informe o endereço público (slug) da barbearia.") String slug
) {
}
