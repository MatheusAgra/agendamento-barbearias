package com.barberplatform.platform.api;

import java.time.OffsetDateTime;

public record AuditLogRow(
        String id,
        String actorUserId,
        String actorName,
        String actorEmail,
        String actorRole,
        String actionType,
        String targetType,
        String targetId,
        String barbershopId,
        String barbershopName,
        String reason,
        String previousState,
        String newState,
        OffsetDateTime createdAt
) {
}
