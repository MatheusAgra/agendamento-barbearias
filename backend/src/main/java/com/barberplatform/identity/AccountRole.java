package com.barberplatform.identity;

public enum AccountRole {
    PLATFORM_OWNER,
    PLATFORM_MANAGER,
    BARBERSHOP_OWNER,
    BARBERSHOP_MANAGER,
    BARBERSHOP_BARBER;

    public boolean isBarbershopStaff() {
        return this == BARBERSHOP_OWNER
                || this == BARBERSHOP_MANAGER
                || this == BARBERSHOP_BARBER;
    }

    public boolean canManageBarbershop() {
        return this == BARBERSHOP_OWNER || this == BARBERSHOP_MANAGER;
    }
}
