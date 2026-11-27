package com.barberplatform.platform.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record UpdatePlatformSettingsRequest(
        @NotBlank(message = "Informe o nome do plano mensal.")
        String planName,

        @NotNull(message = "Informe o valor mensal do plano.")
        @Positive(message = "O valor mensal do plano deve ser maior que zero.")
        Long planAmountMinor,

        @NotNull(message = "Informe os dias de carência.")
        @Min(value = 0, message = "Os dias de carência devem ficar entre 0 e 30.")
        @Max(value = 30, message = "Os dias de carência devem ficar entre 0 e 30.")
        Integer gracePeriodDays
) {
}
