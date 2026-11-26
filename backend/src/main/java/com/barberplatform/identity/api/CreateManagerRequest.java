package com.barberplatform.identity.api;

public record CreateManagerRequest(
        String name,
        String email
) {
}
