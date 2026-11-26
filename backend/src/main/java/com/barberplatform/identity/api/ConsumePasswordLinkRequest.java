package com.barberplatform.identity.api;

public record ConsumePasswordLinkRequest(
        String token,
        String password
) {
}
