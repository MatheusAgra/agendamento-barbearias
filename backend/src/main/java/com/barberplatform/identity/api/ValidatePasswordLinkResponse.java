package com.barberplatform.identity.api;

import java.time.OffsetDateTime;

public record ValidatePasswordLinkResponse(
        boolean valid,
        AccountActionPurpose purpose,
        String displayName,
        String email,
        OffsetDateTime expiresAt
) {
}
