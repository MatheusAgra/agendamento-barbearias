package com.barberplatform.barbershops.api;

import com.barberplatform.identity.AccountRole;
import com.barberplatform.identity.api.PlatformMemberStatus;

import java.time.OffsetDateTime;

public record BarbershopStaffMemberResponse(
        String userId,
        String name,
        String email,
        AccountRole role,
        String barberId,
        String barberName,
        boolean enabled,
        PlatformMemberStatus status,
        OffsetDateTime createdAt
) {
}
