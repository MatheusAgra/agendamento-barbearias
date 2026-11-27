package com.barberplatform.identity.api;

import java.time.OffsetDateTime;

public record ActionLinkResponse(
        String path,
        AccountActionPurpose purpose,
        OffsetDateTime expiresAt
) {
}
