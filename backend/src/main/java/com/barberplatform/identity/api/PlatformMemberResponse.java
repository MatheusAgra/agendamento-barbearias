package com.barberplatform.identity.api;

import com.barberplatform.identity.AccountRole;

import java.time.OffsetDateTime;

public record PlatformMemberResponse(
        String id,
        String name,
        String email,
        AccountRole role,
        boolean enabled,
        PlatformMemberStatus status,
        OffsetDateTime createdAt
) {
}
