package com.barberplatform.scheduling.api;

import java.time.OffsetDateTime;

public record TimeBlockResponse(
        String id,
        String barberId,
        String barberName,
        OffsetDateTime startsAt,
        OffsetDateTime endsAt,
        String reason,
        OffsetDateTime createdAt
) {
}
