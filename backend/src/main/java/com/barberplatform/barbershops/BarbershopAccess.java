package com.barberplatform.barbershops;

import com.barberplatform.identity.AccountRole;

import java.util.UUID;

/**
 * Contexto autorizado da barbearia resolvido no servidor a partir da sessão do usuário.
 */
public record BarbershopAccess(
        UUID barbershopId,
        UUID ownerUserId,
        String barbershopName,
        String barbershopSlug,
        String barbershopStatus,
        AccountRole role,
        UUID barberId
) {
    public boolean isOwner() {
        return role == AccountRole.BARBERSHOP_OWNER;
    }

    public boolean isManagerOrOwner() {
        return role == AccountRole.BARBERSHOP_OWNER || role == AccountRole.BARBERSHOP_MANAGER;
    }

    public boolean isBarber() {
        return role == AccountRole.BARBERSHOP_BARBER;
    }
}
